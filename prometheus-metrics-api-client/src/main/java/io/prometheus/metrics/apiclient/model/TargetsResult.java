package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Result of {@code /api/v1/targets} — the Java counterpart of {@code client_golang}'s {@code
 * v1.TargetsResult}.
 */
public final class TargetsResult {

  private final List<Target> active;
  private final List<Target> dropped;

  /** Creates a targets result. */
  public TargetsResult(List<Target> active, List<Target> dropped) {
    this.active =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(active, "active")));
    this.dropped =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(dropped, "dropped")));
  }

  /** Targets currently being scraped. */
  public List<Target> getActive() {
    return active;
  }

  /** Targets discovered but dropped by relabeling. */
  public List<Target> getDropped() {
    return dropped;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof TargetsResult)) {
      return false;
    }
    TargetsResult other = (TargetsResult) o;
    return active.equals(other.active) && dropped.equals(other.dropped);
  }

  @Override
  public int hashCode() {
    return Objects.hash(active, dropped);
  }

  @Override
  public String toString() {
    return "TargetsResult{active=" + active.size() + ", dropped=" + dropped.size() + "}";
  }
}
