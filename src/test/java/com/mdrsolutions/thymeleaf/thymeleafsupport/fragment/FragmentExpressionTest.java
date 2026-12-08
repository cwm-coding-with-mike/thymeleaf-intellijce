package com.mdrsolutions.thymeleaf.thymeleafsupport.fragment;

import junit.framework.TestCase;

public class FragmentExpressionTest extends TestCase {

    private static FragmentExpression.Context ctx(String text) {
        return FragmentExpression.contextBeforeCaret(text);
    }

    public void testWrappedTemplatePart() {
        assertEquals(new FragmentExpression.Context("fragments/he", null, true), ctx("~{fragments/he"));
    }

    public void testWrappedFragmentPart() {
        assertEquals(new FragmentExpression.Context("fragments/header", "na", true), ctx("~{ fragments/header :: na"));
    }

    public void testOlderSyntax() {
        assertEquals(new FragmentExpression.Context("fragments/footer", "", false), ctx("fragments/footer :: "));
    }

    public void testCurrentTemplate() {
        assertTrue(FragmentExpression.isCurrentTemplate(ctx("~{:: ").template()));
        assertTrue(FragmentExpression.isCurrentTemplate(ctx("~{this :: ").template()));
    }

    public void testConditionalUsesLastOpenExpression() {
        assertEquals("b", ctx("${cond} ? ~{a} : ~{b").template());
    }

    public void testNotAFragmentExpression() {
        assertNull(ctx("${user"));
        assertNull(ctx("~{a :: b} x"));
        assertNull(ctx("~{a :: b(title"));
    }

    public void testFragmentNameStripsParameters() {
        assertEquals("header", FragmentIndex.fragmentName(" header(title, links) "));
        assertEquals("footer", FragmentIndex.fragmentName("footer"));
    }

    public void testNormalizePrefix() {
        assertEquals("views/", FragmentIndex.normalizePrefix("classpath:/views/"));
        assertEquals("views/", FragmentIndex.normalizePrefix("classpath:views"));
        assertEquals("WEB-INF/templates/", FragmentIndex.normalizePrefix("/WEB-INF/templates/"));
        assertNull(FragmentIndex.normalizePrefix("file:/opt/templates/"));
    }

    public void testParseReferences() {
        var refs = FragmentExpression.parseReferences("~{fragments/header :: siteHeader(${user.name})} or ~{:: local}");
        assertEquals(2, refs.size());
        assertEquals("fragments/header", refs.get(0).template());
        assertEquals("siteHeader", refs.get(0).fragment());
        assertNull(refs.get(1).templateRange());
        assertEquals("local", refs.get(1).fragment());
    }

    public void testParseSkipsDynamicTemplates() {
        assertTrue(FragmentExpression.parseReferences("~{${page} :: content}").isEmpty());
        assertTrue(FragmentExpression.parseReferences("${cond} ? 'a' : 'b'").isEmpty());
    }

    public void testParseOlderSyntaxAndRanges() {
        String value = "fragments/footer :: footer";
        var ref = FragmentExpression.parseReferences(value).get(0);
        assertEquals("fragments/footer", ref.templateRange().substring(value));
        assertEquals("footer", ref.fragmentRange().substring(value));
    }
}
