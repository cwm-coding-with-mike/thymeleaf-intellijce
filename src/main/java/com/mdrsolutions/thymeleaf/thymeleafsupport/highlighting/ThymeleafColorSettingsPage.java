package com.mdrsolutions.thymeleaf.thymeleafsupport.highlighting;

import com.intellij.lang.html.HTMLLanguage;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.fileTypes.SyntaxHighlighter;
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory;
import com.intellij.openapi.options.colors.AttributesDescriptor;
import com.intellij.openapi.options.colors.ColorDescriptor;
import com.intellij.openapi.options.colors.ColorSettingsPage;
import com.intellij.openapi.fileTypes.PlainSyntaxHighlighter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.util.Map;

/** Settings | Editor | Color Scheme | Thymeleaf. */
public class ThymeleafColorSettingsPage implements ColorSettingsPage {

    private static final AttributesDescriptor[] DESCRIPTORS = {
            new AttributesDescriptor("Model attribute (added by a controller)", ThymeleafHighlighting.MODEL_ATTRIBUTE),
            new AttributesDescriptor("Local variable (th:each, th:with)", ThymeleafHighlighting.LOCAL_VARIABLE),
            new AttributesDescriptor("Property or method", ThymeleafHighlighting.PROPERTY),
    };

    private static final Map<String, TextAttributesKey> TAGS = Map.of(
            "model", ThymeleafHighlighting.MODEL_ATTRIBUTE,
            "local", ThymeleafHighlighting.LOCAL_VARIABLE,
            "property", ThymeleafHighlighting.PROPERTY);

    @Override
    public @Nullable Icon getIcon() {
        return null;
    }

    @Override
    public @NotNull SyntaxHighlighter getHighlighter() {
        SyntaxHighlighter html = SyntaxHighlighterFactory.getSyntaxHighlighter(HTMLLanguage.INSTANCE, null, null);
        return html != null ? html : new PlainSyntaxHighlighter();
    }

    @Override
    public @NotNull String getDemoText() {
        return """
                <table>
                  <tr th:each="<local>request</local>, <local>stat</local> : ${<model>enrollmentQueue</model>}">
                    <td th:text="${<local>request</local>.<property>studentDisplayName</property>}">Student</td>
                    <td th:text="${<local>request</local>.<property>campus</property>.<property>code</property>}">GCA</td>
                    <td th:text="${<local>stat</local>.index}">1</td>
                    <td th:text="${request.unknownName}">plain: the plugin doesn't know this name</td>
                  </tr>
                </table>
                <main th:with="<local>total</local>=${<model>enrollmentQueue</model>.<property>size</property>()}">
                  <form th:object="${<model>feeScheduleForm</model>}">
                    <input th:field="*{<property>name</property>}">
                  </form>
                </main>
                """;
    }

    @Override
    public @Nullable Map<String, TextAttributesKey> getAdditionalHighlightingTagToDescriptorMap() {
        return TAGS;
    }

    @Override
    public AttributesDescriptor @NotNull [] getAttributeDescriptors() {
        return DESCRIPTORS;
    }

    @Override
    public ColorDescriptor @NotNull [] getColorDescriptors() {
        return ColorDescriptor.EMPTY_ARRAY;
    }

    @Override
    public @NotNull String getDisplayName() {
        return "Thymeleaf";
    }
}
