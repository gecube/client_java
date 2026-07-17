package io.prometheus.metrics.apiclient;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * The destructive TSDB admin endpoints of the Prometheus HTTP API, kept separate from {@link
 * PrometheusApi} so that code programming against the read API cannot reach them by accident. They
 * all require the backend to run with {@code --web.enable-admin-api}, and they are never retried.
 *
 * <p>{@link PrometheusApiClient} implements both interfaces; hand this one out only where deleting
 * data belongs:
 *
 * <pre>{@code
 * PrometheusApiClient client = PrometheusApiClient.builder().baseUrl("http://prom:9090").build();
 * PrometheusAdminApi admin = client; // the admin view of the same instance
 * }</pre>
 *
 * <p><b>Evolution:</b> like {@link PrometheusApi}, this interface may grow methods in minor
 * releases; prefer using {@link PrometheusApiClient} over implementing it.
 */
public interface PrometheusAdminApi {

  /**
   * Triggers a TSDB snapshot and returns its directory name.
   *
   * @param skipHead whether to skip data still in the head block
   */
  String snapshot(boolean skipHead) throws IOException;

  /**
   * Deletes data for series matching the given selectors within the time range. The space is not
   * reclaimed until {@link #cleanTombstones()} runs.
   */
  void deleteSeries(List<String> matchers, Instant start, Instant end) throws IOException;

  /** Removes the tombstones created by {@link #deleteSeries}, reclaiming disk space. */
  void cleanTombstones() throws IOException;
}
