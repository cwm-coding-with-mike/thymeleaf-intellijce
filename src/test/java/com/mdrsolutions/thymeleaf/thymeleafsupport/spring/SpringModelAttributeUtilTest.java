package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiElementFactory;
import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ModelAttributeInfo;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.SpringModelAttributeUtil;

import java.util.List;
import java.util.stream.Collectors;

public class SpringModelAttributeUtilTest extends ThymeleafTestCase {

    private PsiClass controller;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addClass("package app; public class User { private String name; private Address address; }");
        myFixture.addClass("package app; public class Address { private String city; }");
        myFixture.addClass("package app; public class Order { private int total; }");
        controller = myFixture.addClass("""
                package app;
                import org.springframework.stereotype.Controller;
                import org.springframework.ui.Model;
                import org.springframework.web.bind.annotation.*;

                @Controller
                public class HomeController {
                    @ModelAttribute public User currentUser() { return new User(); }
                    @ModelAttribute("account") public User account() { return new User(); }
                    @ModelAttribute(name = "shopper") public User shopper() { return new User(); }

                    @GetMapping("/") public String home(Model model, @ModelAttribute Order order) {
                        model.addAttribute("owner", new User());
                        model.addAttribute(new Address());
                        return "home";
                    }

                    @GetMapping("/other") public String other(Model m) {
                        m.addAttribute("owner", new User());
                        return "other";
                    }
                }
                """);
    }

    private List<String> names() {
        return SpringModelAttributeUtil.getModelAttributes(getProject()).stream()
                .map(info -> info.name)
                .sorted()
                .collect(Collectors.toList());
    }

    public void testNamesFollowSpringConventions() {
        assertEquals(List.of("account", "address", "order", "owner", "shopper", "user"), names());
    }

    public void testNoBlankNames() {
        for (ModelAttributeInfo info : SpringModelAttributeUtil.getModelAttributes(getProject())) {
            assertFalse(info.name.isBlank());
        }
    }

    public void testAddAttributeIsReportedOnceAndMergesViews() {
        List<ModelAttributeInfo> owners = SpringModelAttributeUtil.getModelAttributes(getProject()).stream()
                .filter(info -> info.name.equals("owner"))
                .collect(Collectors.toList());
        assertEquals(1, owners.size());
        assertEquals("app.User", owners.get(0).psiClass.getQualifiedName());
        assertTrue(owners.get(0).viewNames.containsAll(List.of("home", "other")));
    }

    public void testResultIsCachedUntilJavaChanges() {
        List<ModelAttributeInfo> first = SpringModelAttributeUtil.getModelAttributes(getProject());
        assertSame(first, SpringModelAttributeUtil.getModelAttributes(getProject()));

        WriteCommandAction.runWriteCommandAction(getProject(), () -> {
            PsiElementFactory factory = PsiElementFactory.getInstance(getProject());
            controller.add(factory.createMethodFromText(
                    "@org.springframework.web.bind.annotation.ModelAttribute(\"latest\") public app.Order latest() { return null; }",
                    controller));
        });

        assertTrue(names().contains("latest"));
    }
}
