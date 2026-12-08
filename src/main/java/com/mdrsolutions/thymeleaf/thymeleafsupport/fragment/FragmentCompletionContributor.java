package com.mdrsolutions.thymeleaf.thymeleafsupport.fragment;

import com.intellij.codeInsight.completion.*;
import com.intellij.codeInsight.lookup.LookupElementBuilder;
import com.intellij.icons.AllIcons;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectUtil;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.patterns.PlatformPatterns;
import com.intellij.patterns.XmlPatterns;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.xml.XmlAttributeValue;
import com.intellij.psi.xml.XmlFile;
import com.intellij.util.ProcessingContext;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;

/**
 * Completes template names and fragment names in fragment expressions:
 * {@code th:insert="~{fragments/header :: siteHeader}"}, {@code th:replace="fragments/footer :: footer"},
 * {@code th:insert="~{:: localFragment}"}, {@code layout:decorate="~{layouts/main}"}.
 */
public class FragmentCompletionContributor extends CompletionContributor {

    public static final String[] FRAGMENT_REFERENCE_ATTRIBUTES = {
            "th:insert", "th:replace", "th:include",
            "data-th-insert", "data-th-replace", "data-th-include",
            "layout:decorate", "layout:insert", "layout:replace",
            "data-layout-decorate", "data-layout-insert", "data-layout-replace"
    };

    public FragmentCompletionContributor() {
        extend(CompletionType.BASIC,
                PlatformPatterns.psiElement().withParent(XmlPatterns.xmlAttributeValue()
                        .withParent(XmlPatterns.xmlAttribute().withName(FRAGMENT_REFERENCE_ATTRIBUTES))),
                new CompletionProvider<>() {
                    @Override
                    protected void addCompletions(@NotNull CompletionParameters parameters,
                                                  @NotNull ProcessingContext context,
                                                  @NotNull CompletionResultSet result) {
                        complete(parameters, result);
                    }
                });
    }

    private static void complete(CompletionParameters parameters, CompletionResultSet result) {
        PsiElement position = parameters.getPosition();
        if (!(position.getParent() instanceof XmlAttributeValue value)) return;
        Project project = position.getProject();

        int caret = parameters.getOffset() - value.getValueTextRange().getStartOffset();
        String valueText = value.getValue();
        if (caret < 0 || caret > valueText.length()) return;

        FragmentExpression.Context ctx = FragmentExpression.contextBeforeCaret(valueText.substring(0, caret));
        if (ctx == null) return;

        if (ctx.fragmentPrefix() != null) {
            completeFragmentNames(project, parameters.getOriginalFile(), ctx, result);
        } else {
            completeTemplates(project, ctx, result);
        }
        result.stopHere();
    }

    /** After "::": fragments declared in the referenced template (or in this file). */
    private static void completeFragmentNames(Project project, PsiFile currentFile,
                                              FragmentExpression.Context ctx, CompletionResultSet result) {
        List<FragmentIndex.Fragment> fragments;
        String origin;
        if (FragmentExpression.isCurrentTemplate(ctx.template())) {
            fragments = currentFile instanceof XmlFile xml ? FragmentIndex.fragments(xml) : List.of();
            origin = currentFile.getName();
        } else {
            VirtualFile template = FragmentIndex.findTemplate(project, ctx.template());
            if (template == null) return;
            fragments = FragmentIndex.fragments(project, template);
            origin = displayPath(project, template);
        }

        CompletionResultSet fragmentResult = result.withPrefixMatcher(ctx.fragmentPrefix());
        for (FragmentIndex.Fragment fragment : fragments) {
            fragmentResult.addElement(LookupElementBuilder.create(fragment.name())
                    .withPresentableText(fragment.signature())
                    .withTypeText(origin, true)
                    .withIcon(AllIcons.Nodes.Tag));
        }
    }

    /** Before "::": "template" and "template :: fragment" for every template in the project. */
    private static void completeTemplates(Project project, FragmentExpression.Context ctx, CompletionResultSet result) {
        String typed = ctx.template();
        String slash = typed.startsWith("/") ? "/" : "";
        CompletionResultSet templateResult = result.withPrefixMatcher(typed);

        for (Map.Entry<String, VirtualFile> entry : FragmentIndex.templates(project).entrySet()) {
            String template = slash + entry.getKey();
            String path = displayPath(project, entry.getValue());
            templateResult.addElement(item(template, ctx.wrapped(), path, "template"));
            for (FragmentIndex.Fragment fragment : FragmentIndex.fragments(project, entry.getValue())) {
                templateResult.addElement(item(template + " :: " + fragment.name(), ctx.wrapped(), path, fragment.signature()));
            }
        }
    }

    /** Inside {@code ~{...}} inserts the bare expression; otherwise wraps it as {@code ~{...}}. */
    private static LookupElementBuilder item(String expression, boolean wrapped, String path, String tail) {
        LookupElementBuilder builder = wrapped
                ? LookupElementBuilder.create(expression)
                : LookupElementBuilder.create("~{" + expression + "}").withLookupString(expression);
        return builder
                .withPresentableText(expression)
                .withTailText("  " + tail, true)
                .withTypeText(path, true)
                .withIcon(AllIcons.FileTypes.Html);
    }

    private static String displayPath(Project project, VirtualFile file) {
        VirtualFile base = ProjectUtil.guessProjectDir(project);
        String relative = base == null ? null : VfsUtilCore.getRelativePath(file, base, '/');
        return relative != null ? relative : file.getName();
    }
}
