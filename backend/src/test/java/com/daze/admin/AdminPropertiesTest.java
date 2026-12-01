package com.daze.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class AdminPropertiesTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void configuredNeedsPathAndKey() {
        assertThat(new AdminProperties("test-admin-path-0123456789", KEY, "", "").configured()).isTrue();
        assertThat(new AdminProperties("short", KEY, "", "").configured()).isFalse();
        assertThat(new AdminProperties("test-admin-path-0123456789", "", "", "").configured()).isFalse();
        assertThat(new AdminProperties("", "", "", "").configured()).isFalse();
    }

    @Test
    void invalidKeyFailsFast() {
        assertThatThrownBy(() -> new AdminProperties("", "not-base64!!", "", "")).hasMessageContaining("ADMIN_TOTP_KEY");
        assertThatThrownBy(() -> new AdminProperties("", Base64.getEncoder().encodeToString(new byte[16]), "", ""))
                .hasMessageContaining("ADMIN_TOTP_KEY");
    }

    @Test
    void toStringRedactsTheKey() {
        String text = new AdminProperties("test-admin-path-0123456789", KEY, "10.0.0.0/8", "").toString();
        assertThat(text).doesNotContain(KEY).contains("[redacted]").contains("test-admin-path-0123456789");
        assertThat(new AdminProperties("", "", "", "").toString()).contains("[blank]");
    }
}
