package com.daze.auth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.common.BadRequestException;
import org.junit.jupiter.api.Test;

class PasswordPolicyTest {

    private final PasswordPolicy policy = new PasswordPolicy(raw -> raw.equals("iloveyou12345"));

    @Test
    void tooShort() {
        assertThatThrownBy(() -> policy.validate("123456789"))
                .isInstanceOf(BadRequestException.class).hasMessage("password must be 10–128 characters");
    }

    @Test
    void tooLong() {
        assertThatThrownBy(() -> policy.validate("a".repeat(129)))
                .isInstanceOf(BadRequestException.class).hasMessage("password must be 10–128 characters");
    }

    @Test
    void pwned() {
        assertThatThrownBy(() -> policy.validate("iloveyou12345"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("this password has appeared in a data breach — choose another");
    }

    @Test
    void valid() {
        assertThatCode(() -> policy.validate("summer-in-goa-2026")).doesNotThrowAnyException();
    }
}
