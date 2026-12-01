package com.daze.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class TotpTest {

    private static final String SECRET =
            Totp.base32Encode("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

    @Test
    void rfcVectors() {
        assertThat(Totp.code(SECRET, Totp.step(Instant.ofEpochSecond(59)))).isEqualTo("287082");
        assertThat(Totp.code(SECRET, Totp.step(Instant.ofEpochSecond(1111111109L)))).isEqualTo("081804");
        assertThat(Totp.code(SECRET, Totp.step(Instant.ofEpochSecond(1111111111L)))).isEqualTo("050471");
        assertThat(Totp.code(SECRET, Totp.step(Instant.ofEpochSecond(1234567890L)))).isEqualTo("005924");
        assertThat(Totp.code(SECRET, Totp.step(Instant.ofEpochSecond(2000000000L)))).isEqualTo("279037");
    }

    @Test
    void acceptsOneStepEitherSide() {
        Instant now = Instant.ofEpochSecond(1_700_000_000L);
        long step = Totp.step(now);
        assertThat(Totp.verify(SECRET, Totp.code(SECRET, step), now, null)).hasValue(step);
        assertThat(Totp.verify(SECRET, Totp.code(SECRET, step - 1), now, null)).hasValue(step - 1);
        assertThat(Totp.verify(SECRET, Totp.code(SECRET, step + 1), now, null)).hasValue(step + 1);
    }

    @Test
    void rejectsTwoStepsAway() {
        Instant now = Instant.ofEpochSecond(1_700_000_000L);
        long step = Totp.step(now);
        assertThat(Totp.verify(SECRET, Totp.code(SECRET, step - 2), now, null)).isEmpty();
        assertThat(Totp.verify(SECRET, Totp.code(SECRET, step + 2), now, null)).isEmpty();
    }

    @Test
    void rejectsReusedStep() {
        Instant now = Instant.ofEpochSecond(1_700_000_000L);
        long step = Totp.step(now);
        String code = Totp.code(SECRET, step);
        assertThat(Totp.verify(SECRET, code, now, step)).isEmpty();
        assertThat(Totp.verify(SECRET, code, now, step + 1)).isEmpty();
        assertThat(Totp.verify(SECRET, code, now, step - 1)).hasValue(step);
    }

    @Test
    void rejectsNonDigits() {
        Instant now = Instant.ofEpochSecond(1_700_000_000L);
        assertThat(Totp.verify(SECRET, "12345a", now, null)).isEqualTo(OptionalLong.empty());
        assertThat(Totp.verify(SECRET, "1234567", now, null)).isEqualTo(OptionalLong.empty());
        assertThat(Totp.verify(SECRET, null, now, null)).isEqualTo(OptionalLong.empty());
    }

    @Test
    void newSecretIsBase32Of20Bytes() {
        String s = Totp.newSecret();
        assertThat(s).matches("[A-Z2-7]{32}");
        assertThat(Totp.newSecret()).isNotEqualTo(s);
    }

    @Test
    void otpauthUriIsEncoded() {
        assertThat(Totp.otpauthUri("a+b@x.com", "ABC"))
                .isEqualTo("otpauth://totp/Daz%C3%A9:a%2Bb%40x.com?secret=ABC&issuer=Daz%C3%A9&algorithm=SHA1&digits=6&period=30");
    }

    @Test
    void codesAreAsciiDigitsUnderAnyDefaultLocale() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"));
            assertThat(Totp.code(SECRET, Totp.step(Instant.ofEpochSecond(59)))).isEqualTo("287082");
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            // lower-case 'i' upper-cases to dotted 'İ' in Turkish, which isn't Base32
            assertThat(Totp.base32Decode("nbusa5dimvzgk")).isEqualTo("hi there".getBytes(StandardCharsets.US_ASCII));
        } finally {
            Locale.setDefault(before);
        }
    }
}
