package com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes;

import com.intellij.openapi.util.TextRange;
import com.intellij.psi.xml.XmlAttribute;
import com.intellij.psi.xml.XmlAttributeValue;
import com.intellij.psi.xml.XmlTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Parses the variable parts of Thymeleaf {@code ${...}} and {@code *{...}} expressions into property chains, and
 * finds the local variables ({@code th:each}, {@code th:with}) in scope of a tag.
 */
public final class ExpressionNames {

    /** One name in a chain: {@code address} in {@code user.address.city}. */
    public record Segment(@NotNull String name, @NotNull TextRange range, boolean call, boolean indexed) {
    }

    public enum ChainKind {
        /** Inside {@code ${...}}: the first segment is a model attribute or local variable. */
        VARIABLE,
        /** Inside {@code *{...}}: the first segment is a property of the selected object. */
        SELECTION,
        /** {@code #utility} or {@code @bean}: not resolved. */
        OTHER
    }

    /** {@code user.address.city}: segments in order; ranges are offsets in the parsed string. */
    public record Chain(@NotNull ChainKind kind, @NotNull List<Segment> segments) {
    }

    /** A root variable name and its range (kept for callers that only need roots). */
    public record Name(@NotNull String name, @NotNull TextRange range) {
    }

    public enum LocalKind {ITERATION, STATUS, WITH}

    /**
     * A local variable declared by {@code th:each} or {@code th:with}.
     *
     * @param declaration the attribute value holding the declaration
     * @param nameRange   the variable name's range within {@code declaration.getValue()} ({@code null} for the
     *                    implicit {@code xStat} status variable)
     * @param expression  the iterated expression ({@code th:each}) or assigned expression ({@code th:with})
     */
    public record LocalVariable(@NotNull String name, @NotNull LocalKind kind, @NotNull XmlAttributeValue declaration,
                                @Nullable TextRange nameRange, @NotNull String expression) {
    }

    /** Thymeleaf / OGNL / SpEL words that are operators or literals, never variables. */
    private static final Set<String> KEYWORDS = Set.of(
            "and", "or", "not", "eq", "ne", "neq", "lt", "gt", "le", "ge", "div", "mod",
            "true", "false", "null", "instanceof", "new", "T", "this", "root");

    private static final String[] EACH_ATTRIBUTES = {"th:each", "data-th-each"};
    private static final String[] WITH_ATTRIBUTES = {"th:with", "data-th-with"};

    private ExpressionNames() {
    }

    /** Root variable names in every {@code ${...}} of {@code value}. */
    public static @NotNull List<Name> rootNames(@NotNull String value) {
        List<Name> names = new ArrayList<>();
        for (Chain chain : chains(value)) {
            if (chain.kind() != ChainKind.VARIABLE) continue;
            Segment root = chain.segments().get(0);
            names.add(new Name(root.name(), root.range()));
        }
        return names;
    }

    /**
     * Property chains in every {@code ${...}} and {@code *{...}} of {@code value}, e.g. {@code user.address.city}
     * and {@code enrollmentQueue[0].campusCode}. Chains inside method arguments are found too. String literals,
     * numbers and keywords are skipped.
     */
    public static @NotNull List<Chain> chains(@NotNull String value) {
        List<Chain> chains = new ArrayList<>();
        int i = 0;
        while (i < value.length() - 1) {
            char c = value.charAt(i);
            if ((c == '$' || c == '*') && value.charAt(i + 1) == '{') {
                int end = closingBrace(value, i + 2);
                int limit = end == -1 ? value.length() : end;
                collect(value, i + 2, limit, c == '$' ? ChainKind.VARIABLE : ChainKind.SELECTION, chains);
                i = limit;
            } else {
                i++;
            }
        }
        return chains;
    }

    private static void collect(String value, int from, int to, ChainKind kind, List<Chain> chains) {
        // Chains that may continue with ".name", keyed by the offset right after them (after any (...) / [...]).
        Map<Integer, List<Segment>> open = new HashMap<>();
        Map<List<Segment>, ChainKind> kinds = new IdentityHashMap<>();
        List<List<Segment>> order = new ArrayList<>();
        int i = from;
        while (i < to) {
            char c = value.charAt(i);
            if (c == '\'') {
                i++;
                while (i < to && value.charAt(i) != '\'') i++;
                i++;
                continue;
            }
            if (Character.isDigit(c)) {
                while (i < to && (Character.isLetterOrDigit(value.charAt(i)) || value.charAt(i) == '.')) i++;
                continue;
            }
            if (!Character.isJavaIdentifierStart(c)) {
                i++;
                continue;
            }
            int start = i;
            while (i < to && Character.isJavaIdentifierPart(value.charAt(i))) i++;
            String word = value.substring(start, i);
            int after = skipGroups(value, i, to);
            boolean call = i < to && value.charAt(i) == '(';
            boolean indexed = after > i && value.charAt(after - 1) == ']';
            Segment segment = new Segment(word, new TextRange(start, i), call, indexed);

            int dot = previousNonSpace(value, from, start);
            char before = dot >= from ? value.charAt(dot) : 0;
            if (before == '.') {
                int chainEnd = dot > from && value.charAt(dot - 1) == '?' ? dot - 1 : dot;
                List<Segment> chain = open.remove(chainEnd);
                if (chain == null) chain = open.remove(previousNonSpace(value, from, chainEnd) + 1);
                if (chain != null) {
                    chain.add(segment);
                    open.put(after, chain);
                }
                continue;
            }
            ChainKind chainKind = (before == '#' || before == '@') ? ChainKind.OTHER : kind;
            if (chainKind != ChainKind.OTHER && KEYWORDS.contains(word)) continue;
            if (chainKind == ChainKind.VARIABLE && call) continue;            // a bare function call
            List<Segment> chain = new ArrayList<>();
            chain.add(segment);
            kinds.put(chain, chainKind);
            order.add(chain);
            open.put(after, chain);
        }
        for (List<Segment> chain : order) chains.add(new Chain(kinds.get(chain), List.copyOf(chain)));
    }

    /** Index after any (...) / [...] groups starting at {@code i}. */
    private static int skipGroups(String value, int i, int to) {
        while (i < to && (value.charAt(i) == '(' || value.charAt(i) == '[')) {
            char open = value.charAt(i);
            char close = open == '(' ? ')' : ']';
            int depth = 0;
            int j = i;
            for (; j < to; j++) {
                char c = value.charAt(j);
                if (c == '\'') {
                    int q = value.indexOf('\'', j + 1);
                    if (q == -1 || q >= to) return to;
                    j = q;
                } else if (c == open) {
                    depth++;
                } else if (c == close && --depth == 0) {
                    break;
                }
            }
            if (j >= to) return to;
            i = j + 1;
        }
        return i;
    }

    private static int previousNonSpace(String value, int from, int index) {
        int j = index - 1;
        while (j >= from && Character.isWhitespace(value.charAt(j))) j--;
        return j;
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

    /** Names of the local variables visible on {@code tag}. */
    public static @NotNull Set<String> localVariables(@NotNull XmlTag tag) {
        return scope(tag, null).keySet();
    }

    /**
     * Local variables visible from an attribute on {@code tag}, nearest declaration first. A {@code th:each}'s own
     * expression does not see the variables it declares.
     */
    public static @NotNull Map<String, LocalVariable> scope(@NotNull XmlTag tag, @Nullable XmlAttribute from) {
        Map<String, LocalVariable> scope = new LinkedHashMap<>();
        for (XmlTag t = tag; t != null; t = t.getParentTag()) {
            boolean sameTag = t == tag;
            for (String name : WITH_ATTRIBUTES) {
                XmlAttribute attribute = t.getAttribute(name);
                if (attribute != null && !(sameTag && attribute == from)) addWith(attribute, scope);
            }
            for (String name : EACH_ATTRIBUTES) {
                XmlAttribute attribute = t.getAttribute(name);
                if (attribute == null) continue;
                if (sameTag && from != null && isEach(from)) continue;
                addEach(attribute, scope);
            }
        }
        return scope;
    }

    /** Variables declared by this {@code th:each} / {@code th:with} attribute (empty for other attributes). */
    public static @NotNull List<LocalVariable> declarations(@NotNull XmlAttribute attribute) {
        Map<String, LocalVariable> declared = new LinkedHashMap<>();
        if (isEach(attribute)) addEach(attribute, declared);
        else if (attribute.getName().equals("th:with") || attribute.getName().equals("data-th-with")) addWith(attribute, declared);
        return List.copyOf(declared.values());
    }

    private static boolean isEach(XmlAttribute attribute) {
        String name = attribute.getName();
        return name.equals("th:each") || name.equals("data-th-each");
    }

    private static void addEach(XmlAttribute attribute, Map<String, LocalVariable> scope) {
        XmlAttributeValue value = attribute.getValueElement();
        if (value == null) return;
        String text = value.getValue();
        int colon = text.indexOf(':');
        if (colon == -1) return;
        String expression = text.substring(colon + 1).trim();
        String[] parts = text.substring(0, colon).split(",", -1);
        int offset = 0;
        List<String> names = new ArrayList<>();
        for (int p = 0; p < parts.length; p++) {
            String part = parts[p];
            String name = part.trim();
            if (!name.isEmpty()) {
                int start = offset + part.indexOf(name);
                LocalKind kind = p == 0 ? LocalKind.ITERATION : LocalKind.STATUS;
                scope.putIfAbsent(name, new LocalVariable(name, kind, value, new TextRange(start, start + name.length()), expression));
                names.add(name);
            }
            offset += part.length() + 1;
        }
        if (names.size() == 1) {
            scope.putIfAbsent(names.get(0) + "Stat", new LocalVariable(names.get(0) + "Stat", LocalKind.STATUS, value, null, expression));
        }
    }

    private static void addWith(XmlAttribute attribute, Map<String, LocalVariable> scope) {
        XmlAttributeValue value = attribute.getValueElement();
        if (value == null) return;
        String text = value.getValue();
        int start = 0;
        for (String assignment : splitTopLevel(text)) {
            int eq = assignment.indexOf('=');
            if (eq > 0) {
                String raw = assignment.substring(0, eq);
                String name = raw.trim();
                int nameStart = start + raw.indexOf(name);
                scope.putIfAbsent(name, new LocalVariable(name, LocalKind.WITH, value,
                        new TextRange(nameStart, nameStart + name.length()), assignment.substring(eq + 1).trim()));
            }
            start += assignment.length() + 1;
        }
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
