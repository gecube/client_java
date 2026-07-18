package io.prometheus.metrics.apiclient.model;

import java.util.Objects;

/**
 * One bucket of a native histogram sample, as returned in a query result: the boundary inclusivity
 * flag, the lower and upper bounds, and the count.
 */
public final class HistogramBucket {

  private final int boundaries;
  private final double lowerBound;
  private final double upperBound;
  private final double count;

  /** Creates a bucket. */
  public HistogramBucket(int boundaries, double lowerBound, double upperBound, double count) {
    this.boundaries = boundaries;
    this.lowerBound = lowerBound;
    this.upperBound = upperBound;
    this.count = count;
  }

  /**
   * The boundary inclusivity flag as defined by the Prometheus API: {@code 0} = open left, closed
   * right; {@code 1} = closed left, open right; {@code 2} = open both; {@code 3} = closed both.
   */
  public int getBoundaries() {
    return boundaries;
  }

  /** The lower bound of the bucket. */
  public double getLowerBound() {
    return lowerBound;
  }

  /** The upper bound of the bucket. */
  public double getUpperBound() {
    return upperBound;
  }

  /** The number of observations in the bucket. */
  public double getCount() {
    return count;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof HistogramBucket)) {
      return false;
    }
    HistogramBucket other = (HistogramBucket) o;
    return boundaries == other.boundaries
        && Double.compare(lowerBound, other.lowerBound) == 0
        && Double.compare(upperBound, other.upperBound) == 0
        && Double.compare(count, other.count) == 0;
  }

  @Override
  public int hashCode() {
    return Objects.hash(boundaries, lowerBound, upperBound, count);
  }

  @Override
  public String toString() {
    // Brackets follow the boundaries flag: 0=(l,u], 1=[l,u), 2=(l,u), 3=[l,u].
    boolean closedLeft = boundaries == 1 || boundaries == 3;
    boolean closedRight = boundaries == 0 || boundaries == 3;
    return "HistogramBucket{"
        + (closedLeft ? "[" : "(")
        + lowerBound
        + ", "
        + upperBound
        + (closedRight ? "]" : ")")
        + "="
        + count
        + "}";
  }
}
