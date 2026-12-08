package com.mdrsolutions.thymeleaf.thymeleafsupport;

import com.intellij.testFramework.fixtures.JavaCodeInsightTestFixture;

/** Minimal Spring annotation and Model stubs so tests don't need the real Spring jars. */
public final class SpringTestStubs {
    private SpringTestStubs() {
    }

    public static void add(JavaCodeInsightTestFixture fixture) {
        fixture.addClass("package org.springframework.stereotype; public @interface Controller { String value() default \"\"; }");
        fixture.addClass("package org.springframework.web.bind.annotation; public @interface RestController { String value() default \"\"; }");
        fixture.addClass("package org.springframework.web.bind.annotation; public enum RequestMethod { GET, POST, PUT, DELETE, PATCH }");
        for (String mapping : new String[]{"GetMapping", "PostMapping", "PutMapping", "DeleteMapping", "PatchMapping"}) {
            fixture.addClass("package org.springframework.web.bind.annotation; public @interface " + mapping
                    + " { String[] value() default {}; String[] path() default {}; }");
        }
        fixture.addClass("package org.springframework.web.bind.annotation; public @interface RequestMapping {"
                + " String[] value() default {}; String[] path() default {}; RequestMethod[] method() default {}; }");
        fixture.addClass("package org.springframework.web.bind.annotation; public @interface ModelAttribute {"
                + " String value() default \"\"; String name() default \"\"; }");
        fixture.addClass("package org.springframework.ui; public interface Model {"
                + " Model addAttribute(String name, Object value); Model addAttribute(Object value); }");
    }
}
