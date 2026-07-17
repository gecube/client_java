package io.prometheus.metrics.apiclient.model;

import io.prometheus.metrics.model.snapshots.Labels;
import java.util.Objects;

/**
 * A single exemplar from {@code /api/v1/query_exemplars} — a sampled value with its own labels
 * (typically a {@code trace_id}) and timestamp.
 */
public final class Exemplar {

  private final Labels labels;
  private final double value;
  private final long timestampMillis;

  /** Creates an exemplar. */
  public Exemplar(Labels labels, double value, long timestampMillis) {
    this.labels = Objects.requireNonNull(labels, "labels");
    this.value = value;
    this.timestampMillis = timestampMillis;
  }

  /** The exemplar's labels, e.g. {@code trace_id}. */
  public Labels getLabels() {
    return labels;
  }

  /** The exemplar value. */
  public double getValue() {
    return value;
  }

  /** The exemplar timestamp in epoch milliseconds. */
  public long getTimestampMillis() {
    return timestampMillis;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof Exemplar)) {
      return false;
    }
    Exemplar other = (Exemplar) o;
    return labels.equals(other.labels)
        && Double.compare(value, other.value) == 0
        && timestampMillis == other.timestampMillis;
  }

  @Override
  public int hashCode() {
    return Objects.hash(labels, value, timestampMillis);
  }

  @Override
  public String toString() {
    return labels + " => " + value + " @" + timestampMillis;
  }
}
