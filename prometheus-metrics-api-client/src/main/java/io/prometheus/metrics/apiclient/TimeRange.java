package io.prometheus.metrics.apiclient;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Time range of a range query — the Java counterpart of {@code client_golang}'s {@code v1.Range}.
 */
public final class TimeRange {

  private final Instant start;
  private final Instant end;
  private final Duration step;

  private TimeRange(Instant start, Instant end, Duration step) {
    this.start = Objects.requireNonNull(start, "start");
    this.end = Objects.requireNonNull(end, "end");
    this.step = Objects.requireNonNull(step, "step");
    if (end.isBefore(start)) {
      throw new IllegalArgumentException("end " + end + " is before start " + start);
    }
    if (step.toMillis() <= 0) {
      // Requires at least one millisecond: the step is encoded as decimal seconds with
      // millisecond precision, so a sub-millisecond step would be sent as 0.
      throw new IllegalArgumentException("step must be at least 1ms: " + step);
    }
    if (!Duration.ofMillis(step.toMillis()).equals(step)) {
      // A sub-millisecond remainder would be silently truncated on the wire.
      throw new IllegalArgumentException(
          "step must be a whole number of milliseconds (the step is encoded with millisecond"
              + " precision): "
              + step);
    }
  }

  /**
   * Creates a range with the given resolution step. The step is encoded with millisecond precision
   * and must be a whole number of milliseconds, at least 1ms.
   */
  public static TimeRange of(Instant start, Instant end, Duration step) {
    return new TimeRange(start, end, step);
  }

  /** Start of the range, inclusive. */
  public Instant getStart() {
    return start;
  }

  /** End of the range, inclusive. */
  public Instant getEnd() {
    return end;
  }

  /** Query resolution step; always a whole number of milliseconds (millisecond granularity). */
  public Duration getStep() {
    return step;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof TimeRange)) {
      return false;
    }
    TimeRange other = (TimeRange) o;
    return start.equals(other.start) && end.equals(other.end) && step.equals(other.step);
  }

  @Override
  public int hashCode() {
    return Objects.hash(start, end, step);
  }

  @Override
  public String toString() {
    return "TimeRange{start=" + start + ", end=" + end + ", step=" + step + "}";
  }
}
