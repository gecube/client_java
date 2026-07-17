package io.prometheus.metrics.apiclient.model;

import java.util.List;
import java.util.Objects;

/**
 * A string result — the Java counterpart of {@code client_golang}'s {@code model.String}.
 *
 * <p>Equality is value-based and — unlike the {@code List}-contract equality of {@link ListResult}
 * — includes the server {@code warnings} and {@code infos} annotations.
 */
public final class StringResult extends QueryResult {

  private final long timestampMillis;
  private final String value;

  /** Creates a string result. */
  public StringResult(
      long timestampMillis, String value, List<String> warnings, List<String> infos) {
    super(warnings, infos);
    this.timestampMillis = timestampMillis;
    this.value = Objects.requireNonNull(value, "value");
  }

  @Override
  public ResultType getResultType() {
    return ResultType.STRING;
  }

  /** The evaluation timestamp in epoch milliseconds. */
  public long getTimestampMillis() {
    return timestampMillis;
  }

  /** The string value. */
  public String getValue() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof StringResult)) {
      return false;
    }
    StringResult other = (StringResult) o;
    return timestampMillis == other.timestampMillis
        && value.equals(other.value)
        && getWarnings().equals(other.getWarnings())
        && getInfos().equals(other.getInfos());
  }

  @Override
  public int hashCode() {
    return Objects.hash(timestampMillis, value, getWarnings(), getInfos());
  }

  @Override
  public String toString() {
    return "StringResult{" + value + " @" + timestampMillis + "}";
  }
}
