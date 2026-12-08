package com.mdrsolutions.thymeleaf.thymeleafsupport.spring;

import com.intellij.psi.PsiMethod;
import org.jetbrains.annotations.Nullable;

public class ControllerMappingInfo {
    public final String url;
    public final String method; // "GET", "POST", "GET,POST" or "ANY"
    public final String controllerName;
    public final String methodName;
    /** The handler method; valid while the cached scan is (it is recomputed when Java code changes). */
    public final @Nullable PsiMethod psiMethod;

    public ControllerMappingInfo(String url, String httpMethod, String controllerName, String methodName) {
        this(url, httpMethod, controllerName, methodName, null);
    }

    public ControllerMappingInfo(String url, String httpMethod, String controllerName, String methodName,
                                 @Nullable PsiMethod psiMethod) {
        this.url = url;
        this.method = httpMethod;
        this.controllerName = controllerName;
        this.methodName = methodName;
        this.psiMethod = psiMethod;
    }

    /** True when this mapping accepts the given HTTP method ("ANY" accepts all). */
    public boolean accepts(String httpMethod) {
        if ("ANY".equals(method)) return true;
        for (String m : method.split(",")) {
            if (m.equalsIgnoreCase(httpMethod)) return true;
        }
        return false;
    }
}
