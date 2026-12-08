package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectRootManager;
import com.intellij.openapi.roots.ProjectRootModificationTracker;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileManager;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.search.FilenameIndex;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.util.CachedValue;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.mdrsolutions.thymeleaf.thymeleafsupport.fragment.FragmentIndex;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spring Boot's static resource folders: {@code META-INF/resources/}, {@code resources/}, {@code static/} and
 * {@code public/} under each resource root (or {@code spring.web.resources.static-locations} when set), plus
 * {@code src/main/webapp}. Also reads {@code spring.mvc.static-path-pattern} (e.g. {@code /assets/**}).
 */
public final class StaticResourceIndex {

    private static final List<String> DEFAULT_LOCATIONS = List.of("META-INF/resources/", "resources/", "static/", "public/");

    private static final Pattern PROPERTIES_LOCATIONS =
            Pattern.compile("(?m)^\\s*spring\\.(?:web\\.)?resources\\.static-locations\\s*[=:]\\s*(.+)$");
    private static final Pattern YAML_LOCATIONS =
            Pattern.compile("(?m)^(\\s*)static-locations:[ \\t]*(.*)$");
    private static final Pattern PROPERTIES_PATTERN =
            Pattern.compile("(?m)^\\s*spring\\.mvc\\.static-path-pattern\\s*[=:]\\s*(\\S+)");
    private static final Pattern YAML_PATTERN =
            Pattern.compile("(?m)^\\s*static-path-pattern:\\s*['\"]?([^'\"\\s]+)");

    /** Folders to look in, most specific first, and the URL prefix static files are served under ("" by default). */
    public record Config(@NotNull List<VirtualFile> roots, @NotNull String urlPrefix) {
    }

    private static final Config EMPTY = new Config(List.of(), "");
    private static final Key<CachedValue<Config>> KEY = Key.create("thymeleaf.support.staticResources");

    private StaticResourceIndex() {
    }

    public static @NotNull Config config(@NotNull Project project) {
        if (DumbService.isDumb(project)) return EMPTY;
        return CachedValuesManager.getManager(project).getCachedValue(project, KEY, () -> {
            List<Object> dependencies = new ArrayList<>();
            dependencies.add(VirtualFileManager.VFS_STRUCTURE_MODIFICATIONS);
            dependencies.add(ProjectRootModificationTracker.getInstance(project));
            return CachedValueProvider.Result.create(compute(project, dependencies), dependencies.toArray());
        }, false);
    }

    private static Config compute(Project project, List<Object> dependencies) {
        List<String> locations = new ArrayList<>();
        String urlPrefix = "";
        PsiManager psiManager = PsiManager.getInstance(project);
        GlobalSearchScope scope = GlobalSearchScope.projectScope(project);
        for (String configName : List.of("application.properties", "application.yml", "application.yaml")) {
            for (VirtualFile config : FilenameIndex.getVirtualFilesByName(configName, scope)) {
                PsiFile psi = psiManager.findFile(config);
                if (psi == null) continue;
                dependencies.add(psi);
                String text = psi.getText();
                boolean properties = configName.endsWith(".properties");
                locations.addAll(properties ? propertiesLocations(text) : yamlLocations(text));
                Matcher pattern = (properties ? PROPERTIES_PATTERN : YAML_PATTERN).matcher(text);
                if (pattern.find()) urlPrefix = urlPrefix(pattern.group(1));
            }
        }
        if (locations.isEmpty()) locations.addAll(DEFAULT_LOCATIONS);

        LinkedHashSet<VirtualFile> roots = new LinkedHashSet<>();
        ProjectRootManager rootManager = ProjectRootManager.getInstance(project);
        for (VirtualFile sourceRoot : rootManager.getContentSourceRoots()) {
            for (String location : locations) {
                VirtualFile dir = sourceRoot.findFileByRelativePath(location);
                if (dir != null && dir.isDirectory()) roots.add(dir);
            }
        }
        for (VirtualFile contentRoot : rootManager.getContentRoots()) {
            VirtualFile webapp = contentRoot.findFileByRelativePath("src/main/webapp");
            if (webapp != null && webapp.isDirectory()) roots.add(webapp);
        }
        return new Config(List.copyOf(roots), urlPrefix);
    }

    static List<String> propertiesLocations(String text) {
        Matcher matcher = PROPERTIES_LOCATIONS.matcher(text);
        return matcher.find() ? normalize(Arrays.asList(matcher.group(1).split(","))) : List.of();
    }

    /** {@code static-locations: classpath:/a/, classpath:/b/} or a YAML list under the key. */
    static List<String> yamlLocations(String text) {
        Matcher matcher = YAML_LOCATIONS.matcher(text);
        if (!matcher.find()) return List.of();
        String inline = matcher.group(2).trim();
        if (!inline.isEmpty()) {
            inline = StringUtil.trimStart(StringUtil.trimEnd(inline, "]"), "[");
            return normalize(Arrays.asList(inline.split(",")));
        }
        List<String> items = new ArrayList<>();
        String[] lines = text.substring(matcher.end()).split("\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            if (!trimmed.startsWith("- ")) break;
            items.add(trimmed.substring(2));
        }
        return normalize(items);
    }

    private static List<String> normalize(List<String> raw) {
        List<String> result = new ArrayList<>();
        for (String value : raw) {
            String location = FragmentIndex.normalizePrefix(StringUtil.unquoteString(value.trim()));
            if (location != null) result.add(location);
        }
        return result;
    }

    /** {@code /assets/**} gives {@code /assets}; {@code /**} gives "". */
    static String urlPrefix(String pattern) {
        String prefix = StringUtil.unquoteString(pattern.trim());
        int wildcard = prefix.indexOf('*');
        if (wildcard != -1) prefix = prefix.substring(0, wildcard);
        prefix = StringUtil.trimEnd(prefix, "/");
        return prefix.equals("/") ? "" : prefix;
    }

    /** The static file or folder a URL path such as {@code /css/app.css} points to, if any. */
    public static @Nullable VirtualFile find(@NotNull Project project, @NotNull String urlPath) {
        Config config = config(project);
        String relative = relativePath(config, urlPath);
        if (relative == null) return null;
        for (VirtualFile root : config.roots()) {
            VirtualFile file = root.findFileByRelativePath(relative);
            if (file != null) return file;
        }
        return null;
    }

    /** {@code css/app.css} for {@code /css/app.css}, after the static path prefix; null if outside it. */
    static @Nullable String relativePath(Config config, String urlPath) {
        String path = urlPath;
        if (!config.urlPrefix().isEmpty()) {
            if (!path.startsWith(config.urlPrefix() + "/")) return null;
            path = path.substring(config.urlPrefix().length());
        }
        return StringUtil.trimStart(path, "/");
    }
}
