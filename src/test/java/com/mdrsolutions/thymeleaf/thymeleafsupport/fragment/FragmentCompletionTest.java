package com.mdrsolutions.thymeleaf.thymeleafsupport.fragment;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiFile;
import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;

import java.util.List;

public class FragmentCompletionTest extends ThymeleafTestCase {

    private static final String HTML = "<html xmlns:th=\"http://www.thymeleaf.org\" "
            + "xmlns:layout=\"http://www.ultraq.net.nz/thymeleaf/layout\"><body>%s</body></html>";

    private static final String PLAIN_HTML = "<html xmlns:th=\"http://www.thymeleaf.org\"><body>%s</body></html>";

    private PsiFile header;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        header = myFixture.addFileToProject("templates/fragments/header.html", String.format(HTML,
                "<header th:fragment=\"siteHeader(title)\"></header><nav th:fragment=\"nav\"></nav>"));
        myFixture.addFileToProject("templates/fragments/footer.html", String.format(HTML,
                "<footer th:fragment=\"footer\"></footer>"));
        myFixture.addFileToProject("templates/layouts/main.html", String.format(HTML, "<main></main>"));
        myFixture.addFileToProject("static/not-a-template.html", "<html></html>");
    }

    private List<String> complete(String body) {
        myFixture.configureByText("page.html", String.format(HTML, body));
        myFixture.completeBasic();
        List<String> items = myFixture.getLookupElementStrings();
        return items == null ? List.of() : items;
    }

    public void testTemplatesAndFragmentsInsideWrappedExpression() {
        List<String> items = complete("<div th:insert=\"~{<caret>}\"></div>");
        assertTrue(items.toString(), items.containsAll(List.of(
                "fragments/header", "fragments/header :: siteHeader", "fragments/header :: nav",
                "fragments/footer :: footer", "layouts/main")));
        assertFalse(items.toString(), items.stream().anyMatch(s -> s.contains("not-a-template")));
    }

    public void testFragmentNamesAfterSeparator() {
        List<String> items = complete("<div th:replace=\"~{fragments/header :: <caret>}\"></div>");
        assertSameElements(items, "siteHeader", "nav");
    }

    public void testOlderSyntaxWithoutTilde() {
        List<String> items = complete("<div th:replace=\"fragments/footer :: <caret>\"></div>");
        // the only match is either listed or inserted directly
        if (items.isEmpty()) {
            assertTrue(myFixture.getFile().getText(), myFixture.getFile().getText().contains("fragments/footer :: footer\""));
        } else {
            assertEquals(List.of("footer"), items);
        }
    }

    public void testEmptyValueInsertsWrappedExpression() {
        List<String> items = complete("<div th:insert=\"<caret>\"></div>");
        assertTrue(items.toString(), items.contains("~{fragments/header :: nav}"));
    }

    public void testSameFileFragments() {
        List<String> items = complete("<aside th:fragment=\"sidebar\"></aside><b th:fragment=\"badge\"></b>"
                + "<div th:insert=\"~{:: <caret>}\"></div>");
        assertSameElements(items, "sidebar", "badge");
        List<String> thisItems = complete("<aside th:fragment=\"sidebar\"></aside><b th:fragment=\"badge\"></b>"
                + "<div th:insert=\"~{this :: <caret>}\"></div>");
        assertSameElements(thisItems, "sidebar", "badge");
    }

    public void testAbsolutePath() {
        List<String> items = complete("<div th:insert=\"~{/frag<caret>}\"></div>");
        assertTrue(items.toString(), items.contains("/fragments/header"));
    }

    public void testLayoutDecorate() {
        complete("<div layout:decorate=\"~{layouts/ma<caret>}\"></div>");
        assertTrue(myFixture.getFile().getText(), myFixture.getFile().getText().contains("~{layouts/main}"));
    }

    public void testCustomPrefixFromApplicationProperties() {
        myFixture.addFileToProject("application.properties", "spring.thymeleaf.prefix=classpath:/views/\n");
        myFixture.addFileToProject("views/home.html", String.format(HTML, "<p th:fragment=\"hero\"></p>"));
        List<String> items = complete("<div th:insert=\"~{<caret>}\"></div>");
        assertTrue(items.toString(), items.contains("home :: hero"));
    }

    public void testCustomPrefixFromApplicationYaml() {
        myFixture.addFileToProject("application.yml", "spring:\n  thymeleaf:\n    prefix: classpath:/pages/\n");
        myFixture.addFileToProject("pages/about.html", String.format(HTML, "<p></p>"));
        List<String> items = complete("<div th:insert=\"~{<caret>}\"></div>");
        assertTrue(items.toString(), items.contains("about"));
    }

    public void testMissingTemplateOffersNothing() {
        assertTrue(complete("<div th:insert=\"~{nope :: <caret>}\"></div>").isEmpty());
    }

    public void testNewFragmentAppearsAfterEdit() {
        WriteCommandAction.runWriteCommandAction(getProject(), (Runnable) () -> {
            Document document = PsiDocumentManager.getInstance(getProject()).getDocument(header);
            assertNotNull(document);
            int at = document.getText().indexOf("</body>");
            document.insertString(at, "<div th:fragment=\"banner\"></div>");
            PsiDocumentManager.getInstance(getProject()).commitDocument(document);
        });
        List<String> items = complete("<div th:replace=\"~{fragments/header :: <caret>}\"></div>");
        assertSameElements(items, "siteHeader", "nav", "banner");
    }

    public void testDuplicateFragmentWarning() {
        myFixture.enableInspections(new ThymeleafDuplicateFragmentInspection());
        myFixture.configureByText("dupes.html", String.format(PLAIN_HTML,
                "<header th:fragment=\"header\"></header>"
                        + "<div th:fragment=<warning descr=\"Fragment 'header' is already declared in this template\">\"header(title)\"</warning>></div>"
                        + "<footer th:fragment=\"footer\"></footer>"));
        myFixture.checkHighlighting(true, false, false);
    }
}
