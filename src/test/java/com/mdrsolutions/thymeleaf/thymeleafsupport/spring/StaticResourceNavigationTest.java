package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.psi.*;
import com.intellij.psi.impl.source.resolve.reference.impl.providers.FileReference;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.psi.xml.XmlAttributeValue;
import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;

import java.util.List;

/** #27: Cmd/Ctrl + Click on static resource URLs in @{...}. */
public class StaticResourceNavigationTest extends ThymeleafTestCase {

    private static final String HTML = "<html xmlns:th=\"http://www.thymeleaf.org\"><body>%s</body></html>";

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addFileToProject("static/css/app.css", "body {}");
        myFixture.addFileToProject("static/js/app.js", "");
        myFixture.addFileToProject("public/images/logo.png", "");
        myFixture.addClass("""
                package app;
                import org.springframework.stereotype.Controller;
                import org.springframework.web.bind.annotation.*;
                @Controller
                public class AssetController {
                    @GetMapping("/css/generated.css") public String generated() { return "x"; }
                }
                """);
    }

    private FileReference fileReferenceAt(String body) {
        myFixture.configureByText("page.html", String.format(HTML, body));
        int caret = myFixture.getCaretOffset();
        XmlAttributeValue value = PsiTreeUtil.getParentOfType(myFixture.getFile().findElementAt(caret), XmlAttributeValue.class);
        assertNotNull(value);
        int inValue = caret - value.getTextRange().getStartOffset();
        for (PsiReference reference : value.getReferences()) {
            if (reference instanceof FileReference file && file.getRangeInElement().containsOffset(inValue)) return file;
        }
        return null;
    }

    private String resolvedName(String body) {
        FileReference reference = fileReferenceAt(body);
        assertNotNull("no file reference at caret", reference);
        PsiElement target = reference.resolve();
        return target instanceof PsiFileSystemItem item ? item.getName() : null;
    }

    public void testStylesheetOpensFile() {
        assertEquals("app.css", resolvedName("<link rel=\"stylesheet\" th:href=\"@{/css/ap<caret>p.css}\">"));
    }

    public void testFolderSegment() {
        assertEquals("css", resolvedName("<link th:href=\"@{/c<caret>ss/app.css}\">"));
    }

    public void testScriptAndPublicImage() {
        assertEquals("app.js", resolvedName("<script th:src=\"@{/js/ap<caret>p.js}\"></script>"));
        assertEquals("logo.png", resolvedName("<img th:src=\"@{/images/lo<caret>go.png}\">"));
        assertEquals("app.js", resolvedName("<script data-th-src=\"@{/js/ap<caret>p.js}\"></script>"));
    }

    public void testQueryStringAndParameters() {
        assertEquals("app.css", resolvedName("<link th:href=\"@{/css/ap<caret>p.css(v=${1})}\">"));
    }

    public void testControllerUrlWins() {
        assertNull(fileReferenceAt("<link th:href=\"@{/css/gener<caret>ated.css}\">"));
    }

    public void testUnknownFileIsSoft() {
        FileReference reference = fileReferenceAt("<link th:href=\"@{/css/miss<caret>ing.css}\">");
        assertNotNull(reference);
        assertTrue(reference.isSoft());
        assertNull(reference.resolve());
    }

    public void testDynamicAndExternalUrlsIgnored() {
        assertNull(fileReferenceAt("<link th:href=\"@{/css/${th<caret>eme}.css}\">"));
        assertNull(fileReferenceAt("<link th:href=\"@{https://cdn.example.com/a<caret>pp.css}\">"));
    }

    public void testCompletion() {
        myFixture.configureByText("page.html", String.format(HTML, "<link th:href=\"@{/css/<caret>}\">"));
        myFixture.completeBasic();
        List<String> items = myFixture.getLookupElementStrings();
        if (items == null) {
            assertTrue(myFixture.getFile().getText(), myFixture.getFile().getText().contains("/css/app.css"));
        } else {
            assertTrue(items.toString(), items.contains("app.css"));
        }
    }

    public void testConfigParsing() {
        assertEquals(List.of("assets/", "web/"), StaticResourceIndex.propertiesLocations(
                "spring.web.resources.static-locations=classpath:/assets/, classpath:/web/\n"));
        assertEquals(List.of("assets/"), StaticResourceIndex.yamlLocations(
                "spring:\n  web:\n    resources:\n      static-locations: classpath:/assets/\n"));
        assertEquals(List.of("a/", "b/"), StaticResourceIndex.yamlLocations(
                "spring:\n  web:\n    resources:\n      static-locations:\n        - classpath:/a/\n        - \"classpath:/b/\"\nother: 1\n"));
        assertEquals("/assets", StaticResourceIndex.urlPrefix("/assets/**"));
        assertEquals("", StaticResourceIndex.urlPrefix("/**"));
    }
}
