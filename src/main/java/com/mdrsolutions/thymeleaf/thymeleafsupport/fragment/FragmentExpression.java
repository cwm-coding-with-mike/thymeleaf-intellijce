package com.mdrsolutions.thymeleaf.thymeleafsupport.fragment;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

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
