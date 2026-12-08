package com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes;

import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.psi.*;
import com.intellij.psi.util.CachedValue;
import com.intellij.psi.util.PsiUtil;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.SpringPsiUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class SpringModelAttributeUtil {

    private static final String MODEL_ATTRIBUTE = "org.springframework.web.bind.annotation.ModelAttribute";

    /** Types whose addAttribute/addObject/put calls add to the view model. */
    private static final Set<String> MODEL_TYPES = Set.of(
            "org.springframework.ui.Model",
            "org.springframework.ui.ModelMap",
            "org.springframework.web.servlet.ModelAndView"
    );
    /** A plain Map counts as the model only when Spring injects it as a handler parameter. */
    private static final String MAP_TYPE = "java.util.Map";

    private static final Set<String> ADD_METHODS = Set.of("addAttribute", "addObject", "put");

    private static final Key<CachedValue<List<ModelAttributeInfo>>> CACHE_KEY =
            Key.create("thymeleaf.support.modelAttributes");

    /**
     * Returns all model attributes found in the project's controllers, one entry per name and type.
     * The result is cached and recomputed only after Java code changes.
     */
    public static List<ModelAttributeInfo> getModelAttributes(Project project) {
        return SpringPsiUtil.cached(project, CACHE_KEY, SpringModelAttributeUtil::scan, List.of());
    }

    static List<ModelAttributeInfo> scan(@NotNull Project project) {
        Map<String, ModelAttributeInfo> results = new LinkedHashMap<>();

        for (PsiClass controller : SpringPsiUtil.findControllers(project)) {
            for (PsiMethod method : controller.getMethods()) {
                ProgressManager.checkCanceled();
                Set<String> viewNames = getViewNamesFromMethod(method);

                processModelAttributeMethod(method, results, viewNames);
                processModelAttributeParameters(method, results, viewNames);
                processAddAttributeCalls(method, results, viewNames);
            }
        }
        return List.copyOf(results.values());
    }

    private static Set<String> getViewNamesFromMethod(PsiMethod method) {
        Set<String> viewNames = new HashSet<>();
        method.accept(new JavaRecursiveElementWalkingVisitor() {
            @Override
            public void visitReturnStatement(@NotNull PsiReturnStatement statement) {
                PsiExpression expr = statement.getReturnValue();
                if (expr instanceof PsiLiteralExpression literal && literal.getValue() instanceof String viewName) {
                    viewNames.add(viewName.endsWith(".html")
                            ? viewName.substring(0, viewName.length() - 5)
                            : viewName);
                }
                super.visitReturnStatement(statement);
            }

            @Override
            public void visitClass(@NotNull PsiClass aClass) {
                // Don't descend into anonymous/local classes.
            }

            @Override
            public void visitLambdaExpression(@NotNull PsiLambdaExpression expression) {
                // Returns inside lambdas are not view names.
            }
        });
        return viewNames;
    }

    /** {@code @ModelAttribute} on a method: the return value becomes a model attribute. */
    private static void processModelAttributeMethod(PsiMethod method,
                                                    Map<String, ModelAttributeInfo> results,
                                                    Set<String> viewNames) {
        PsiAnnotation annotation = method.getAnnotation(MODEL_ATTRIBUTE);
        if (annotation == null) return;
        PsiType returnType = method.getReturnType();
        if (returnType == null || PsiTypes.voidType().equals(returnType)) return;

        String name = SpringPsiUtil.firstDeclaredString(annotation, "value", "name");
        if (name == null) name = SpringPsiUtil.conventionName(returnType);
        add(results, name, returnType, viewNames);
    }

    /** {@code @ModelAttribute} on a parameter: the bound object is exposed to the view. */
    private static void processModelAttributeParameters(PsiMethod method,
                                                        Map<String, ModelAttributeInfo> results,
                                                        Set<String> viewNames) {
        for (PsiParameter param : method.getParameterList().getParameters()) {
            PsiAnnotation annotation = param.getAnnotation(MODEL_ATTRIBUTE);
            if (annotation == null) continue;
            String name = SpringPsiUtil.firstDeclaredString(annotation, "value", "name");
            if (name == null) name = SpringPsiUtil.conventionName(param.getType());
            add(results, name, param.getType(), viewNames);
        }
    }

    /** {@code model.addAttribute("name", value)}, {@code model.addAttribute(value)}, {@code mav.addObject(...)}, {@code map.put(...)}. */
    private static void processAddAttributeCalls(PsiMethod method,
                                                 Map<String, ModelAttributeInfo> results,
                                                 Set<String> viewNames) {
        PsiCodeBlock body = method.getBody();
        if (body == null) return;
        body.accept(new JavaRecursiveElementWalkingVisitor() {
            @Override
            public void visitMethodCallExpression(@NotNull PsiMethodCallExpression call) {
                super.visitMethodCallExpression(call);
                String methodName = call.getMethodExpression().getReferenceName();
                if (methodName == null || !ADD_METHODS.contains(methodName)) return;
                if (!isModelQualifier(call.getMethodExpression().getQualifierExpression(), method)) return;

                PsiExpression[] args = call.getArgumentList().getExpressions();
                if (args.length == 2) {
                    List<String> names = SpringPsiUtil.stringValues(args[0]);
                    if (!names.isEmpty()) {
                        add(results, names.get(0), args[1].getType(), viewNames);
                    }
                } else if (args.length == 1 && !"put".equals(methodName)) {
                    PsiType type = args[0].getType();
                    add(results, SpringPsiUtil.conventionName(type), type, viewNames);
                }
            }
        });
    }

    /** True when the call qualifier is a variable of a model type (or a Map handler parameter). */
    private static boolean isModelQualifier(@Nullable PsiExpression qualifier, PsiMethod method) {
        if (!(qualifier instanceof PsiReferenceExpression reference)) return false;
        if (!(reference.resolve() instanceof PsiVariable variable)) return false;
        String typeName = SpringPsiUtil.erasedName(variable.getType());
        if (typeName == null) return false;
        if (MODEL_TYPES.contains(typeName)) return true;
        return MAP_TYPE.equals(typeName)
                && variable instanceof PsiParameter parameter
                && parameter.getDeclarationScope() == method;
    }

    private static void add(Map<String, ModelAttributeInfo> results,
                            @Nullable String name,
                            @Nullable PsiType type,
                            Set<String> viewNames) {
        if (name == null || name.isBlank()) return;
        PsiClass typeClass = PsiUtil.resolveClassInClassTypeOnly(type);
        if (typeClass == null) return;

        String key = name + "|" + typeClass.getQualifiedName();
        ModelAttributeInfo existing = results.get(key);
        if (existing != null) {
            existing.viewNames.addAll(viewNames);
        } else {
            results.put(key, new ModelAttributeInfo(name, typeClass, new HashSet<>(viewNames)));
        }
    }
}
