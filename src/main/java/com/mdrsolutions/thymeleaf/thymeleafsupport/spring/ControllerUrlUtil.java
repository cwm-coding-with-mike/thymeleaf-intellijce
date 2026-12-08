package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.psi.*;
import com.intellij.psi.util.CachedValue;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class ControllerUrlUtil {

    private static final String REQUEST_MAPPING = "org.springframework.web.bind.annotation.RequestMapping";

    /** Spring mapping annotations and the HTTP method each one implies ("" = read the "method" attribute). */
    private static final Map<String, String> MAPPING_ANNOTATIONS = Map.of(
            REQUEST_MAPPING, "",
            "org.springframework.web.bind.annotation.GetMapping", "GET",
            "org.springframework.web.bind.annotation.PostMapping", "POST",
            "org.springframework.web.bind.annotation.PutMapping", "PUT",
            "org.springframework.web.bind.annotation.DeleteMapping", "DELETE",
            "org.springframework.web.bind.annotation.PatchMapping", "PATCH"
    );

    private static final Key<CachedValue<List<ControllerMappingInfo>>> CACHE_KEY =
            Key.create("thymeleaf.support.controllerUrls");

    /**
     * Returns the URLs mapped by {@code @Controller}/{@code @RestController} classes in the project.
     * The result is cached and recomputed only after Java code changes.
     */
    public static List<ControllerMappingInfo> getControllerUrls(@NotNull Project project) {
        return SpringPsiUtil.cached(project, CACHE_KEY, ControllerUrlUtil::scan, List.of());
    }

    static List<ControllerMappingInfo> scan(@NotNull Project project) {
        Set<String> seen = new HashSet<>();
        List<ControllerMappingInfo> result = new ArrayList<>();

        for (PsiClass controllerClass : SpringPsiUtil.findControllers(project)) {
            PsiAnnotation classMapping = findMapping(controllerClass.getModifierList());
            List<String> prefixes = classMapping == null ? List.of("") : paths(classMapping);

            for (PsiMethod method : controllerClass.getMethods()) {
                ProgressManager.checkCanceled();
                PsiAnnotation methodMapping = findMapping(method.getModifierList());
                if (methodMapping == null) continue;

                String httpMethod = httpMethod(methodMapping);
                for (String prefix : prefixes) {
                    for (String path : paths(methodMapping)) {
                        String url = join(prefix, path);
                        if (seen.add(httpMethod + " " + url + " " + controllerClass.getName() + "#" + method.getName())) {
                            result.add(new ControllerMappingInfo(url, httpMethod, controllerClass.getName(), method.getName(), method));
                        }
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    private static @Nullable PsiAnnotation findMapping(@Nullable PsiModifierList modifierList) {
        if (modifierList == null) return null;
        for (PsiAnnotation annotation : modifierList.getAnnotations()) {
            if (MAPPING_ANNOTATIONS.containsKey(annotation.getQualifiedName())) {
                return annotation;
            }
        }
        return null;
    }

    /** Paths declared in value/path; a mapping with no path maps to "" (the class-level path). */
    private static List<String> paths(@NotNull PsiAnnotation mapping) {
        List<String> values = SpringPsiUtil.stringValues(mapping.findDeclaredAttributeValue("value"));
        if (values.isEmpty()) {
            values = SpringPsiUtil.stringValues(mapping.findDeclaredAttributeValue("path"));
        }
        return values.isEmpty() ? List.of("") : values;
    }

    static String httpMethod(@NotNull PsiAnnotation mapping) {
        String implied = MAPPING_ANNOTATIONS.get(mapping.getQualifiedName());
        if (implied != null && !implied.isEmpty()) return implied;

        PsiAnnotationMemberValue methodValue = mapping.findDeclaredAttributeValue("method");
        if (methodValue == null) return "ANY";

        List<PsiAnnotationMemberValue> values = new ArrayList<>();
        if (methodValue instanceof PsiArrayInitializerMemberValue array) {
            values.addAll(Arrays.asList(array.getInitializers()));
        } else {
            values.add(methodValue);
        }
        StringJoiner methods = new StringJoiner(",");
        for (PsiAnnotationMemberValue value : values) {
            if (value instanceof PsiReferenceExpression reference && reference.getReferenceName() != null) {
                methods.add(reference.getReferenceName());
            }
        }
        return methods.length() == 0 ? "ANY" : methods.toString();
    }

    /**
     * Mappings that handle a template URL such as {@code /users/42} or {@code /users/{id}}.
     * {@code {var}} path variables in the mapping (and Thymeleaf {@code {var}} placeholders or
     * {@code __${...}__} segments in the URL) match any single segment; {@code *} matches one segment.
     * Like Spring, the most specific matches win: a placeholder pairs best with a path variable and literal
     * text with literal text. When some matches accept {@code preferredHttpMethod}, only those are returned.
     */
    public static List<ControllerMappingInfo> findMappings(@NotNull Project project, @NotNull String url,
                                                           @Nullable String preferredHttpMethod) {
        List<ControllerMappingInfo> matches = new ArrayList<>();
        List<Integer> penalties = new ArrayList<>();
        for (ControllerMappingInfo info : getControllerUrls(project)) {
            if (info.psiMethod == null || !info.psiMethod.isValid()) continue;
            int penalty = matchPenalty(info.url, url);
            if (penalty >= 0) {
                matches.add(info);
                penalties.add(penalty);
            }
        }
        if (preferredHttpMethod != null && matches.stream().anyMatch(m -> m.accepts(preferredHttpMethod))) {
            for (int i = matches.size() - 1; i >= 0; i--) {
                if (!matches.get(i).accepts(preferredHttpMethod)) {
                    matches.remove(i);
                    penalties.remove(i);
                }
            }
        }
        int best = penalties.stream().mapToInt(Integer::intValue).min().orElse(0);
        List<ControllerMappingInfo> result = new ArrayList<>();
        for (int i = 0; i < matches.size(); i++) {
            if (penalties.get(i) == best) result.add(matches.get(i));
        }
        return result;
    }

    static boolean pathMatches(String mapping, String url) {
        return matchPenalty(mapping, url) >= 0;
    }

    /** -1 if the paths don't match; otherwise how many segments paired a wildcard with literal text. */
    static int matchPenalty(String mapping, String url) {
        String[] mappingSegments = segments(mapping);
        String[] urlSegments = segments(url);
        if (mappingSegments.length != urlSegments.length) return -1;
        int penalty = 0;
        for (int i = 0; i < mappingSegments.length; i++) {
            boolean mappingWild = isWildcard(mappingSegments[i]);
            boolean urlWild = isWildcard(urlSegments[i]);
            if (mappingWild != urlWild) penalty++;
            else if (!mappingWild && !mappingSegments[i].equals(urlSegments[i])) return -1;
        }
        return penalty;
    }

    private static boolean isWildcard(String segment) {
        return segment.equals("*")
                || (segment.startsWith("{") && segment.endsWith("}"))
                || segment.contains("__") || segment.contains("${");
    }

    private static String[] segments(String path) {
        String normalized = join("", path).substring(1);   // "/a/b" -> "a/b", "/" -> ""
        return normalized.isEmpty() ? new String[0] : normalized.split("/");
    }

    /** Joins a class prefix and a method path into a normalized URL starting with "/". */
    static String join(String prefix, String path) {
        String url = ("/" + prefix.trim() + "/" + path.trim()).replaceAll("/{2,}", "/");
        if (url.length() > 1 && url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }
}
