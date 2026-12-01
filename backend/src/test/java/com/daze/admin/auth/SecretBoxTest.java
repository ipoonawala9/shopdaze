package com.daze.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.admin.AdminProperties;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SecretBoxTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private final SecretBox box = new SecretBox(new AdminProperties("", KEY, "", ""));

    @Test
    void roundTrip() {
        UUID user = UUID.randomUUID();
        byte[] plain = "JBSWY3DPEHPK3PXP".getBytes(StandardCharsets.UTF_8);
        byte[] sealed = box.seal(plain, user);
        assertThat(sealed[0]).isEqualTo((byte) 1);
        assertThat(box.open(sealed, user)).isEqualTo(plain);
    }

    @Test
    void tamperedByteFails() {
        UUID user = UUID.randomUUID();
        byte[] sealed = box.seal("secret".getBytes(StandardCharsets.UTF_8), user);
        sealed[sealed.length - 1] ^= 1;
        assertThatThrownBy(() -> box.open(sealed, user)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void wrongUserFails() {
        byte[] sealed = box.seal("secret".getBytes(StandardCharsets.UTF_8), UUID.randomUUID());
        assertThatThrownBy(() -> box.open(sealed, UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void unknownVersionFails() {
        UUID user = UUID.randomUUID();
        byte[] sealed = box.seal("secret".getBytes(StandardCharsets.UTF_8), user);
        sealed[0] = 2;
        assertThatThrownBy(() -> box.open(sealed, user)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void twoSealsDiffer() {
        UUID user = UUID.randomUUID();
        byte[] plain = "secret".getBytes(StandardCharsets.UTF_8);
        assertThat(box.seal(plain, user)).isNotEqualTo(box.seal(plain, user));
    }
}
