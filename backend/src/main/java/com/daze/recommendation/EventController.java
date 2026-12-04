package com.daze.recommendation;

import com.daze.config.DazeProperties;
import com.daze.recommendation.dto.EventRequest;
import com.daze.security.AuthenticatedUser;
import com.daze.user.Role;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Browsing events. Without the storefront's "accept all" consent cookie nothing is stored and no cookie is set;
 * the answer is 204 either way, so the response says nothing about what was kept.
 */
@RestController
class EventController {

    static final String CONSENT_COOKIE = "daze_consent";
    static final String ANON_COOKIE = "daze_aid";
    static final Duration ANON_MAX_AGE = Duration.ofDays(365);

    private final EventService events;
    private final DazeProperties props;

    EventController(EventService events, DazeProperties props) {
        this.events = events;
        this.props = props;
    }

    @PostMapping("/api/events")
    ResponseEntity<Void> record(@Valid @RequestBody EventRequest req, @AuthenticationPrincipal AuthenticatedUser me,
            HttpServletRequest request, HttpServletResponse response) {
        if (!consented(request)) {
            return ResponseEntity.noContent().build();
        }
        UUID anon = anonId(request);
        if (anon == null) {
            anon = UUID.randomUUID();
            response.addHeader(HttpHeaders.SET_COOKIE, anonCookie(anon.toString(), ANON_MAX_AGE));
        }
        UUID user = me != null && me.role() == Role.CUSTOMER ? me.id() : null;
        events.record(req.type(), req.slug(), user, anon);
        return ResponseEntity.noContent().build();
    }

    /** Consent withdrawn: forget this browser's events and its anonymous id, and a signed-in shopper's own events. */
    @PostMapping("/api/events/forget")
    ResponseEntity<Void> forget(@AuthenticationPrincipal AuthenticatedUser me, HttpServletRequest request,
            HttpServletResponse response) {
        if (me != null && me.role() == Role.CUSTOMER) {
            events.forgetShopper(me.id());
        }
        UUID anon = anonId(request);
        if (anon != null) {
            events.forgetBrowser(anon);
            response.addHeader(HttpHeaders.SET_COOKIE, anonCookie("", Duration.ZERO));
        }
        return ResponseEntity.noContent().build();
    }

    private String anonCookie(String value, Duration maxAge) {
        return ResponseCookie.from(ANON_COOKIE, value)
                .httpOnly(true).secure(props.cookies().secure()).sameSite("Lax").path("/").maxAge(maxAge)
                .build().toString();
    }

    private static UUID anonId(HttpServletRequest request) {
        String v = cookie(request, ANON_COOKIE);
        if (v == null || v.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(v);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static boolean consented(HttpServletRequest request) {
        return "all".equals(cookie(request, CONSENT_COOKIE));
    }

    private static String cookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie c : cookies) {
            if (name.equals(c.getName())) {
                return c.getValue();
            }
        }
        return null;
    }
}
