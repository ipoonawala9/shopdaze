package com.daze.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.ApiTestSupport;
import com.daze.common.ConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Two signups racing past the "email exists?" check must end in a clean 409, not a 500 that logs the email. */
class SignupRaceTest extends ApiTestSupport {

    @Autowired AuthService auth;

    @Test
    void insertLosingTheRaceIsAConflict() {
        String email = uniqueEmail();
        auth.insertUser(email, "$argon2id$placeholder", "First", null);
        assertThatThrownBy(() -> auth.insertUser(email, "$argon2id$placeholder", "Second", null))
                .isInstanceOf(ConflictException.class)
                .hasMessage("an account with this email already exists");
    }
}
