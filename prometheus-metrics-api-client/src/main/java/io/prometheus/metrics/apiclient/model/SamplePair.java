package io.prometheus.metrics.apiclient.model;

import java.util.Objects;
import javax.annotation.Nullable;

/**
 * A (timestamp, value) pair within a sample stream — the Java counterpart of {@code
 * client_golang}'s {@code model.SamplePair}. Carries either a floating-point {@link #getValue()
 * value} or a native {@link #getHistogram() histogram}; use {@link #isHistogram()} to tell which.
 */
public final class SamplePair {

  private final long timestampMillis;
  private final double value;
  @Nullable private final Histogram histogram;

  /** Creates a floating-point pair. */
  public SamplePair(long timestampMillis, double value) {
    this.timestampMillis = timestampMillis;
    this.value = value;
    this.histogram = null;
  }

  /** Creates a native-histogram pair. */
  public SamplePair(long timestampMillis, Histogram histogram) {
    this.timestampMillis = timestampMillis;
    this.value = Double.NaN;
    this.histogram = Objects.requireNonNull(histogram, "histogram");
  }

  /** The sample timestamp in epoch milliseconds. */
  public long getTimestampMillis() {
    return timestampMillis;
  }

  /** The floating-point sample value; {@code NaN} for a histogram pair. */
  public double getValue() {
    return value;
  }

  /** Whether this pair carries a native histogram rather than a floating-point value. */
  public boolean isHistogram() {
    return histogram != null;
  }

  /** The native histogram value, or null for a floating-point pair. */
  @Nullable
  public Histogram getHistogram() {
    return histogram;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof SamplePair)) {
      return false;
    }
    SamplePair other = (SamplePair) o;
    return timestampMillis == other.timestampMillis
        && Double.compare(value, other.value) == 0
        && Objects.equals(histogram, other.histogram);
  }

  @Override
  public int hashCode() {
    return Objects.hash(timestampMillis, value, histogram);
  }

  @Override
  public String toString() {
    return (histogram != null ? histogram.toString() : Double.toString(value))
        + " @"
        + timestampMillis;
  }
}
