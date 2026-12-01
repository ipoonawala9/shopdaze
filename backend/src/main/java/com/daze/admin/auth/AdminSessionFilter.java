package com.daze.admin.auth;

import com.daze.security.ProblemWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Runs inside the security chain, after the security context is loaded, on every request. A verified admin session past
 * 8 hours from sign-in (measured on the application clock) ends whatever path the request is for. Admin paths, matched
 * on the decoded path like the authorization rules, are marked not indexable and not cacheable, and answered 401 once
 * the session has ended; on sign-in routes and non-admin paths the ended session is dropped and the request goes on
 * without it.
 */
public class AdminSessionFilter extends OncePerRequestFilter {

    static final String ENDED = "your admin session has ended — sign in again";

    private final Clock clock;
    private final ProblemWriter problems;

    public AdminSessionFilter(Clock clock, ProblemWriter problems) {
        this.clock = clock;
        this.problems = problems;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean adminPath = AdminPaths.isAdmin(request);
        if (adminPath) {
            response.setHeader("X-Robots-Tag", "noindex, nofollow");
            response.setHeader("Cache-Control", "no-store");
        }
        if (expired(request)) {
            AdminSession.end(request);
            if (adminPath && !AdminPaths.isAdminAuth(request)) {
                problems.write(response, HttpStatus.UNAUTHORIZED, ENDED);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    /** A verified session past its absolute limit, or one claiming verification without a sign-in time. */
    private boolean expired(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return false;
        }
        Instant authAt = AdminSession.authAt(session);
        if (authAt != null) {
            return !clock.instant().isBefore(authAt.plus(AdminSession.ABSOLUTE_LIFETIME));
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return AdminSession.isVerified(auth);
    }
}
