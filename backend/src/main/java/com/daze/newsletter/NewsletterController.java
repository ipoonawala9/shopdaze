package com.daze.newsletter;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** "join the club": stores consented emails. Same response whether new or already subscribed. */
@RestController
class NewsletterController {

    record SubscribeRequest(@NotBlank @Email @Size(max = 254) String email) {
        SubscribeRequest {
            email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
        }
    }

    private final JdbcClient jdbc;
    private final Clock clock;

    NewsletterController(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @PostMapping("/api/newsletter")
    ResponseEntity<Map<String, String>> subscribe(@Valid @RequestBody SubscribeRequest req) {
        jdbc.sql("insert into newsletter_subscribers (email, consent_at) values (:email, :now) on conflict (email) do nothing")
                .param("email", req.email()).param("now", Timestamp.from(clock.instant())).update();
        return ResponseEntity.accepted().body(Map.of("message", "you're in!"));
    }
}
