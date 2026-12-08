# Changelog

All notable changes to this project will be documented in this file.

## [1.4.0] - 2026-12-09

### New Features
- `*{...}` completion falls back to the form object of the controller method that handles the enclosing form's `th:action` (matching the form's method) when there is no `th:object`. (#26)
- `name="..."` completion on form controls: the `th:action` handler's `@RequestParam` names and the form object's properties. (#26)
- Cmd/Ctrl + Click a model attribute in `${...}` to jump to the controller code that adds it. With several matches, only the controllers that render the current template are offered (following helper methods to the handlers that call them), otherwise all of them. (#29)
- Cmd/Ctrl + Click on the rest of an expression: `th:each` / `th:with` variables (including status variables) jump to their declaration, and properties and methods (`${request.campusCode}`, `*{name}`, `${list[0].x}`, `${items.size()}`) jump to the field, getter, record component or method, with generics followed through collections, arrays and maps. (#24)
- Cmd/Ctrl + Click on static resource URLs in `th:href` / `th:src` (`@{/css/app.css}`, `@{/js/app.js}`, images) opens the file, segment by segment, with folder/file completion. Uses Spring Boot's static folders, `spring.web.resources.static-locations`, `spring.mvc.static-path-pattern` and `src/main/webapp`. Controller URLs still go to the controller. (#27)
- Names the plugin recognises inside `${...}` / `*{...}` are colored: model attributes, `th:each` / `th:with` variables (declarations and uses), and resolvable properties and methods. Unknown names stay plain. Colors are editable in Settings → Editor → Color Scheme → Thymeleaf, with defaults for light and dark themes. (#30)
- The Choose Declaration list for a model attribute shows `Controller.method()` with `File.java:line` for each entry. (#29)

### Build
- CI: updated `actions/checkout`, `actions/setup-java` and `gradle/actions` (v5, Node 24), which fixes the Gradle cache restore errors; Gradle retries plugin and dependency downloads.

### Bug Fixes
- `*{...}` completion now finds `th:object` on parent tags such as `<form>`, uses the innermost one, supports property chains like `${student.address}`, and works in `data-th-*` attributes. (#25)

## [1.3.0] - 2026-12-08

### New Features
- Fragment completion for `th:insert`, `th:replace` and `th:include` (and `data-th-*`), plus template names for `layout:decorate`, `layout:insert` and `layout:replace`. Suggests `template` and `template :: fragment` with the source file, fragment names after `::`, same-file fragments for `~{:: name}` / `~{this :: name}`, absolute `/template` paths, and the older syntax without `~{}`. (#1)
- Templates are found under `templates/` and `WEB-INF/templates/`, or under `spring.thymeleaf.prefix` from `application.properties` / `application.yml`. Results refresh when templates are added, removed or edited. (#1)
- New inspection: duplicate `th:fragment` names in the same template. (#1)
- Ctrl/Cmd + Click (Go to Declaration) on fragment expressions: the template name opens the template file, the fragment name jumps to its `th:fragment` declaration. Works with `~{...}`, the older syntax, same-file `:: name` / `this :: name`, fragment parameters such as `name(${x})`, and markup selectors (`#id`, tag names). (#7)
- New inspection: unresolved template or fragment in a fragment expression (warning). Template names built at runtime are not checked, and templates in custom locations are matched by path to avoid false warnings. (#7)
- Ctrl/Cmd + Click on a `th:href`, `th:action` or `th:formaction` URL (e.g. `@{/users/{id}(id=${user.id})}`) opens the Spring controller method that handles it. Path variables, Thymeleaf placeholders, `__${...}__` segments, link parameters, query strings and anchors are handled; like Spring, the most specific mapping wins, and links prefer GET while forms use their `method`. Unknown URLs are left alone. (#8)

### Changes
- Removed the fixed `~{fragments/header}` / `~{fragments/footer}` placeholder suggestions, now replaced by real names. (#1)
- Updated the bundled jsoup from 1.16.1 to 1.24.1.

## [1.2.3] - 2026-12-08

### Bug Fixes
- `@ModelAttribute` methods and parameters without an explicit name no longer produce a blank attribute name; the name now follows Spring's convention (`User` → `user`, `List<User>` → `userList`). Both `value` and `name` are read. (#11)
- `model.addAttribute(...)` attributes are reported once, for Model parameters of any name; `addAttribute(value)`, `ModelAndView.addObject(...)` and `Map` parameters are also recognised. (#12)
- Controller URL completion includes bare mappings (`@GetMapping` on a class path), emits one URL per path for `{"/a", "/b"}`, resolves constants such as `Paths.HOME`, normalises slashes and reads `RequestMethod` values properly. (#13)
- Nested property completion uses a thread-safe cache that refreshes when classes change, instead of a static `WeakHashMap` that kept stale results until restart. (#14)
- Controller and model scans are cached per project and recomputed only when Java code or project roots change, so editing templates no longer rescans every controller on each completion. Scans are skipped while indexing and respond to cancellation. (#15)
- Typing an incomplete `th:each` (no `:` yet) no longer throws an exception during completion.
- Removed a debug `System.out.println` from expression completion.

### Tests
- Added IntelliJ platform tests for the controller URL scanner, model attribute scanner, cache invalidation and template completion. They run in CI as part of `./gradlew build`. (#16)

### Documentation
- Trimmed the Marketplace change notes to recent releases with accurate compatibility. (#17)
- README and plugin description now cover model attribute, property and controller URL completion. (#18)

## [1.2.2] - 2026-09-04

### Compatibility
- Kept the IntelliJ Platform target on the supported IntelliJ IDEA `2024.2` baseline.
- Preserved the supported IntelliJ IDEA baseline at build `242`.
- Removed the explicit upper build cap to allow compatibility with IntelliJ IDEA `2026.2` and future IntelliJ versions.
- Kept the build aligned with Java 21 for the supported baseline.
- Updated the IntelliJ Platform Gradle Plugin to `2.18.1`.

### Developer Experience
- Updated GitHub Actions to use JDK 21, matching the Gradle Java toolchain.
- Updated CI builds to run plugin verification.
- Updated the release workflow to publish with `publishPlugin` after build and verification.

## [1.2.1] - 2026-05-18

### Compatibility
- Migrated the build from `org.jetbrains.intellij` 1.x to `org.jetbrains.intellij.platform` 2.x.
- Updated the Gradle wrapper to `9.5.0` and aligned the plugin build with Java `21` for modern IntelliJ IDEA releases.
- Raised supported IntelliJ IDEA compatibility to `2024.2` through `2026.1`.

### Enhancements
- Replaced internal `HtmlElementDescriptorImpl` checks in attribute descriptor providers with safer `HtmlTag` checks.
- Updated plugin metadata and release notes to match the new platform compatibility range.

### Verification
- Built and verified the plugin successfully against IntelliJ IDEA `2025.1` and `2026.1` platform builds using JetBrains Plugin Verifier.

## [1.2.0] - 2025-11-05

### New Features
- Added support for Thymeleaf Synthetic `<th:block>`
- Added URL completion for th:href and th:action scanning the spring controllers if existing
- 🚀 Thymeleaf Support Plugin v1.2.0
Enhancements for IntelliJ IDEA 2023.1 – 2025.2

This release brings major improvements to Thymeleaf development in IntelliJ IDEA — including full support for `<th:block>`, smart URL and expression completion, and deeper Spring integration.

### New Features
#### 1. Support for `<th:block>` Synthetic Tags
- Added full IDE recognition of Thymeleaf’s non-rendered `<th:block>` tag.
- New contributor and descriptor classes:
- ThymeleafBlockCompletionContributor
- ThymeleafBlockTagDescriptor
- SimpleThymeleafAttributeDescriptor
- ThymeleafBlockInspectionSuppressor
- Enables IntelliJ autocompletion and validation for `<th:block>` elements.

#### 2. Smart URL Completion for th:href and th:action
  - Automatically scans Spring controllers for @GetMapping, @PostMapping, etc.
  - Suggests URL paths directly in Thymeleaf templates:
    - `<a th:href="@{/users}">...</a>`
    - `<form th:action="@{/login}" method="post">...</form>`

##### Implemented in:
  - ControllerMappingInfo
  - ControllerUrlUtil
  - ThymeleafUrlCompletionContributor

#### 3. Spring Model Attribute Discovery
  - Detects @ModelAttribute methods, parameters, and model.addAttribute() calls.
  - Extracts associated model object names and view contexts for smarter completions.
  - Implemented in:
  - ModelAttributeInfo
  - SpringModelAttributeUtil

#### 4. Expression Completion Overhaul
  - Context-aware completion for:
  - ${...} (Variable)
  - *{...} (Selection)
  - #{...} (Message)
  - Auto-inserts correct expression syntax using new insert handlers.
  - Nested property chain detection and caching for performance.

##### Implemented in:
 - ThymeleafExpressionCompletionContributor
 - ThymeleafExpressionInsertHandler
 - AsteriskInsertHandler, DollarSignInsertHandler, HashTagInsertHandler
 - ThymeleafExpressionSuggester

### Enhancements
  - Added missing attributes to autocompletion:
  - th:errors, th:errorclass, th:field
  - Expanded attribute descriptions and tooltips.
  - Improved internal caching for PSI model inspection.
  - Simplified Gradle build and toolchain configuration (uses Java 17).
  - Extended IDE compatibility to IntelliJ 2023.1 → 2025.2.

### Developer Quality-of-Life Improvements
  - Cleaned build.gradle.kts with java.toolchain support and consistent tasks.
  - Updated CHANGELOG.md and README.md to reflect new features.
  - Renamed run configuration:
     - “Run IDE with Plugin” → “Run Plugin with debug”
  - Reduced redundancy in IntelliJ Gradle setup.
  - Added detailed debug logging for inspection suppressors.

### Summary
Area	Improvement
Template Tags	Full <th:block> support
Form Handling	Added th:field, th:errors, th:errorclass
Spring Integration	Model + Controller awareness
URL Completion	Auto-suggest Spring mappings
Expression Completion	Rich ${}, *{}, #{} suggestions
Compatibility	IntelliJ 2023.1–2025.2
Build	Modern Gradle / Java toolchain setup
📅 Release Date: 2025-11-05
🧾 Version: 1.2.0

## [1.1.0] - 2024-09-19

### New Features
- Added menu options to insert Thymeleaf, Thymeleaf Layout, and Spring Security namespaces directly into HTML files.
- Automatic registration of common Thymeleaf namespaces into the IntelliJ schema registry, reducing manual configuration effort.

### Enhancements
- Improved internal structure for managing and accessing namespace attributes and values.
- Refined UI integration to provide a better user experience when working with HTML files.
- Added support for ignoring unknown namespaces in the schema registry upon plugin installation.
- Updated compatibility settings for better support with newer IntelliJ versions.

### Bug Fixes
- Resolved issues with namespace attributes not being recognized properly in some cases.
- Fixed potential conflicts when registering namespaces in the IntelliJ schema registry.
- Addressed stability issues with autocompletion for certain namespace attributes.
- Fixed bug in SpringSecurityAttributeInfo and LayoutAttributeInfo where the descriptions were not being returned properly. This was due to using missing code during work on updating code layout and architecture.
### Notes
- The Spring Security Thymeleaf namespace defaults to the latest version. If using an earlier version, please update the namespace manually and add it to **Settings | Languages & Frameworks | Schemas and DTDs | Ignored Schemas and DTDs**.

## [1.0.0] - 2024-09-10

### Initial Release

#### New Features
- Support for Thymeleaf core attributes (`th:` namespace).
- Support for Spring Security attributes (`sec:` namespace).
- Support for Thymeleaf Layout dialect (`layout:` namespace).
- Autocomplete for all supported attributes.
- Tooltips with attribute descriptions.
- Namespace auto-insertion for Thymeleaf and other supported dialects.
- Seamless integration with HTML and XML editors in IntelliJ IDEA.

#### Bug Fixes
- Resolved duplicate attribute suggestions in autocompletion.
- Improved stability of attribute completion across different namespaces.

---

**Legend:**
- **New Features:** Added functionality that did not exist in previous versions.
- **Enhancements:** Improvements made to the existing functionality.
- **Bug Fixes:** Corrections of issues that were identified in previous versions.
- **Notes:** Additional information or considerations related to the release.
