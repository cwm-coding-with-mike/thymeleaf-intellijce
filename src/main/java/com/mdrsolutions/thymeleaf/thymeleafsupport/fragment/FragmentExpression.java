package com.mdrsolutions.thymeleaf.thymeleafsupport.fragment;

import com.intellij.openapi.util.TextRange;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Parsing helpers for Thymeleaf fragment expressions:
 * {@code ~{template :: fragment}}, the older {@code template :: fragment}, {@code ~{:: fragment}} and
 * {@code ~{this :: fragment}}.
 */
public final class FragmentExpression {

    private FragmentExpression() {
    }

    /**
     * What the user is typing at the caret.
     *
     * @param template       the template part typed so far (before "::"), possibly empty
     * @param fragmentPrefix the fragment name typed so far after "::", or null when still in the template part
     * @param wrapped        true inside {@code ~{...}}, false for the bare (older) syntax
     */
    public record Context(@NotNull String template, @Nullable String fragmentPrefix, boolean wrapped) {
    }

    /** Parses the attribute value text before the caret. Returns null when the caret is not in a fragment expression. */
    public static @Nullable Context contextBeforeCaret(@NotNull String textBeforeCaret) {
        String body;
        boolean wrapped;
        int open = textBeforeCaret.lastIndexOf("~{");
        if (open != -1 && textBeforeCaret.indexOf('}', open) == -1) {
            body = textBeforeCaret.substring(open + 2);
            wrapped = true;
        } else if (textBeforeCaret.indexOf('{') == -1 && textBeforeCaret.indexOf('}') == -1) {
            body = textBeforeCaret;   // older syntax: th:replace="fragments/footer :: footer"
            wrapped = false;
        } else {
            return null;              // inside ${...}, @{...} etc., or after a closed expression
        }
        body = body.stripLeading();

        int separator = body.indexOf("::");
        if (separator == -1) {
            if (containsWhitespace(body)) return null;
            return new Context(body, null, wrapped);
        }
        String template = body.substring(0, separator).trim();
        String fragmentPrefix = body.substring(separator + 2).stripLeading();
        if (containsWhitespace(fragmentPrefix) || fragmentPrefix.contains("(")) return null;  // typing parameters
        return new Context(template, fragmentPrefix, wrapped);
    }

    /**
     * One fragment expression found in an attribute value. Ranges are relative to the value text.
     *
     * @param template      template name as written ("" for the current file), never dynamic
     * @param templateRange range of the template name, or null for the current file ("", "this")
     * @param fragment      fragment selector after "::" (name, "#id" or tag), or null if none
     * @param fragmentRange range of the fragment selector, or null
     */
    public record Reference(@NotNull String template, @Nullable TextRange templateRange,
                            @Nullable String fragment, @Nullable TextRange fragmentRange) {
    }

    /**
     * Finds the fragment expressions in a whole attribute value:
     * every {@code ~{...}} (braces of nested {@code ${...}} are balanced), or the whole value for the older
     * syntax without {@code ~{}}. Template names built at runtime (containing {@code $}, {@code {} or spaces)
     * are skipped, so they are never reported as unresolved.
     */
    public static @NotNull List<Reference> parseReferences(@NotNull String value) {
        List<Reference> result = new ArrayList<>();
        int open = value.indexOf("~{");
        if (open == -1) {
            if (value.indexOf('{') == -1 && value.indexOf('}') == -1 && !value.isBlank()) {
                addReference(value, 0, value.length(), result);
            }
            return result;
        }
        while (open != -1) {
            int bodyStart = open + 2;
            int end = matchingBrace(value, bodyStart);
            if (end == -1) break;                       // unterminated, still being typed
            addReference(value, bodyStart, end, result);
            open = value.indexOf("~{", end + 1);
        }
        return result;
    }

    private static int matchingBrace(String value, int from) {
        int depth = 1;
        for (int i = from; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return i;
        }
        return -1;
    }

    private static void addReference(String value, int start, int end, List<Reference> result) {
        String body = value.substring(start, end);
        int separator = body.indexOf("::");
        String templatePart = separator == -1 ? body : body.substring(0, separator);

        TextRange templateRange = trimmedRange(templatePart, start);
        String template = templateRange == null ? "" : templateRange.substring(value);
        if (template.contains("$") || template.contains("{") || containsWhitespace(template)) return;  // dynamic
        if (isCurrentTemplate(template)) templateRange = null;

        String fragment = null;
        TextRange fragmentRange = null;
        if (separator != -1) {
            int i = start + separator + 2;
            while (i < end && Character.isWhitespace(value.charAt(i))) i++;
            int nameStart = i;
            while (i < end && !Character.isWhitespace(value.charAt(i)) && value.charAt(i) != '(') i++;
            if (i > nameStart) {
                fragmentRange = new TextRange(nameStart, i);
                fragment = fragmentRange.substring(value);
            }
        }
        if (templateRange == null && fragment == null) return;
        result.add(new Reference(template, templateRange, fragment, fragmentRange));
    }

    private static @Nullable TextRange trimmedRange(String part, int offset) {
        int s = 0, e = part.length();
        while (s < e && Character.isWhitespace(part.charAt(s))) s++;
        while (e > s && Character.isWhitespace(part.charAt(e - 1))) e--;
        return s == e ? null : new TextRange(offset + s, offset + e);
    }

    /** {@code ~{:: name}} and {@code ~{this :: name}} refer to the current template. */
    public static boolean isCurrentTemplate(@NotNull String template) {
        return template.isEmpty() || template.equals("this");
    }

    private static boolean containsWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) return true;
        }
        return false;
    }
}
