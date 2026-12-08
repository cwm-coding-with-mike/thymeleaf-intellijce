package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.lang.java.JavaLanguage;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectRootModificationTracker;
import com.intellij.openapi.util.Key;
import com.intellij.psi.*;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.search.searches.AnnotatedElementsSearch;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.InheritanceUtil;
import com.intellij.psi.util.PsiModificationTracker;
import com.intellij.psi.util.PsiUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.beans.Introspector;
import java.util.*;
import java.util.function.Function;

/**
 * Shared helpers for scanning Spring MVC controllers with PSI.
 */
public final class SpringPsiUtil {

    public static final List<String> CONTROLLER_ANNOTATIONS = List.of(
            "org.springframework.stereotype.Controller",
            "org.springframework.web.bind.annotation.RestController"
    );

    private SpringPsiUtil() {
    }

    /**
     * Returns every class in the project annotated with {@code @Controller} or {@code @RestController},
     * each class at most once.
     */
    public static @NotNull Collection<PsiClass> findControllers(@NotNull Project project) {
        Set<PsiClass> controllers = new LinkedHashSet<>();
        JavaPsiFacade facade = JavaPsiFacade.getInstance(project);
        for (String annotation : CONTROLLER_ANNOTATIONS) {
            PsiClass annotationClass = facade.findClass(annotation, GlobalSearchScope.allScope(project));
            if (annotationClass == null) continue;
            for (PsiClass controller : AnnotatedElementsSearch
                    .searchPsiClasses(annotationClass, GlobalSearchScope.projectScope(project)).findAll()) {
                ProgressManager.checkCanceled();
                controllers.add(controller);
            }
        }
        return controllers;
    }

    /**
     * Computes a project-level value once and reuses it until Java code or project roots change.
     * Template (HTML) edits do not invalidate it, so typing in a template stays fast.
     * Returns {@code fallback} while the IDE is indexing.
     */
    public static <T> T cached(@NotNull Project project,
                               @NotNull Key<com.intellij.psi.util.CachedValue<T>> key,
                               @NotNull Function<Project, T> compute,
                               @NotNull T fallback) {
        if (DumbService.isDumb(project)) return fallback;
        return CachedValuesManager.getManager(project).getCachedValue(project, key, () ->
                CachedValueProvider.Result.create(
                        compute.apply(project),
                        PsiModificationTracker.getInstance(project).forLanguage(JavaLanguage.INSTANCE),
                        ProjectRootModificationTracker.getInstance(project)),
                false);
    }

    /**
     * Reads a String or String[] annotation attribute, resolving constants
     * ({@code "/a"}, {@code {"/a", "/b"}}, {@code Paths.HOME}).
     * Returns an empty list when the attribute is not declared.
     */
    public static @NotNull List<String> stringValues(@Nullable PsiAnnotationMemberValue value) {
        if (value == null) return List.of();
        List<String> result = new ArrayList<>();
        if (value instanceof PsiArrayInitializerMemberValue array) {
            for (PsiAnnotationMemberValue initializer : array.getInitializers()) {
                result.addAll(stringValues(initializer));
            }
            return result;
        }
        Object constant = JavaPsiFacade.getInstance(value.getProject())
                .getConstantEvaluationHelper().computeConstantExpression(value);
        if (constant == null && value instanceof PsiReferenceExpression reference
                && reference.resolve() instanceof PsiField field) {
            // e.g. @GetMapping(Paths.HOME): read the constant's value from its declaration
            constant = field.computeConstantValue();
        }
        if (constant instanceof String s) {
            result.add(s);
        }
        return result;
    }

    /**
     * Returns the first declared String value among the given attribute names, or null.
     */
    public static @Nullable String firstDeclaredString(@NotNull PsiAnnotation annotation, String... attributeNames) {
        for (String attributeName : attributeNames) {
            List<String> values = stringValues(annotation.findDeclaredAttributeValue(attributeName));
            if (!values.isEmpty() && !values.get(0).isBlank()) {
                return values.get(0).trim();
            }
        }
        return null;
    }

    /**
     * Spring's default model attribute name for a type
     * (see {@code org.springframework.core.Conventions#getVariableName}):
     * {@code User -> user}, {@code List<User> -> userList}, {@code User[] -> userList}.
     * Returns null when no name can be derived (e.g. a raw collection).
     */
    public static @Nullable String conventionName(@Nullable PsiType type) {
        if (type == null) return null;
        if (type instanceof PsiArrayType arrayType) {
            String component = simpleName(arrayType.getComponentType());
            return component == null ? null : component + "List";
        }
        PsiClass psiClass = PsiUtil.resolveClassInClassTypeOnly(type);
        if (psiClass == null) return null;
        if (InheritanceUtil.isInheritor(psiClass, "java.util.Collection") && type instanceof PsiClassType classType) {
            PsiType[] parameters = classType.getParameters();
            if (parameters.length != 1) return null;
            String element = simpleName(parameters[0]);
            return element == null ? null : element + "List";
        }
        return simpleName(type);
    }

    private static @Nullable String simpleName(@Nullable PsiType type) {
        PsiClass psiClass = PsiUtil.resolveClassInClassTypeOnly(type);
        if (psiClass == null || psiClass.getName() == null) return null;
        return Introspector.decapitalize(psiClass.getName());
    }

    /**
     * Fully qualified name of a type without generics, e.g. {@code java.util.Map}.
     */
    public static @Nullable String erasedName(@Nullable PsiType type) {
        PsiClass psiClass = PsiUtil.resolveClassInClassTypeOnly(type);
        return psiClass == null ? null : psiClass.getQualifiedName();
    }
}
