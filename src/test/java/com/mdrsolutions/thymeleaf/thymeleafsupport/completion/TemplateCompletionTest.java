package com.mdrsolutions.thymeleaf.thymeleafsupport.completion;

import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElementFactory;

import java.util.List;

public class TemplateCompletionTest extends ThymeleafTestCase {

    private PsiClass address;

    private static final String HTML = "<html xmlns:th=\"http://www.thymeleaf.org\"><body>%s</body></html>";

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addClass("package app; public class User { private String name; private Address address; }");
        address = myFixture.addClass("package app; public class Address { private String city; }");
        myFixture.addClass("""
                package app;
                import org.springframework.stereotype.Controller;
                import org.springframework.ui.Model;
                import org.springframework.web.bind.annotation.*;

                @Controller
                @RequestMapping("/users")
                public class UserController {
                    @GetMapping public String list(Model model) {
                        model.addAttribute("user", new User());
                        return "users";
                    }
                }
                """);
    }

    private List<String> complete(String body) {
        myFixture.configureByText("page.html", String.format(HTML, body));
        myFixture.completeBasic();
        List<String> items = myFixture.getLookupElementStrings();
        return items == null ? List.of() : items;
    }

    public void testThAttributeCompletion() {
        List<String> items = complete("<div th:<caret>></div>");
        assertTrue(items.toString(), items.containsAll(List.of("th:text", "th:if", "th:each")));
    }

    public void testSingleThAttributeIsInserted() {
        complete("<div th:te<caret>></div>");
        assertTrue(myFixture.getFile().getText(), myFixture.getFile().getText().contains("th:text"));
    }

    public void testControllerUrlCompletion() {
        List<String> items = complete("<a th:href=\"<caret>\"></a>");
        assertTrue(items.toString(), items.contains("@{/users}"));
    }

    public void testModelPropertyChainCompletion() {
        List<String> items = complete("<p th:text=\"${user.<caret>}\"></p>");
        assertTrue(items.toString(), items.contains("name"));
        assertTrue(items.toString(), items.contains("address"));
    }

    public void testPropertyChainsRefreshAfterFieldIsAdded() {
        assertTrue(complete("<p th:text=\"${user.<caret>}\"></p>").contains("city"));

        WriteCommandAction.runWriteCommandAction(getProject(), (Runnable) () ->
                address.add(PsiElementFactory.getInstance(getProject())
                        .createFieldFromText("private String zip;", address)));

        List<String> items = complete("<p th:text=\"${user.<caret>}\"></p>");
        assertTrue(items.toString(), items.contains("zip"));
    }

    public void testIncompleteThEachDoesNotThrow() {
        complete("<li th:each=\"item\" th:text=\"*{<caret>}\"></li>");
    }
}
