package com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes;

import com.intellij.openapi.util.TextRange;
import com.intellij.psi.xml.XmlTag;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Finds variable names in Thymeleaf {@code ${...}} expressions and the local variables in scope of a tag. */
public final class ExpressionNames {

    /** A root variable name inside {@code ${...}} and its range in the attribute value. */
    public record Name(@NotNull String name, @NotNull TextRange range) {
    }

    /** Thymeleaf / OGNL / SpEL words that are operators or literals, never variables. */
    private static final Set<String> KEYWORDS = Set.of(
            "and", "or", "not", "eq", "ne", "neq", "lt", "gt", "le", "ge", "div", "mod",
            "true", "false", "null", "instanceof", "new", "T", "this", "root");

    private ExpressionNames() {
    }

    /**
     * Root variable names in every {@code ${...}} of {@code value}: {@code user} in {@code ${user.name}},
     * both names in {@code ${a != null and b}}. Property names (after {@code .}), utility objects
     * ({@code #lists}), beans ({@code @bean}), string literals and keywords are skipped.
     */
    public static @NotNull List<Name> rootNames(@NotNull String value) {
        List<Name> names = new ArrayList<>();
        int open = value.indexOf("${");
        while (open != -1) {
            int end = closingBrace(value, open + 2);
            int limit = end == -1 ? value.length() : end;
            collect(value, open + 2, limit, names);
            open = value.indexOf("${", limit);
        }
        return names;
    }

    private static void collect(String value, int from, int to, List<Name> names) {
        int i = from;
        while (i < to) {
            char c = value.charAt(i);
            if (c == '\'') {                         // skip 'string literal'
                i++;
                while (i < to && value.charAt(i) != '\'') i++;
                i++;
                continue;
            }
            if (Character.isJavaIdentifierStart(c)) {
                int start = i;
                while (i < to && Character.isJavaIdentifierPart(value.charAt(i))) i++;
                String word = value.substring(start, i);
                if (isRoot(value, from, start) && !KEYWORDS.contains(word)) {
                    names.add(new Name(word, new TextRange(start, i)));
                }
                continue;
            }
            if (Character.isDigit(c)) {              // skip numbers such as 1.5e3
                while (i < to && Character.isLetterOrDigit(value.charAt(i))) i++;
                continue;
            }
            i++;
        }
    }

    /** True unless the word follows {@code .}, {@code #} or {@code @} (ignoring spaces). */
    private static boolean isRoot(String value, int from, int start) {
        int j = start - 1;
        while (j >= from && Character.isWhitespace(value.charAt(j))) j--;
        if (j < from) return true;
        char before = value.charAt(j);
        return before != '.' && before != '#' && before != '@';
    }

    private static int closingBrace(String value, int from) {
        int depth = 1;
        for (int i = from; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\'') {
                int close = value.indexOf('\'', i + 1);
                if (close == -1) return -1;
                i = close;
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Local variables visible on {@code tag}: {@code th:each} iteration and status variables (including the implicit
     * {@code nameStat}) and {@code th:with} names, declared on the tag itself or any ancestor.
     */
    public static @NotNull Set<String> localVariables(@NotNull XmlTag tag) {
        Set<String> locals = new HashSet<>();
        for (XmlTag t = tag; t != null; t = t.getParentTag()) {
            for (String attribute : new String[]{"th:each", "data-th-each"}) {
                String each = t.getAttributeValue(attribute);
                if (each == null) continue;
                int colon = each.indexOf(':');
                if (colon == -1) continue;
                String[] vars = each.substring(0, colon).split(",");
                for (String var : vars) {
                    if (!var.isBlank()) locals.add(var.trim());
                }
                if (vars.length == 1 && !vars[0].isBlank()) locals.add(vars[0].trim() + "Stat");
            }
            for (String attribute : new String[]{"th:with", "data-th-with"}) {
                String with = t.getAttributeValue(attribute);
                if (with == null) continue;
                for (String assignment : splitTopLevel(with)) {
                    int eq = assignment.indexOf('=');
                    if (eq > 0) locals.add(assignment.substring(0, eq).trim());
                }
            }
        }
        return locals;
    }

    /** Splits {@code a=${x}, b=${f(1,2)}} on commas that are not inside braces, brackets, parentheses or quotes. */
    private static List<String> splitTopLevel(String value) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        boolean quoted = false;
        int start = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\'') quoted = !quoted;
            else if (!quoted && (c == '{' || c == '(' || c == '[')) depth++;
            else if (!quoted && (c == '}' || c == ')' || c == ']')) depth--;
            else if (!quoted && depth == 0 && c == ',') {
                parts.add(value.substring(start, i));
                start = i + 1;
            }
        }
        parts.add(value.substring(start));
        return parts;
    }
}
