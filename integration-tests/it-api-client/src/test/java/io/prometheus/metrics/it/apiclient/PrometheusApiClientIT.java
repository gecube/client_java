package io.prometheus.metrics.it.apiclient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.prometheus.metrics.apiclient.PrometheusAdminApi;
import io.prometheus.metrics.apiclient.PrometheusApi;
import io.prometheus.metrics.apiclient.PrometheusApiClient;
import io.prometheus.metrics.apiclient.PrometheusApiException;
import io.prometheus.metrics.apiclient.QueryOptions;
import io.prometheus.metrics.apiclient.TimeRange;
import io.prometheus.metrics.apiclient.model.MatrixResult;
import io.prometheus.metrics.apiclient.model.Metadata;
import io.prometheus.metrics.apiclient.model.Metric;
import io.prometheus.metrics.apiclient.model.Sample;
import io.prometheus.metrics.apiclient.model.VectorResult;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/**
 * Runs the built {@link PrometheusApiClient} against real backends in containers. The client runs
 * in the test JVM on the host; each backend is configured to scrape itself, so {@code up} and its
 * own {@code *_*} metric families are queryable.
 *
 * <p>Parameterized over Prometheus and VictoriaMetrics so the same assertions exercise the
 * compatibility differences the unit fixtures document — including that VictoriaMetrics returns a
 * scalar query as a vector and reports a different {@code errorType}.
 */
class PrometheusApiClientIT {

  enum Backend {
    PROMETHEUS(
        "prom/prometheus:v3.13.1",
        9090,
        "",
        "prometheus",
        true,
        "prometheus.yml",
        "/etc/prometheus/prometheus.yml",
        // --web.enable-admin-api makes snapshot/delete_series/clean_tombstones reachable so the
        // admin API gets real e2e coverage. Overriding the command drops the image's default
        // args (e.g. --storage.tsdb.path); the flags' built-in defaults are sufficient here.
        new String[] {"--config.file=/etc/prometheus/prometheus.yml", "--web.enable-admin-api"}),
    VICTORIA_METRICS(
        "victoriametrics/victoria-metrics:v1.147.0",
        8428,
        "",
        "victoriametrics",
        // VictoriaMetrics does not expose scrape-target metadata via /api/v1/metadata
        // when self-scraping — it returns an empty object. A real compatibility
        // difference the client must tolerate, not a client bug.
        false,
        "victoriametrics-scrape.yml",
        "/etc/vm/scrape.yml",
        // By default VictoriaMetrics hides samples newer than -search.latencyOffset (30s) from
        // query results, so a fresh container returns empty vectors for ~32s after start —
        // longer than the tests should wait. 1s makes freshly scraped samples visible.
        new String[] {"-promscrape.config=/etc/vm/scrape.yml", "-search.latencyOffset=1s"});

    final String image;
    final int port;
    final String pathPrefix;
    final String job;
    final boolean populatesMetadata;
    final String configResource;
    final String configPath;
    final String[] command;

    Backend(
        String image,
        int port,
        String pathPrefix,
        String job,
        boolean populatesMetadata,
        String configResource,
        String configPath,
        String[] command) {
      this.image = image;
      this.port = port;
      this.pathPrefix = pathPrefix;
      this.job = job;
      this.populatesMetadata = populatesMetadata;
      this.configResource = configResource;
      this.configPath = configPath;
      this.command = command;
    }
  }

  private static final Map<Backend, GenericContainer<?>> CONTAINERS = new EnumMap<>(Backend.class);

  @BeforeAll
  static void startBackends() {
    for (Backend backend : Backend.values()) {
      GenericContainer<?> container =
          new GenericContainer<>(backend.image)
              .withExposedPorts(backend.port)
              .withCopyFileToContainer(
                  MountableFile.forClasspathResource(backend.configResource), backend.configPath)
              .withCommand(backend.command)
              .waitingFor(Wait.forListeningPort());
      container.start();
      CONTAINERS.put(backend, container);
    }
  }

  @AfterAll
  static void stopBackends() {
    CONTAINERS.values().forEach(GenericContainer::stop);
  }

  private static PrometheusApi client(Backend backend) {
    GenericContainer<?> container = CONTAINERS.get(backend);
    String baseUrl =
        "http://"
            + container.getHost()
            + ":"
            + container.getMappedPort(backend.port)
            + backend.pathPrefix;
    return PrometheusApiClient.builder().baseUrl(baseUrl).build();
  }

  @ParameterizedTest
  @EnumSource(Backend.class)
  void instantQueryReturnsScrapedSamples(Backend backend) throws Exception {
    PrometheusApi client = client(backend);
    awaitUp(client);
    VectorResult vector = client.query("up").asVector();
    assertThat(vector.getSamples()).isNotEmpty();
    Sample sample = vector.getSamples().get(0);
    assertThat(sample.getMetric().getName()).isEqualTo("up");
    assertThat(sample.getMetric().getLabels().get("job")).isEqualTo(backend.job);
    assertThat(sample.getValue()).isEqualTo(1.0);
    assertThat(sample.getTimestampMillis()).isGreaterThan(1_500_000_000_000L);
  }

  @ParameterizedTest
  @EnumSource(Backend.class)
  void rangeQueryWithMillisecondPrecisionIsAccepted(Backend backend) {
    PrometheusApi client = client(backend);
    // The end-to-end proof of the timestamp fix: a millisecond-precision Instant is what
    // Double.toString would render as scientific notation. The client sends plain decimal
    // seconds, so even VictoriaMetrics (which rejects scientific notation with 422) accepts it.
    // The request being accepted (no PrometheusApiException) is the assertion; non-empty data
    // is awaited separately because a freshly started backend needs a few scrape cycles.
    await(
        () -> {
          try {
            Instant end = Instant.ofEpochMilli((System.currentTimeMillis() / 1000) * 1000 + 388);
            Instant start = end.minusSeconds(120);
            MatrixResult matrix =
                client
                    .queryRange("up", TimeRange.of(start, end, Duration.ofSeconds(15)))
                    .asMatrix();
            return !matrix.getSeries().isEmpty()
                && !matrix.getSeries().get(0).getValues().isEmpty();
          } catch (Exception e) {
            return false;
          }
        });
  }

  @ParameterizedTest
  @EnumSource(Backend.class)
  void seriesLabelsAndMetadata(Backend backend) throws Exception {
    PrometheusApi client = client(backend);
    awaitUp(client);

    List<Metric> series = client.series(Collections.singletonList("up")).getValues();
    assertThat(series).isNotEmpty();
    assertThat(series.get(0).getName()).isEqualTo("up");

    assertThat(client.labelNames()).contains("__name__", "job", "instance");
    assertThat(client.labelValues("job")).contains(backend.job);

    Map<String, List<Metadata>> metadata = client.metadata();
    assertThat(metadata).isNotNull(); // the call succeeds and parses on every backend
    if (backend.populatesMetadata) {
      assertThat(metadata).isNotEmpty();
      assertThat(metadata.values().iterator().next().get(0).getType()).isNotEmpty();
    }
  }

  @ParameterizedTest
  @EnumSource(Backend.class)
  void buildInfoAndLabelValuesWork(Backend backend) throws Exception {
    PrometheusApi client = client(backend);
    awaitUp(client);
    assertThat(client.buildInfo().getVersion()).isNotEmpty();
    assertThat(client.labelValues("job")).contains(backend.job);
  }

  @ParameterizedTest
  @EnumSource(Backend.class)
  void queryLimitIsAcceptedByBothBackends(Backend backend) throws Exception {
    PrometheusApi client = client(backend);
    awaitUp(client);
    QueryOptions limitOne = QueryOptions.builder().limit(1).build();
    VectorResult limited = client.query("{__name__=~\".+\"}", Instant.now(), limitOne).asVector();
    if (backend == Backend.PROMETHEUS) {
      // Prometheus enforces the limit (and may attach a truncation warning).
      assertThat(limited.getSamples()).hasSize(1);
    } else {
      // Compatibility difference: VictoriaMetrics accepts the limit parameter but its
      // enforcement semantics differ per endpoint — assert only that the call succeeds.
      assertThat(limited.getSamples()).isNotEmpty();
    }
  }

  @ParameterizedTest
  @EnumSource(Backend.class)
  void badQueryRaisesTypedException(Backend backend) {
    PrometheusApi client = client(backend);
    // Not for data: proves the backend already answers queries, so the failure below is
    // deterministically the parse error and not a 503 from a backend that is still starting.
    awaitUp(client);
    assertThatThrownBy(() -> client.query("up["))
        .isInstanceOf(PrometheusApiException.class)
        .satisfies(
            e -> {
              PrometheusApiException api = (PrometheusApiException) e;
              assertThat(api.getHttpStatus()).isGreaterThanOrEqualTo(400);
              assertThat(api.getErrorType()).isNotNull();
            });
  }

  @ParameterizedTest
  @EnumSource(Backend.class)
  void longQueryFallsBackToPostAndSucceeds(Backend backend) throws Exception {
    PrometheusApi client = client(backend);
    awaitUp(client);
    // The encoded GET URL for this query exceeds the client's 2000-char limit, so the client
    // sends it as a form-encoded POST — the fallback path otherwise never hit e2e. Verified
    // live against both backends: POSTing this query returns a success vector containing the
    // up samples plus the absent() sample.
    StringBuilder padded = new StringBuilder("long_metric_");
    while (padded.length() < 2500) {
      padded.append('x');
    }
    VectorResult vector = client.query("up or absent(" + padded + ")").asVector();
    assertThat(vector.getSamples()).isNotEmpty();
    assertThat(vector.getSamples())
        .anySatisfy(
            sample -> {
              assertThat(sample.getMetric().getName()).isEqualTo("up");
              assertThat(sample.getValue()).isEqualTo(1.0);
            });
  }

  @ParameterizedTest
  @EnumSource(Backend.class)
  void healthAndReadinessProbesAnswer(Backend backend) throws Exception {
    PrometheusApi client = client(backend);
    // Await first: the container wait strategy only checks the listening port, and Prometheus
    // answers 503 on /-/ready until startup finishes.
    await(
        () -> {
          try {
            return client.isHealthy() && client.isReady();
          } catch (Exception e) {
            return false;
          }
        });
    assertThat(client.isHealthy()).isTrue();
    // The probe endpoints are Prometheus-shaped, but VictoriaMetrics v1.147.0 answers 200 on
    // /-/healthy and /-/ready too (alongside its native /health), so both probes hold on both
    // backends.
    assertThat(client.isReady()).isTrue();
  }

  @Test
  void adminApiSnapshotDeleteSeriesAndCleanTombstones() throws Exception {
    // Prometheus-only: VictoriaMetrics has its own snapshot API under /snapshot/* and does not
    // serve /api/v1/admin/tsdb/*. The admin endpoints are reachable because the container runs
    // with --web.enable-admin-api.
    PrometheusApi client = client(Backend.PROMETHEUS);
    awaitUp(client);
    // The concrete client implements the deliberately separate admin interface.
    PrometheusAdminApi admin = (PrometheusAdminApi) client;

    assertThat(admin.snapshot(true)).isNotEmpty();

    // deleteSeries and cleanTombstones return void; success means no exception. The deletion
    // tombstones recent up samples, which is safe: every test awaits its own data and the
    // backend keeps scraping every 2s, so fresh samples reappear immediately.
    Instant end = Instant.now();
    admin.deleteSeries(Collections.singletonList("up"), end.minus(Duration.ofHours(1)), end);
    admin.cleanTombstones();

    // The backend still serves fresh data after the destructive calls.
    awaitUp(client);
  }

  private static void awaitUp(PrometheusApi client) {
    await(
        () -> {
          try {
            return !client.query("up").asVector().getSamples().isEmpty();
          } catch (Exception e) {
            return false;
          }
        });
  }

  private static void await(BooleanSupplier condition) {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
    while (System.nanoTime() < deadline) {
      if (condition.getAsBoolean()) {
        return;
      }
      try {
        TimeUnit.MILLISECONDS.sleep(500);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException("interrupted while waiting", e);
      }
    }
    throw new AssertionError("condition not met within timeout");
  }
}
