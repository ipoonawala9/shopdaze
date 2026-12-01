package com.daze.admin.auth;

import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Guards sensitive admin actions: the session must have passed a step-up (password or authenticator code) in the last
 * 5 minutes, measured on the application clock.
 */
@Component
public class StepUp {

    public static final Duration VALID_FOR = Duration.ofMinutes(5);

    private final Clock clock;

    StepUp(Clock clock) {
        this.clock = clock;
    }

    /** Throws {@link StepUpRequiredException} when there is no step-up on this session or it is 5 minutes old. */
    public void require(HttpSession session) {
        Instant at = AdminSession.stepUpAt(session);
        if (at == null || !clock.instant().isBefore(at.plus(VALID_FOR))) {
            throw new StepUpRequiredException();
        }
    }
}
