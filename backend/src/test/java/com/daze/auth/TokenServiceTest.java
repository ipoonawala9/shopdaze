package com.daze.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.common.BadRequestException;
import com.daze.support.TestBeans.MutableClock;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class TokenServiceTest extends ApiTestSupport {

    @Autowired TokenService tokens;
    @Autowired MutableClock clock;
    UUID userId;

    @BeforeEach
    void createUser() throws Exception {
        String email = uniqueEmail();
        client().post("/api/auth/signup", Map.of("email", email, "password", "summer-in-goa-2026", "fullName", "D"))
                .andExpect(status().isCreated());
        userId = jdbc.sql("select id from users where email = ?").param(email).query(UUID.class).single();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void storesOnlyHash() throws Exception {
        String raw = tokens.issue(userId, AuthTokenType.RESET_PASSWORD, Duration.ofMinutes(30));
        String expected = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes()));
        var stored = jdbc.sql("select token_hash from auth_tokens where user_id = ? and type = 'RESET_PASSWORD'")
                .param(userId).query(String.class).list();
        assertThat(stored).containsExactly(expected);
        assertThat(stored).doesNotContain(raw);
        assertThat(raw).matches("^[A-Za-z0-9_-]{43}$");
    }

    @Test
    void consumeIsSingleUse() {
        String raw = tokens.issue(userId, AuthTokenType.RESET_PASSWORD, Duration.ofMinutes(30));
        assertThat(tokens.consume(raw, AuthTokenType.RESET_PASSWORD)).isEqualTo(userId);
        assertThatThrownBy(() -> tokens.consume(raw, AuthTokenType.RESET_PASSWORD))
                .isInstanceOf(BadRequestException.class).hasMessage("this link is invalid or has expired");
    }

    @Test
    void expiredTokenRejected() {
        String raw = tokens.issue(userId, AuthTokenType.RESET_PASSWORD, Duration.ofMinutes(30));
        clock.advance(Duration.ofMinutes(31));
        assertThatThrownBy(() -> tokens.consume(raw, AuthTokenType.RESET_PASSWORD)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void newTokenInvalidatesOld() {
        String first = tokens.issue(userId, AuthTokenType.RESET_PASSWORD, Duration.ofMinutes(30));
        String second = tokens.issue(userId, AuthTokenType.RESET_PASSWORD, Duration.ofMinutes(30));
        assertThatThrownBy(() -> tokens.consume(first, AuthTokenType.RESET_PASSWORD)).isInstanceOf(BadRequestException.class);
        assertThat(tokens.consume(second, AuthTokenType.RESET_PASSWORD)).isEqualTo(userId);
    }

    @Test
    void wrongTypeRejected() {
        String raw = tokens.issue(userId, AuthTokenType.VERIFY_EMAIL, Duration.ofHours(24));
        assertThatThrownBy(() -> tokens.consume(raw, AuthTokenType.RESET_PASSWORD)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void garbageTokenRejected() {
        assertThatThrownBy(() -> tokens.consume("not-a-real-token", AuthTokenType.RESET_PASSWORD))
                .isInstanceOf(BadRequestException.class);
    }
}
