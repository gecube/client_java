package io.prometheus.metrics.apiclient.model;

import java.util.Objects;
import javax.annotation.Nullable;

/**
 * A single sample of an instant vector — the Java counterpart of {@code client_golang}'s {@code
 * model.Sample}.
 *
 * <p>Timestamps are epoch milliseconds carried as {@code long}: the API serializes timestamps as
 * decimal seconds, and holding them as {@code double} invites the {@code Double.toString()}
 * scientific-notation bug this module exists to prevent. A sample carries either a floating-point
 * {@link #getValue() value} or a native {@link #getHistogram() histogram}; use {@link
 * #isHistogram()} to tell which.
 */
public final class Sample {

  private final Metric metric;
  private final double value;
  private final long timestampMillis;
  @Nullable private final Histogram histogram;

  /** Creates a floating-point sample. */
  public Sample(Metric metric, double value, long timestampMillis) {
    this.metric = Objects.requireNonNull(metric, "metric");
    this.value = value;
    this.timestampMillis = timestampMillis;
    this.histogram = null;
  }

  /** Creates a native-histogram sample. */
  public Sample(Metric metric, Histogram histogram, long timestampMillis) {
    this.metric = Objects.requireNonNull(metric, "metric");
    this.value = Double.NaN;
    this.timestampMillis = timestampMillis;
    this.histogram = Objects.requireNonNull(histogram, "histogram");
  }

  /** The identity of the series this sample belongs to. */
  public Metric getMetric() {
    return metric;
  }

  /** The floating-point sample value; {@code NaN} for a histogram sample. */
  public double getValue() {
    return value;
  }

  /** Whether this sample carries a native histogram rather than a floating-point value. */
  public boolean isHistogram() {
    return histogram != null;
  }

  /** The native histogram value, or null for a floating-point sample. */
  @Nullable
  public Histogram getHistogram() {
    return histogram;
  }

  /** The sample timestamp in epoch milliseconds. */
  public long getTimestampMillis() {
    return timestampMillis;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof Sample)) {
      return false;
    }
    Sample other = (Sample) o;
    return metric.equals(other.metric)
        && Double.compare(value, other.value) == 0
        && timestampMillis == other.timestampMillis
        && Objects.equals(histogram, other.histogram);
  }

  @Override
  public int hashCode() {
    return Objects.hash(metric, value, timestampMillis, histogram);
  }

  @Override
  public String toString() {
    return metric
        + " => "
        + (histogram != null ? histogram.toString() : value)
        + " @"
        + timestampMillis;
  }
}
