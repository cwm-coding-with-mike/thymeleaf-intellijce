package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.psi.*;
import com.intellij.psi.util.PropertyUtilBase;
import com.intellij.psi.util.PsiUtil;
import com.intellij.psi.xml.XmlTag;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ModelAttributeInfo;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.SpringModelAttributeUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Works out which Java object a form (or any element) is bound to:
 * the nearest {@code th:object}, or else the form object parameter of the controller method
 * that handles the enclosing form's {@code th:action}.
 */
public final class FormBindingUtil {

    private static final String[] OBJECT_ATTRIBUTES = {"th:object", "data-th-object"};
    private static final String[] ACTION_ATTRIBUTES = {"th:action", "data-th-action"};

    /** Parameter annotations that are not data-bound form objects. */
    private static final Set<String> NON_FORM_ANNOTATIONS = Set.of(
            "RequestParam", "PathVariable", "RequestHeader", "CookieValue", "RequestBody", "RequestPart",
            "SessionAttribute", "RequestAttribute", "MatrixVariable", "Value", "AuthenticationPrincipal");

    private FormBindingUtil() {
    }

    /**
     * The class {@code *{...}} expressions on {@code tag} refer to: the nearest {@code th:object} on the tag or
     * an ancestor; if there is none, the form object of the enclosing form's {@code th:action} handler.
     */
    public static @Nullable PsiClass selectionClass(@NotNull XmlTag tag, @NotNull Project project) {
        for (XmlTag t = tag; t != null; t = t.getParentTag()) {
            for (String name : OBJECT_ATTRIBUTES) {
                String value = t.getAttributeValue(name);
                if (value != null) return resolveExpressionClass(value, project);
            }
        }
        PsiMethod handler = formHandler(tag, project);
        return handler == null ? null : formObjectClass(handler);
    }

    /**
     * Resolves {@code ${name}} or {@code ${name.prop.prop}} to a class: {@code name} is a model attribute,
     * each following segment a property of the previous type.
     */
    public static @Nullable PsiClass resolveExpressionClass(@NotNull String expression, @NotNull Project project) {
        String body = expression.trim();
        if (body.startsWith("${") && body.endsWith("}")) body = body.substring(2, body.length() - 1).trim();
        if (body.isEmpty()) return null;
        List<String> segments = StringUtil.split(body, ".");
        PsiClass current = null;
        for (ModelAttributeInfo attribute : SpringModelAttributeUtil.getModelAttributes(project)) {
            if (attribute.name.equals(segments.get(0)) && attribute.psiClass != null) {
                current = attribute.psiClass;
                break;
            }
        }
        for (int i = 1; current != null && i < segments.size(); i++) {
            current = propertyClass(current, segments.get(i).trim());
        }
        return current;
    }

    private static @Nullable PsiClass propertyClass(@NotNull PsiClass owner, @NotNull String property) {
        PsiField field = owner.findFieldByName(property, true);
        if (field != null && !field.hasModifierProperty(PsiModifier.STATIC)) {
            return PsiUtil.resolveClassInClassTypeOnly(field.getType());
        }
        PsiMethod getter = PropertyUtilBase.findPropertyGetter(owner, property, false, true);
        return getter == null ? null : PsiUtil.resolveClassInClassTypeOnly(getter.getReturnType());
    }

    /** The enclosing {@code <form>} of {@code tag} (or the tag itself). */
    public static @Nullable XmlTag enclosingForm(@NotNull XmlTag tag) {
        for (XmlTag t = tag; t != null; t = t.getParentTag()) {
            if ("form".equalsIgnoreCase(t.getLocalName())) return t;
        }
        return null;
    }

    /** The controller method that handles the enclosing form's {@code th:action}, matching the form's method. */
    public static @Nullable PsiMethod formHandler(@NotNull XmlTag tag, @NotNull Project project) {
        XmlTag form = enclosingForm(tag);
        if (form == null) return null;
        String action = null;
        for (String name : ACTION_ATTRIBUTES) {
            action = form.getAttributeValue(name);
            if (action != null) break;
        }
        if (action == null) return null;
        List<TextRange> paths = ControllerUrlReferenceContributor.urlPaths(action);
        if (paths.isEmpty()) return null;
        String method = firstNonBlank(form.getAttributeValue("th:method"), form.getAttributeValue("method"));
        String httpMethod = method == null ? "GET" : method.trim().toUpperCase();
        for (ControllerMappingInfo mapping : ControllerUrlUtil.findMappings(project, paths.get(0).substring(action), httpMethod)) {
            if (mapping.psiMethod != null && mapping.psiMethod.isValid()) return mapping.psiMethod;
        }
        return null;
    }

    /**
     * The handler parameter Spring binds the form to: one annotated {@code @ModelAttribute}, or else the first
     * un-annotated parameter of an application type (Spring's default data binding).
     */
    public static @Nullable PsiClass formObjectClass(@NotNull PsiMethod handler) {
        PsiClass fallback = null;
        for (PsiParameter parameter : handler.getParameterList().getParameters()) {
            boolean modelAttribute = false;
            boolean excluded = false;
            for (PsiAnnotation annotation : parameter.getAnnotations()) {
                String name = shortName(annotation);
                if ("ModelAttribute".equals(name)) modelAttribute = true;
                else if (NON_FORM_ANNOTATIONS.contains(name)) excluded = true;
            }
            if (excluded) continue;
            PsiClass type = PsiUtil.resolveClassInClassTypeOnly(parameter.getType());
            if (type == null) continue;
            if (modelAttribute) return type;
            if (fallback == null && isApplicationType(type)) fallback = type;
        }
        return fallback;
    }

    /** {@code @RequestParam} names of the handler: the annotation's {@code value}/{@code name}, or the parameter name. */
    public static @NotNull Set<String> requestParamNames(@NotNull PsiMethod handler) {
        Set<String> names = new LinkedHashSet<>();
        for (PsiParameter parameter : handler.getParameterList().getParameters()) {
            for (PsiAnnotation annotation : parameter.getAnnotations()) {
                if (!"RequestParam".equals(shortName(annotation))) continue;
                String name = SpringPsiUtil.firstDeclaredString(annotation, "value", "name");
                if (StringUtil.isEmpty(name)) {
                    // An unnamed @RequestParam Map collects every parameter; it has no name of its own.
                    if (isMap(parameter.getType())) continue;
                    name = parameter.getName();
                }
                names.add(name);
            }
        }
        return names;
    }

    private static boolean isApplicationType(@NotNull PsiClass type) {
        String qualifiedName = type.getQualifiedName();
        if (qualifiedName == null) return false;
        return !(qualifiedName.startsWith("java.") || qualifiedName.startsWith("javax.")
                || qualifiedName.startsWith("jakarta.") || qualifiedName.startsWith("org.springframework.")
                || qualifiedName.startsWith("kotlin."));
    }

    private static boolean isMap(PsiType type) {
        PsiClass psiClass = PsiUtil.resolveClassInClassTypeOnly(type);
        return psiClass != null && "java.util.Map".equals(psiClass.getQualifiedName())
                || type.getCanonicalText().startsWith("java.util.Map")
                || type.getCanonicalText().startsWith("org.springframework.util.MultiValueMap");
    }

    private static @Nullable String shortName(@NotNull PsiAnnotation annotation) {
        String qualifiedName = annotation.getQualifiedName();
        if (qualifiedName == null) return null;
        return StringUtil.getShortName(qualifiedName);
    }

    private static @Nullable String firstNonBlank(@Nullable String a, @Nullable String b) {
        if (a != null && !a.isBlank()) return a;
        if (b != null && !b.isBlank()) return b;
        return null;
    }
}
