package com.daze.admin.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Admin path checks using the same matcher as the security rules, so they see the decoded path: {@code /api/%61dmin/me}
 * is an admin path here exactly as it is to the authorization gate and to Spring MVC. Never compare the raw request URI.
 */
public final class AdminPaths {

    private static final PathPatternRequestMatcher.Builder PATHS = PathPatternRequestMatcher.withDefaults();
    private static final RequestMatcher ADMIN = new OrRequestMatcher(PATHS.matcher("/api/admin"), PATHS.matcher("/api/admin/**"));
    private static final RequestMatcher ADMIN_AUTH = PATHS.matcher("/api/admin/auth/**");

    private AdminPaths() {}

    /** {@code /api/admin} or anything under it. */
    public static boolean isAdmin(HttpServletRequest request) {
        return ADMIN.matches(request);
    }

    /** The sign-in routes under {@code /api/admin/auth/}. */
    public static boolean isAdminAuth(HttpServletRequest request) {
        return ADMIN_AUTH.matches(request);
    }
}
