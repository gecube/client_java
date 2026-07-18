package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * TSDB cardinality statistics from {@code /api/v1/status/tsdb} — the Java counterpart of {@code
 * client_golang}'s {@code v1.TSDBResult}.
 */
public final class TsdbStatus {

  private final long numSeries;
  private final long numLabelPairs;
  private final long chunkCount;
  private final long minTime;
  private final long maxTime;
  private final List<NameValue> seriesCountByMetricName;
  private final List<NameValue> labelValueCountByLabelName;
  private final List<NameValue> memoryInBytesByLabelName;
  private final List<NameValue> seriesCountByLabelValuePair;

  /** Creates a TSDB status. */
  public TsdbStatus(
      long numSeries,
      long numLabelPairs,
      long chunkCount,
      long minTime,
      long maxTime,
      List<NameValue> seriesCountByMetricName,
      List<NameValue> labelValueCountByLabelName,
      List<NameValue> memoryInBytesByLabelName,
      List<NameValue> seriesCountByLabelValuePair) {
    this.numSeries = numSeries;
    this.numLabelPairs = numLabelPairs;
    this.chunkCount = chunkCount;
    this.minTime = minTime;
    this.maxTime = maxTime;
    this.seriesCountByMetricName =
        Collections.unmodifiableList(
            new ArrayList<>(Objects.requireNonNull(seriesCountByMetricName)));
    this.labelValueCountByLabelName =
        Collections.unmodifiableList(
            new ArrayList<>(Objects.requireNonNull(labelValueCountByLabelName)));
    this.memoryInBytesByLabelName =
        Collections.unmodifiableList(
            new ArrayList<>(Objects.requireNonNull(memoryInBytesByLabelName)));
    this.seriesCountByLabelValuePair =
        Collections.unmodifiableList(
            new ArrayList<>(Objects.requireNonNull(seriesCountByLabelValuePair)));
  }

  /** The number of series in the head block. */
  public long getNumSeries() {
    return numSeries;
  }

  /** The number of label pairs in the head block. */
  public long getNumLabelPairs() {
    return numLabelPairs;
  }

  /** The number of chunks in the head block. */
  public long getChunkCount() {
    return chunkCount;
  }

  /** The minimum timestamp in the head block, in epoch milliseconds. */
  public long getMinTime() {
    return minTime;
  }

  /** The maximum timestamp in the head block, in epoch milliseconds. */
  public long getMaxTime() {
    return maxTime;
  }

  /** The series count for each of the top metric names. */
  public List<NameValue> getSeriesCountByMetricName() {
    return seriesCountByMetricName;
  }

  /** The label-value count for each of the top label names. */
  public List<NameValue> getLabelValueCountByLabelName() {
    return labelValueCountByLabelName;
  }

  /** The memory used for each of the top label names, in bytes. */
  public List<NameValue> getMemoryInBytesByLabelName() {
    return memoryInBytesByLabelName;
  }

  /** The series count for each of the top label/value pairs. */
  public List<NameValue> getSeriesCountByLabelValuePair() {
    return seriesCountByLabelValuePair;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof TsdbStatus)) {
      return false;
    }
    TsdbStatus other = (TsdbStatus) o;
    return numSeries == other.numSeries
        && numLabelPairs == other.numLabelPairs
        && chunkCount == other.chunkCount
        && minTime == other.minTime
        && maxTime == other.maxTime
        && seriesCountByMetricName.equals(other.seriesCountByMetricName)
        && labelValueCountByLabelName.equals(other.labelValueCountByLabelName)
        && memoryInBytesByLabelName.equals(other.memoryInBytesByLabelName)
        && seriesCountByLabelValuePair.equals(other.seriesCountByLabelValuePair);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        numSeries,
        numLabelPairs,
        chunkCount,
        minTime,
        maxTime,
        seriesCountByMetricName,
        labelValueCountByLabelName,
        memoryInBytesByLabelName,
        seriesCountByLabelValuePair);
  }

  @Override
  public String toString() {
    return "TsdbStatus{numSeries=" + numSeries + ", chunkCount=" + chunkCount + "}";
  }
}
