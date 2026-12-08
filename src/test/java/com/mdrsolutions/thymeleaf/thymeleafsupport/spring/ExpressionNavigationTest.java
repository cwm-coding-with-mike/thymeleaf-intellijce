package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.psi.*;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.psi.xml.XmlAttributeValue;
import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionNames;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionReferenceContributor;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.LocalVariableTarget;

import java.util.List;

/** #24: Cmd/Ctrl + Click on loop variables, th:with variables, properties and *{...} names. */
public class ExpressionNavigationTest extends ThymeleafTestCase {

    private static final String HTML = "<html xmlns:th=\"http://www.thymeleaf.org\"><body>%s</body></html>";

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addClass("package app; public class Address { private String city; }");
        myFixture.addClass("package app; public class Person { private String name; public String getName() { return name; } }");
        myFixture.addClass("""
                package app;
                import java.util.List;
                public class Request extends Person {
                    private String campusCode;
                    private Address address;
                    private List<String> tags;
                    public String getDisplayName() { return ""; }
                    public boolean isActive() { return true; }
                }
                """);
        myFixture.addClass("package app; public record Item(String label, Address address) { }");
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
                        model.addAttribute("items", new Item[0]);
                        model.addAttribute("byCampus", new HashMap<String, Request>());
                        model.addAttribute("selected", new Request());
                        return "queue";
                    }
                }
                """);
    }

    private PsiReference referenceAt(String body) {
        myFixture.configureByText("page.html", String.format(HTML, body));
        int caret = myFixture.getCaretOffset();
        XmlAttributeValue value = PsiTreeUtil.getParentOfType(myFixture.getFile().findElementAt(caret), XmlAttributeValue.class);
        assertNotNull("caret not in an attribute value", value);
        int inValue = caret - value.getTextRange().getStartOffset();
        for (PsiReference reference : value.getReferences()) {
            if (reference.getClass().getEnclosingClass() == ExpressionReferenceContributor.class
                    && reference.getRangeInElement().containsOffset(inValue)) return reference;
        }
        return null;
    }

    private PsiElement resolve(String body) {
        PsiReference reference = referenceAt(body);
        assertNotNull("no reference at caret", reference);
        return reference.resolve();
    }

    private void assertMember(String body, Class<?> type, String name) {
        PsiElement target = resolve(body);
        assertNotNull("did not resolve: " + body, target);
        assertInstanceOf(target, type);
        assertEquals(name, ((PsiNamedElement) target).getName());
    }

    private String declarationText(String body) {
        PsiElement target = resolve(body);
        assertInstanceOf(target, LocalVariableTarget.class);
        LocalVariableTarget local = (LocalVariableTarget) target;
        String file = myFixture.getFile().getText();
        return file.substring(local.getNameOffset(), local.getNameOffset() + local.getName().length());
    }

    // --- local variables ---

    public void testLoopVariableGoesToThEach() {
        assertEquals("request", declarationText(
                "<tr th:each=\"request : ${enrollmentQueue}\"><td th:text=\"${req<caret>uest.campusCode}\"></td></tr>"));
        LocalVariableTarget target = (LocalVariableTarget) resolve(
                "<tr th:each=\"request : ${enrollmentQueue}\"><td th:text=\"${req<caret>uest.campusCode}\"></td></tr>");
        assertEquals(myFixture.getFile().getText().indexOf("request :"), target.getNameOffset());
    }

    public void testStatusVariables() {
        assertEquals("st", declarationText(
                "<tr th:each=\"r, st : ${enrollmentQueue}\"><td th:text=\"${s<caret>t.index}\"></td></tr>"));
        PsiElement implicit = resolve("<tr th:each=\"r : ${enrollmentQueue}\"><td th:text=\"${rS<caret>tat.count}\"></td></tr>");
        assertInstanceOf(implicit, LocalVariableTarget.class);
    }

    public void testThWithVariable() {
        assertEquals("addr", declarationText(
                "<div th:with=\"x=1, addr=${selected.address}\"><p th:text=\"${ad<caret>dr.city}\"></p></div>"));
    }

    public void testNestedLoopsPickClosest() {
        String body = "<div th:each=\"r : ${enrollmentQueue}\"><div th:each=\"r : ${items}\">"
                + "<p th:text=\"${<caret>r.label}\"></p></div></div>";
        PsiElement target = resolve(body);
        int expected = myFixture.getFile().getText().indexOf("r : ${items}");
        assertEquals(expected, ((LocalVariableTarget) target).getNameOffset());
    }

    // --- properties ---

    public void testPropertyOfLoopElement() {
        assertMember("<tr th:each=\"request : ${enrollmentQueue}\"><td th:text=\"${request.campus<caret>Code}\"></td></tr>",
                PsiField.class, "campusCode");
    }

    public void testPropertyChainOfModelAttribute() {
        assertMember("<p th:text=\"${selected.address.ci<caret>ty}\"></p>", PsiField.class, "city");
    }

    public void testGetterOnlyAndInheritedProperties() {
        assertMember("<p th:text=\"${selected.display<caret>Name}\"></p>", PsiMethod.class, "getDisplayName");
        assertMember("<p th:text=\"${selected.act<caret>ive}\"></p>", PsiMethod.class, "isActive");
        assertMember("<p th:text=\"${selected.na<caret>me}\"></p>", PsiField.class, "name");
    }

    public void testRecordComponentsAndArrays() {
        assertMember("<li th:each=\"item : ${items}\" th:text=\"${item.la<caret>bel}\"></li>", PsiRecordComponent.class, "label");
        assertMember("<li th:each=\"item : ${items}\" th:text=\"${item.address.ci<caret>ty}\"></li>", PsiField.class, "city");
    }

    public void testIndexAndMethodCalls() {
        assertMember("<p th:text=\"${enrollmentQueue[0].campus<caret>Code}\"></p>", PsiField.class, "campusCode");
        assertMember("<p th:text=\"${enrollmentQueue.si<caret>ze()}\"></p>", PsiMethod.class, "size");
        assertMember("<p th:text=\"${selected.campusCode.to<caret>UpperCase()}\"></p>", PsiMethod.class, "toUpperCase");
    }

    public void testMapIteration() {
        assertMember("<li th:each=\"e : ${byCampus}\" th:text=\"${e.val<caret>ue.campusCode}\"></li>", PsiMethod.class, "getValue");
        assertMember("<li th:each=\"e : ${byCampus}\" th:text=\"${e.value.campus<caret>Code}\"></li>", PsiField.class, "campusCode");
    }

    public void testThWithType() {
        assertMember("<div th:with=\"addr=${selected.address}\"><p th:text=\"${addr.ci<caret>ty}\"></p></div>",
                PsiField.class, "city");
    }

    public void testSelectionExpression() {
        assertMember("<form th:object=\"${selected}\"><input th:field=\"*{campus<caret>Code}\"></form>", PsiField.class, "campusCode");
        assertMember("<form th:object=\"${selected}\"><input th:field=\"*{address.ci<caret>ty}\"></form>", PsiField.class, "city");
    }

    public void testInsideConditionsAndUtilities() {
        assertMember("<p th:if=\"${!#lists.isEmpty(selected.ta<caret>gs) and true}\"></p>", PsiField.class, "tags");
        assertNull(referenceAt("<p th:if=\"${#lists.is<caret>Empty(selected.tags)}\"></p>"));
    }

    public void testUnknownNamesAreSoft() {
        PsiReference reference = referenceAt("<p th:text=\"${selected.nope<caret>Nope}\"></p>");
        assertNotNull(reference);
        assertTrue(reference.isSoft());
        assertNull(reference.resolve());
        assertNull(referenceAt("<p th:text=\"${unknown.ci<caret>ty}\"></p>"));
    }

    public void testChains() {
        List<ExpressionNames.Chain> chains = ExpressionNames.chains("${a.b[0].c() + #x.y(d.e) ?: f?.g} *{h.i}");
        assertEquals(List.of("a.b.c", "x.y", "d.e", "f.g", "h.i"), chains.stream()
                .map(c -> String.join(".", c.segments().stream().map(ExpressionNames.Segment::name).toList())).toList());
        assertEquals(ExpressionNames.ChainKind.OTHER, chains.get(1).kind());
        assertEquals(ExpressionNames.ChainKind.SELECTION, chains.get(4).kind());
    }
}
