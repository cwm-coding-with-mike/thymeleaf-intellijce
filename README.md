# Thymeleaf Support

**Thymeleaf Support** is an IntelliJ IDEA plugin for building web applications with Thymeleaf templates. It adds attribute completion for the Thymeleaf, Spring Security and Layout dialects, plus Spring-aware completion of model attributes and controller URLs.

[Install from JetBrains Marketplace](https://plugins.jetbrains.com/search?search=Thymeleaf%20Support) · Requires IntelliJ IDEA 2024.2 or newer

## Features

### Attribute completion
- `th:` Thymeleaf core attributes (`th:text`, `th:if`, `th:each`, `th:field`, `th:errors`, `th:errorclass` and more), with descriptions
- `sec:` Spring Security attributes (`sec:authorize`, `sec:authentication`)
- `layout:` Layout dialect attributes (`layout:decorate`, `layout:fragment`)
- The synthetic `<th:block>` element, without "unknown tag" warnings

### Spring model completion: `${...}`
The plugin scans your `@Controller` classes for model attributes:

```java
@ModelAttribute
public User currentUser() { ... }            // available as ${user}

@GetMapping("/orders")
public String orders(Model model) {
    model.addAttribute("orders", orderService.findAll());   // ${orders}
    model.addAttribute(new Cart());                         // ${cart}
    return "orders";
}
```

Inside `${...}` you get the attribute names and their nested properties, e.g. `${user.address.city}`. Attributes without an explicit name follow Spring's naming convention (`User` → `user`, `List<Order>` → `orderList`).

**Cmd/Ctrl + Click** a model attribute, e.g. `${enrollmentQueue}`, to jump to the controller line that adds it (`model.addAttribute(...)`, `addObject`, or a `@ModelAttribute` method or parameter). If several controllers add the same name, only those that render the current template are offered, including attributes added in helper methods such as `populateClearanceModel(model)`. If none of them renders it, all are listed. Loop and `th:with` variables with the same name are left alone.

Cmd/Ctrl + Click also works on the rest of an expression:
- **Loop and `th:with` variables:** `request` in `${request.campusCode}` jumps to `th:each="request : ${enrollmentQueue}"`, including status variables (`requestStat`, or `th:each="r, stat : ..."`). Nested loops pick the closest declaration.
- **Properties and methods:** `campusCode` jumps to the field, getter (`getX()` / `isX()`), or record component on the Java type, following generics through lists, arrays, maps (`th:each` over a map gives `Map.Entry`), `[index]` access, method calls such as `.size()`, and `th:with` variables.
- **Selection expressions:** `*{name}` jumps to the property on the `th:object` (or form object) type.

### Selection completion: `*{...}`
`*{...}` completes the properties of the nearest `th:object`, whether it's on the same tag or on a parent such as the `<form>`. Property chains work too, e.g. `th:object="${student.address}"`.

If there's no `th:object`, the plugin uses the controller method that handles the form's `th:action` (matching the form's `method`) and completes the properties of its form object parameter:

```java
@PostMapping("/finance/fee-schedules")
public String create(FeeScheduleForm feeScheduleForm, BindingResult binding) { ... }
```
```html
<form method="post" th:action="@{/finance/fee-schedules}">
    <input th:field="*{name}">   <!-- FeeScheduleForm properties -->
</form>
```

### Form field names: `name="..."`
On `input`, `select`, `textarea` and `button` inside a form, `name="..."` completes the handler's `@RequestParam` names (honouring `name = "..."` overrides) and the form object's properties, including nested ones like `address.city`.

### Controller URL completion: `th:href` and `th:action`
Mappings from `@Controller` and `@RestController` classes are offered as `@{...}` links, labelled with the HTTP method and handler:

```java
@Controller
@RequestMapping("/users")
public class UserController {
    @GetMapping            public String list() { ... }   // @{/users}
    @GetMapping("/{id}")   public String view() { ... }   // @{/users/{id}}
    @PostMapping(Paths.SAVE) public String save() { ... } // constants are resolved
}
```

**Cmd/Ctrl + Click** a URL in `th:href`, `th:action` or `th:formaction` to jump to the controller method that handles it, e.g. `@{/users/{id}(id=${user.id})}` opens `UserController.view()`. Links prefer `GET` handlers; forms use their `method`.

### Fragment completion: `th:insert`, `th:replace`, `th:include`
Template names and fragment names are suggested from the templates in your project:

```html
<div th:insert="~{fragments/header :: siteHeader}"></div>   <!-- template, then fragment after :: -->
<div th:replace="fragments/footer :: footer"></div>         <!-- older syntax works too -->
<div th:insert="~{:: sidebar}"></div>                       <!-- fragments in the same file -->
<html layout:decorate="~{layouts/main}">                    <!-- template names for the Layout dialect -->
```

Templates are found under `src/main/resources/templates/` (and `WEB-INF/templates/`). If you set `spring.thymeleaf.prefix` in `application.properties` or `application.yml`, that folder is used too. **Cmd/Ctrl + Click** a template name to open the template, or a fragment name to jump to its `th:fragment` declaration. Warnings flag a template or fragment that can't be found, and a fragment name declared twice in the same template.

### Expression templates
Each attribute suggests the expression types that suit it: `${}`, `*{}`, `#{message.key}`, `@{/path}` and `~{fragment}`.

### Namespace actions
Right-click an HTML file and choose **Add Thymeleaf Namespace**, **Add Thymeleaf Layout Namespace** or **Add Thymeleaf Spring Security Namespace**.

### Static resources: `th:href` and `th:src`
**Cmd/Ctrl + Click** a local file URL such as `@{/css/app.css}`, `@{/js/app.js}` or `@{/images/logo.png}` to open the file. Click a folder segment (`css`) to open the folder. Completion suggests folders and files as you type `@{/css/`. Files are looked up in Spring Boot's static folders (`static/`, `public/`, `resources/`, `META-INF/resources/`), or in `spring.web.resources.static-locations` if set, and in `src/main/webapp`. `spring.mvc.static-path-pattern` (e.g. `/assets/**`) is respected. URLs handled by a controller still go to the controller.

### Highlighting known names
Names the plugin recognises inside `${...}` and `*{...}` are colored. These are exactly the names Cmd/Ctrl + Click works on:
- **model attributes** (bold, Java field color),
- **`th:each` / `th:with` variables**, where they're declared and used (light blue),
- **properties and methods** on a known type (Java field color).

Anything the plugin doesn't recognise stays plain, which makes typos easy to spot. Change the colors in **Settings → Editor → Color Scheme → Thymeleaf**.

![Thymeleaf color settings with the default dark colors](docs/images/color-scheme-defaults.png)

The settings page has a live preview. Pick an entry and change its color, bold, italic or effects; here properties are set to italic:

![Customising the property color](docs/images/color-scheme-customize.png)

You'll find **Thymeleaf** in the list of languages under Color Scheme:

![Thymeleaf in the Color Scheme list](docs/images/color-scheme-list.png)

## Performance
Controller and model scans are cached and refreshed automatically when Java code changes, so typing in templates stays fast on large projects. Scans pause while IntelliJ is indexing.

## Limitations
- Spring completion reads Java controllers; Kotlin controllers are not scanned yet.
- Model attributes are collected project-wide; they are not yet filtered by the template a controller returns.

## Building from source
```bash
./gradlew build        # compile, run tests, build the plugin zip
./gradlew runIde       # launch a sandbox IDE with the plugin
./gradlew verifyPlugin # JetBrains Plugin Verifier
```
Requires JDK 21. The plugin zip is written to `build/distributions/`.

For more about Thymeleaf, visit the [Thymeleaf project website](https://www.thymeleaf.org).

**🎓 Used In My Course**
I created this plugin to assist with a course I wrote for LinkedIn Learning,
👉 HTMX and Spring Boot with Thymeleaf,
where students learn how to build dynamic, server-driven web apps efficiently.

Check it out!!!
[HTMX and Spring Boot with Thymeleaf](https://www.linkedin.com/learning/htmx-with-thymeleaf-in-spring-boot)

## 🔗 Related LinkedIn Learning Courses
Here are the relevant courses and their links:
- [Java EE Application Servers](https://www.linkedin.com/learning/java-ee-application-servers)
- [Spring Messaging with JMS](https://www.linkedin.com/learning/spring-messaging-with-jms)
- [HTMX with Thymeleaf in Spring Boot](https://www.linkedin.com/learning/htmx-with-thymeleaf-in-spring-boot) — released April 15 2025. 
- [Running Spring Boot in Production](https://www.linkedin.com/learning/running-spring-boot-in-production)
- [Learning Lombok: Streamlined Java Programming](https://www.linkedin.com/learning/learning-lombok-streamlined-java-programming)
