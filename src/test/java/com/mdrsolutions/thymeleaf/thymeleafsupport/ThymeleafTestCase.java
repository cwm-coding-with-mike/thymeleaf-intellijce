package com.mdrsolutions.thymeleaf.thymeleafsupport;

import com.intellij.openapi.projectRoots.JavaSdk;
import com.intellij.testFramework.LightProjectDescriptor;
import com.intellij.testFramework.fixtures.DefaultLightProjectDescriptor;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import org.jetbrains.annotations.NotNull;

/**
 * Base test case: a light Java project backed by the JDK running the tests (so java.lang/java.util resolve),
 * with minimal Spring stubs added.
 */
public abstract class ThymeleafTestCase extends LightJavaCodeInsightFixtureTestCase {

    private static final LightProjectDescriptor DESCRIPTOR = new DefaultLightProjectDescriptor(
            () -> JavaSdk.getInstance().createJdk("test-jdk", System.getProperty("java.home"), false));

    @Override
    protected @NotNull LightProjectDescriptor getProjectDescriptor() {
        return DESCRIPTOR;
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        SpringTestStubs.add(myFixture);
    }
}
