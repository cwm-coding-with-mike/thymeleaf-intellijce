package com.mdrsolutions.thymeleaf.thymeleafsupport.fragment;

import com.intellij.codeInspection.InspectionManager;
import com.intellij.codeInspection.LocalInspectionTool;
import com.intellij.codeInspection.ProblemDescriptor;
import com.intellij.codeInspection.ProblemHighlightType;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.xml.XmlAttribute;
import com.intellij.psi.xml.XmlFile;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Warns when a template declares the same {@code th:fragment} name more than once. */
public class ThymeleafDuplicateFragmentInspection extends LocalInspectionTool {

    @Override
    public ProblemDescriptor @NotNull [] checkFile(@NotNull PsiFile file, @NotNull InspectionManager manager, boolean isOnTheFly) {
        if (!(file instanceof XmlFile xmlFile)) return ProblemDescriptor.EMPTY_ARRAY;

        Set<String> seen = new HashSet<>();
        List<ProblemDescriptor> problems = new ArrayList<>();
        for (FragmentIndex.Fragment fragment : FragmentIndex.fragments(xmlFile)) {
            if (seen.add(fragment.name())) continue;
            PsiElement target = fragment.tag();
            for (String attributeName : FragmentIndex.FRAGMENT_ATTRIBUTES) {
                XmlAttribute attribute = fragment.tag().getAttribute(attributeName);
                if (attribute != null && attribute.getValueElement() != null) {
                    target = attribute.getValueElement();
                    break;
                }
            }
            problems.add(manager.createProblemDescriptor(target,
                    "Fragment '" + fragment.name() + "' is already declared in this template",
                    isOnTheFly, null, ProblemHighlightType.GENERIC_ERROR_OR_WARNING));
        }
        return problems.toArray(ProblemDescriptor.EMPTY_ARRAY);
    }
}
