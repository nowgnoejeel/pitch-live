package com.pitchlive.api.player;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PreferredFootTests {

    @ParameterizedTest
    @CsvSource({
            "7, 2,", // 10번 미만
            "7, 3, LEFT",
            "6, 4,", // 66% 미만이고 25번 미만
            "12, 12,",
            "13, 12, BOTH",
            "66, 34, LEFT",
            "65, 35, BOTH",
            "34, 66, RIGHT",
            "0, 0,"
    })
    void preferredFoot(int left, int right, PreferredFoot expected) {
        assertThat(PreferredFoot.of(left, right)).isEqualTo(expected);
    }
}
