package com.mdrsolutions.thymeleaf.thymeleafsupport.highlighting;

import com.intellij.lang.annotation.AnnotationHolder;
import com.intellij.lang.annotation.Annotator;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.psi.PsiElement;
import com.intellij.psi.xml.XmlAttribute;
import com.intellij.psi.xml.XmlAttributeValue;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionNames;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionResolver;
import org.jetbrains.annotations.NotNull;

/**
 * Colors the names in {@code th:*} / {@code data-th-*} expressions that the plugin recognises: model attributes,
 * {@code th:each} / {@code th:with} variables, and properties or methods it can resolve. These are exactly the names
 * Cmd/Ctrl + Click works on; anything left plain is unknown to the plugin. Not run while indexing.
 */
public class ThymeleafExpressionAnnotator implements Annotator {

    @Override
    public void annotate(@NotNull PsiElement element, @NotNull AnnotationHolder holder) {
        if (!(element instanceof XmlAttributeValue value)) return;
        if (!(value.getParent() instanceof XmlAttribute attribute)) return;
        String name = attribute.getName();
        if (!name.startsWith("th:") && !name.startsWith("data-th-")) return;

        int start = value.getValueTextRange().getStartOffset();
        for (ExpressionNames.LocalVariable declared : ExpressionNames.declarations(attribute)) {
            if (declared.nameRange() == null) continue;            // implicit xStat
            holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                    .range(declared.nameRange().shiftRight(start))
                    .textAttributes(ThymeleafHighlighting.LOCAL_VARIABLE)
                    .create();
        }
        for (ExpressionResolver.Item item : ExpressionResolver.items(value)) {
            TextAttributesKey key = switch (item.kind()) {
                case MODEL_ATTRIBUTE -> ThymeleafHighlighting.MODEL_ATTRIBUTE;
                case LOCAL_VARIABLE -> ThymeleafHighlighting.LOCAL_VARIABLE;
                case PROPERTY -> ExpressionResolver.resolveProperty(value, item.chain(), item.index()) != null
                        ? ThymeleafHighlighting.PROPERTY : null;
            };
            if (key == null) continue;
            holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                    .range(item.range().shiftRight(start))
                    .textAttributes(key)
                    .create();
        }
    }
}
