package com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes;

import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.patterns.StandardPatterns;
import com.intellij.patterns.XmlPatterns;
import com.intellij.psi.*;
import com.intellij.psi.xml.XmlAttribute;
import com.intellij.psi.xml.XmlAttributeValue;
import com.intellij.psi.xml.XmlTag;
import com.intellij.util.ProcessingContext;
import com.mdrsolutions.thymeleaf.thymeleafsupport.fragment.FragmentIndex;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Cmd/Ctrl + Click on a model attribute in {@code ${...}} (e.g. {@code enrollmentQueue}) goes to the controller code
 * that adds it to the model. When several controllers add the same name, only those that render this template are
 * offered if any do; otherwise all of them. Local variables ({@code th:each}, {@code th:with}) are left alone.
 */
public class ModelAttributeReferenceContributor extends PsiReferenceContributor {

    @Override
    public void registerReferenceProviders(@NotNull PsiReferenceRegistrar registrar) {
        registrar.registerReferenceProvider(
                XmlPatterns.xmlAttributeValue().withParent(XmlPatterns.xmlAttribute().withName(StandardPatterns.or(
                        StandardPatterns.string().startsWith("th:"),
                        StandardPatterns.string().startsWith("data-th-")))),
                new PsiReferenceProvider() {
                    @Override
                    public PsiReference @NotNull [] getReferencesByElement(@NotNull PsiElement element,
                                                                           @NotNull ProcessingContext context) {
                        if (!(element instanceof XmlAttributeValue value)) return PsiReference.EMPTY_ARRAY;
                        String text = value.getValue();
                        if (!text.contains("${")) return PsiReference.EMPTY_ARRAY;
                        Project project = element.getProject();
                        if (DumbService.isDumb(project)) return PsiReference.EMPTY_ARRAY;
                        if (!(value.getParent() instanceof XmlAttribute attribute)) return PsiReference.EMPTY_ARRAY;
                        XmlTag tag = attribute.getParent();
                        if (tag == null) return PsiReference.EMPTY_ARRAY;

                        Set<String> locals = null;
                        int offset = value.getValueTextRange().getStartOffset() - value.getTextRange().getStartOffset();
                        List<PsiReference> references = new ArrayList<>();
                        for (ExpressionNames.Name name : ExpressionNames.rootNames(text)) {
                            if (!SpringModelAttributeUtil.isModelAttribute(project, name.name())) continue;
                            if (locals == null) locals = ExpressionNames.localVariables(tag);
                            if (locals.contains(name.name())) continue;       // a loop/th:with variable shadows it
                            references.add(new ModelAttributeReference(value, name.range().shiftRight(offset), name.name()));
                        }
                        return references.toArray(PsiReference.EMPTY_ARRAY);
                    }
                });
    }

    public static final class ModelAttributeReference extends PsiPolyVariantReferenceBase<XmlAttributeValue> {
        private final String name;

        ModelAttributeReference(@NotNull XmlAttributeValue element, @NotNull TextRange range, @NotNull String name) {
            super(element, range, true);
            this.name = name;
        }

        public @NotNull String getName() {
            return name;
        }

        @Override
        public ResolveResult @NotNull [] multiResolve(boolean incompleteCode) {
            Project project = getElement().getProject();
            List<ModelAttributeSource> sources = SpringModelAttributeUtil.getSources(project, name);
            String template = currentTemplate();
            List<ModelAttributeSource> rendering = new ArrayList<>();
            if (template != null) {
                for (ModelAttributeSource source : sources) {
                    if (source.viewNames().contains(template)) rendering.add(source);
                }
            }
            List<ModelAttributeSource> chosen = rendering.isEmpty() ? sources : rendering;
            List<ResolveResult> results = new ArrayList<>();
            for (ModelAttributeSource source : chosen) {
                if (source.target().isValid()) results.add(new PsiElementResolveResult(new ModelAttributeTarget(source)));
            }
            return results.toArray(ResolveResult.EMPTY_ARRAY);
        }

        private @Nullable String currentTemplate() {
            PsiFile file = getElement().getContainingFile();
            if (file == null) return null;
            VirtualFile virtualFile = file.getOriginalFile().getVirtualFile();
            return FragmentIndex.templateName(getElement().getProject(), virtualFile);
        }

        @Override
        public Object @NotNull [] getVariants() {
            return EMPTY_ARRAY;
        }
    }
}
