package com.daze.admin.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.common.BadRequestException;
import org.junit.jupiter.api.Test;

class SlugsTest {

    @Test
    void accentsAndPunctuationBecomeADashedSlug() {
        assertThat(Slugs.from("Vanilla Latté Top")).isEqualTo("vanilla-latte-top");
        assertThat(Slugs.from("  Piña--Colada!! ")).isEqualTo("pina-colada");
    }

    @Test
    void longNamesAreCutToSixtyWithoutATrailingDash() {
        String slug = Slugs.from("a".repeat(59) + " bbbb");
        assertThat(slug).hasSize(59).doesNotEndWith("-");
        assertThat(Slugs.from("x".repeat(100))).hasSize(60);
    }

    @Test
    void nothingUsableIs400() {
        assertThatThrownBy(() -> Slugs.from("!!!")).isInstanceOf(BadRequestException.class)
                .hasMessage("add a name with some letters or numbers");
        assertThatThrownBy(() -> Slugs.from(null)).isInstanceOf(BadRequestException.class);
    }
}
