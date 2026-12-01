package com.daze.admin.auth;

import com.daze.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

/**
 * Admin sign-in state on the HTTP session. A pending session (password checked, code not yet) carries only
 * {@code ADMIN_PENDING_MFA} and lives 5 idle minutes; a verified one carries {@code ROLE_ADMIN} + {@code MFA_VERIFIED},
 * 30 idle minutes and at most 8 hours from {@link #AUTH_AT}. Both rotate the session id when they start.
 */
public final class AdminSession {

    public static final String PENDING_USER = "daze.admin.pendingUser";
    public static final String VERIFY_FAILURES = "daze.admin.verifyFailures";
    public static final String AUTH_AT = "daze.admin.authAt";
    public static final String STEP_UP_AT = "daze.admin.stepUpAt";
    public static final String STEP_UP_FAILURES = "daze.admin.stepUpFailures";
    public static final String ENROL = "daze.admin.enrol";

    public static final String PENDING_AUTHORITY = "ADMIN_PENDING_MFA";
    public static final String MFA_VERIFIED = "MFA_VERIFIED";
    public static final String ROLE_ADMIN = "ROLE_ADMIN";

    public static final int PENDING_IDLE_SECONDS = 300;
    public static final int VERIFIED_IDLE_SECONDS = 1800;
    public static final Duration ABSOLUTE_LIFETIME = Duration.ofHours(8);

    private static final SecurityContextRepository REPOSITORY = new HttpSessionSecurityContextRepository();

    private AdminSession() {}

    /** Password accepted: a new session id whose only power is submitting a code. */
    public static void startPending(AuthenticatedUser user, HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = rotate(request);
        clearAdminAttributes(session);
        session.setAttribute(PENDING_USER, user.id());
        session.setAttribute(VERIFY_FAILURES, 0);
        session.setMaxInactiveInterval(PENDING_IDLE_SECONDS);
        save(user, List.of(new SimpleGrantedAuthority(PENDING_AUTHORITY)), request, response);
    }

    /** Second factor accepted: a new session id with full admin authority, timed from {@code now}. */
    public static void startVerified(AuthenticatedUser user, Instant now, HttpServletRequest request,
            HttpServletResponse response) {
        HttpSession session = rotate(request);
        clearAdminAttributes(session);
        session.setAttribute(AUTH_AT, now.toEpochMilli());
        session.setMaxInactiveInterval(VERIFIED_IDLE_SECONDS);
        save(user, List.of(new SimpleGrantedAuthority(ROLE_ADMIN), new SimpleGrantedAuthority(MFA_VERIFIED)), request,
                response);
    }

    /**
     * The user waiting to submit a code, or null. Needs both the session attribute and a pending authentication for the
     * same user, so neither alone opens the verify step.
     */
    public static UUID pendingUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(PENDING_USER) instanceof UUID id)) {
            return null;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthenticatedUser user) || !user.id().equals(id)
                || !hasAuthority(auth, PENDING_AUTHORITY) || hasAuthority(auth, MFA_VERIFIED)) {
            return null;
        }
        return id;
    }

    /** Counts a wrong code on this session and returns the new total. */
    public static int recordVerifyFailure(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Integer.MAX_VALUE;
        }
        int failures = session.getAttribute(VERIFY_FAILURES) instanceof Integer n ? n + 1 : 1;
        session.setAttribute(VERIFY_FAILURES, failures);
        return failures;
    }

    /** When the verified sign-in happened, or null when the session isn't a verified admin session. */
    public static Instant authAt(HttpSession session) {
        return session != null && session.getAttribute(AUTH_AT) instanceof Long millis ? Instant.ofEpochMilli(millis) : null;
    }

    /** The signed-in admin on a verified session (both the authentication and its sign-in time), or null. */
    public static AuthenticatedUser verifiedUser(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!isVerified(auth) || !(auth.getPrincipal() instanceof AuthenticatedUser user)
                || authAt(request.getSession(false)) == null) {
            return null;
        }
        return user;
    }

    /** A step-up succeeded at {@code now}: sensitive actions are open for a few minutes and the failure count resets. */
    public static void markSteppedUp(HttpSession session, Instant now) {
        session.setAttribute(STEP_UP_AT, now.toEpochMilli());
        session.removeAttribute(STEP_UP_FAILURES);
    }

    /** When the last step-up succeeded, or null. */
    public static Instant stepUpAt(HttpSession session) {
        return session != null && session.getAttribute(STEP_UP_AT) instanceof Long millis ? Instant.ofEpochMilli(millis) : null;
    }

    /** Counts a wrong step-up on this session and returns the new total. */
    public static int recordStepUpFailure(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Integer.MAX_VALUE;
        }
        int failures = session.getAttribute(STEP_UP_FAILURES) instanceof Integer n ? n + 1 : 1;
        session.setAttribute(STEP_UP_FAILURES, failures);
        return failures;
    }

    public static boolean isVerified(Authentication auth) {
        return auth != null && hasAuthority(auth, MFA_VERIFIED) && hasAuthority(auth, ROLE_ADMIN);
    }

    /** Ends the session (sign-out, too many wrong codes, past the absolute limit). */
    public static void end(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException alreadyInvalid) {
                // nothing left to end
            }
        }
        SecurityContextHolder.clearContext();
    }

    private static boolean hasAuthority(Authentication auth, String authority) {
        for (GrantedAuthority a : auth.getAuthorities()) {
            if (authority.equals(a.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    private static HttpSession rotate(HttpServletRequest request) {
        if (request.getSession(false) != null) {
            request.changeSessionId(); // session fixation protection
            return request.getSession(false);
        }
        return request.getSession(true);
    }

    private static void clearAdminAttributes(HttpSession session) {
        for (String name : List.of(PENDING_USER, VERIFY_FAILURES, AUTH_AT, STEP_UP_AT, STEP_UP_FAILURES, ENROL)) {
            session.removeAttribute(name);
        }
    }

    private static void save(AuthenticatedUser user, List<GrantedAuthority> authorities, HttpServletRequest request,
            HttpServletResponse response) {
        var auth = UsernamePasswordAuthenticationToken.authenticated(user, null, authorities);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        REPOSITORY.saveContext(context, request, response);
    }
}
