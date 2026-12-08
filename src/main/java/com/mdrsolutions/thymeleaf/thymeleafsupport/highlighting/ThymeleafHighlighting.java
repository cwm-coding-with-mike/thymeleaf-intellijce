package com.mdrsolutions.thymeleaf.thymeleafsupport.highlighting;

import com.intellij.openapi.editor.DefaultLanguageHighlighterColors;
import com.intellij.openapi.editor.colors.TextAttributesKey;

/**
 * Colors for names the plugin recognises inside {@code ${...}} / {@code *{...}}.
 * Light and dark defaults come from {@code colorSchemes/Thymeleaf*.xml}; other schemes fall back to the matching
 * Java colors. All are editable in Settings | Editor | Color Scheme | Thymeleaf.
 */
public final class ThymeleafHighlighting {

    /** A model attribute added by a controller, e.g. {@code enrollmentQueue}. */
    public static final TextAttributesKey MODEL_ATTRIBUTE = TextAttributesKey.createTextAttributesKey(
            "THYMELEAF_MODEL_ATTRIBUTE", DefaultLanguageHighlighterColors.GLOBAL_VARIABLE);

    /** A {@code th:each} / {@code th:with} variable, e.g. {@code request}. */
    public static final TextAttributesKey LOCAL_VARIABLE = TextAttributesKey.createTextAttributesKey(
            "THYMELEAF_LOCAL_VARIABLE", DefaultLanguageHighlighterColors.PARAMETER);

    /** A property or method on a known type, e.g. {@code campusCode}. */
    public static final TextAttributesKey PROPERTY = TextAttributesKey.createTextAttributesKey(
            "THYMELEAF_PROPERTY", DefaultLanguageHighlighterColors.INSTANCE_FIELD);

    private ThymeleafHighlighting() {
    }
}
