package com.mdrsolutions.thymeleaf.thymeleafsupport.completion;

import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;

import java.util.List;

/** #25 (th:object on parent tags) and #26 (form fields from the th:action handler). */
public class FormCompletionTest extends ThymeleafTestCase {

    private static final String HTML = "<html xmlns:th=\"http://www.thymeleaf.org\"><body>%s</body></html>";

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addClass("package org.springframework.web.bind.annotation; public @interface RequestParam {"
                + " String value() default \"\"; String name() default \"\"; boolean required() default true; }");
        myFixture.addClass("package org.springframework.validation; public interface BindingResult {}");
        myFixture.addClass("package app; public class Address { private String city; private String zip; }");
        myFixture.addClass("package app; public class Student { private String displayName; private Address address; }");
        myFixture.addClass("package app; public class FeeScheduleForm { private Long id; private String name; private Integer campusId; }");
        myFixture.addClass("package app; public class Filter { private String term; }");
        myFixture.addClass("""
                package app;
                import org.springframework.stereotype.Controller;
                import org.springframework.ui.Model;
                import org.springframework.validation.BindingResult;
                import org.springframework.web.bind.annotation.*;
                import java.util.Map;

                @Controller
                public class FinanceController {
                    @GetMapping("/finance/fee-schedules")
                    public String show(Model model) {
                        model.addAttribute("student", new Student());
                        model.addAttribute("filter", new Filter());
                        return "finance/fee-schedules";
                    }

                    @PostMapping("/finance/fee-schedules")
                    public String create(FeeScheduleForm feeScheduleForm, BindingResult binding, Model model) {
                        return "redirect:/finance/fee-schedules";
                    }

                    @GetMapping("/reports/report-cards")
                    public String reportCards(@RequestParam(required = false) Integer grade,
                                              @RequestParam(required = false, name = "enrollStatus") String status,
                                              @RequestParam Map<String, String> all,
                                              Model model) {
                        return "reports/report-cards";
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

    // --- #25: th:object on an ancestor ---

    public void testThObjectOnParentForm() {
        List<String> items = complete("<form th:object=\"${student}\"><input th:field=\"*{<caret>}\"></form>");
        assertTrue(items.toString(), items.containsAll(List.of("displayName", "address")));
    }

    public void testInnermostThObjectWins() {
        List<String> items = complete("<div th:object=\"${filter}\"><form th:object=\"${student}\">"
                + "<input th:field=\"*{<caret>}\"></form></div>");
        assertTrue(items.toString(), items.contains("displayName"));
        assertFalse(items.toString(), items.contains("term"));
    }

    public void testThObjectPropertyChain() {
        List<String> items = complete("<form th:object=\"${student.address}\"><input th:field=\"*{<caret>}\"></form>");
        assertTrue(items.toString(), items.containsAll(List.of("city", "zip")));
    }

    public void testDataThAttributes() {
        List<String> items = complete("<form data-th-object=\"${student}\"><input data-th-field=\"*{<caret>}\"></form>");
        assertTrue(items.toString(), items.contains("displayName"));
    }

    // --- #26: form object and request params from the th:action handler ---

    public void testFormObjectFromPostHandler() {
        List<String> items = complete("<form method=\"post\" th:action=\"@{/finance/fee-schedules}\">"
                + "<input th:field=\"*{<caret>}\"></form>");
        assertTrue(items.toString(), items.containsAll(List.of("id", "name", "campusId")));
    }

    public void testThObjectBeatsHandler() {
        List<String> items = complete("<form method=\"post\" th:action=\"@{/finance/fee-schedules}\" th:object=\"${student}\">"
                + "<input th:field=\"*{<caret>}\"></form>");
        assertTrue(items.toString(), items.contains("displayName"));
        assertFalse(items.toString(), items.contains("campusId"));
    }

    public void testGetFormDoesNotUsePostHandler() {
        // GET /finance/fee-schedules has no form object parameter (Model only).
        List<String> items = complete("<form th:action=\"@{/finance/fee-schedules}\"><input th:field=\"*{<caret>}\"></form>");
        assertFalse(items.toString(), items.contains("campusId"));
    }

    public void testNameCompletesRequestParams() {
        List<String> items = complete("<form th:action=\"@{/reports/report-cards}\"><select name=\"<caret>\"></select></form>");
        assertTrue(items.toString(), items.containsAll(List.of("grade", "enrollStatus")));
        assertFalse(items.toString(), items.contains("status"));
        assertFalse(items.toString(), items.contains("all"));
    }

    public void testNameCompletesFormObjectProperties() {
        List<String> items = complete("<form method=\"post\" th:action=\"@{/finance/fee-schedules}\">"
                + "<input name=\"<caret>\"></form>");
        assertTrue(items.toString(), items.containsAll(List.of("id", "name", "campusId")));
    }

    public void testNestedNameProperties() {
        List<String> items = complete("<form th:object=\"${student}\"><input name=\"<caret>\"></form>");
        assertTrue(items.toString(), items.contains("address.city"));
    }

    public void testUnknownActionGivesNothing() {
        List<String> items = complete("<form th:action=\"@{/nope}\"><input name=\"<caret>\"></form>");
        assertTrue(items.toString(), items.isEmpty());
        complete("<form th:action=\"@{/nope}\"><input th:field=\"*{<caret>}\"></form>");
    }

    public void testNameOutsideFormGivesNothing() {
        List<String> items = complete("<input name=\"<caret>\">");
        assertTrue(items.toString(), items.isEmpty());
    }
}
