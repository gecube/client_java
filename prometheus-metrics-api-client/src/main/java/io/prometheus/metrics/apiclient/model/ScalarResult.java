package io.prometheus.metrics.apiclient.model;

import java.util.List;
import java.util.Objects;

/**
 * A scalar result — the Java counterpart of {@code client_golang}'s {@code model.Scalar}.
 *
 * <p>Equality is value-based and — unlike the {@code List}-contract equality of {@link ListResult}
 * — includes the server {@code warnings} and {@code infos} annotations.
 */
public final class ScalarResult extends QueryResult {

  private final long timestampMillis;
  private final double value;

  /** Creates a scalar result. */
  public ScalarResult(
      long timestampMillis, double value, List<String> warnings, List<String> infos) {
    super(warnings, infos);
    this.timestampMillis = timestampMillis;
    this.value = value;
  }

  @Override
  public ResultType getResultType() {
    return ResultType.SCALAR;
  }

  /** The evaluation timestamp in epoch milliseconds. */
  public long getTimestampMillis() {
    return timestampMillis;
  }

  /** The scalar value. */
  public double getValue() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof ScalarResult)) {
      return false;
    }
    ScalarResult other = (ScalarResult) o;
    return timestampMillis == other.timestampMillis
        && Double.compare(value, other.value) == 0
        && getWarnings().equals(other.getWarnings())
        && getInfos().equals(other.getInfos());
  }

  @Override
  public int hashCode() {
    return Objects.hash(timestampMillis, value, getWarnings(), getInfos());
  }

  @Override
  public String toString() {
    return "ScalarResult{" + value + " @" + timestampMillis + "}";
  }
}
