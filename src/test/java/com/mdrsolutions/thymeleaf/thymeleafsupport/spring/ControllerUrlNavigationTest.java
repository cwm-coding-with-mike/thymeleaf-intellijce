package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiPolyVariantReference;
import com.intellij.psi.PsiReference;
import com.intellij.psi.ResolveResult;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.psi.xml.XmlAttributeValue;
import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public class ControllerUrlNavigationTest extends ThymeleafTestCase {

    private static final String HTML = "<html xmlns:th=\"http://www.thymeleaf.org\"><body>%s</body></html>";

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        ControllerUrlReferenceContributor.ignoreNativeSupportForTests = true;
        myFixture.addClass("""
                package app;
                import org.springframework.stereotype.Controller;
                import org.springframework.web.bind.annotation.*;

                @Controller
                @RequestMapping("/users")
                public class UserController {
                    @GetMapping public String list() { return "users"; }
                    @PostMapping public String create() { return "users"; }
                    @GetMapping("/{id}") public String view() { return "user"; }
                    @GetMapping("/{id}/edit") public String edit() { return "edit"; }
                    @RequestMapping(value = "/export", method = {RequestMethod.GET, RequestMethod.POST}) public String export() { return "x"; }
                }
                """);
        myFixture.addClass("""
                package app;
                import org.springframework.stereotype.Controller;
                import org.springframework.web.bind.annotation.*;

                @Controller
                public class HomeController {
                    @GetMapping("/") public String home() { return "home"; }
                }
                """);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            ControllerUrlReferenceContributor.ignoreNativeSupportForTests = false;
        } finally {
            super.tearDown();
        }
    }

    /** Handler method names the reference at the caret resolves to, or empty if there is no reference. */
    private List<String> targets(String body) {
        myFixture.configureByText("page.html", String.format(HTML, body));
        PsiPolyVariantReference poly = ours();
        if (poly == null) return List.of();
        return Arrays.stream(poly.multiResolve(false))
                .map(ResolveResult::getElement)
                .map(e -> ((PsiMethod) e).getName())
                .sorted()
                .collect(Collectors.toList());
    }

    /**
     * The plugin's reference at the caret. IntelliJ Ultimate adds its own URL references to the same
     * attribute, so look for ours specifically.
     */
    private PsiPolyVariantReference ours() {
        int caret = myFixture.getCaretOffset();
        PsiElement element = myFixture.getFile().findElementAt(caret);
        XmlAttributeValue value = PsiTreeUtil.getParentOfType(element, XmlAttributeValue.class, false);
        if (value == null) return null;
        int inElement = caret - value.getTextRange().getStartOffset();
        for (PsiReference reference : value.getReferences()) {
            if (reference instanceof ControllerUrlReferenceContributor.ControllerUrlReference ref
                    && ref.getRangeInElement().containsOffset(inElement)) {
                return ref;
            }
        }
        return null;
    }

    public void testLinkPrefersGetHandler() {
        assertEquals(List.of("list"), targets("<a th:href=\"@{/us<caret>ers}\">x</a>"));
    }

    public void testFormActionUsesFormMethod() {
        assertEquals(List.of("create"), targets("<form method=\"post\" th:action=\"@{/us<caret>ers}\"></form>"));
        assertEquals(List.of("create"), targets("<form th:method=\"post\" th:action=\"@{/us<caret>ers}\"></form>"));
    }

    public void testPathVariablesAndLinkParameters() {
        assertEquals(List.of("view"), targets("<a th:href=\"@{/users/{i<caret>d}(id=${user.id})}\">x</a>"));
        assertEquals(List.of("view"), targets("<a th:href=\"@{/users/4<caret>2}\">x</a>"));
        assertEquals(List.of("view"), targets("<a th:href=\"@{/users/__${user.i<caret>d}__}\">x</a>"));
        assertEquals(List.of("edit"), targets("<a th:href=\"@{/users/{id}/ed<caret>it(id=${u.id})}\">x</a>"));
    }

    public void testQueryAndAnchorIgnored() {
        assertEquals(List.of("list"), targets("<a th:href=\"@{/us<caret>ers?page=2}\">x</a>"));
        assertEquals(List.of("list"), targets("<a th:href=\"@{/us<caret>ers#top}\">x</a>"));
    }

    public void testMostSpecificMappingWins() {
        // literal text prefers the literal mapping, a placeholder prefers the path variable
        assertEquals(List.of("export"), targets("<a th:href=\"@{/users/ex<caret>port}\">x</a>"));
        assertEquals(List.of("view"), targets("<a th:href=\"@{/users/{i<caret>d}(id=1)}\">x</a>"));
    }

    public void testMultiMethodMapping() {
        assertEquals(List.of("export"), targets("<form method=\"post\" th:action=\"@{/users/ex<caret>port}\"></form>"));
    }

    public void testRootMapping() {
        assertEquals(List.of("home"), targets("<a th:href=\"@{<caret>/}\">x</a>"));
    }

    public void testUnknownAndExternalUrlsAreIgnored() {
        assertTrue(targets("<a th:href=\"@{/no<caret>pe}\">x</a>").isEmpty());
        assertTrue(targets("<a th:href=\"@{https://example.com/us<caret>ers}\">x</a>").isEmpty());
        assertTrue(targets("<a th:href=\"@{~/other/us<caret>ers}\">x</a>").isEmpty());
    }

    public void testNoWarningsForUnknownUrls() {
        myFixture.configureByText("page.html", String.format(HTML,
                "<a th:href=\"@{/nope}\">x</a><a th:href=\"@{/css/site.css}\">x</a>"));
        myFixture.checkHighlighting(true, false, false);
    }

    public void testSingleTargetResolves() {
        myFixture.configureByText("page.html", String.format(HTML, "<a th:href=\"@{/users/{i<caret>d}(id=${u.id})}\">x</a>"));
        PsiElement target = ours().resolve();
        assertInstanceOf(target, PsiMethod.class);
        assertEquals("UserController", ((PsiMethod) target).getContainingClass().getName());
    }

    public void testPathMatching() {
        assertTrue(ControllerUrlUtil.pathMatches("/users/{id}", "/users/7"));
        assertTrue(ControllerUrlUtil.pathMatches("/users/{id}", "/users/{userId}"));
        assertTrue(ControllerUrlUtil.pathMatches("/", "/"));
        assertTrue(ControllerUrlUtil.pathMatches("/files/*", "/files/a"));
        assertEquals(0, ControllerUrlUtil.matchPenalty("/users/{id}", "/users/{userId}"));
        assertEquals(1, ControllerUrlUtil.matchPenalty("/users/export", "/users/{userId}"));
        assertFalse(ControllerUrlUtil.pathMatches("/users/{id}", "/users"));
        assertFalse(ControllerUrlUtil.pathMatches("/users/{id}/edit", "/users/7/view"));
    }

    public void testDisabledWhenNativeSpringMvcIsActive() {
        ControllerUrlReferenceContributor.ignoreNativeSupportForTests = false;
        // the test IDE ships IntelliJ Ultimate's Spring MVC plugin, which links these URLs itself
        assertTrue(ControllerUrlReferenceContributor.nativeSpringMvcSupport());
        assertTrue(targets("<a th:href=\"@{/us<caret>ers}\">x</a>").isEmpty());
    }

    public void testUrlPathRanges() {
        String value = "@{/users/{id}(id=${u.id})} and @{/a?x=1}";
        List<String> paths = ControllerUrlReferenceContributor.urlPaths(value).stream()
                .map(r -> r.substring(value)).collect(Collectors.toList());
        assertEquals(List.of("/users/{id}", "/a"), paths);
    }
}
