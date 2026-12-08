package com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes;

import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * One place in a controller that puts {@code name} into the model: the name argument of
 * {@code model.addAttribute("name", ...)}, a single-argument {@code addAttribute(value)} call,
 * or a {@code @ModelAttribute} method or parameter.
 *
 * @param target    where Go to Declaration lands
 * @param method    the controller method containing it
 * @param viewNames views rendered with this model: the method's own {@code return "view"} values, plus those
 *                  of same-class methods that call it (for {@code populateXModel(model)} helpers)
 * @param type      the value's type with generics, e.g. {@code List<EnrollmentRequest>} (null if unknown)
 */
public record ModelAttributeSource(@NotNull String name,
                                   @NotNull PsiElement target,
                                   @NotNull PsiMethod method,
                                   @NotNull Set<String> viewNames,
                                   @Nullable PsiType type) {
}
