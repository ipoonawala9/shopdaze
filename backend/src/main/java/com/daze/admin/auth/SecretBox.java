package com.daze.admin.auth;

import com.daze.admin.AdminProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** AES-256-GCM sealing for TOTP secrets. Format {@code [0x01][12-byte nonce][ciphertext+tag]}, AAD = user id. */
@Component
public class SecretBox {

    private static final byte VERSION = 1;
    private static final int NONCE = 12;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final byte[] key;

    public SecretBox(AdminProperties props) {
        this.key = props.keyBytes();
    }

    public byte[] seal(byte[] plain, UUID aad) {
        byte[] nonce = new byte[NONCE];
        RANDOM.nextBytes(nonce);
        try {
            Cipher c = cipher(Cipher.ENCRYPT_MODE, nonce, aad);
            byte[] ct = c.doFinal(plain);
            byte[] out = new byte[1 + NONCE + ct.length];
            out[0] = VERSION;
            System.arraycopy(nonce, 0, out, 1, NONCE);
            System.arraycopy(ct, 0, out, 1 + NONCE, ct.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("could not seal secret", e);
        }
    }

    public byte[] open(byte[] sealed, UUID aad) {
        if (sealed == null || sealed.length < 1 + NONCE + 16 || sealed[0] != VERSION) {
            throw new IllegalStateException("could not open secret");
        }
        try {
            Cipher c = cipher(Cipher.DECRYPT_MODE, Arrays.copyOfRange(sealed, 1, 1 + NONCE), aad);
            return c.doFinal(sealed, 1 + NONCE, sealed.length - 1 - NONCE);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("could not open secret", e);
        }
    }

    private Cipher cipher(int mode, byte[] nonce, UUID aad) throws GeneralSecurityException {
        if (key == null) {
            throw new IllegalStateException("ADMIN_TOTP_KEY is not configured");
        }
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        c.updateAAD(aad.toString().getBytes(StandardCharsets.UTF_8));
        return c;
    }
}
