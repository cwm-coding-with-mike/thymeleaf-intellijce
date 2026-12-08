package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.psi.*;
import com.intellij.psi.xml.XmlAttributeValue;
import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionNames;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ModelAttributeTarget;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ModelAttributeReferenceContributor.ModelAttributeReference;

import java.util.Arrays;
import java.util.List;

/** #29: Cmd/Ctrl + Click a model attribute in ${...} to reach the controller code that adds it. */
public class ModelAttributeNavigationTest extends ThymeleafTestCase {

    private static final String HTML = "<html xmlns:th=\"http://www.thymeleaf.org\"><body>%s</body></html>";

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addClass("package app; public class Request { private String campusCode; }");
        myFixture.addClass("package app; public class Campus { }");
        // Adds enrollmentQueue in a helper; the handler that calls it renders finance/clearance.
        myFixture.addClass("""
                package app;
                import org.springframework.stereotype.Controller;
                import org.springframework.ui.Model;
                import org.springframework.web.bind.annotation.*;
                import java.util.List;

                @Controller
                public class FinanceController {
                    @GetMapping("/finance/clearance")
                    public String clearance(Model model) {
                        populateClearanceModel(model);
                        return "finance/clearance";
                    }

                    @PostMapping("/finance/clearance")
                    public String update(Model model) {
                        return "redirect:/finance/clearance";
                    }

                    private void populateClearanceModel(Model model) {
                        model.addAttribute("enrollmentQueue", List.of(new Request()));
                    }

                    @ModelAttribute("currentCampus")
                    public Campus currentCampus() { return new Campus(); }
                }
                """);
        myFixture.addClass("""
                package app;
                import org.springframework.stereotype.Controller;
                import org.springframework.ui.Model;
                import org.springframework.web.bind.annotation.*;
                import java.util.List;

                @Controller
                public class RecordsController {
                    @GetMapping("/records")
                    public String index(Model model) {
                        try {
                            model.addAttribute("enrollmentQueue", List.of(new Request()));
                        } catch (RuntimeException e) {
                            model.addAttribute("enrollmentQueue", List.of());
                        }
                        model.addAttribute("request", new Request());
                        return "records/index";
                    }
                }
                """);
    }

    /** Opens {@code body} as templates/{@code path}.html with the caret at {@code <caret>}. */
    private ModelAttributeReference referenceAt(String path, String body) {
        String text = String.format(HTML, body);
        int caret = text.indexOf("<caret>");
        String relative = "templates/" + path + ".html";
        String content = text.replace("<caret>", "");
        com.intellij.openapi.vfs.VirtualFile existing = myFixture.findFileInTempDir(relative);
        if (existing == null) {
            existing = myFixture.addFileToProject(relative, content).getVirtualFile();
        } else {
            com.intellij.openapi.vfs.VirtualFile target = existing;
            com.intellij.openapi.application.WriteAction.runAndWait(() -> {
                try {
                    com.intellij.openapi.vfs.VfsUtil.saveText(target, content);
                } catch (java.io.IOException e) {
                    throw new RuntimeException(e);
                }
            });
            PsiDocumentManager.getInstance(getProject()).commitAllDocuments();
        }
        myFixture.configureFromExistingVirtualFile(existing);
        myFixture.getEditor().getCaretModel().moveToOffset(caret);
        PsiElement element = myFixture.getFile().findElementAt(caret);
        XmlAttributeValue value = com.intellij.psi.util.PsiTreeUtil.getParentOfType(element, XmlAttributeValue.class);
        if (value == null) return null;
        int inValue = caret - value.getTextRange().getStartOffset();
        for (PsiReference reference : value.getReferences()) {
            if (reference instanceof ModelAttributeReference ours && ours.getRangeInElement().containsOffset(inValue)) return ours;
        }
        return null;
    }

    private static List<String> targets(ModelAttributeReference reference) {
        return Arrays.stream(reference.multiResolve(false))
                .map(ResolveResult::getElement)
                .map(e -> {
                    PsiElement anchor = ((ModelAttributeTarget) e).getAnchor();
                    PsiClass owner = com.intellij.psi.util.PsiTreeUtil.getParentOfType(anchor, PsiClass.class, false);
                    return owner.getName() + ":" + anchor.getText();
                })
                .toList();
    }

    public void testOnlyTheControllerRenderingThisTemplate() {
        ModelAttributeReference reference = referenceAt("finance/clearance",
                "<tr th:each=\"request : ${enrollment<caret>Queue}\"></tr>");
        assertNotNull(reference);
        assertEquals(List.of("FinanceController:\"enrollmentQueue\""), targets(reference));
    }

    public void testAllControllersWhenNoneRendersThisTemplate() {
        ModelAttributeReference reference = referenceAt("shared/queue",
                "<tr th:each=\"r : ${enrollment<caret>Queue}\"></tr>");
        assertNotNull(reference);
        List<String> targets = targets(reference);
        assertEquals(targets.toString(), 3, targets.size());
        assertTrue(targets.toString(), targets.contains("FinanceController:\"enrollmentQueue\""));
        assertTrue(targets.toString(), targets.contains("RecordsController:\"enrollmentQueue\""));
    }

    public void testModelAttributeMethod() {
        ModelAttributeReference reference = referenceAt("finance/clearance",
                "<p th:text=\"${current<caret>Campus}\"></p>");
        assertNotNull(reference);
        PsiElement target = ((ModelAttributeTarget) reference.multiResolve(false)[0].getElement()).getAnchor();
        assertInstanceOf(target, PsiMethod.class);
        assertEquals("currentCampus", ((PsiMethod) target).getName());
    }

    /** What IntelliJ's "Choose Declaration" list shows for each entry. */
    public void testChooserShowsControllerMethodAndLine() {
        ModelAttributeReference reference = referenceAt("shared/queue",
                "<tr th:each=\"r : ${enrollment<caret>Queue}\"></tr>");
        List<String> rows = Arrays.stream(reference.multiResolve(false))
                .map(r -> com.intellij.codeInsight.navigation.UtilKt.targetPresentation(r.getElement()))
                .map(p -> p.getPresentableText() + " | " + p.getContainerText())
                .toList();
        assertTrue(rows.toString(), rows.contains("FinanceController.populateClearanceModel() | FinanceController.java:21"));
        assertTrue(rows.toString(), rows.stream().filter(r -> r.startsWith("RecordsController.index() | RecordsController.java:")).count() == 2);
    }

    public void testInsideConditionalAndUrl() {
        assertNotNull(referenceAt("finance/clearance",
                "<p th:if=\"${!#lists.isEmpty(enrollment<caret>Queue) and true}\"></p>"));
        assertNotNull(referenceAt("finance/clearance",
                "<a th:href=\"@{/x(size=${enrollment<caret>Queue.size()})}\"></a>"));
    }

    public void testLoopVariableShadowsModelAttribute() {
        // "request" is also a model attribute in RecordsController, but here it's the th:each variable.
        assertNull(referenceAt("finance/clearance",
                "<tr th:each=\"request : ${enrollmentQueue}\"><td th:text=\"${req<caret>uest.campusCode}\"></td></tr>"));
        assertNotNull(referenceAt("records/index", "<p th:text=\"${req<caret>uest.campusCode}\"></p>"));
    }

    public void testPropertiesAndUnknownNamesHaveNoReference() {
        assertNull(referenceAt("records/index", "<p th:text=\"${request.campus<caret>Code}\"></p>"));
        assertNull(referenceAt("records/index", "<p th:text=\"${nob<caret>ody}\"></p>"));
    }

    public void testRootNames() {
        assertEquals(List.of("a", "b", "c"), ExpressionNames.rootNames(
                "${a.x != null and #lists.size(b) > 1.5 ? 'text c' : c}").stream().map(ExpressionNames.Name::name).toList());
        assertEquals(List.of("user"), ExpressionNames.rootNames("@{/u(id=${user.id})}").stream().map(ExpressionNames.Name::name).toList());
    }
}
