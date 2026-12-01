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
 * Runs inside the security chain, after the security context is loaded, on {@code /api/admin/**}. Marks every admin
 * response as not indexable and not cacheable, and ends verified sessions 8 hours after sign-in (measured on the
 * application clock). On sign-in routes an ended session is dropped silently so the sign-in can proceed.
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
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !(path.equals("/api/admin") || path.startsWith("/api/admin/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("X-Robots-Tag", "noindex, nofollow");
        response.setHeader("Cache-Control", "no-store");
        if (expired(request)) {
            AdminSession.end(request);
            if (!request.getRequestURI().startsWith("/api/admin/auth/")) {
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
