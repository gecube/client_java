package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Result of an instant or range query — the Java counterpart of {@code client_golang}'s {@code
 * model.Value}.
 *
 * <p>Where Go callers type-switch on {@code model.Value}, Java callers inspect {@link
 * #getResultType()} and downcast with {@link #asVector()}, {@link #asMatrix()}, {@link
 * #asScalar()}, or {@link #asString()}. Go returns warnings as a second return value; in Java they
 * are carried on the result via {@link #getWarnings()}.
 */
public abstract class QueryResult {

  private final List<String> warnings;
  private final List<String> infos;

  QueryResult(List<String> warnings, List<String> infos) {
    this.warnings = Collections.unmodifiableList(new ArrayList<>(warnings));
    this.infos = Collections.unmodifiableList(new ArrayList<>(infos));
  }

  /** The type of this result, matching the {@code resultType} field on the wire. */
  public abstract ResultType getResultType();

  /** Server warnings attached to the response; empty if none. */
  public List<String> getWarnings() {
    return warnings;
  }

  /** Server info annotations attached to the response; empty if none. */
  public List<String> getInfos() {
    return infos;
  }

  /** This result as a vector, or {@link IllegalStateException} if it is not one. */
  public VectorResult asVector() {
    return cast(VectorResult.class);
  }

  /** This result as a matrix, or {@link IllegalStateException} if it is not one. */
  public MatrixResult asMatrix() {
    return cast(MatrixResult.class);
  }

  /** This result as a scalar, or {@link IllegalStateException} if it is not one. */
  public ScalarResult asScalar() {
    return cast(ScalarResult.class);
  }

  /** This result as a string, or {@link IllegalStateException} if it is not one. */
  public StringResult asString() {
    return cast(StringResult.class);
  }

  private <T extends QueryResult> T cast(Class<T> type) {
    if (!type.isInstance(this)) {
      throw new IllegalStateException(
          "result type is " + getResultType() + ", not " + type.getSimpleName());
    }
    return type.cast(this);
  }
}
