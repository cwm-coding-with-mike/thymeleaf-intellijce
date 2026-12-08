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

    private static final Key<CachedValue<ScanResult>> CACHE_KEY =
            Key.create("thymeleaf.support.modelAttributes");

    private static final ScanResult EMPTY = new ScanResult(List.of(), Map.of());

    /** Attributes (one per name and type) and every place each name is added, by name. */
    record ScanResult(List<ModelAttributeInfo> attributes, Map<String, List<ModelAttributeSource>> sources) {
    }

    /**
     * Returns all model attributes found in the project's controllers, one entry per name and type.
     * The result is cached and recomputed only after Java code changes.
     */
    public static List<ModelAttributeInfo> getModelAttributes(Project project) {
        return scanResult(project).attributes();
    }

    /** Every place in a controller that adds {@code name} to the model (empty while indexing). */
    public static @NotNull List<ModelAttributeSource> getSources(@NotNull Project project, @NotNull String name) {
        return scanResult(project).sources().getOrDefault(name, List.of());
    }

    /** True when some controller adds {@code name} to the model. */
    public static boolean isModelAttribute(@NotNull Project project, @NotNull String name) {
        return scanResult(project).sources().containsKey(name);
    }

    private static ScanResult scanResult(Project project) {
        return SpringPsiUtil.cached(project, CACHE_KEY, SpringModelAttributeUtil::scanAll, EMPTY);
    }

    static List<ModelAttributeInfo> scan(@NotNull Project project) {
        return scanAll(project).attributes();
    }

    private static ScanResult scanAll(@NotNull Project project) {
        Map<String, ModelAttributeInfo> results = new LinkedHashMap<>();
        Map<String, List<ModelAttributeSource>> sources = new LinkedHashMap<>();

        for (PsiClass controller : SpringPsiUtil.findControllers(project)) {
            Map<PsiMethod, Set<String>> viewNamesByMethod = viewNamesByMethod(controller);
            for (PsiMethod method : controller.getMethods()) {
                ProgressManager.checkCanceled();
                Collector collector = new Collector(results, sources, method, viewNamesByMethod.get(method));

                processModelAttributeMethod(method, collector);
                processModelAttributeParameters(method, collector);
                processAddAttributeCalls(method, collector);
            }
        }
        Map<String, List<ModelAttributeSource>> frozen = new LinkedHashMap<>();
        sources.forEach((name, list) -> frozen.put(name, List.copyOf(list)));
        return new ScanResult(List.copyOf(results.values()), Collections.unmodifiableMap(frozen));
    }

    /** Where found attributes go, together with the method and views they belong to. */
    private record Collector(Map<String, ModelAttributeInfo> results,
                             Map<String, List<ModelAttributeSource>> sources,
                             PsiMethod method,
                             Set<String> viewNames) {

        void add(@Nullable String name, @Nullable PsiType type, @NotNull PsiElement target) {
            if (name == null || name.isBlank()) return;
            sources.computeIfAbsent(name, n -> new ArrayList<>())
                    .add(new ModelAttributeSource(name, target, method, viewNames, type));
            SpringModelAttributeUtil.add(results, name, type, viewNames);
        }
    }

    /**
     * View names per method: its own {@code return "view"} values, plus the views of methods in the same class that
     * call it, so model attributes added in helpers such as {@code populateClearanceModel(model)} are linked to the
     * pages of the handlers that call them.
     */
    private static Map<PsiMethod, Set<String>> viewNamesByMethod(PsiClass controller) {
        PsiMethod[] methods = controller.getMethods();
        Map<String, List<PsiMethod>> byName = new HashMap<>();
        for (PsiMethod method : methods) byName.computeIfAbsent(method.getName(), n -> new ArrayList<>()).add(method);

        Map<PsiMethod, Set<String>> views = new HashMap<>();
        Map<PsiMethod, Set<PsiMethod>> callers = new HashMap<>();
        for (PsiMethod method : methods) {
            ProgressManager.checkCanceled();
            views.put(method, getViewNamesFromMethod(method));
            PsiCodeBlock body = method.getBody();
            if (body == null) continue;
            body.accept(new JavaRecursiveElementWalkingVisitor() {
                @Override
                public void visitMethodCallExpression(@NotNull PsiMethodCallExpression call) {
                    super.visitMethodCallExpression(call);
                    PsiExpression qualifier = call.getMethodExpression().getQualifierExpression();
                    if (qualifier != null && !(qualifier instanceof PsiThisExpression)) return;
                    for (PsiMethod callee : byName.getOrDefault(call.getMethodExpression().getReferenceName(), List.of())) {
                        if (callee != method) callers.computeIfAbsent(callee, c -> new HashSet<>()).add(method);
                    }
                }
            });
        }
        // Propagate caller views down to helpers (a few levels is plenty).
        for (int round = 0; round < 4; round++) {
            boolean changed = false;
            for (Map.Entry<PsiMethod, Set<PsiMethod>> entry : callers.entrySet()) {
                Set<String> target = views.get(entry.getKey());
                for (PsiMethod caller : entry.getValue()) changed |= target.addAll(views.get(caller));
            }
            if (!changed) break;
        }
        Map<PsiMethod, Set<String>> frozen = new HashMap<>();
        views.forEach((method, names) -> frozen.put(method, Set.copyOf(names)));
        return frozen;
    }

    private static Set<String> getViewNamesFromMethod(PsiMethod method) {
        Set<String> viewNames = new HashSet<>();
        method.accept(new JavaRecursiveElementWalkingVisitor() {
            @Override
            public void visitReturnStatement(@NotNull PsiReturnStatement statement) {
                PsiExpression expr = statement.getReturnValue();
                if (expr instanceof PsiLiteralExpression literal && literal.getValue() instanceof String value) {
                    String viewName = normalizeViewName(value);
                    if (viewName != null) viewNames.add(viewName);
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

    /**
     * {@code "finance/clearance"} from {@code "finance/clearance"}, {@code "/finance/clearance.html"} or
     * {@code "finance/clearance :: section"}; {@code null} for redirects and forwards.
     */
    static @Nullable String normalizeViewName(@NotNull String value) {
        String view = value.trim();
        if (view.startsWith("redirect:") || view.startsWith("forward:")) return null;
        int selector = view.indexOf("::");
        if (selector != -1) view = view.substring(0, selector).trim();
        if (view.startsWith("/")) view = view.substring(1);
        if (view.endsWith(".html")) view = view.substring(0, view.length() - 5);
        return view.isEmpty() ? null : view;
    }

    /** {@code @ModelAttribute} on a method: the return value becomes a model attribute. */
    private static void processModelAttributeMethod(PsiMethod method, Collector collector) {
        PsiAnnotation annotation = method.getAnnotation(MODEL_ATTRIBUTE);
        if (annotation == null) return;
        PsiType returnType = method.getReturnType();
        if (returnType == null || PsiTypes.voidType().equals(returnType)) return;

        String name = SpringPsiUtil.firstDeclaredString(annotation, "value", "name");
        if (name == null) name = SpringPsiUtil.conventionName(returnType);
        collector.add(name, returnType, method);
    }

    /** {@code @ModelAttribute} on a parameter: the bound object is exposed to the view. */
    private static void processModelAttributeParameters(PsiMethod method, Collector collector) {
        for (PsiParameter param : method.getParameterList().getParameters()) {
            PsiAnnotation annotation = param.getAnnotation(MODEL_ATTRIBUTE);
            if (annotation == null) continue;
            String name = SpringPsiUtil.firstDeclaredString(annotation, "value", "name");
            if (name == null) name = SpringPsiUtil.conventionName(param.getType());
            collector.add(name, param.getType(), param);
        }
    }

    /** {@code model.addAttribute("name", value)}, {@code model.addAttribute(value)}, {@code mav.addObject(...)}, {@code map.put(...)}. */
    private static void processAddAttributeCalls(PsiMethod method, Collector collector) {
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
                        collector.add(names.get(0), args[1].getType(), args[0]);
                    }
                } else if (args.length == 1 && !"put".equals(methodName)) {
                    PsiType type = args[0].getType();
                    collector.add(SpringPsiUtil.conventionName(type), type, call);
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
