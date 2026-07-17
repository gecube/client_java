package io.prometheus.metrics.apiclient.model;

import io.prometheus.metrics.model.snapshots.Labels;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A recording or alerting rule from {@code /api/v1/rules}. Go models these as two distinct types
 * ({@code v1.RecordingRule} / {@code v1.AlertingRule}); this carries both shapes with a {@link
 * #getType()} discriminator, since they share most fields. Alerting-only fields ({@code duration},
 * {@code state}, {@code alerts}) are empty/default on recording rules.
 */
public final class Rule {

  /** The kind of rule. */
  public enum Type {
    RECORDING,
    ALERTING
  }

  private final Type type;
  private final String name;
  private final String query;
  private final Labels labels;
  private final String health;
  private final String state;
  private final String lastError;
  private final double duration;
  private final double evaluationTime;
  private final String lastEvaluation;
  private final Map<String, String> annotations;
  private final List<Alert> alerts;

  /** Creates a rule. */
  public Rule(
      Type type,
      String name,
      String query,
      Labels labels,
      String health,
      String state,
      String lastError,
      double duration,
      double evaluationTime,
      String lastEvaluation,
      Map<String, String> annotations,
      List<Alert> alerts) {
    this.type = Objects.requireNonNull(type, "type");
    this.name = Objects.requireNonNull(name, "name");
    this.query = Objects.requireNonNull(query, "query");
    this.labels = Objects.requireNonNull(labels, "labels");
    this.health = Objects.requireNonNull(health, "health");
    this.state = Objects.requireNonNull(state, "state");
    this.lastError = Objects.requireNonNull(lastError, "lastError");
    this.duration = duration;
    this.evaluationTime = evaluationTime;
    this.lastEvaluation = Objects.requireNonNull(lastEvaluation, "lastEvaluation");
    this.annotations =
        Collections.unmodifiableMap(
            new LinkedHashMap<>(Objects.requireNonNull(annotations, "annotations")));
    this.alerts =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(alerts, "alerts")));
  }

  /** Whether this is a recording or alerting rule. */
  public Type getType() {
    return type;
  }

  /** The rule name (the recorded metric name, or the alert name). */
  public String getName() {
    return name;
  }

  /** The PromQL expression. */
  public String getQuery() {
    return query;
  }

  /** The rule's labels. */
  public Labels getLabels() {
    return labels;
  }

  /** The rule health, e.g. {@code "ok"}, {@code "err"}, {@code "unknown"}. */
  public String getHealth() {
    return health;
  }

  /** Alerting rules only: the rule state ({@code firing}, {@code pending}, {@code inactive}). */
  public String getState() {
    return state;
  }

  /** The last evaluation error, or an empty string if the last evaluation succeeded. */
  public String getLastError() {
    return lastError;
  }

  /** Alerting rules only: the {@code for} duration in seconds; 0 on recording rules. */
  public double getDuration() {
    return duration;
  }

  /** The duration of the last evaluation, in seconds. */
  public double getEvaluationTime() {
    return evaluationTime;
  }

  /** The timestamp of the last evaluation (RFC 3339); empty if never evaluated. */
  public String getLastEvaluation() {
    return lastEvaluation;
  }

  /** Alerting rules only: the annotations; empty on recording rules. */
  public Map<String, String> getAnnotations() {
    return annotations;
  }

  /** Alerting rules only: the currently active alerts; empty on recording rules. */
  public List<Alert> getAlerts() {
    return alerts;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof Rule)) {
      return false;
    }
    Rule other = (Rule) o;
    return type == other.type
        && name.equals(other.name)
        && query.equals(other.query)
        && labels.equals(other.labels)
        && health.equals(other.health)
        && state.equals(other.state)
        && lastError.equals(other.lastError)
        && Double.compare(duration, other.duration) == 0
        && Double.compare(evaluationTime, other.evaluationTime) == 0
        && lastEvaluation.equals(other.lastEvaluation)
        && annotations.equals(other.annotations)
        && alerts.equals(other.alerts);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        type,
        name,
        query,
        labels,
        health,
        state,
        lastError,
        duration,
        evaluationTime,
        lastEvaluation,
        annotations,
        alerts);
  }

  @Override
  public String toString() {
    return "Rule{" + type + " " + name + "}";
  }
}
