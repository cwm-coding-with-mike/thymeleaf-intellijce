package com.mdrsolutions.thymeleaf.thymeleafsupport.fragment;

import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.patterns.XmlPatterns;
import com.intellij.psi.*;
import com.intellij.psi.xml.XmlAttributeValue;
import com.intellij.psi.xml.XmlFile;
import com.intellij.util.ProcessingContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Makes template and fragment names in fragment expressions navigable (Ctrl/Cmd + Click, Go to Declaration):
 * {@code th:replace="~{fragments/header :: siteHeader}"} links "fragments/header" to the template file and
 * "siteHeader" to its {@code th:fragment} declaration.
 */
public class FragmentReferenceContributor extends PsiReferenceContributor {

    @Override
    public void registerReferenceProviders(@NotNull PsiReferenceRegistrar registrar) {
        registrar.registerReferenceProvider(
                XmlPatterns.xmlAttributeValue().withParent(
                        XmlPatterns.xmlAttribute().withName(FragmentCompletionContributor.FRAGMENT_REFERENCE_ATTRIBUTES)),
                new PsiReferenceProvider() {
                    @Override
                    public PsiReference @NotNull [] getReferencesByElement(@NotNull PsiElement element,
                                                                           @NotNull ProcessingContext context) {
                        return element instanceof XmlAttributeValue value ? references(value) : PsiReference.EMPTY_ARRAY;
                    }
                });
    }

    private static PsiReference[] references(XmlAttributeValue value) {
        int offset = value.getValueTextRange().getStartOffset() - value.getTextRange().getStartOffset();
        List<PsiReference> result = new ArrayList<>();
        for (FragmentExpression.Reference ref : FragmentExpression.parseReferences(value.getValue())) {
            if (ref.templateRange() != null) {
                result.add(new TemplateReference(value, ref.templateRange().shiftRight(offset), ref.template()));
            }
            if (ref.fragmentRange() != null && ref.fragment() != null) {
                result.add(new FragmentReference(value, ref.fragmentRange().shiftRight(offset), ref.template(), ref.fragment()));
            }
        }
        return result.toArray(PsiReference.EMPTY_ARRAY);
    }

    /** "fragments/header" → the template file. */
    public static final class TemplateReference extends PsiReferenceBase<XmlAttributeValue> {
        private final String template;

        TemplateReference(XmlAttributeValue element, TextRange range, String template) {
            super(element, range, true);
            this.template = template;
        }

        public String getTemplate() {
            return template;
        }

        @Override
        public @Nullable PsiElement resolve() {
            VirtualFile file = FragmentIndex.findTemplate(getElement().getProject(), template);
            return file == null ? null : PsiManager.getInstance(getElement().getProject()).findFile(file);
        }

        @Override
        public Object @NotNull [] getVariants() {
            return EMPTY_ARRAY;   // completion is provided by FragmentCompletionContributor
        }
    }

    /** "siteHeader" → the th:fragment declaration (or the element matched by a markup selector). */
    public static final class FragmentReference extends PsiReferenceBase<XmlAttributeValue> {
        private final String template;
        private final String fragment;

        FragmentReference(XmlAttributeValue element, TextRange range, String template, String fragment) {
            super(element, range, true);
            this.template = template;
            this.fragment = fragment;
        }

        public String getTemplate() {
            return template;
        }

        public String getFragment() {
            return fragment;
        }

        /** The file this fragment is looked up in, or null if the template can't be found. */
        public @Nullable XmlFile targetFile() {
            if (FragmentExpression.isCurrentTemplate(template)) {
                PsiFile file = getElement().getContainingFile();
                return file instanceof XmlFile xml ? xml : null;
            }
            VirtualFile file = FragmentIndex.findTemplate(getElement().getProject(), template);
            PsiFile psi = file == null ? null : PsiManager.getInstance(getElement().getProject()).findFile(file);
            return psi instanceof XmlFile xml ? xml : null;
        }

        @Override
        public @Nullable PsiElement resolve() {
            XmlFile file = targetFile();
            return file == null ? null : FragmentIndex.findFragmentTarget(file, fragment);
        }

        @Override
        public Object @NotNull [] getVariants() {
            return EMPTY_ARRAY;
        }
    }
}
