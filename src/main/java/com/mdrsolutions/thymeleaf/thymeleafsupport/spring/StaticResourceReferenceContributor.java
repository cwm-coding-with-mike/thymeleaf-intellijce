package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.patterns.XmlPatterns;
import com.intellij.psi.*;
import com.intellij.psi.impl.source.resolve.reference.impl.providers.FileReferenceSet;
import com.intellij.psi.xml.XmlAttributeValue;
import com.intellij.util.ProcessingContext;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Cmd/Ctrl + Click on local static resources in {@code @{...}}: {@code th:href="@{/css/app.css}"},
 * {@code th:src="@{/js/app.js}"}. Each path segment is its own reference (folder, then file), with completion.
 * URLs handled by a controller are left to {@link ControllerUrlReferenceContributor}. All references are soft.
 */
public class StaticResourceReferenceContributor extends PsiReferenceContributor {

    static final String[] ATTRIBUTES = {"th:href", "th:src", "data-th-href", "data-th-src"};

    @Override
    public void registerReferenceProviders(@NotNull PsiReferenceRegistrar registrar) {
        PsiReferenceProvider provider = new PsiReferenceProvider() {
            @Override
            public PsiReference @NotNull [] getReferencesByElement(@NotNull PsiElement element,
                                                                   @NotNull ProcessingContext context) {
                if (!(element instanceof XmlAttributeValue value)) return PsiReference.EMPTY_ARRAY;
                Project project = element.getProject();
                if (DumbService.isDumb(project)) return PsiReference.EMPTY_ARRAY;
                StaticResourceIndex.Config config = StaticResourceIndex.config(project);
                if (config.roots().isEmpty()) return PsiReference.EMPTY_ARRAY;

                String text = value.getValue();
                int valueStart = value.getValueTextRange().getStartOffset() - value.getTextRange().getStartOffset();
                List<PsiReference> references = new ArrayList<>();
                for (TextRange range : ControllerUrlReferenceContributor.urlPaths(text)) {
                    String path = range.substring(text);
                    if (path.contains("{") || path.contains("$") || path.contains("__")) continue;   // dynamic
                    if (!ControllerUrlUtil.findMappings(project, path, "GET").isEmpty()) continue;      // a controller URL
                    String relative = StaticResourceIndex.relativePath(config, path);
                    if (relative == null || relative.isEmpty()) continue;
                    int start = valueStart + range.getStartOffset() + (path.length() - relative.length());
                    StaticFileReferenceSet set = new StaticFileReferenceSet(relative, value, start, this, config.roots());
                    references.addAll(List.of(set.getAllReferences()));
                }
                return references.toArray(PsiReference.EMPTY_ARRAY);
            }
        };
        for (String attribute : ATTRIBUTES) {
            registrar.registerReferenceProvider(
                    XmlPatterns.xmlAttributeValue().withParent(XmlPatterns.xmlAttribute().withName(attribute)), provider);
        }
    }

    /** File references relative to the static folders instead of the template's own folder. */
    private static final class StaticFileReferenceSet extends FileReferenceSet {
        private final List<VirtualFile> roots;

        StaticFileReferenceSet(String path, PsiElement element, int start, PsiReferenceProvider provider, List<VirtualFile> roots) {
            super(path, element, start, provider, true);
            this.roots = roots;
        }

        @Override
        public @NotNull Collection<PsiFileSystemItem> computeDefaultContexts() {
            PsiManager manager = getElement().getManager();
            List<PsiFileSystemItem> contexts = new ArrayList<>();
            for (VirtualFile root : roots) {
                if (!root.isValid()) continue;
                PsiDirectory directory = manager.findDirectory(root);
                if (directory != null) contexts.add(directory);
            }
            return contexts;
        }

        @Override
        public boolean isAbsolutePathReference() {
            return false;
        }

        @Override
        public boolean isSoft() {
            return true;
        }
    }
}
