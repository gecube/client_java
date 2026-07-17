package io.prometheus.metrics.apiclient.model;

import java.util.Objects;

/**
 * Runtime information from {@code /api/v1/status/runtimeinfo} — the Java counterpart of {@code
 * client_golang}'s {@code v1.RuntimeinfoResult}.
 */
public final class RuntimeInfo {

  private final String startTime;
  private final String cwd;
  private final boolean reloadConfigSuccess;
  private final String lastConfigTime;
  private final long corruptionCount;
  private final long goroutineCount;
  private final long gomaxProcs;
  private final String gogc;
  private final String godebug;
  private final String storageRetention;

  /** Creates a runtime-info result. */
  public RuntimeInfo(
      String startTime,
      String cwd,
      boolean reloadConfigSuccess,
      String lastConfigTime,
      long corruptionCount,
      long goroutineCount,
      long gomaxProcs,
      String gogc,
      String godebug,
      String storageRetention) {
    this.startTime = startTime;
    this.cwd = cwd;
    this.reloadConfigSuccess = reloadConfigSuccess;
    this.lastConfigTime = lastConfigTime;
    this.corruptionCount = corruptionCount;
    this.goroutineCount = goroutineCount;
    this.gomaxProcs = gomaxProcs;
    this.gogc = gogc;
    this.godebug = godebug;
    this.storageRetention = storageRetention;
  }

  /** The server start time (RFC 3339). */
  public String getStartTime() {
    return startTime;
  }

  /** The server working directory. */
  public String getCwd() {
    return cwd;
  }

  /** Whether the last configuration reload succeeded. */
  public boolean isReloadConfigSuccess() {
    return reloadConfigSuccess;
  }

  /** The time of the last successful configuration reload (RFC 3339). */
  public String getLastConfigTime() {
    return lastConfigTime;
  }

  /** The number of detected TSDB corruptions. */
  public long getCorruptionCount() {
    return corruptionCount;
  }

  /** The number of goroutines. */
  public long getGoroutineCount() {
    return goroutineCount;
  }

  /** The configured {@code GOMAXPROCS}. */
  public long getGomaxProcs() {
    return gomaxProcs;
  }

  /** The Go garbage-collection target percentage ({@code GOGC}). */
  public String getGogc() {
    return gogc;
  }

  /** The Go runtime debug settings ({@code GODEBUG}). */
  public String getGodebug() {
    return godebug;
  }

  /** The configured storage retention, e.g. {@code "15d"}. */
  public String getStorageRetention() {
    return storageRetention;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof RuntimeInfo)) {
      return false;
    }
    RuntimeInfo other = (RuntimeInfo) o;
    return Objects.equals(startTime, other.startTime)
        && Objects.equals(cwd, other.cwd)
        && reloadConfigSuccess == other.reloadConfigSuccess
        && Objects.equals(lastConfigTime, other.lastConfigTime)
        && corruptionCount == other.corruptionCount
        && goroutineCount == other.goroutineCount
        && gomaxProcs == other.gomaxProcs
        && Objects.equals(gogc, other.gogc)
        && Objects.equals(godebug, other.godebug)
        && Objects.equals(storageRetention, other.storageRetention);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        startTime,
        cwd,
        reloadConfigSuccess,
        lastConfigTime,
        corruptionCount,
        goroutineCount,
        gomaxProcs,
        gogc,
        godebug,
        storageRetention);
  }

  @Override
  public String toString() {
    return "RuntimeInfo{startTime=" + startTime + ", storageRetention=" + storageRetention + "}";
  }
}
