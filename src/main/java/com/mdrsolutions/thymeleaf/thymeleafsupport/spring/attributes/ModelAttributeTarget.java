package com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes;

import com.intellij.icons.AllIcons;
import com.intellij.ide.util.PsiNavigationSupport;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.*;
import com.intellij.psi.impl.FakePsiElement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.util.Objects;

/**
 * A Go to Declaration target for a model attribute source. In IntelliJ's "Choose Declaration" list it reads
 * {@code FinanceController.populateClearanceModel()} with {@code FinanceController.java:351} beside it, instead of
 * the bare {@code "enrollmentQueue"} literal, and it navigates to the exact line.
 */
public final class ModelAttributeTarget extends FakePsiElement {
    private final ModelAttributeSource source;

    ModelAttributeTarget(@NotNull ModelAttributeSource source) {
        this.source = source;
    }

    public @NotNull ModelAttributeSource getSource() {
        return source;
    }

    /** The real element: the name literal, the {@code addAttribute} call, or the {@code @ModelAttribute} method/parameter. */
    public @NotNull PsiElement getAnchor() {
        return source.target();
    }

    @Override
    public PsiElement getParent() {
        return source.target();
    }

    @Override
    public @Nullable PsiFile getContainingFile() {
        return source.target().getContainingFile();
    }

    @Override
    public @NotNull String getPresentableText() {
        PsiMethod method = source.method();
        PsiClass owner = method.getContainingClass();
        return (owner == null ? "" : owner.getName() + ".") + method.getName() + "()";
    }

    @Override
    public @Nullable String getLocationString() {
        PsiFile file = getContainingFile();
        if (file == null) return null;
        Document document = PsiDocumentManager.getInstance(getProject()).getDocument(file);
        int offset = source.target().getTextOffset();
        if (document == null || offset < 0 || offset > document.getTextLength()) return file.getName();
        return file.getName() + ":" + (document.getLineNumber(offset) + 1);
    }

    @Override
    public @Nullable Icon getIcon(boolean open) {
        return AllIcons.Nodes.Method;
    }

    @Override
    public String getName() {
        return source.name();
    }

    @Override
    public @Nullable TextRange getTextRange() {
        return source.target().getTextRange();
    }

    @Override
    public int getTextOffset() {
        return source.target().getTextOffset();
    }

    @Override
    public boolean isValid() {
        return source.target().isValid();
    }

    @Override
    public boolean canNavigate() {
        return isValid();
    }

    @Override
    public boolean canNavigateToSource() {
        return canNavigate();
    }

    @Override
    public void navigate(boolean requestFocus) {
        PsiFile file = getContainingFile();
        VirtualFile virtualFile = file == null ? null : file.getVirtualFile();
        if (virtualFile == null) return;
        PsiNavigationSupport.getInstance()
                .createNavigatable(getProject(), virtualFile, source.target().getTextOffset())
                .navigate(requestFocus);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ModelAttributeTarget other && other.source.target().equals(source.target());
    }

    @Override
    public int hashCode() {
        return Objects.hash(source.target());
    }
}
