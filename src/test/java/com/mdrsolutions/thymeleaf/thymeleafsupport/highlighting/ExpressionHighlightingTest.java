package com.mdrsolutions.thymeleaf.thymeleafsupport.highlighting;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElementFactory;
import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** #30: names the plugin recognises are colored; unknown names stay plain. */
public class ExpressionHighlightingTest extends ThymeleafTestCase {

    private static final String HTML = "<html xmlns:th=\"http://www.thymeleaf.org\"><body>%s</body></html>";
    private PsiClass request;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addClass("package app; public class Campus { private String code; }");
        request = myFixture.addClass("""
                package app;
                public class Request {
                    private String campusCode;
                    private Campus campus;
                }
                """);
        myFixture.addClass("""
                package app;
                import org.springframework.stereotype.Controller;
                import org.springframework.ui.Model;
                import org.springframework.web.bind.annotation.*;
                import java.util.*;

                @Controller
                public class QueueController {
                    @GetMapping("/queue")
                    public String queue(Model model) {
                        model.addAttribute("enrollmentQueue", new ArrayList<Request>());
                        model.addAttribute("selected", new Request());
                        return "queue";
                    }
                }
                """);
    }

    /** "text:KEY" for every colored range, in order. */
    private List<String> colored(String body) {
        myFixture.configureByText("page.html", String.format(HTML, body));
        String text = myFixture.getFile().getText();
        List<String> result = new ArrayList<>();
        for (HighlightInfo info : myFixture.doHighlighting()) {
            TextAttributesKey key = info.forcedTextAttributesKey;
            if (key == null || !key.getExternalName().startsWith("THYMELEAF_")) continue;
            result.add(text.substring(info.getStartOffset(), info.getEndOffset()) + ":"
                    + key.getExternalName().substring("THYMELEAF_".length()));
        }
        result.sort(null);
        return result;
    }

    public void testKnownNamesAreColored() {
        List<String> colored = colored("<tr th:each=\"request : ${enrollmentQueue}\">"
                + "<td th:text=\"${request.campus.code}\"></td><td th:text=\"${request.nope}\"></td></tr>");
        assertEquals(List.of(
                "campus:PROPERTY", "code:PROPERTY",
                "enrollmentQueue:MODEL_ATTRIBUTE",
                "request:LOCAL_VARIABLE", "request:LOCAL_VARIABLE", "request:LOCAL_VARIABLE"), colored);
    }

    public void testUnknownNamesStayPlain() {
        assertEquals(List.of(), colored("<p th:text=\"${nobody.campusCode}\"></p><p th:text=\"${#lists.size(x)}\"></p>"));
        assertEquals(List.of("selected:MODEL_ATTRIBUTE"), colored("<p th:text=\"${selected.typo}\"></p>"));
    }

    public void testSelectionAndWith() {
        assertEquals(List.of("campusCode:PROPERTY", "selected:MODEL_ATTRIBUTE"),
                colored("<form th:object=\"${selected}\"><input th:field=\"*{campusCode}\"></form>"));
        assertEquals(List.of("c:LOCAL_VARIABLE", "c:LOCAL_VARIABLE", "campus:PROPERTY", "code:PROPERTY", "selected:MODEL_ATTRIBUTE"),
                colored("<div th:with=\"c=${selected.campus}\"><p th:text=\"${c.code}\"></p></div>"));
    }

    public void testColorsUpdateWhenJavaChanges() {
        String body = "<p th:text=\"${selected.status}\"></p>";
        assertEquals(List.of("selected:MODEL_ATTRIBUTE"), colored(body));
        WriteCommandAction.runWriteCommandAction(getProject(), (Runnable) () ->
                request.add(PsiElementFactory.getInstance(getProject()).createFieldFromText("private String status;", request)));
        assertEquals(List.of("selected:MODEL_ATTRIBUTE", "status:PROPERTY"), colored(body));
    }

    public void testColorSettingsDemoUsesKnownTags() {
        ThymeleafColorSettingsPage page = new ThymeleafColorSettingsPage();
        Matcher matcher = Pattern.compile("<(\\w+)>").matcher(page.getDemoText());
        while (matcher.find()) {
            String tag = matcher.group(1);
            if (List.of("table", "tr", "td", "main", "form", "input").contains(tag)) continue;
            assertTrue("unknown demo tag " + tag, page.getAdditionalHighlightingTagToDescriptorMap().containsKey(tag));
        }
        assertEquals(3, page.getAttributeDescriptors().length);
    }
}
