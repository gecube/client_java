package io.prometheus.metrics.apiclient.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TimestampsTest {

  @Test
  void millisecondPrecisionIsPlainDecimal() {
    // Double.toString(1.784144612388E9) == "1.784144612388E9" — the cruise-control#2389 bug.
    assertThat(Timestamps.format(1784144612388L)).isEqualTo("1784144612.388");
  }

  @Test
  void wholeSecondsHaveNoFraction() {
    assertThat(Timestamps.format(1784144612000L)).isEqualTo("1784144612");
  }

  @Test
  void subSecondMillisAreZeroPadded() {
    assertThat(Timestamps.format(1784144612005L)).isEqualTo("1784144612.005");
  }

  @Test
  void preEpochTimestampsKeepDecimalForm() {
    assertThat(Timestamps.format(-1500L)).isEqualTo("-1.500");
  }

  @Test
  void extremeValuesDoNotOverflow() {
    // -Long.MIN_VALUE == Long.MIN_VALUE, so naive negation used to recurse forever.
    assertThat(Timestamps.format(Long.MIN_VALUE)).isEqualTo("-9223372036854775.808");
    assertThat(Timestamps.format(Long.MIN_VALUE + 1)).isEqualTo("-9223372036854775.807");
    assertThat(Timestamps.format(Long.MAX_VALUE)).isEqualTo("9223372036854775.807");
  }

  @Test
  void neverProducesScientificNotation() {
    for (long millis = 1; millis < 4_000_000_000_000L; millis = millis * 7 + 13) {
      assertThat(Timestamps.format(millis)).doesNotContain("E").doesNotContain("e");
    }
  }
}
