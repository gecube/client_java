package io.prometheus.metrics.apiclient.model;

import java.util.Objects;

/**
 * Write-ahead-log replay status from {@code /api/v1/status/walreplay} — the Java counterpart of
 * {@code client_golang}'s {@code v1.WalReplayStatus}. The server reports the first and last segment
 * to replay and the segment currently being replayed.
 */
public final class WalReplayStatus {

  private final long min;
  private final long max;
  private final long current;

  /** Creates a WAL replay status. */
  public WalReplayStatus(long min, long max, long current) {
    this.min = min;
    this.max = max;
    this.current = current;
  }

  /** The first segment being replayed. */
  public long getMin() {
    return min;
  }

  /** The last segment to replay. */
  public long getMax() {
    return max;
  }

  /** The segment currently being replayed. */
  public long getCurrent() {
    return current;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof WalReplayStatus)) {
      return false;
    }
    WalReplayStatus other = (WalReplayStatus) o;
    return min == other.min && max == other.max && current == other.current;
  }

  @Override
  public int hashCode() {
    return Objects.hash(min, max, current);
  }

  @Override
  public String toString() {
    return "WalReplayStatus{current=" + current + "/" + max + "}";
  }
}
