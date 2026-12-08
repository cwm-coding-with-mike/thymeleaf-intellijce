package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.codeInsight.completion.*;
import com.intellij.codeInsight.lookup.LookupElementBuilder;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.patterns.PlatformPatterns;
import com.intellij.patterns.XmlPatterns;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.psi.xml.XmlTag;
import com.intellij.util.ProcessingContext;
import com.mdrsolutions.thymeleaf.thymeleafsupport.thymeleaf.expression.ThymeleafExpressionCompletionContributor;
import org.jetbrains.annotations.NotNull;

import java.util.Set;

/**
 * Completes {@code name="..."} on form controls with what the form's controller accepts:
 * the {@code @RequestParam} names of the {@code th:action} handler and the properties of the form object
 * (the nearest {@code th:object}, or the handler's form object parameter).
 */
public class FormFieldNameCompletionContributor extends CompletionContributor {

    private static final int PROPERTY_DEPTH = 3;

    public FormFieldNameCompletionContributor() {
        extend(CompletionType.BASIC,
                PlatformPatterns.psiElement().inside(XmlPatterns.xmlAttributeValue()
                        .withParent(XmlPatterns.xmlAttribute().withName("name")
                                .withParent(XmlPatterns.xmlTag().withLocalName("input", "select", "textarea", "button")))),
                new CompletionProvider<>() {
                    @Override
                    protected void addCompletions(@NotNull CompletionParameters parameters,
                                                  @NotNull ProcessingContext context,
                                                  @NotNull CompletionResultSet result) {
                        Project project = parameters.getPosition().getProject();
                        if (DumbService.isDumb(project)) return;
                        XmlTag tag = PsiTreeUtil.getParentOfType(parameters.getPosition(), XmlTag.class);
                        if (tag == null || FormBindingUtil.enclosingForm(tag) == null) return;

                        Set<String> added = new java.util.HashSet<>();
                        PsiMethod handler = FormBindingUtil.formHandler(tag, project);
                        if (handler != null) {
                            String owner = handler.getContainingClass() == null ? "" : handler.getContainingClass().getName() + ".";
                            for (String name : FormBindingUtil.requestParamNames(handler)) {
                                if (added.add(name)) result.addElement(LookupElementBuilder.create(name)
                                        .withTypeText("@RequestParam " + owner + handler.getName() + "()", true)
                                        .bold());
                            }
                        }

                        PsiClass formObject = FormBindingUtil.selectionClass(tag, project);
                        if (formObject != null) {
                            Set<String> properties = ThymeleafExpressionCompletionContributor
                                    .propertyChains(formObject, "", PROPERTY_DEPTH);
                            for (String property : properties) {
                                if (added.add(property)) result.addElement(LookupElementBuilder.create(property)
                                        .withTypeText(formObject.getName(), true));
                            }
                        }
                    }
                });
    }
}
