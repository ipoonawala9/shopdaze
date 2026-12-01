package com.daze.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LikeEscapeTest {

    @Test
    void escapesWildcards() {
        assertThat(LikeEscape.contains("50%_off")).isEqualTo("%50\\%\\_off%");
        assertThat(LikeEscape.contains("a\\b")).isEqualTo("%a\\\\b%");
    }

    @Test
    void trimsAndCuts() {
        assertThat(LikeEscape.contains("  hi  ")).isEqualTo("%hi%");
        assertThat(LikeEscape.contains("x".repeat(150))).isEqualTo("%" + "x".repeat(100) + "%");
    }
}
