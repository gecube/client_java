package io.prometheus.metrics.apiclient.model;

import io.prometheus.metrics.model.snapshots.Labels;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A scrape target from {@code /api/v1/targets}. Active targets carry the full scrape state; dropped
 * targets carry only {@code discoveredLabels} (the other fields are empty).
 */
public final class Target {

  private final Map<String, String> discoveredLabels;
  private final Labels labels;
  private final String scrapePool;
  private final String scrapeUrl;
  private final String globalUrl;
  private final String lastError;
  private final String lastScrape;
  private final double lastScrapeDuration;
  private final String health;

  /** Creates a target. */
  public Target(
      Map<String, String> discoveredLabels,
      Labels labels,
      String scrapePool,
      String scrapeUrl,
      String globalUrl,
      String lastError,
      String lastScrape,
      double lastScrapeDuration,
      String health) {
    this.discoveredLabels =
        Collections.unmodifiableMap(
            new LinkedHashMap<>(Objects.requireNonNull(discoveredLabels, "discoveredLabels")));
    this.labels = Objects.requireNonNull(labels, "labels");
    this.scrapePool = scrapePool;
    this.scrapeUrl = scrapeUrl;
    this.globalUrl = globalUrl;
    this.lastError = lastError;
    this.lastScrape = lastScrape;
    this.lastScrapeDuration = lastScrapeDuration;
    this.health = health;
  }

  /**
   * Labels discovered before relabeling, as a raw map — this includes reserved meta-labels such as
   * {@code __address__} and {@code __scheme__}, which the {@link Labels} type does not permit.
   */
  public Map<String, String> getDiscoveredLabels() {
    return discoveredLabels;
  }

  /** Labels after relabeling; empty for dropped targets. */
  public Labels getLabels() {
    return labels;
  }

  /** The scrape pool name; empty for dropped targets. */
  public String getScrapePool() {
    return scrapePool;
  }

  /** The scrape URL; empty for dropped targets. */
  public String getScrapeUrl() {
    return scrapeUrl;
  }

  /** The externally reachable scrape URL; empty for dropped targets. */
  public String getGlobalUrl() {
    return globalUrl;
  }

  /** The last scrape error, or an empty string if the last scrape succeeded. */
  public String getLastError() {
    return lastError;
  }

  /** The timestamp of the last scrape (RFC 3339); empty for dropped targets. */
  public String getLastScrape() {
    return lastScrape;
  }

  /** The duration of the last scrape, in seconds. */
  public double getLastScrapeDuration() {
    return lastScrapeDuration;
  }

  /** The target health, e.g. {@code "up"}, {@code "down"}, {@code "unknown"}. */
  public String getHealth() {
    return health;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof Target)) {
      return false;
    }
    Target other = (Target) o;
    return discoveredLabels.equals(other.discoveredLabels)
        && labels.equals(other.labels)
        && Objects.equals(scrapePool, other.scrapePool)
        && Objects.equals(scrapeUrl, other.scrapeUrl)
        && Objects.equals(globalUrl, other.globalUrl)
        && Objects.equals(lastError, other.lastError)
        && Objects.equals(lastScrape, other.lastScrape)
        && Double.compare(lastScrapeDuration, other.lastScrapeDuration) == 0
        && Objects.equals(health, other.health);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        discoveredLabels,
        labels,
        scrapePool,
        scrapeUrl,
        globalUrl,
        lastError,
        lastScrape,
        lastScrapeDuration,
        health);
  }

  @Override
  public String toString() {
    return "Target{" + labels + ", health=" + health + "}";
  }
}
