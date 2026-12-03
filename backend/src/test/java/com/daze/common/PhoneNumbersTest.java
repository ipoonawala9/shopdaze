package com.daze.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class PhoneNumbersTest {

    @ParameterizedTest
    @ValueSource(strings = {"9876543210", "098765-43210", "+91 98765 43210", "919876543210", "0091 (98765) 43210", " 98765.43210 "})
    void indianFormsBecomeE164(String raw) {
        assertThat(PhoneNumbers.normalise(raw)).isEqualTo("+919876543210");
    }

    @ParameterizedTest
    @CsvSource({"+1 415 555 0132,+14155550132", "+971501234567,+971501234567", "00442079460958,+442079460958"})
    void keepsOtherCountries(String raw, String expected) {
        assertThat(PhoneNumbers.normalise(raw)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345", "+0123456789", "+91 12345 67890", "5876543210", "+1234", "+12345678901234567", "+1415abc0132", "hello", "-", "()", " . "})
    void rejectsNonsense(String raw) {
        assertThatThrownBy(() -> PhoneNumbers.normalise(raw)).isInstanceOf(BadRequestException.class)
                .hasMessage("enter a valid mobile number with its country code");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void blankIsNull(String raw) {
        assertThat(PhoneNumbers.normalise(raw)).isNull();
    }
}
