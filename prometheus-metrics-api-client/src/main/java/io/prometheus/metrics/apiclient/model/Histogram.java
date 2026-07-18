package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A native histogram value carried by a {@link Sample} or {@link SamplePair}, as returned in a
 * query result: the total count, the sum of observations, and the buckets.
 */
public final class Histogram {

  private final double count;
  private final double sum;
  private final List<HistogramBucket> buckets;

  /** Creates a native histogram value. */
  public Histogram(double count, double sum, List<HistogramBucket> buckets) {
    this.count = count;
    this.sum = sum;
    this.buckets =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(buckets, "buckets")));
  }

  /** The total number of observations. */
  public double getCount() {
    return count;
  }

  /** The sum of all observed values. */
  public double getSum() {
    return sum;
  }

  /** The buckets. */
  public List<HistogramBucket> getBuckets() {
    return buckets;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof Histogram)) {
      return false;
    }
    Histogram other = (Histogram) o;
    return Double.compare(count, other.count) == 0
        && Double.compare(sum, other.sum) == 0
        && buckets.equals(other.buckets);
  }

  @Override
  public int hashCode() {
    return Objects.hash(count, sum, buckets);
  }

  @Override
  public String toString() {
    return "Histogram{count=" + count + ", sum=" + sum + ", buckets=" + buckets.size() + "}";
  }
}
