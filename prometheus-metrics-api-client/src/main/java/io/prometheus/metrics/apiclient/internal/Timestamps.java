package io.prometheus.metrics.apiclient.internal;

import java.util.Locale;

/**
 * Formats epoch timestamps as plain decimal seconds.
 *
 * <p>Never produces scientific notation: {@code Double.toString(1.784144612388E9)} yields {@code
 * "1.784144612388E9"}, which Prometheus happens to accept (Go's lenient {@code ParseFloat}) but
 * stricter API-compatible backends reject — VictoriaMetrics v1.145+ responds 422 (see
 * linkedin/cruise-control#2389).
 */
public final class Timestamps {

  private Timestamps() {}

  /** Formats epoch milliseconds as decimal seconds, e.g. {@code "1784144612.388"}. */
  public static String format(long epochMillis) {
    if (epochMillis == Long.MIN_VALUE) {
      // -Long.MIN_VALUE overflows back to Long.MIN_VALUE, so the negation below would recurse
      // forever. The value is a single constant, so format it as one.
      return "-9223372036854775.808";
    }
    if (epochMillis < 0) {
      return "-" + format(-epochMillis);
    }
    long seconds = epochMillis / 1000;
    long millis = epochMillis % 1000;
    if (millis == 0) {
      return Long.toString(seconds);
    }
    return String.format(Locale.ROOT, "%d.%03d", seconds, millis);
  }
}
