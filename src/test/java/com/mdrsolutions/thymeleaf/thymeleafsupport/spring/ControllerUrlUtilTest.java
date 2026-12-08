package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.mdrsolutions.thymeleaf.thymeleafsupport.ThymeleafTestCase;

import java.util.List;
import java.util.stream.Collectors;

public class ControllerUrlUtilTest extends ThymeleafTestCase {

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addClass("package app; public final class Paths { public static final String SAVE = \"/save\"; }");
        myFixture.addClass("""
                package app;
                import org.springframework.stereotype.Controller;
                import org.springframework.web.bind.annotation.*;

                @Controller
                @RequestMapping("/users/")
                public class UserController {
                    @GetMapping public String list() { return "users"; }
                    @GetMapping({"/a", "b"}) public String many() { return "users"; }
                    @PostMapping(Paths.SAVE) public String save() { return "users"; }
                    @RequestMapping(path = "/x", method = {RequestMethod.DELETE, RequestMethod.PUT}) public String x() { return "users"; }
                    @RequestMapping("/any") public String any() { return "users"; }
                    public String notMapped() { return "users"; }
                }
                """);
        myFixture.addClass("""
                package app;
                import org.springframework.web.bind.annotation.*;

                @RestController
                public class ApiController {
                    @GetMapping("api/ping") public String ping() { return "pong"; }
                }
                """);
    }

    private List<String> urls() {
        return ControllerUrlUtil.getControllerUrls(getProject()).stream()
                .map(info -> info.method + " " + info.url)
                .sorted()
                .collect(Collectors.toList());
    }

    public void testExtractsAllMappingShapes() {
        assertEquals(List.of(
                "ANY /users/any",
                "DELETE,PUT /users/x",
                "GET /api/ping",
                "GET /users",
                "GET /users/a",
                "GET /users/b",
                "POST /users/save"
        ), urls());
    }

    public void testBareMappingUsesClassPath() {
        assertTrue(urls().contains("GET /users"));
    }

    public void testNoCommaJoinedOrConstantNamePaths() {
        for (String url : urls()) {
            assertFalse(url, url.contains(", "));
            assertFalse(url, url.contains("Paths."));
            assertFalse(url, url.contains("//"));
        }
    }

    public void testJoinNormalizesSlashes() {
        assertEquals("/", ControllerUrlUtil.join("", ""));
        assertEquals("/users", ControllerUrlUtil.join("/users/", ""));
        assertEquals("/users/a", ControllerUrlUtil.join("users", "a"));
        assertEquals("/users/a", ControllerUrlUtil.join("/users/", "/a/"));
    }
}
