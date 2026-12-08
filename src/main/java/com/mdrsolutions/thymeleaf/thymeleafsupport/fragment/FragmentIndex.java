package com.mdrsolutions.thymeleaf.thymeleafsupport.fragment;

import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectFileIndex;
import com.intellij.openapi.roots.ProjectRootModificationTracker;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.search.FilenameIndex;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.util.CachedValue;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.psi.xml.XmlAttribute;
import com.intellij.psi.xml.XmlFile;
import com.intellij.psi.xml.XmlTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds Thymeleaf templates in the project and the fragments ({@code th:fragment}) they declare.
 *
 * <p>Template names are resolved the way Spring Boot resolves them: relative to the template prefix
 * ({@code templates/} by default, or {@code spring.thymeleaf.prefix}), without the {@code .html} suffix,
 * so {@code src/main/resources/templates/fragments/header.html} is {@code fragments/header}.</p>
 */
public final class FragmentIndex {

    public static final List<String> FRAGMENT_ATTRIBUTES = List.of("th:fragment", "data-th-fragment");

    private static final String DEFAULT_PREFIX = "templates/";
    private static final String WEB_INF_TEMPLATES = "WEB-INF/templates/";
    private static final String SUFFIX = ".html";

    private static final Pattern PROPERTIES_PREFIX =
            Pattern.compile("(?m)^\\s*spring\\.thymeleaf\\.prefix\\s*[=:]\\s*(\\S+)");
    private static final Pattern YAML_PREFIX =
            Pattern.compile("(?ms)^\\s*thymeleaf:\\s*$.*?^\\s*prefix:\\s*['\"]?([^'\"\\s]+)");

    private static final Key<CachedValue<Map<String, VirtualFile>>> TEMPLATES_KEY =
            Key.create("thymeleaf.support.templates");
    private static final Key<CachedValue<List<Fragment>>> FILE_FRAGMENTS_KEY =
            Key.create("thymeleaf.support.fileFragments");

    /** A fragment declared with {@code th:fragment="name(params)"}. */
    public record Fragment(@NotNull String name, @NotNull String signature, @NotNull XmlTag tag) {
    }

    private FragmentIndex() {
    }

    /**
     * All templates in the project, keyed by template name (e.g. {@code fragments/header}), sorted by name.
     * Cached until files are added, removed or renamed, project roots change, or the prefix setting changes.
     */
    public static @NotNull Map<String, VirtualFile> templates(@NotNull Project project) {
        if (DumbService.isDumb(project)) return Map.of();
        return CachedValuesManager.getManager(project).getCachedValue(project, TEMPLATES_KEY, () -> {
            List<Object> dependencies = new ArrayList<>();
            dependencies.add(VirtualFileManager.VFS_STRUCTURE_MODIFICATIONS);
            dependencies.add(ProjectRootModificationTracker.getInstance(project));
            List<String> prefixes = prefixes(project, dependencies);
            return CachedValueProvider.Result.create(scanTemplates(project, prefixes), dependencies.toArray());
        }, false);
    }

    /** The template name of a file, or null if it is not a template. */
    public static @Nullable String templateName(@NotNull Project project, @Nullable VirtualFile file) {
        if (file == null) return null;
        for (Map.Entry<String, VirtualFile> entry : templates(project).entrySet()) {
            if (entry.getValue().equals(file)) return entry.getKey();
        }
        return null;
    }

    /**
     * Finds a template by name; accepts a leading "/" and an explicit ".html" suffix.
     * Falls back to any project HTML file whose path ends with the name, so templates in a custom location
     * (e.g. a prefix set in Java config) still resolve.
     */
    public static @Nullable VirtualFile findTemplate(@NotNull Project project, @NotNull String name) {
        String normalized = StringUtil.trimStart(name.trim(), "/");
        normalized = StringUtil.trimEnd(normalized, SUFFIX);
        if (normalized.isEmpty()) return null;
        VirtualFile known = templates(project).get(normalized);
        if (known != null || DumbService.isDumb(project)) return known;

        String fileName = normalized.substring(normalized.lastIndexOf('/') + 1) + SUFFIX;
        String pathSuffix = "/" + normalized + SUFFIX;
        for (VirtualFile file : FilenameIndex.getVirtualFilesByName(fileName, GlobalSearchScope.projectScope(project))) {
            if (file.getPath().endsWith(pathSuffix)) return file;
        }
        return null;
    }

    /**
     * The element a fragment selector refers to in a template: the {@code th:fragment} declaration with that
     * name, else (markup selectors) the element with that {@code id} for {@code #id}, else the first element
     * with that tag name.
     */
    public static @Nullable PsiElement findFragmentTarget(@NotNull XmlFile file, @NotNull String selector) {
        for (Fragment fragment : fragments(file)) {
            if (fragment.name().equals(selector)) {
                for (String attributeName : FRAGMENT_ATTRIBUTES) {
                    XmlAttribute attribute = fragment.tag().getAttribute(attributeName);
                    if (attribute != null && attribute.getValueElement() != null) return attribute.getValueElement();
                }
                return fragment.tag();
            }
        }
        boolean byId = selector.startsWith("#");
        String key = byId ? selector.substring(1) : selector;
        if (key.isEmpty()) return null;
        for (XmlTag tag : PsiTreeUtil.findChildrenOfType(file, XmlTag.class)) {
            if (byId ? key.equals(tag.getAttributeValue("id")) : key.equalsIgnoreCase(tag.getLocalName())) {
                return tag;
            }
        }
        return null;
    }

    /** Fragments declared in a template file, in document order. Cached until that file changes. */
    public static @NotNull List<Fragment> fragments(@NotNull Project project, @Nullable VirtualFile file) {
        if (file == null || !file.isValid()) return List.of();
        PsiFile psiFile = PsiManager.getInstance(project).findFile(file);
        return psiFile instanceof XmlFile xmlFile ? fragments(xmlFile) : List.of();
    }

    /** Fragments declared in a template, in document order. Cached until that file changes. */
    public static @NotNull List<Fragment> fragments(@NotNull XmlFile file) {
        return CachedValuesManager.getCachedValue(file, FILE_FRAGMENTS_KEY, () ->
                CachedValueProvider.Result.create(scanFragments(file), file));
    }

    /** The fragment name in a {@code th:fragment} value: {@code "header(title)"} gives {@code "header"}. */
    public static @NotNull String fragmentName(@NotNull String declaration) {
        int paren = declaration.indexOf('(');
        return (paren == -1 ? declaration : declaration.substring(0, paren)).trim();
    }

    // ------------------------------------------------------------------------------------------

    private static List<Fragment> scanFragments(XmlFile file) {
        List<Fragment> result = new ArrayList<>();
        for (XmlTag tag : PsiTreeUtil.findChildrenOfType(file, XmlTag.class)) {
            for (String attributeName : FRAGMENT_ATTRIBUTES) {
                XmlAttribute attribute = tag.getAttribute(attributeName);
                String value = attribute == null ? null : attribute.getValue();
                if (value == null) continue;
                String name = fragmentName(value);
                if (!name.isEmpty()) {
                    result.add(new Fragment(name, value.trim(), tag));
                }
            }
        }
        return List.copyOf(result);
    }

    private static Map<String, VirtualFile> scanTemplates(Project project, List<String> prefixes) {
        ProjectFileIndex fileIndex = ProjectFileIndex.getInstance(project);
        Map<String, VirtualFile> result = new TreeMap<>();
        Collection<VirtualFile> files = FilenameIndex.getAllFilesByExt(project, "html", GlobalSearchScope.projectScope(project));
        for (VirtualFile file : files) {
            ProgressManager.checkCanceled();
            String name = templateName(fileIndex, file, prefixes);
            if (name != null) {
                result.putIfAbsent(name, file);
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private static @Nullable String templateName(ProjectFileIndex fileIndex, VirtualFile file, List<String> prefixes) {
        if (fileIndex.isExcluded(file) || fileIndex.isInLibrary(file)) return null;

        VirtualFile root = fileIndex.getSourceRootForFile(file);
        if (root == null) root = fileIndex.getContentRootForFile(file);
        String relative = root == null ? null : VfsUtilCore.getRelativePath(file, root, '/');
        if (relative == null) return null;

        for (String prefix : prefixes) {
            if (relative.startsWith(prefix)) {
                return StringUtil.trimEnd(relative.substring(prefix.length()), SUFFIX);
            }
        }
        // e.g. src/main/webapp/WEB-INF/templates/home.html when webapp is a content root, not a source root
        int webInf = relative.indexOf(WEB_INF_TEMPLATES);
        if (webInf != -1) {
            return StringUtil.trimEnd(relative.substring(webInf + WEB_INF_TEMPLATES.length()), SUFFIX);
        }
        return null;
    }

    /** Template prefixes relative to a resource root, most specific first. Adds the config files as dependencies. */
    private static List<String> prefixes(Project project, List<Object> dependencies) {
        LinkedHashSet<String> prefixes = new LinkedHashSet<>();
        GlobalSearchScope scope = GlobalSearchScope.projectScope(project);
        PsiManager psiManager = PsiManager.getInstance(project);
        for (String configName : List.of("application.properties", "application.yml", "application.yaml")) {
            for (VirtualFile config : FilenameIndex.getVirtualFilesByName(configName, scope)) {
                PsiFile psi = psiManager.findFile(config);
                if (psi == null) continue;
                dependencies.add(psi);
                Matcher matcher = (configName.endsWith(".properties") ? PROPERTIES_PREFIX : YAML_PREFIX)
                        .matcher(psi.getText());
                if (matcher.find()) {
                    String prefix = normalizePrefix(matcher.group(1));
                    if (prefix != null) prefixes.add(prefix);
                }
            }
        }
        prefixes.add(DEFAULT_PREFIX);
        prefixes.add(WEB_INF_TEMPLATES);
        return new ArrayList<>(prefixes);
    }

    /** {@code classpath:/views/} gives {@code views/}; file-system prefixes are not supported. */
    public static @Nullable String normalizePrefix(String raw) {
        String prefix = raw.trim();
        if (prefix.startsWith("classpath*:")) prefix = prefix.substring("classpath*:".length());
        else if (prefix.startsWith("classpath:")) prefix = prefix.substring("classpath:".length());
        else if (prefix.contains(":")) return null;
        prefix = StringUtil.trimStart(prefix, "/");
        if (prefix.isEmpty()) return null;
        return prefix.endsWith("/") ? prefix : prefix + "/";
    }
}
