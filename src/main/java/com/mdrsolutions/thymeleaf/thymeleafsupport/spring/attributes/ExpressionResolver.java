package com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes;

import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.*;
import com.intellij.psi.util.InheritanceUtil;
import com.intellij.psi.util.PropertyUtilBase;
import com.intellij.psi.util.PsiUtil;
import com.intellij.psi.util.TypeConversionUtil;
import com.intellij.psi.xml.XmlAttribute;
import com.intellij.psi.xml.XmlAttributeValue;
import com.intellij.psi.xml.XmlTag;
import com.mdrsolutions.thymeleaf.thymeleafsupport.fragment.FragmentIndex;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.FormBindingUtil;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionNames.Chain;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionNames.ChainKind;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionNames.LocalVariable;
import com.mdrsolutions.thymeleaf.thymeleafsupport.spring.attributes.ExpressionNames.Segment;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Works out what each name in a Thymeleaf expression refers to: a model attribute, a local variable
 * ({@code th:each} / {@code th:with}) or a property / method of the previous name's Java type.
 * Shared by navigation (Cmd/Ctrl + Click) and highlighting, so both always agree.
 */
public final class ExpressionResolver {

    public enum Kind {MODEL_ATTRIBUTE, LOCAL_VARIABLE, PROPERTY}

    /**
     * A recognised name. {@code range} is relative to the attribute value text. For properties, {@code chain} and
     * {@code index} locate the segment; for local variables, {@code local} is the declaration.
     */
    public record Item(@NotNull Kind kind, @NotNull TextRange range, @NotNull String name,
                       @NotNull Chain chain, int index, @Nullable LocalVariable local) {
    }

    /** A resolved property or method and its (generic-substituted) type. */
    public record Member(@NotNull PsiElement element, @Nullable PsiType type) {
    }

    private static final int MAX_DEPTH = 8;

    private ExpressionResolver() {
    }

    /**
     * The names in {@code value} the plugin recognises, in text order. Chains whose root is unknown are skipped
     * entirely. Property items are not checked here: use {@link #resolveProperty} to see whether they resolve.
     */
    public static @NotNull List<Item> items(@NotNull XmlAttributeValue value) {
        List<Item> items = new ArrayList<>();
        String text = value.getValue();
        if (!text.contains("${") && !text.contains("*{")) return items;
        if (!(value.getParent() instanceof XmlAttribute attribute)) return items;
        XmlTag tag = attribute.getParent();
        if (tag == null) return items;
        Project project = value.getProject();

        Map<String, LocalVariable> scope = null;
        Boolean hasSelection = null;
        for (Chain chain : ExpressionNames.chains(text)) {
            ProgressManager.checkCanceled();
            List<Segment> segments = chain.segments();
            int firstProperty;
            if (chain.kind() == ChainKind.VARIABLE) {
                Segment root = segments.get(0);
                if (scope == null) scope = ExpressionNames.scope(tag, attribute);
                LocalVariable local = scope.get(root.name());
                if (local != null) {
                    items.add(new Item(Kind.LOCAL_VARIABLE, root.range(), root.name(), chain, 0, local));
                } else if (SpringModelAttributeUtil.isModelAttribute(project, root.name())) {
                    items.add(new Item(Kind.MODEL_ATTRIBUTE, root.range(), root.name(), chain, 0, null));
                } else {
                    continue;
                }
                firstProperty = 1;
            } else if (chain.kind() == ChainKind.SELECTION) {
                if (hasSelection == null) hasSelection = FormBindingUtil.selectionClass(tag, project) != null;
                if (!hasSelection) continue;
                firstProperty = 0;
            } else {
                continue;
            }
            for (int i = firstProperty; i < segments.size(); i++) {
                Segment segment = segments.get(i);
                items.add(new Item(Kind.PROPERTY, segment.range(), segment.name(), chain, i, null));
            }
        }
        return items;
    }

    /**
     * Places that add {@code name} to the model. If some of them render the template containing {@code context},
     * only those; otherwise all.
     */
    public static @NotNull List<ModelAttributeSource> rankedSources(@NotNull PsiElement context, @NotNull String name) {
        List<ModelAttributeSource> sources = SpringModelAttributeUtil.getSources(context.getProject(), name);
        String template = templateName(context);
        if (template == null) return sources;
        List<ModelAttributeSource> rendering = new ArrayList<>();
        for (ModelAttributeSource source : sources) {
            if (source.viewNames().contains(template)) rendering.add(source);
        }
        return rendering.isEmpty() ? sources : rendering;
    }

    private static @Nullable String templateName(PsiElement context) {
        PsiFile file = context.getContainingFile();
        if (file == null) return null;
        VirtualFile virtualFile = file.getOriginalFile().getVirtualFile();
        return FragmentIndex.templateName(context.getProject(), virtualFile);
    }

    /** The property or method that segment {@code index} of {@code chain} refers to, or null. */
    public static @Nullable Member resolveProperty(@NotNull XmlAttributeValue value, @NotNull Chain chain, int index) {
        if (!(value.getParent() instanceof XmlAttribute attribute) || attribute.getParent() == null) return null;
        return resolveSegment(value, attribute.getParent(), attribute, chain, index, 0);
    }

    /** The type of {@code chain} up to and including segment {@code index}. */
    private static @Nullable PsiType typeOf(PsiElement context, XmlTag tag, @Nullable XmlAttribute from,
                                           Chain chain, int index, int depth) {
        if (depth > MAX_DEPTH) return null;
        Segment segment = chain.segments().get(index);
        PsiType type;
        if (index == 0 && chain.kind() == ChainKind.VARIABLE) {
            type = rootType(context, tag, from, segment.name(), depth);
        } else {
            Member member = resolveSegment(context, tag, from, chain, index, depth);
            type = member == null ? null : member.type();
        }
        if (type != null && segment.indexed()) type = indexedType(type);
        return type;
    }

    private static @Nullable Member resolveSegment(PsiElement context, XmlTag tag, @Nullable XmlAttribute from,
                                                   Chain chain, int index, int depth) {
        if (depth > MAX_DEPTH) return null;
        PsiType owner;
        if (index == 0) {
            if (chain.kind() != ChainKind.SELECTION) return null;
            PsiClass selection = FormBindingUtil.selectionClass(tag, context.getProject());
            if (selection == null) return null;
            owner = JavaPsiFacade.getElementFactory(context.getProject()).createType(selection);
        } else {
            owner = typeOf(context, tag, from, chain, index - 1, depth + 1);
        }
        return owner == null ? null : member(owner, chain.segments().get(index));
    }

    private static @Nullable PsiType rootType(PsiElement context, XmlTag tag, @Nullable XmlAttribute from,
                                              String name, int depth) {
        LocalVariable local = ExpressionNames.scope(tag, from).get(name);
        if (local != null) return localType(context, local, depth + 1);
        for (ModelAttributeSource source : rankedSources(context, name)) {
            if (source.type() != null) return source.type();
        }
        return null;
    }

    /** The type of a {@code th:each} iteration variable (element type) or {@code th:with} variable. */
    private static @Nullable PsiType localType(PsiElement context, LocalVariable local, int depth) {
        if (local.kind() == ExpressionNames.LocalKind.STATUS || depth > MAX_DEPTH) return null;
        XmlAttributeValue declaration = local.declaration();
        if (!(declaration.getParent() instanceof XmlAttribute attribute) || attribute.getParent() == null) return null;
        List<Chain> chains = ExpressionNames.chains(local.expression());
        if (chains.isEmpty()) return null;
        Chain chain = chains.get(0);
        if (chain.kind() == ChainKind.OTHER) return null;
        PsiType type = typeOf(context, attribute.getParent(), attribute, chain, chain.segments().size() - 1, depth + 1);
        if (type == null) return null;
        return local.kind() == ExpressionNames.LocalKind.ITERATION ? iterationType(type, context.getProject()) : type;
    }

    /** Finds {@code segment} on {@code owner}: a method for calls; otherwise a record component, field or getter. */
    static @Nullable Member member(@NotNull PsiType owner, @NotNull Segment segment) {
        if (!(owner instanceof PsiClassType classType)) return null;
        PsiClassType.ClassResolveResult resolved = classType.resolveGenerics();
        PsiClass psiClass = resolved.getElement();
        if (psiClass == null) return null;
        PsiSubstitutor substitutor = resolved.getSubstitutor();
        String name = segment.name();

        if (segment.call()) {
            PsiMethod[] methods = psiClass.findMethodsByName(name, true);
            return methods.length == 0 ? null : new Member(methods[0], substitute(methods[0], psiClass, substitutor, methods[0].getReturnType()));
        }
        for (PsiRecordComponent component : psiClass.getRecordComponents()) {
            if (name.equals(component.getName())) {
                return new Member(component, substitutor.substitute(component.getType()));
            }
        }
        PsiField field = psiClass.findFieldByName(name, true);
        if (field != null && !field.hasModifierProperty(PsiModifier.STATIC)) {
            return new Member(field, substitute(field, psiClass, substitutor, field.getType()));
        }
        PsiMethod getter = PropertyUtilBase.findPropertyGetter(psiClass, name, false, true);
        if (getter != null) return new Member(getter, substitute(getter, psiClass, substitutor, getter.getReturnType()));
        return null;
    }

    private static @Nullable PsiType substitute(PsiMember member, PsiClass owner, PsiSubstitutor ownerSubstitutor,
                                                @Nullable PsiType type) {
        if (type == null) return null;
        PsiClass declaring = member.getContainingClass();
        PsiSubstitutor substitutor = ownerSubstitutor;
        if (declaring != null && declaring != owner && owner.isInheritor(declaring, true)) {
            substitutor = TypeConversionUtil.getSuperClassSubstitutor(declaring, owner, ownerSubstitutor);
        }
        return substitutor.substitute(type);
    }

    /** Element type for {@code th:each}: array component, Iterable element, or Map.Entry for maps. */
    static @Nullable PsiType iterationType(@NotNull PsiType type, @NotNull Project project) {
        if (type instanceof PsiArrayType array) return array.getComponentType();
        if (!(type instanceof PsiClassType)) return null;
        if (InheritanceUtil.isInheritor(type, "java.util.Map")) {
            PsiType key = PsiUtil.substituteTypeParameter(type, "java.util.Map", 0, false);
            PsiType val = PsiUtil.substituteTypeParameter(type, "java.util.Map", 1, false);
            PsiClass entry = JavaPsiFacade.getInstance(project).findClass("java.util.Map.Entry", type.getResolveScope() == null
                    ? com.intellij.psi.search.GlobalSearchScope.allScope(project) : type.getResolveScope());
            if (entry == null || key == null || val == null) return null;
            return JavaPsiFacade.getElementFactory(project).createType(entry, key, val);
        }
        PsiType element = PsiUtil.extractIterableTypeParameter(type, false);
        return element != null ? element : type;   // Thymeleaf iterates a single object as a one-element list
    }

    /** Type of {@code x[i]}: array component, List element or Map value. */
    private static @Nullable PsiType indexedType(@NotNull PsiType type) {
        if (type instanceof PsiArrayType array) return array.getComponentType();
        if (InheritanceUtil.isInheritor(type, "java.util.Map")) {
            return PsiUtil.substituteTypeParameter(type, "java.util.Map", 1, false);
        }
        return PsiUtil.extractIterableTypeParameter(type, false);
    }
}
