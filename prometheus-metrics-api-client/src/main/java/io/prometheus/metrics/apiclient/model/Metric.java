package io.prometheus.metrics.apiclient.model;

import io.prometheus.metrics.model.snapshots.Labels;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;

/**
 * Identity of a series in a query result — the Java counterpart of {@code client_golang}'s {@code
 * model.Metric}.
 *
 * <p>Go represents the metric as a label map including {@code __name__}; in {@code client_java}'s
 * paradigm the metric name is not a label (and {@link Labels} rejects reserved double-underscore
 * names), so the name is carried separately here. The name is null when the query aggregated it
 * away, e.g. after {@code sum()} or {@code rate()}.
 *
 * <p>Other reserved (double-underscore) labels can legitimately appear in a result — for example
 * {@code label_replace(up, "__tmp", ...)} produces a {@code __tmp} label. Since {@link Labels}
 * rejects those names, they are carried separately in {@link #getReservedLabels()}.
 */
public final class Metric {

  @Nullable private final String name;
  private final Labels labels;
  private final Map<String, String> reservedLabels;

  /** Creates a metric identity; {@code name} may be null for aggregated results. */
  public Metric(@Nullable String name, Labels labels) {
    this(name, labels, Collections.<String, String>emptyMap());
  }

  /** Creates a metric identity with reserved (double-underscore) labels. */
  public Metric(@Nullable String name, Labels labels, Map<String, String> reservedLabels) {
    this.name = name;
    this.labels = Objects.requireNonNull(labels, "labels");
    this.reservedLabels =
        Collections.unmodifiableMap(
            new LinkedHashMap<>(Objects.requireNonNull(reservedLabels, "reservedLabels")));
  }

  /** The metric name from {@code __name__}, or null if the query aggregated it away. */
  @Nullable
  public String getName() {
    return name;
  }

  /** The label set, not including {@code __name__} or other reserved labels. */
  public Labels getLabels() {
    return labels;
  }

  /**
   * Reserved (double-underscore) labels other than {@code __name__}, e.g. a {@code __tmp} label
   * produced by {@code label_replace}. Usually empty.
   */
  public Map<String, String> getReservedLabels() {
    return reservedLabels;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof Metric)) {
      return false;
    }
    Metric other = (Metric) o;
    return Objects.equals(name, other.name)
        && labels.equals(other.labels)
        && reservedLabels.equals(other.reservedLabels);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, labels, reservedLabels);
  }

  @Override
  public String toString() {
    return (name == null ? "" : name) + labels;
  }
}
