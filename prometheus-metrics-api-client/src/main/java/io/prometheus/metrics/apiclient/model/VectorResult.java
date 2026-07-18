package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/**
 * An instant vector result — the Java counterpart of {@code client_golang}'s {@code model.Vector}.
 *
 * <p>Equality is value-based and — unlike the {@code List}-contract equality of {@link ListResult}
 * — includes the server {@code warnings} and {@code infos} annotations.
 */
public final class VectorResult extends QueryResult implements Iterable<Sample> {

  private final List<Sample> samples;

  /** Creates a vector result. */
  public VectorResult(List<Sample> samples, List<String> warnings, List<String> infos) {
    super(warnings, infos);
    this.samples =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(samples, "samples")));
  }

  @Override
  public ResultType getResultType() {
    return ResultType.VECTOR;
  }

  /** The samples of this vector; empty if the query matched nothing. */
  public List<Sample> getSamples() {
    return samples;
  }

  @Override
  public Iterator<Sample> iterator() {
    return samples.iterator();
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof VectorResult)) {
      return false;
    }
    VectorResult other = (VectorResult) o;
    return samples.equals(other.samples)
        && getWarnings().equals(other.getWarnings())
        && getInfos().equals(other.getInfos());
  }

  @Override
  public int hashCode() {
    return Objects.hash(samples, getWarnings(), getInfos());
  }

  @Override
  public String toString() {
    return "VectorResult{" + samples.size() + " samples}";
  }
}
