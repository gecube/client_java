package io.prometheus.metrics.apiclient;

import io.prometheus.metrics.apiclient.model.Alert;
import io.prometheus.metrics.apiclient.model.AlertManagers;
import io.prometheus.metrics.apiclient.model.BuildInfo;
import io.prometheus.metrics.apiclient.model.ExemplarSeries;
import io.prometheus.metrics.apiclient.model.ListResult;
import io.prometheus.metrics.apiclient.model.Metadata;
import io.prometheus.metrics.apiclient.model.Metric;
import io.prometheus.metrics.apiclient.model.QueryResult;
import io.prometheus.metrics.apiclient.model.RuleGroup;
import io.prometheus.metrics.apiclient.model.RuntimeInfo;
import io.prometheus.metrics.apiclient.model.TargetMetadata;
import io.prometheus.metrics.apiclient.model.TargetsResult;
import io.prometheus.metrics.apiclient.model.TsdbBlock;
import io.prometheus.metrics.apiclient.model.TsdbStatus;
import io.prometheus.metrics.apiclient.model.WalReplayStatus;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import javax.annotation.Nullable;

/**
 * Client for the <a href="https://prometheus.io/docs/prometheus/latest/querying/api/">Prometheus
 * HTTP API</a> — the Java counterpart of {@code client_golang}'s {@code api/prometheus/v1.API}.
 *
 * <p>Implementations work against Prometheus and against backends that implement the same HTTP API.
 * API errors are reported as {@link PrometheusApiException}; transport failures surface as the
 * usual {@link IOException} subclasses ({@code ConnectException}, {@code SocketTimeoutException},
 * {@code UnknownHostException}, ...), so callers can distinguish "the backend rejected the query"
 * from "the backend was not reachable".
 *
 * <p>The destructive TSDB admin endpoints live on the separate {@link PrometheusAdminApi}
 * interface, so code programming against this interface cannot reach them by accident.
 *
 * <p><b>Evolution:</b> the Prometheus HTTP API grows over time, and this interface will grow with
 * it — new methods may be added in minor releases (as {@code default} methods where possible).
 * Prefer using {@link PrometheusApiClient} over implementing this interface; implementations should
 * be prepared for new methods to appear.
 */
public interface PrometheusApi {

  /** Evaluates an instant query at the current server time. */
  QueryResult query(String promql) throws IOException;

  /** Evaluates an instant query at the given evaluation time. */
  QueryResult query(String promql, Instant time) throws IOException;

  /** Evaluates an instant query with per-query options (limit, timeout, stats, lookback delta). */
  QueryResult query(String promql, Instant time, @Nullable QueryOptions options) throws IOException;

  /** Evaluates a range query over the given time range. */
  QueryResult queryRange(String promql, TimeRange range) throws IOException;

  /** Evaluates a range query with per-query options. */
  QueryResult queryRange(String promql, TimeRange range, @Nullable QueryOptions options)
      throws IOException;

  /** Finds series matching the given selectors, e.g. {@code up{job="api"}}. */
  ListResult<Metric> series(List<String> matchers) throws IOException;

  /** Finds series matching the given selectors within a time range. */
  ListResult<Metric> series(List<String> matchers, Instant start, Instant end) throws IOException;

  /**
   * Finds series matching the given selectors within a time range, with a result limit. Of the
   * {@link QueryOptions}, this endpoint supports only {@code limit}; the other options are not
   * sent.
   */
  ListResult<Metric> series(
      List<String> matchers, Instant start, Instant end, @Nullable QueryOptions options)
      throws IOException;

  /** Lists all known label names. */
  ListResult<String> labelNames() throws IOException;

  /** Lists label names for series matching the given selectors within a time range. */
  ListResult<String> labelNames(List<String> matchers, Instant start, Instant end)
      throws IOException;

  /**
   * Lists label names for the given selectors within a time range, with a result limit. Of the
   * {@link QueryOptions}, this endpoint supports only {@code limit}; the other options are not
   * sent.
   */
  ListResult<String> labelNames(
      List<String> matchers, Instant start, Instant end, @Nullable QueryOptions options)
      throws IOException;

  /** Lists all known values of the given label. */
  ListResult<String> labelValues(String labelName) throws IOException;

  /** Lists values of the given label for series matching the selectors within a time range. */
  ListResult<String> labelValues(
      String labelName, List<String> matchers, Instant start, Instant end) throws IOException;

  /**
   * Lists values of the given label for the given selectors and range, with a result limit. Of the
   * {@link QueryOptions}, this endpoint supports only {@code limit}; the other options are not
   * sent.
   */
  ListResult<String> labelValues(
      String labelName,
      List<String> matchers,
      Instant start,
      Instant end,
      @Nullable QueryOptions options)
      throws IOException;

  /** Returns metadata of all metric families, keyed by metric family name. */
  Map<String, List<Metadata>> metadata() throws IOException;

  /** Returns metadata of one metric family, limited to the given number of entries per family. */
  Map<String, List<Metadata>> metadata(String metricName, int limitPerFamily) throws IOException;

  /** Returns exemplars for the given query over the given time range. */
  ListResult<ExemplarSeries> queryExemplars(String promql, Instant start, Instant end)
      throws IOException;

  /** Returns the recording and alerting rule groups. */
  ListResult<RuleGroup> rules() throws IOException;

  /** Returns the rule groups whose rules match the given label selectors ({@code match[]}). */
  ListResult<RuleGroup> rules(List<String> matchers) throws IOException;

  /** Returns the currently active alerts. */
  ListResult<Alert> alerts() throws IOException;

  /** Returns the scrape targets, active and dropped. */
  TargetsResult targets() throws IOException;

  /**
   * Returns metric metadata scoped to the targets matching {@code matchTarget} (a label selector;
   * null or empty for all targets). {@code metric} filters to one family (null or empty for all);
   * {@code limit} caps the number of entries (0 for no limit).
   */
  ListResult<TargetMetadata> targetsMetadata(
      @Nullable String matchTarget, @Nullable String metric, int limit) throws IOException;

  /** Returns the active and dropped Alertmanager URLs. */
  AlertManagers alertManagers() throws IOException;

  /** Returns build information (version, revision, ...). */
  BuildInfo buildInfo() throws IOException;

  /** Returns runtime information (start time, goroutine count, storage retention, ...). */
  RuntimeInfo runtimeInfo() throws IOException;

  /** Returns TSDB cardinality statistics (head-block stats and top series/label counts). */
  TsdbStatus tsdbStatus() throws IOException;

  /** Returns TSDB cardinality statistics with the given size of the top-N lists (0 = default). */
  TsdbStatus tsdbStatus(int limit) throws IOException;

  /** Returns the on-disk TSDB blocks and their stats, from {@code /api/v1/status/tsdb/blocks}. */
  ListResult<TsdbBlock> tsdbBlocks() throws IOException;

  /** Returns the runtime command-line flags and their values. */
  Map<String, String> flags() throws IOException;

  /** Returns the current configuration as the raw YAML string. */
  String config() throws IOException;

  /** Returns a prettified, canonical form of the given PromQL expression. */
  String formatQuery(String promql) throws IOException;

  /** Returns the write-ahead-log replay status. */
  WalReplayStatus walReplay() throws IOException;

  /**
   * Whether the backend reports itself healthy: {@code GET /-/healthy} (relative to the base URL)
   * returns a 2xx. Transport failures surface as {@link IOException}.
   *
   * <p>These probe paths are Prometheus-specific. Backends that expose health at the server root
   * instead — e.g. Mimir and Cortex ({@code /ready}) or clustered VictoriaMetrics ({@code /health})
   * — return 404 here, i.e. {@code false}, even when they are perfectly healthy; probe such
   * backends directly. Probes are never retried, regardless of the retry configuration.
   */
  boolean isHealthy() throws IOException;

  /**
   * Whether the backend reports itself ready to serve: {@code GET /-/ready} (relative to the base
   * URL) returns a 2xx. Transport failures surface as {@link IOException}. The caveats of {@link
   * #isHealthy()} apply: the path is Prometheus-specific, and probes are never retried.
   */
  boolean isReady() throws IOException;

  /**
   * Runs a call asynchronously on the given executor, returning a {@link CompletableFuture}. The
   * transport is blocking, so the call occupies a thread of {@code executor} for its duration (the
   * same model as an HTTP client's async dispatcher). One method covers the whole API:
   *
   * <pre>{@code
   * CompletableFuture<QueryResult> future = client.async(executor, api -> api.query("up"));
   * }</pre>
   *
   * <p>The future completes exceptionally with the {@link IOException} the call would have thrown
   * (handlers receive it wrapped in a {@link CompletionException}; {@code get()} unwraps to an
   * {@code ExecutionException}). Cancelling the future does <b>not</b> abort the in-flight HTTP
   * exchange — the thread runs the call to completion. A saturated or shut-down executor throws
   * {@link java.util.concurrent.RejectedExecutionException} synchronously.
   */
  default <T> CompletableFuture<T> async(Executor executor, ApiCall<T> call) {
    Objects.requireNonNull(executor, "executor");
    Objects.requireNonNull(call, "call");
    return CompletableFuture.supplyAsync(
        () -> {
          try {
            return call.call(this);
          } catch (IOException e) {
            throw new CompletionException(e);
          }
        },
        executor);
  }
}
