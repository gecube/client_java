package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * One series of a range query result — the Java counterpart of {@code client_golang}'s {@code
 * model.SampleStream}.
 */
public final class SampleStream {

  private final Metric metric;
  private final List<SamplePair> values;

  /** Creates a sample stream. */
  public SampleStream(Metric metric, List<SamplePair> values) {
    this.metric = Objects.requireNonNull(metric, "metric");
    this.values =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(values, "values")));
  }

  /** The identity of this series. */
  public Metric getMetric() {
    return metric;
  }

  /**
   * The (timestamp, value) pairs of this series, in the timestamp order the server returned. A
   * series that switched between float and native-histogram samples carries both kinds merged here;
   * use {@link SamplePair#isHistogram()} — or the split views {@link #getFloatValues()} / {@link
   * #getHistograms()} — before reading {@link SamplePair#getValue()}.
   */
  public List<SamplePair> getValues() {
    return values;
  }

  /** Only the float samples of {@link #getValues()} — the shape of Go's {@code Values}. */
  public List<SamplePair> getFloatValues() {
    return filter(false);
  }

  /** Only the native-histogram samples of {@link #getValues()} — Go's {@code Histograms}. */
  public List<SamplePair> getHistograms() {
    return filter(true);
  }

  private List<SamplePair> filter(boolean histograms) {
    List<SamplePair> result = new ArrayList<>();
    for (SamplePair pair : values) {
      if (pair.isHistogram() == histograms) {
        result.add(pair);
      }
    }
    return Collections.unmodifiableList(result);
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof SampleStream)) {
      return false;
    }
    SampleStream other = (SampleStream) o;
    return metric.equals(other.metric) && values.equals(other.values);
  }

  @Override
  public int hashCode() {
    return Objects.hash(metric, values);
  }

  @Override
  public String toString() {
    return metric + " (" + values.size() + " points)";
  }
}
