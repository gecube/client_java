package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * One on-disk TSDB block from {@code /api/v1/status/tsdb/blocks} — the Java counterpart of {@code
 * client_golang}'s {@code v1.TSDBBlocksBlockMetadata}, with the nested stats and compaction
 * sections flattened.
 */
public final class TsdbBlock {

  private final String ulid;
  private final long minTimeMillis;
  private final long maxTimeMillis;
  private final long numSamples;
  private final long numSeries;
  private final long numChunks;
  private final long compactionLevel;
  private final List<String> compactionSources;
  private final long version;

  /** Creates a block description. */
  public TsdbBlock(
      String ulid,
      long minTimeMillis,
      long maxTimeMillis,
      long numSamples,
      long numSeries,
      long numChunks,
      long compactionLevel,
      List<String> compactionSources,
      long version) {
    this.ulid = Objects.requireNonNull(ulid, "ulid");
    this.minTimeMillis = minTimeMillis;
    this.maxTimeMillis = maxTimeMillis;
    this.numSamples = numSamples;
    this.numSeries = numSeries;
    this.numChunks = numChunks;
    this.compactionLevel = compactionLevel;
    this.compactionSources =
        Collections.unmodifiableList(
            new ArrayList<>(Objects.requireNonNull(compactionSources, "compactionSources")));
    this.version = version;
  }

  /** The block ULID (also its directory name). */
  public String getUlid() {
    return ulid;
  }

  /** The earliest sample timestamp in the block, epoch milliseconds. */
  public long getMinTimeMillis() {
    return minTimeMillis;
  }

  /** The latest sample timestamp in the block, epoch milliseconds. */
  public long getMaxTimeMillis() {
    return maxTimeMillis;
  }

  /** The number of samples in the block. */
  public long getNumSamples() {
    return numSamples;
  }

  /** The number of series in the block. */
  public long getNumSeries() {
    return numSeries;
  }

  /** The number of chunks in the block. */
  public long getNumChunks() {
    return numChunks;
  }

  /** The compaction level (1 for a freshly persisted head block). */
  public long getCompactionLevel() {
    return compactionLevel;
  }

  /** The ULIDs of the blocks this block was compacted from; empty at level 1. */
  public List<String> getCompactionSources() {
    return compactionSources;
  }

  /** The block metadata version. */
  public long getVersion() {
    return version;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof TsdbBlock)) {
      return false;
    }
    TsdbBlock other = (TsdbBlock) o;
    return ulid.equals(other.ulid)
        && minTimeMillis == other.minTimeMillis
        && maxTimeMillis == other.maxTimeMillis
        && numSamples == other.numSamples
        && numSeries == other.numSeries
        && numChunks == other.numChunks
        && compactionLevel == other.compactionLevel
        && compactionSources.equals(other.compactionSources)
        && version == other.version;
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        ulid,
        minTimeMillis,
        maxTimeMillis,
        numSamples,
        numSeries,
        numChunks,
        compactionLevel,
        compactionSources,
        version);
  }

  @Override
  public String toString() {
    return "TsdbBlock{" + ulid + ", " + numSeries + " series}";
  }
}
