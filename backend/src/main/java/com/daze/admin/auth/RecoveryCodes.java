package com.daze.admin.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** One-time recovery codes: shown as {@code xxxxx-xxxxx}, stored only as SHA-256 hashes. */
public final class RecoveryCodes {

    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private RecoveryCodes() {}

    public static List<String> generate() {
        Set<String> codes = new LinkedHashSet<>();
        while (codes.size() < 10) {
            StringBuilder sb = new StringBuilder(11);
            for (int i = 0; i < 10; i++) {
                if (i == 5) {
                    sb.append('-');
                }
                sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            }
            codes.add(sb.toString());
        }
        return new ArrayList<>(codes);
    }

    public static String hash(String code) {
        String norm = code.toLowerCase(Locale.ROOT).replace("-", "").replace(" ", "");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(norm.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
