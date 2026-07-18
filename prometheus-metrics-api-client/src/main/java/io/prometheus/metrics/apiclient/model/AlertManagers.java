package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Result of {@code /api/v1/alertmanagers} — the Java counterpart of {@code client_golang}'s {@code
 * v1.AlertManagersResult}. Each entry is an Alertmanager URL.
 */
public final class AlertManagers {

  private final List<String> active;
  private final List<String> dropped;

  /** Creates an alertmanagers result. */
  public AlertManagers(List<String> active, List<String> dropped) {
    this.active =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(active, "active")));
    this.dropped =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(dropped, "dropped")));
  }

  /** URLs of the active Alertmanagers. */
  public List<String> getActive() {
    return active;
  }

  /** URLs of the dropped Alertmanagers. */
  public List<String> getDropped() {
    return dropped;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof AlertManagers)) {
      return false;
    }
    AlertManagers other = (AlertManagers) o;
    return active.equals(other.active) && dropped.equals(other.dropped);
  }

  @Override
  public int hashCode() {
    return Objects.hash(active, dropped);
  }

  @Override
  public String toString() {
    return "AlertManagers{active=" + active.size() + ", dropped=" + dropped.size() + "}";
  }
}
