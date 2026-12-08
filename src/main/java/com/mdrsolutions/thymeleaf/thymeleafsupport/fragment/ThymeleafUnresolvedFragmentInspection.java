package com.mdrsolutions.thymeleaf.thymeleafsupport.fragment;

import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.PsiReference;
import com.intellij.psi.XmlElementVisitor;
import com.intellij.psi.xml.XmlAttributeValue;
import org.jetbrains.annotations.NotNull;

/** Warns about fragment expressions whose template or fragment can't be found. */
public class ThymeleafUnresolvedFragmentInspection extends LocalInspectionTool {

    @Override
    public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
        return new XmlElementVisitor() {
            @Override
            public void visitXmlAttributeValue(@NotNull XmlAttributeValue value) {
                for (PsiReference reference : value.getReferences()) {
                    if (reference instanceof FragmentReferenceContributor.TemplateReference template) {
                        if (template.resolve() == null) {
                            holder.registerProblem(value, reference.getRangeInElement(),
                                    "Cannot find template '" + template.getTemplate() + "'");
                        }
                    } else if (reference instanceof FragmentReferenceContributor.FragmentReference fragment) {
                        // only report the fragment when its template was found
                        if (fragment.targetFile() != null && fragment.resolve() == null) {
                            String where = FragmentExpression.isCurrentTemplate(fragment.getTemplate())
                                    ? "this template" : "'" + fragment.getTemplate() + "'";
                            holder.registerProblem(value, reference.getRangeInElement(),
                                    "Cannot find fragment '" + fragment.getFragment() + "' in " + where);
                        }
                    }
                }
            }
        };
    }
}
