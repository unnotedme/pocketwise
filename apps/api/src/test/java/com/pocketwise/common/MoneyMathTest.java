package com.pocketwise.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pocketwise.common.money.MoneyMath;
import java.math.BigDecimal;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyMathTest {

    @Test
    void normalizesWithBankersRounding() {
        assertThat(MoneyMath.normalize(new BigDecimal("2.345"))).isEqualByComparingTo("2.34");
        assertThat(MoneyMath.normalize(new BigDecimal("2.355"))).isEqualByComparingTo("2.36");
        assertThat(MoneyMath.normalize(new BigDecimal("10"))).hasToString("10.00");
    }

    @Test
    void avoidsFloatingPointDrift() {
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < 10; i++) {
            total = total.add(MoneyMath.parse("0.10"));
        }
        assertThat(total).isEqualByComparingTo("1.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e5", "12.345", "abc", "", "1,000.00", "--1"})
    void rejectsInvalidAmounts(String input) {
        assertThatThrownBy(() -> MoneyMath.parse(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"100.00,3", "0.01,2", "1234.57,4", "-10.00,3", "99.99,7"})
    void splitEvenlyAlwaysSumsToTotalAndDiffersByAtMostOneCent(String total, int parts) {
        BigDecimal[] shares = MoneyMath.splitEvenly(new BigDecimal(total), parts);
        BigDecimal sum = Arrays.stream(shares).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum).isEqualByComparingTo(total);
        BigDecimal max = Arrays.stream(shares).max(BigDecimal::compareTo).orElseThrow();
        BigDecimal min = Arrays.stream(shares).min(BigDecimal::compareTo).orElseThrow();
        assertThat(max.subtract(min).abs()).isLessThanOrEqualTo(new BigDecimal("0.01"));
    }

    @Test
    void splitOneHundredThreeWays() {
        assertThat(MoneyMath.splitEvenly(new BigDecimal("100.00"), 3))
                .containsExactly(new BigDecimal("33.34"), new BigDecimal("33.33"), new BigDecimal("33.33"));
    }
}
