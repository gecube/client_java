package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The exemplars of one series from {@code /api/v1/query_exemplars} — the Java counterpart of {@code
 * client_golang}'s {@code v1.ExemplarQueryResult}.
 */
public final class ExemplarSeries {

  private final Metric series;
  private final List<Exemplar> exemplars;

  /** Creates an exemplar series. */
  public ExemplarSeries(Metric series, List<Exemplar> exemplars) {
    this.series = Objects.requireNonNull(series, "series");
    this.exemplars =
        Collections.unmodifiableList(
            new ArrayList<>(Objects.requireNonNull(exemplars, "exemplars")));
  }

  /** The identity of the series the exemplars belong to. */
  public Metric getSeries() {
    return series;
  }

  /** The exemplars of this series. */
  public List<Exemplar> getExemplars() {
    return exemplars;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof ExemplarSeries)) {
      return false;
    }
    ExemplarSeries other = (ExemplarSeries) o;
    return series.equals(other.series) && exemplars.equals(other.exemplars);
  }

  @Override
  public int hashCode() {
    return Objects.hash(series, exemplars);
  }

  @Override
  public String toString() {
    return "ExemplarSeries{" + series + ", exemplars=" + exemplars.size() + "}";
  }
}
