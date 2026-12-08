package com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes;

import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.util.TextRange;
import com.intellij.patterns.StandardPatterns;
import com.intellij.patterns.XmlPatterns;
import com.intellij.psi.*;
import com.intellij.psi.xml.XmlAttributeValue;
import com.intellij.util.ProcessingContext;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionNames.Chain;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionNames.LocalVariable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Cmd/Ctrl + Click inside {@code ${...}} and {@code *{...}}:
 * <ul>
 *   <li>a model attribute ({@code ${enrollmentQueue}}) goes to the controller code that adds it (#29);</li>
 *   <li>a {@code th:each} / {@code th:with} variable goes to its declaration (#24);</li>
 *   <li>a property or method ({@code ${request.campusCode}}, {@code *{name}}) goes to the field, getter, record
 *       component or method on the Java type (#24).</li>
 * </ul>
 * All references are soft: unknown names never show errors.
 */
public class ExpressionReferenceContributor extends PsiReferenceContributor {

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
                        if (DumbService.isDumb(element.getProject())) return PsiReference.EMPTY_ARRAY;
                        int offset = value.getValueTextRange().getStartOffset() - value.getTextRange().getStartOffset();
                        List<PsiReference> references = new ArrayList<>();
                        for (ExpressionResolver.Item item : ExpressionResolver.items(value)) {
                            TextRange range = item.range().shiftRight(offset);
                            references.add(switch (item.kind()) {
                                case MODEL_ATTRIBUTE -> new ModelAttributeReference(value, range, item.name());
                                case LOCAL_VARIABLE -> new LocalVariableReference(value, range, item.local());
                                case PROPERTY -> new PropertyReference(value, range, item.chain(), item.index());
                            });
                        }
                        return references.toArray(PsiReference.EMPTY_ARRAY);
                    }
                });
    }

    /** A model attribute: resolves to every controller location that adds it (see {@link ExpressionResolver#rankedSources}). */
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
            List<ResolveResult> results = new ArrayList<>();
            for (ModelAttributeSource source : ExpressionResolver.rankedSources(getElement(), name)) {
                if (source.target().isValid()) results.add(new PsiElementResolveResult(new ModelAttributeTarget(source)));
            }
            return results.toArray(ResolveResult.EMPTY_ARRAY);
        }

        @Override
        public Object @NotNull [] getVariants() {
            return EMPTY_ARRAY;
        }
    }

    /** A {@code th:each} / {@code th:with} variable: resolves to its name in the declaration. */
    public static final class LocalVariableReference extends PsiReferenceBase<XmlAttributeValue> {
        private final LocalVariable local;

        LocalVariableReference(@NotNull XmlAttributeValue element, @NotNull TextRange range, @Nullable LocalVariable local) {
            super(element, range, true);
            this.local = local;
        }

        @Override
        public @Nullable PsiElement resolve() {
            return local == null || !local.declaration().isValid() ? null : new LocalVariableTarget(local);
        }
    }

    /** A property or method on the previous name's type. */
    public static final class PropertyReference extends PsiReferenceBase<XmlAttributeValue> {
        private final Chain chain;
        private final int index;

        PropertyReference(@NotNull XmlAttributeValue element, @NotNull TextRange range, @NotNull Chain chain, int index) {
            super(element, range, true);
            this.chain = chain;
            this.index = index;
        }

        @Override
        public @Nullable PsiElement resolve() {
            ExpressionResolver.Member member = ExpressionResolver.resolveProperty(getElement(), chain, index);
            return member == null ? null : member.element();
        }
    }
}
