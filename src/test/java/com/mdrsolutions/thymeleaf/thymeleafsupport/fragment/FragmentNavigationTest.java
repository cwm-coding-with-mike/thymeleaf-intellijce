package com.mdrsolutions.thymeleaf.thymeleafsupport.fragment;

import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiReference;
import com.intellij.psi.xml.XmlAttributeValue;
import com.intellij.psi.xml.XmlTag;
import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;

public class FragmentNavigationTest extends ThymeleafTestCase {

    private static final String HTML = "<html xmlns:th=\"http://www.thymeleaf.org\"><body>%s</body></html>";

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addFileToProject("templates/fragments/header.html", String.format(HTML,
                "<header th:fragment=\"siteHeader(title)\"></header><nav th:fragment=\"nav\"></nav>"));
        myFixture.addFileToProject("templates/fragments/footer.html", String.format(HTML,
                "<footer><p id=\"copy\">(c)</p></footer>"));
        myFixture.addFileToProject("web/views/widgets/card.html", String.format(HTML,
                "<div th:fragment=\"card\"></div>"));
    }

    private PsiElement resolveAtCaret(String body) {
        myFixture.configureByText("page.html", String.format(HTML, body));
        PsiReference reference = myFixture.getFile().findReferenceAt(myFixture.getCaretOffset());
        assertNotNull("no reference at caret", reference);
        return reference.resolve();
    }

    public void testTemplateNameOpensTemplateFile() {
        PsiElement target = resolveAtCaret("<div th:replace=\"~{fragments/hea<caret>der :: nav}\"></div>");
        assertInstanceOf(target, PsiFile.class);
        assertEquals("header.html", ((PsiFile) target).getName());
    }

    public void testFragmentNameOpensDeclaration() {
        PsiElement target = resolveAtCaret("<div th:replace=\"~{fragments/header :: siteHe<caret>ader}\"></div>");
        assertInstanceOf(target, XmlAttributeValue.class);
        assertEquals("siteHeader(title)", ((XmlAttributeValue) target).getValue());
    }

    public void testFragmentWithNestedExpressionParameters() {
        PsiElement target = resolveAtCaret("<div th:replace=\"~{fragments/header :: siteHe<caret>ader(${user.name})}\"></div>");
        assertNotNull(target);
    }

    public void testOlderSyntax() {
        PsiElement target = resolveAtCaret("<div th:insert=\"fragments/header :: na<caret>v\"></div>");
        assertInstanceOf(target, XmlAttributeValue.class);
    }

    public void testSameFileFragment() {
        PsiElement target = resolveAtCaret("<aside th:fragment=\"sidebar\"></aside><div th:insert=\"~{:: side<caret>bar}\"></div>");
        assertEquals("sidebar", ((XmlAttributeValue) target).getValue());
        target = resolveAtCaret("<aside th:fragment=\"sidebar\"></aside><div th:insert=\"~{this :: side<caret>bar}\"></div>");
        assertEquals("sidebar", ((XmlAttributeValue) target).getValue());
    }

    public void testMarkupSelectors() {
        PsiElement byId = resolveAtCaret("<div th:insert=\"~{fragments/footer :: #co<caret>py}\"></div>");
        assertEquals("p", ((XmlTag) byId).getName());
        PsiElement byTag = resolveAtCaret("<div th:insert=\"~{fragments/footer :: foo<caret>ter}\"></div>");
        assertEquals("footer", ((XmlTag) byTag).getName());
    }

    public void testTemplateOutsideKnownPrefixResolvesByPath() {
        PsiElement target = resolveAtCaret("<div th:insert=\"~{widgets/ca<caret>rd :: card}\"></div>");
        assertEquals("card.html", ((PsiFile) target).getName());
    }

    public void testUnresolvedWarnings() {
        myFixture.enableInspections(new ThymeleafUnresolvedFragmentInspection());
        myFixture.configureByText("page.html", String.format(HTML,
                "<div th:replace=\"~{<warning descr=\"Cannot find template 'fragments/nope'\">fragments/nope</warning> :: x}\"></div>"
                        + "<div th:replace=\"~{fragments/header :: <warning descr=\"Cannot find fragment 'siteHeadr' in 'fragments/header'\">siteHeadr</warning>}\"></div>"
                        + "<div th:insert=\"~{:: <warning descr=\"Cannot find fragment 'missing' in this template\">missing</warning>}\"></div>"
                        + "<div th:replace=\"~{${page} :: content}\"></div>"
                        + "<div th:replace=\"~{fragments/header :: nav}\"></div>"));
        myFixture.checkHighlighting(true, false, false);
    }
}
