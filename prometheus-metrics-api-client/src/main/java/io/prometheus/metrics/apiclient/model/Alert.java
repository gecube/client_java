package io.prometheus.metrics.apiclient.model;

import io.prometheus.metrics.model.snapshots.Labels;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;

/**
 * An active alert from {@code /api/v1/alerts} or an alerting rule's {@code alerts} — the Java
 * counterpart of {@code client_golang}'s {@code v1.Alert}.
 *
 * <p>Annotations are a plain map, not {@link Labels}: annotation keys are not label names, and the
 * {@code Labels} type applies label-name normalization that could distort them.
 */
public final class Alert {

  private final Labels labels;
  private final Map<String, String> annotations;
  private final String state;
  @Nullable private final String activeAt;
  private final String value;

  /** Creates an alert. */
  public Alert(
      Labels labels,
      Map<String, String> annotations,
      String state,
      @Nullable String activeAt,
      String value) {
    this.labels = Objects.requireNonNull(labels, "labels");
    this.annotations =
        Collections.unmodifiableMap(
            new LinkedHashMap<>(Objects.requireNonNull(annotations, "annotations")));
    this.state = Objects.requireNonNull(state, "state");
    this.activeAt = activeAt;
    this.value = value;
  }

  /** The alert's labels, including {@code alertname}. */
  public Labels getLabels() {
    return labels;
  }

  /** The alert's annotations, e.g. {@code summary}. */
  public Map<String, String> getAnnotations() {
    return annotations;
  }

  /** The alert state, e.g. {@code "firing"}, {@code "pending"}, {@code "inactive"}. */
  public String getState() {
    return state;
  }

  /** When the alert became active (RFC 3339), or null. */
  @Nullable
  public String getActiveAt() {
    return activeAt;
  }

  /** The value of the alert expression at evaluation time, as a string. */
  public String getValue() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof Alert)) {
      return false;
    }
    Alert other = (Alert) o;
    return labels.equals(other.labels)
        && annotations.equals(other.annotations)
        && state.equals(other.state)
        && Objects.equals(activeAt, other.activeAt)
        && Objects.equals(value, other.value);
  }

  @Override
  public int hashCode() {
    return Objects.hash(labels, annotations, state, activeAt, value);
  }

  @Override
  public String toString() {
    return "Alert{" + labels + ", state=" + state + "}";
  }
}
