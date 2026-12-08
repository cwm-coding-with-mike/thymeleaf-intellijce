package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.ide.plugins.IdeaPluginDescriptor;
import com.intellij.ide.plugins.PluginManagerCore;
import com.intellij.openapi.extensions.PluginId;
import com.intellij.openapi.util.TextRange;
import com.intellij.patterns.XmlPatterns;
import com.intellij.psi.*;
import com.intellij.psi.xml.XmlAttribute;
import com.intellij.psi.xml.XmlAttributeValue;
import com.intellij.psi.xml.XmlTag;
import com.intellij.util.ProcessingContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Ctrl/Cmd + Click on a link expression such as {@code th:href="@{/users/{id}(id=${user.id})}"} navigates to the
 * Spring controller method that handles it. Unknown URLs are left alone (no errors), so links to static
 * resources or other applications are never flagged. Disabled when IntelliJ Ultimate's Spring MVC plugin is
 * active, since it provides the same navigation.
 */
public class ControllerUrlReferenceContributor extends PsiReferenceContributor {

    static final String[] URL_ATTRIBUTES = {
            "th:href", "th:action", "th:formaction",
            "data-th-href", "data-th-action", "data-th-formaction"
    };

    /** IntelliJ Ultimate's Spring MVC plugin already links template URLs to controllers. */
    private static final PluginId SPRING_MVC = PluginId.getId("com.intellij.spring.mvc");

    /** Tests run in an IDE that ships Spring MVC; they set this to exercise this plugin's references. */
    static volatile boolean ignoreNativeSupportForTests = false;

    static boolean nativeSpringMvcSupport() {
        if (ignoreNativeSupportForTests) return false;
        // Loaded and running, not merely present in the IDE distribution.
        IdeaPluginDescriptor descriptor = PluginManagerCore.getPlugin(SPRING_MVC);
        return descriptor != null && descriptor.isEnabled() && descriptor.getPluginClassLoader() != null
                && !PluginManagerCore.isDisabled(SPRING_MVC);
    }

    @Override
    public void registerReferenceProviders(@NotNull PsiReferenceRegistrar registrar) {
        registrar.registerReferenceProvider(
                XmlPatterns.xmlAttributeValue().withParent(XmlPatterns.xmlAttribute().withName(URL_ATTRIBUTES)),
                new PsiReferenceProvider() {
                    @Override
                    public PsiReference @NotNull [] getReferencesByElement(@NotNull PsiElement element,
                                                                           @NotNull ProcessingContext context) {
                        if (!(element instanceof XmlAttributeValue value)) return PsiReference.EMPTY_ARRAY;
                        // Avoid duplicate targets in IntelliJ Ultimate, which navigates these URLs itself.
                        if (nativeSpringMvcSupport()) return PsiReference.EMPTY_ARRAY;
                        int offset = value.getValueTextRange().getStartOffset() - value.getTextRange().getStartOffset();
                        String httpMethod = preferredHttpMethod(value);
                        List<PsiReference> result = new ArrayList<>();
                        for (TextRange range : urlPaths(value.getValue())) {
                            result.add(new ControllerUrlReference(value, range.shiftRight(offset),
                                    range.substring(value.getValue()), httpMethod));
                        }
                        return result.toArray(PsiReference.EMPTY_ARRAY);
                    }
                });
    }

    /**
     * Ranges of context-relative paths inside {@code @{...}} expressions: the {@code /users/{id}} part of
     * {@code @{/users/{id}(id=${u.id})}}. Server-relative ({@code ~/}), page-relative and absolute URLs are skipped.
     */
    static List<TextRange> urlPaths(String value) {
        List<TextRange> ranges = new ArrayList<>();
        int open = value.indexOf("@{");
        while (open != -1) {
            int start = open + 2;
            while (start < value.length() && Character.isWhitespace(value.charAt(start))) start++;
            int end = start;
            int depth = 0;
            for (; end < value.length(); end++) {
                char c = value.charAt(end);
                if (c == '{') depth++;
                else if (c == '}') {
                    if (depth == 0) break;          // end of @{...}
                    depth--;
                } else if (depth == 0 && (c == '(' || c == '?' || c == '#' || Character.isWhitespace(c))) break;
            }
            if (start < end && value.charAt(start) == '/' && !value.startsWith("//", start)) {
                ranges.add(new TextRange(start, end));
            }
            open = value.indexOf("@{", end);
        }
        return ranges;
    }

    /** GET for links; for forms the form's method (th:method / method), defaulting to GET. */
    static String preferredHttpMethod(XmlAttributeValue value) {
        if (!(value.getParent() instanceof XmlAttribute attribute)) return "GET";
        String name = attribute.getName();
        XmlTag tag = attribute.getParent();
        if (tag == null) return "GET";
        String method = null;
        if (name.endsWith("formaction")) {
            method = firstNonEmpty(tag.getAttributeValue("th:formmethod"), tag.getAttributeValue("formmethod"));
        } else if (name.endsWith("action")) {
            method = firstNonEmpty(tag.getAttributeValue("th:method"), tag.getAttributeValue("method"));
        }
        return method == null ? "GET" : method.trim().toUpperCase();
    }

    private static @Nullable String firstNonEmpty(@Nullable String a, @Nullable String b) {
        if (a != null && !a.isBlank()) return a;
        return b != null && !b.isBlank() ? b : null;
    }

    /** Resolves a URL path to the matching handler method(s). */
    public static final class ControllerUrlReference extends PsiPolyVariantReferenceBase<XmlAttributeValue> {
        private final String path;
        private final String httpMethod;

        ControllerUrlReference(XmlAttributeValue element, TextRange range, String path, String httpMethod) {
            super(element, range, true);
            this.path = path;
            this.httpMethod = httpMethod;
        }

        @Override
        public ResolveResult @NotNull [] multiResolve(boolean incompleteCode) {
            List<ResolveResult> results = new ArrayList<>();
            for (ControllerMappingInfo info : ControllerUrlUtil.findMappings(getElement().getProject(), path, httpMethod)) {
                results.add(new PsiElementResolveResult(info.psiMethod));
            }
            return results.toArray(ResolveResult.EMPTY_ARRAY);
        }

        @Override
        public Object @NotNull [] getVariants() {
            return EMPTY_ARRAY;   // completion is provided by ThymeleafUrlCompletionContributor
        }
    }
}
