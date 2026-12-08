package com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes;

import com.intellij.icons.AllIcons;
import com.intellij.ide.util.PsiNavigationSupport;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.impl.FakePsiElement;
import com.intellij.psi.xml.XmlAttribute;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionNames.LocalVariable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.util.Objects;

/** Go to Declaration target for a {@code th:each} / {@code th:with} variable: lands on the variable's name. */
public final class LocalVariableTarget extends FakePsiElement {
    private final LocalVariable local;

    LocalVariableTarget(@NotNull LocalVariable local) {
        this.local = local;
    }

    public @NotNull LocalVariable getLocal() {
        return local;
    }

    /** Offset of the variable name in the file (the start of the declaration for an implicit {@code xStat}). */
    public int getNameOffset() {
        int start = local.declaration().getValueTextRange().getStartOffset();
        return local.nameRange() == null ? start : start + local.nameRange().getStartOffset();
    }

    @Override
    public PsiElement getParent() {
        return local.declaration();
    }

    @Override
    public @Nullable PsiFile getContainingFile() {
        return local.declaration().getContainingFile();
    }

    @Override
    public String getName() {
        return local.name();
    }

    @Override
    public @NotNull String getPresentableText() {
        return local.name();
    }

    @Override
    public @Nullable String getLocationString() {
        return local.declaration().getParent() instanceof XmlAttribute attribute ? attribute.getName() : null;
    }

    @Override
    public @Nullable Icon getIcon(boolean open) {
        return AllIcons.Nodes.Variable;
    }

    @Override
    public int getTextOffset() {
        return getNameOffset();
    }

    @Override
    public boolean isValid() {
        return local.declaration().isValid();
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
        PsiNavigationSupport.getInstance().createNavigatable(getProject(), virtualFile, getNameOffset()).navigate(requestFocus);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof LocalVariableTarget other && other.local.declaration().equals(local.declaration())
                && other.local.name().equals(local.name());
    }

    @Override
    public int hashCode() {
        return Objects.hash(local.declaration(), local.name());
    }
}
