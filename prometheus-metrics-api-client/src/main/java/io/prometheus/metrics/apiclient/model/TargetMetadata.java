package io.prometheus.metrics.apiclient.model;

import io.prometheus.metrics.model.snapshots.Labels;
import java.util.Objects;

/**
 * A metric-metadata entry scoped to a target, from {@code /api/v1/targets/metadata} — the Java
 * counterpart of {@code client_golang}'s {@code v1.MetricMetadata}.
 */
public final class TargetMetadata {

  private final Labels target;
  private final String metric;
  private final Metadata metadata;

  /** Creates a target metadata entry. */
  public TargetMetadata(Labels target, String metric, Metadata metadata) {
    this.target = Objects.requireNonNull(target, "target");
    this.metric = Objects.requireNonNull(metric, "metric");
    this.metadata = Objects.requireNonNull(metadata, "metadata");
  }

  /** The identifying labels of the target this metadata came from. */
  public Labels getTarget() {
    return target;
  }

  /** The metric family name. */
  public String getMetric() {
    return metric;
  }

  /** The type, help, and unit. */
  public Metadata getMetadata() {
    return metadata;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof TargetMetadata)) {
      return false;
    }
    TargetMetadata other = (TargetMetadata) o;
    return target.equals(other.target)
        && metric.equals(other.metric)
        && metadata.equals(other.metadata);
  }

  @Override
  public int hashCode() {
    return Objects.hash(target, metric, metadata);
  }

  @Override
  public String toString() {
    return "TargetMetadata{" + metric + " @" + target + "}";
  }
}
