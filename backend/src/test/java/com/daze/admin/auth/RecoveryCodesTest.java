package com.daze.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecoveryCodesTest {

    @Test
    void tenUniqueFormattedCodes() {
        List<String> codes = RecoveryCodes.generate();
        assertThat(codes).hasSize(10);
        assertThat(new HashSet<>(codes)).hasSize(10);
        assertThat(codes).allMatch(c -> c.matches("[abcdefghjkmnpqrstuvwxyz23456789]{5}-[abcdefghjkmnpqrstuvwxyz23456789]{5}"));
    }

    @Test
    void hashIgnoresCaseDashAndSpaces() {
        String h = RecoveryCodes.hash("abcde-fghjk");
        assertThat(h).hasSize(64).matches("[0-9a-f]{64}");
        assertThat(RecoveryCodes.hash("ABCDE-FGHJK")).isEqualTo(h);
        assertThat(RecoveryCodes.hash(" abcde fghjk ")).isEqualTo(h);
        assertThat(RecoveryCodes.hash("abcdefghjk")).isEqualTo(h);
    }
}
