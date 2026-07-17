package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/**
 * A range query result — the Java counterpart of {@code client_golang}'s {@code model.Matrix}.
 *
 * <p>Equality is value-based and — unlike the {@code List}-contract equality of {@link ListResult}
 * — includes the server {@code warnings} and {@code infos} annotations.
 */
public final class MatrixResult extends QueryResult implements Iterable<SampleStream> {

  private final List<SampleStream> series;

  /** Creates a matrix result. */
  public MatrixResult(List<SampleStream> series, List<String> warnings, List<String> infos) {
    super(warnings, infos);
    this.series =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(series, "series")));
  }

  @Override
  public ResultType getResultType() {
    return ResultType.MATRIX;
  }

  /** The series of this matrix; empty if the query matched nothing. */
  public List<SampleStream> getSeries() {
    return series;
  }

  @Override
  public Iterator<SampleStream> iterator() {
    return series.iterator();
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof MatrixResult)) {
      return false;
    }
    MatrixResult other = (MatrixResult) o;
    return series.equals(other.series)
        && getWarnings().equals(other.getWarnings())
        && getInfos().equals(other.getInfos());
  }

  @Override
  public int hashCode() {
    return Objects.hash(series, getWarnings(), getInfos());
  }

  @Override
  public String toString() {
    return "MatrixResult{" + series.size() + " series}";
  }
}
