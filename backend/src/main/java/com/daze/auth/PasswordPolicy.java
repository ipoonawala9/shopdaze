package com.daze.auth;

import com.daze.common.BadRequestException;
import org.springframework.stereotype.Component;

@Component
public class PasswordPolicy {

    public static final int MIN = 10;
    public static final int MAX = 128;

    private final PwnedPasswordChecker pwned;

    public PasswordPolicy(PwnedPasswordChecker pwned) {
        this.pwned = pwned;
    }

    public void validate(String raw) {
        if (raw == null || raw.length() < MIN || raw.length() > MAX) {
            throw new BadRequestException("password must be 10–128 characters");
        }
        if (pwned.isPwned(raw)) {
            throw new BadRequestException("this password has appeared in a data breach — choose another");
        }
    }
}
