package io.prometheus.metrics.apiclient;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.prometheus.metrics.apiclient.model.ListResult;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;
import javax.annotation.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Wire-level tests against a local {@code com.sun.net.httpserver} instance: what the client
 * actually sends, and how each error class surfaces to the caller.
 */
class PrometheusApiClientHttpTest {

  private static final String VECTOR_BODY =
      "{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":"
          + "[{\"metric\":{\"__name__\":\"up\",\"job\":\"api\"},\"value\":[1784144612.388,\"1\"]}]}}";

  private HttpServer server;
  private final AtomicReference<Captured> captured = new AtomicReference<Captured>();
  private volatile int responseStatus = 200;
  private volatile String responseBody = VECTOR_BODY;
  private volatile long responseDelayMillis = 0;

  private static final class Captured {
    @Nullable final String method;
    @Nullable final String path;
    @Nullable final String rawQuery;
    final String body;
    final com.sun.net.httpserver.Headers headers;

    Captured(HttpExchange exchange, String body) {
      this.method = exchange.getRequestMethod();
      this.path = exchange.getRequestURI().getRawPath();
      this.rawQuery = exchange.getRequestURI().getRawQuery();
      this.body = body;
      this.headers = exchange.getRequestHeaders();
    }
  }

  @BeforeEach
  void startServer() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          captured.set(new Captured(exchange, readAll(exchange.getRequestBody())));
          if (responseDelayMillis > 0) {
            try {
              Thread.sleep(responseDelayMillis);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          }
          byte[] body = responseBody.getBytes(UTF_8);
          if (body.length == 0) {
            exchange.sendResponseHeaders(responseStatus, -1); // no response body (e.g. 204)
            exchange.close();
            return;
          }
          exchange.sendResponseHeaders(responseStatus, body.length);
          OutputStream out = exchange.getResponseBody();
          out.write(body);
          out.close();
        });
    server.start();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  private PrometheusApiClient.Builder clientBuilder() {
    return PrometheusApiClient.builder()
        .baseUrl("http://127.0.0.1:" + server.getAddress().getPort());
  }

  // --- request encoding ------------------------------------------------------

  @Test
  void instantQueryTimeIsPlainDecimalSeconds() throws Exception {
    clientBuilder().build().query("up", Instant.ofEpochMilli(1784144612388L));
    // Double.toString would have produced "1.784144612388E9" here — the exact value
    // VictoriaMetrics v1.145+ rejects with 422 (linkedin/cruise-control#2389).
    assertThat(captured.get().rawQuery).isEqualTo("query=up&time=1784144612.388");
  }

  @Test
  void rangeQueryEncodesStartEndStepAsPlainDecimal() throws Exception {
    clientBuilder()
        .build()
        .queryRange(
            "up",
            TimeRange.of(
                Instant.ofEpochMilli(1784144612388L),
                Instant.ofEpochMilli(1784148212500L),
                Duration.ofMillis(30500)));
    assertThat(captured.get().rawQuery)
        .isEqualTo("query=up&start=1784144612.388&end=1784148212.500&step=30.500");
  }

  @Test
  void promqlIsPercentEncoded() throws Exception {
    clientBuilder().build().query("rate(http_requests_total{job=\"a b+c\"}[5m])");
    String rawQuery = captured.get().rawQuery;
    // '+' must arrive percent-encoded: a literal '+' in a query string decodes to a
    // space on the server ("1.7E+09" famously becomes "1.7E 09").
    assertThat(rawQuery).contains("%2B").doesNotContain("+c");
    assertThat(rawQuery).contains("%7B").contains("%22");
  }

  @Test
  void longQueryFallsBackToFormEncodedPost() throws Exception {
    StringBuilder longQuery = new StringBuilder("up{job=~\"");
    for (int i = 0; i < 300; i++) {
      longQuery.append("verylongjobname").append(i).append('|');
    }
    longQuery.append("\"}");
    clientBuilder().build().query(longQuery.toString());
    Captured request = captured.get();
    assertThat(request.method).isEqualTo("POST");
    assertThat(request.headers.getFirst("Content-Type"))
        .isEqualTo("application/x-www-form-urlencoded");
    assertThat(request.rawQuery).isNull();
    assertThat(request.body).startsWith("query=up%7Bjob");
  }

  @Test
  void seriesSendsRepeatedMatchParameters() throws Exception {
    responseBody = "{\"status\":\"success\",\"data\":[]}";
    clientBuilder()
        .build()
        .series(
            Arrays.asList("up", "process_cpu_seconds_total"),
            Instant.ofEpochMilli(1784144612000L),
            Instant.ofEpochMilli(1784148212000L));
    assertThat(captured.get().rawQuery)
        .isEqualTo(
            "match%5B%5D=up&match%5B%5D=process_cpu_seconds_total"
                + "&start=1784144612&end=1784148212");
  }

  @Test
  void labelValuesEncodesLabelNameInPath() throws Exception {
    responseBody = "{\"status\":\"success\",\"data\":[]}";
    clientBuilder().build().labelValues("job");
    assertThat(captured.get().path).isEqualTo("/api/v1/label/job/values");
  }

  @Test
  void basePathPrefixIsPreserved() throws Exception {
    PrometheusApiClient client =
        PrometheusApiClient.builder()
            .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/prometheus/")
            .build();
    client.query("up");
    assertThat(captured.get().path).isEqualTo("/prometheus/api/v1/query");
  }

  // --- headers ---------------------------------------------------------------

  @Test
  void basicAuthAndCustomHeadersAreSent() throws Exception {
    clientBuilder()
        .basicAuth("user", "pass")
        .header("X-Scope-OrgID", "tenant-1")
        .build()
        .query("up");
    Captured request = captured.get();
    assertThat(request.headers.getFirst("Authorization")).isEqualTo("Basic dXNlcjpwYXNz");
    assertThat(request.headers.getFirst("X-Scope-OrgID")).isEqualTo("tenant-1");
  }

  @Test
  void bearerTokenIsSent() throws Exception {
    clientBuilder().bearerToken("secret-token").build().query("up");
    assertThat(captured.get().headers.getFirst("Authorization")).isEqualTo("Bearer secret-token");
  }

  // --- error classes: each is distinct and catchable -------------------------

  @Test
  void parseErrorSurfacesAsBadData() {
    responseStatus = 400;
    responseBody =
        "{\"status\":\"error\",\"errorType\":\"bad_data\",\"error\":\"parse error: bad query\"}";
    assertThatThrownBy(() -> clientBuilder().build().query("up["))
        .isInstanceOf(PrometheusApiException.class)
        .satisfies(
            e -> {
              PrometheusApiException api = (PrometheusApiException) e;
              assertThat(api.getHttpStatus()).isEqualTo(400);
              assertThat(api.getErrorType()).isEqualTo("bad_data");
            });
  }

  @Test
  void executionErrorSurfacesAsExecutionWith422() {
    // Prometheus itself uses 422 for execution errors — HTTP status alone does not
    // identify the error class, errorType does.
    responseStatus = 422;
    responseBody =
        "{\"status\":\"error\",\"errorType\":\"execution\",\"error\":\"found duplicate series\"}";
    assertThatThrownBy(() -> clientBuilder().build().query("up + on() up"))
        .isInstanceOf(PrometheusApiException.class)
        .satisfies(
            e -> assertThat(((PrometheusApiException) e).getErrorType()).isEqualTo("execution"));
  }

  @Test
  void errorEnvelopeWithHttp200StillRaises() {
    // The client trusts the envelope's status field, not the HTTP status.
    responseStatus = 200;
    responseBody = "{\"status\":\"error\",\"errorType\":\"timeout\",\"error\":\"query timed out\"}";
    assertThatThrownBy(() -> clientBuilder().build().query("up"))
        .isInstanceOf(PrometheusApiException.class)
        .satisfies(
            e -> assertThat(((PrometheusApiException) e).getErrorType()).isEqualTo("timeout"));
  }

  @Test
  void nonJsonErrorBodySurfacesAsBadResponse() {
    // A proxy in front of the backend answers with HTML.
    responseStatus = 502;
    responseBody = "<html><body>Bad Gateway</body></html>";
    assertThatThrownBy(() -> clientBuilder().build().query("up"))
        .isInstanceOf(PrometheusApiException.class)
        .satisfies(
            e -> {
              PrometheusApiException api = (PrometheusApiException) e;
              assertThat(api.getHttpStatus()).isEqualTo(502);
              assertThat(api.getErrorType()).isEqualTo("bad_response");
            });
  }

  @Test
  void readTimeoutSurfacesAsSocketTimeoutException() {
    responseDelayMillis = 2000;
    assertThatThrownBy(
            () -> clientBuilder().readTimeout(Duration.ofMillis(200)).build().query("up"))
        .isInstanceOf(SocketTimeoutException.class);
  }

  @Test
  void connectionRefusedSurfacesAsConnectException() {
    server.stop(0);
    assertThatThrownBy(
            () -> clientBuilder().connectionTimeout(Duration.ofMillis(500)).build().query("up"))
        .isInstanceOf(ConnectException.class);
  }

  @Test
  void transportErrorsAreNotPrometheusApiExceptions() {
    // The two failure families must remain distinguishable by catch clause.
    server.stop(0);
    assertThatThrownBy(() -> clientBuilder().build().query("up"))
        .isNotInstanceOf(PrometheusApiException.class);
  }

  // --- connection factory (the mutual-TLS hook) ------------------------------

  @Test
  void connectionFactoryIsUsedForEveryRequest() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    HttpConnectionFactory factory =
        url -> {
          calls.incrementAndGet();
          HttpURLConnection connection = (HttpURLConnection) url.openConnection();
          connection.setRequestProperty("X-Via-Factory", "yes");
          return connection;
        };
    clientBuilder().connectionFactory(factory).build().query("up");
    assertThat(calls.get()).isEqualTo(1);
    assertThat(captured.get().headers.getFirst("X-Via-Factory")).isEqualTo("yes");
  }

  @Test
  void connectionFactoryHeadersOverrideDefaults() throws Exception {
    HttpConnectionFactory factory =
        url -> {
          HttpURLConnection connection = (HttpURLConnection) url.openConnection();
          connection.setRequestProperty("User-Agent", "custom-agent/1.0");
          return connection;
        };
    clientBuilder().connectionFactory(factory).build().query("up");
    Captured request = captured.get();
    assertThat(request.headers.getFirst("User-Agent")).isEqualTo("custom-agent/1.0");
    // Defaults the factory did not touch are still applied.
    assertThat(request.headers.getFirst("Accept")).isEqualTo("application/json");
    assertThat(request.headers.getFirst("Accept-Encoding")).isEqualTo("gzip");
  }

  // --- immutability and thread-safety ----------------------------------------

  @Test
  void mutatingBuilderAfterBuildDoesNotAffectTheClient() throws Exception {
    PrometheusApiClient.Builder builder = clientBuilder().header("X-Tenant", "a");
    PrometheusApiClient client = builder.build();
    builder.header("X-Tenant", "b").header("X-Extra", "c"); // must not leak into `client`
    client.query("up");
    assertThat(captured.get().headers.getFirst("X-Tenant")).isEqualTo("a");
    assertThat(captured.get().headers.getFirst("X-Extra")).isNull();
  }

  @Test
  void concurrentQueriesAreThreadSafe() throws Exception {
    PrometheusApiClient client = clientBuilder().build();
    int threads = 16;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    try {
      List<Future<Integer>> futures = new ArrayList<>();
      for (int i = 0; i < threads; i++) {
        futures.add(pool.submit(() -> client.query("up").asVector().getSamples().size()));
      }
      for (Future<Integer> future : futures) {
        assertThat(future.get()).isEqualTo(1);
      }
    } finally {
      pool.shutdownNow();
    }
  }

  // --- all read endpoints reach the right path -------------------------------

  @Test
  void readEndpointsHitCorrectPaths() throws Exception {
    PrometheusApiClient client = clientBuilder().build();
    Instant start = Instant.ofEpochSecond(1000);
    Instant end = Instant.ofEpochSecond(2000);

    responseBody = "{\"status\":\"success\",\"data\":[]}";
    client.queryExemplars("up", start, end);
    assertThat(captured.get().path).isEqualTo("/api/v1/query_exemplars");

    responseBody = "{\"status\":\"success\",\"data\":{\"groups\":[]}}";
    assertThat(client.rules()).isEmpty();
    assertThat(captured.get().path).isEqualTo("/api/v1/rules");

    responseBody = "{\"status\":\"success\",\"data\":{\"alerts\":[]}}";
    assertThat(client.alerts()).isEmpty();
    assertThat(captured.get().path).isEqualTo("/api/v1/alerts");

    responseBody = "{\"status\":\"success\",\"data\":{\"activeTargets\":[],\"droppedTargets\":[]}}";
    assertThat(client.targets().getActive()).isEmpty();
    assertThat(captured.get().path).isEqualTo("/api/v1/targets");

    responseBody = "{\"status\":\"success\",\"data\":[]}";
    assertThat(client.targetsMetadata("{job=\"a\"}", "up", 5)).isEmpty();
    assertThat(captured.get().path).isEqualTo("/api/v1/targets/metadata");
    assertThat(captured.get().rawQuery)
        .contains("match_target")
        .contains("metric=up")
        .contains("limit=5");

    responseBody =
        "{\"status\":\"success\",\"data\":{\"activeAlertmanagers\":[],\"droppedAlertmanagers\":[]}}";
    assertThat(client.alertManagers().getActive()).isEmpty();
    assertThat(captured.get().path).isEqualTo("/api/v1/alertmanagers");

    responseBody = "{\"status\":\"success\",\"data\":{\"version\":\"3.1.0\"}}";
    assertThat(client.buildInfo().getVersion()).isEqualTo("3.1.0");
    assertThat(captured.get().path).isEqualTo("/api/v1/status/buildinfo");

    responseBody = "{\"status\":\"success\",\"data\":{\"agent\":\"false\"}}";
    assertThat(client.flags()).containsEntry("agent", "false");
    assertThat(captured.get().path).isEqualTo("/api/v1/status/flags");

    responseBody = "{\"status\":\"success\",\"data\":{\"yaml\":\"global:\\n\"}}";
    assertThat(client.config()).contains("global:");
    assertThat(captured.get().path).isEqualTo("/api/v1/status/config");

    responseBody = "{\"status\":\"success\",\"data\":\"up + 1\"}";
    assertThat(client.formatQuery("up+1")).isEqualTo("up + 1");
    assertThat(captured.get().path).isEqualTo("/api/v1/format_query");

    responseBody = "{\"status\":\"success\",\"data\":{\"min\":0,\"max\":1,\"current\":1}}";
    assertThat(client.walReplay().getMax()).isEqualTo(1L);
    assertThat(captured.get().path).isEqualTo("/api/v1/status/walreplay");

    responseBody =
        "{\"status\":\"success\",\"data\":{\"CWD\":\"/p\",\"reloadConfigSuccess\":true}}";
    assertThat(client.runtimeInfo().getCwd()).isEqualTo("/p");
    assertThat(captured.get().path).isEqualTo("/api/v1/status/runtimeinfo");

    responseBody = "{\"status\":\"success\",\"data\":{\"headStats\":{\"numSeries\":7}}}";
    assertThat(client.tsdbStatus().getNumSeries()).isEqualTo(7L);
    assertThat(captured.get().path).isEqualTo("/api/v1/status/tsdb");
  }

  // --- transport polish -------------------------------------------------------

  @Test
  void identifyingHeadersAreSent() throws Exception {
    clientBuilder().build().query("up");
    Captured request = captured.get();
    assertThat(request.headers.getFirst("User-Agent")).startsWith("prometheus-metrics-api-client");
    assertThat(request.headers.getFirst("Accept")).isEqualTo("application/json");
    assertThat(request.headers.getFirst("Accept-Encoding")).isEqualTo("gzip");
  }

  @Test
  void gzipResponsesAreDecoded() throws Exception {
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          captured.set(new Captured(exchange, readAll(exchange.getRequestBody())));
          ByteArrayOutputStream compressed = new ByteArrayOutputStream();
          GZIPOutputStream gzip = new GZIPOutputStream(compressed);
          gzip.write(VECTOR_BODY.getBytes(UTF_8));
          gzip.close();
          byte[] body = compressed.toByteArray();
          exchange.getResponseHeaders().set("Content-Encoding", "gzip");
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    assertThat(clientBuilder().build().query("up").asVector().getSamples()).hasSize(1);
  }

  @Test
  void uriTooLongTriggersPostFallback() throws Exception {
    // A server or intermediary with a URL limit stricter than the client's heuristic
    // answers 414; the client adapts by re-sending the same request as a form POST.
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          captured.set(new Captured(exchange, readAll(exchange.getRequestBody())));
          if ("GET".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(414, -1);
            exchange.close();
            return;
          }
          byte[] body = VECTOR_BODY.getBytes(UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    assertThat(clientBuilder().build().query("up").asVector().getSamples()).hasSize(1);
    assertThat(captured.get().method).isEqualTo("POST");
  }

  @Test
  void retryAfterHeaderIsHonored() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          if (calls.incrementAndGet() == 1) {
            exchange.getResponseHeaders().set("Retry-After", "1");
            exchange.sendResponseHeaders(429, -1);
            exchange.close();
            return;
          }
          byte[] body = VECTOR_BODY.getBytes(UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    long startNanos = System.nanoTime();
    PrometheusApiClient client =
        clientBuilder().maxRetries(1).retryBackoff(Duration.ofMillis(1)).build();
    assertThat(client.query("up").asVector().getSamples()).hasSize(1);
    long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;
    assertThat(calls.get()).isEqualTo(2);
    // The server asked for 1s, which exceeds the 1ms configured backoff.
    assertThat(elapsedMillis).isGreaterThanOrEqualTo(900);
  }

  @Test
  void responseSizeCapIsEnforced() {
    StringBuilder big = new StringBuilder("{\"status\":\"success\",\"data\":\"");
    for (int i = 0; i < 3000; i++) {
      big.append("xxxxxxxxxx");
    }
    big.append("\"}");
    responseBody = big.toString();
    assertThatThrownBy(() -> clientBuilder().maxResponseBytes(1024).build().formatQuery("up"))
        .isInstanceOf(java.io.IOException.class)
        .isNotInstanceOf(PrometheusApiException.class)
        .hasMessageContaining("exceeds the configured maximum");
  }

  @Test
  void malformedSuccessEnvelopeSurfacesAsBadResponseWithBodyExcerpt() {
    // Envelope says success but data has the wrong shape — must surface as a typed
    // exception carrying the body, not as an unchecked exception.
    responseBody = "{\"status\":\"success\",\"data\":\"not an object\"}";
    assertThatThrownBy(() -> clientBuilder().build().query("up"))
        .isInstanceOf(PrometheusApiException.class)
        .satisfies(
            e -> {
              PrometheusApiException api = (PrometheusApiException) e;
              assertThat(api.getErrorType()).isEqualTo("bad_response");
              assertThat(api.getMessage()).contains("not an object");
            });
  }

  @Test
  void healthProbesReflectStatus() throws Exception {
    responseBody = "OK";
    assertThat(clientBuilder().build().isHealthy()).isTrue();
    assertThat(captured.get().path).isEqualTo("/-/healthy");
    assertThat(clientBuilder().build().isReady()).isTrue();
    assertThat(captured.get().path).isEqualTo("/-/ready");
    responseStatus = 503;
    responseBody = "Service Unavailable";
    assertThat(clientBuilder().build().isHealthy()).isFalse();
  }

  @Test
  void responseListenerObservesHeaders() throws Exception {
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          exchange.getResponseHeaders().set("X-Request-Id", "req-42");
          byte[] body = VECTOR_BODY.getBytes(UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    AtomicReference<String> requestId = new AtomicReference<>();
    PrometheusApiClient client =
        clientBuilder()
            .responseListener(
                connection -> requestId.set(connection.getHeaderField("X-Request-Id")))
            .build();
    client.query("up");
    assertThat(requestId.get()).isEqualTo("req-42");
  }

  @Test
  void negativeLimitIsRejected() {
    assertThatThrownBy(() -> QueryOptions.builder().limit(-1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("negative");
  }

  // --- per-query options ------------------------------------------------------

  @Test
  void queryOptionsAreEncoded() throws Exception {
    QueryOptions options =
        QueryOptions.builder()
            .limit(100)
            .timeout(Duration.ofSeconds(30))
            .stats("all")
            .lookbackDelta(Duration.ofMinutes(5))
            .build();
    clientBuilder().build().query("up", Instant.ofEpochSecond(1000), options);
    String query = captured.get().rawQuery;
    assertThat(query)
        .contains("limit=100")
        .contains("timeout=30")
        .contains("stats=all")
        .contains("lookback_delta=300");
  }

  @Test
  void seriesOptionsEmitOnlyLimit() throws Exception {
    responseBody = "{\"status\":\"success\",\"data\":[]}";
    QueryOptions options = QueryOptions.builder().limit(50).timeout(Duration.ofSeconds(30)).build();
    clientBuilder()
        .build()
        .series(
            Collections.singletonList("up"),
            Instant.ofEpochSecond(1),
            Instant.ofEpochSecond(2),
            options);
    assertThat(captured.get().rawQuery).contains("limit=50").doesNotContain("timeout");
  }

  // --- retry and config -------------------------------------------------------

  @Test
  void retriesOnRetryableStatusThenSucceeds() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          int n = calls.incrementAndGet();
          if (n < 3) {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
            return;
          }
          byte[] body = VECTOR_BODY.getBytes(UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    PrometheusApiClient client =
        clientBuilder().maxRetries(3).retryBackoff(Duration.ofMillis(1)).build();
    assertThat(client.query("up").asVector().getSamples()).hasSize(1);
    assertThat(calls.get()).isEqualTo(3);
  }

  @Test
  void queryTimeout503IsNotRetried() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          calls.incrementAndGet();
          byte[] body =
              "{\"status\":\"error\",\"errorType\":\"timeout\",\"error\":\"query timed out\"}"
                  .getBytes(UTF_8);
          exchange.sendResponseHeaders(503, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    PrometheusApiClient client =
        clientBuilder().maxRetries(3).retryBackoff(Duration.ofMillis(1)).build();
    assertThatThrownBy(() -> client.query("up"))
        .isInstanceOfSatisfying(
            PrometheusApiException.class, e -> assertThat(e.getErrorType()).isEqualTo("timeout"));
    // Retrying a server-side query timeout would re-execute the expensive query; must not happen.
    assertThat(calls.get()).isEqualTo(1);
  }

  @Test
  void persistent503ExhaustsRetriesAndSurfacesTheEnvelope() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          calls.incrementAndGet();
          byte[] body =
              "{\"status\":\"error\",\"errorType\":\"unavailable\",\"error\":\"shutting down\"}"
                  .getBytes(UTF_8);
          exchange.sendResponseHeaders(503, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    PrometheusApiClient client =
        clientBuilder().maxRetries(2).retryBackoff(Duration.ofMillis(1)).build();
    assertThatThrownBy(() -> client.query("up"))
        .isInstanceOfSatisfying(
            PrometheusApiException.class,
            e -> {
              assertThat(e.getErrorType()).isEqualTo("unavailable");
              assertThat(e.getHttpStatus()).isEqualTo(503);
            });
    assertThat(calls.get()).isEqualTo(3); // initial attempt + 2 retries
  }

  @Test
  void responseSizeCapIsNotRetried() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          calls.incrementAndGet();
          byte[] body = new byte[100_000];
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    PrometheusApiClient client =
        clientBuilder()
            .maxResponseBytes(1024)
            .maxRetries(3)
            .retryBackoff(Duration.ofMillis(1))
            .build();
    assertThatThrownBy(() -> client.query("up")).isInstanceOf(ResponseTooLargeException.class);
    // Deterministic failure: retrying would re-download the same oversized body.
    assertThat(calls.get()).isEqualTo(1);
  }

  @Test
  void retryAfterHttpDateFormIsHonored() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          if (calls.incrementAndGet() == 1) {
            String date =
                java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(
                    java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).plusSeconds(2));
            exchange.getResponseHeaders().set("Retry-After", date);
            exchange.sendResponseHeaders(429, -1);
            exchange.close();
            return;
          }
          byte[] body = VECTOR_BODY.getBytes(UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    long startNanos = System.nanoTime();
    PrometheusApiClient client =
        clientBuilder().maxRetries(1).retryBackoff(Duration.ofMillis(1)).build();
    assertThat(client.query("up").asVector().getSamples()).hasSize(1);
    long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;
    assertThat(calls.get()).isEqualTo(2);
    // The HTTP-date asked for ~2s, far above the 1ms configured backoff. RFC 1123 has
    // one-second resolution, so allow generous slack on the lower bound.
    assertThat(elapsedMillis).isGreaterThanOrEqualTo(700);
  }

  @Test
  void xGzipContentEncodingIsDecoded() throws Exception {
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          ByteArrayOutputStream compressed = new ByteArrayOutputStream();
          GZIPOutputStream gzip = new GZIPOutputStream(compressed);
          gzip.write(VECTOR_BODY.getBytes(UTF_8));
          gzip.close();
          exchange.getResponseHeaders().set("Content-Encoding", "x-gzip");
          exchange.sendResponseHeaders(200, compressed.size());
          exchange.getResponseBody().write(compressed.toByteArray());
          exchange.getResponseBody().close();
        });
    assertThat(clientBuilder().build().query("up").asVector().getSamples()).hasSize(1);
  }

  @Test
  void apiErrorsCarryTheEndpoint() {
    responseStatus = 400;
    responseBody = "{\"status\":\"error\",\"errorType\":\"bad_data\",\"error\":\"parse error\"}";
    assertThatThrownBy(() -> clientBuilder().build().query("up{"))
        .isInstanceOf(PrometheusApiException.class)
        .hasMessageContaining("/api/v1/query");
  }

  @Test
  void baseUrlWithCredentialsIsRejected() {
    assertThatThrownBy(
            () -> PrometheusApiClient.builder().baseUrl("http://user:secret@localhost:9090"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("basicAuth");
  }

  @Test
  void builderValidatesEagerly() {
    // Non-HTTP scheme: would otherwise surface as ClassCastException on the first call.
    assertThatThrownBy(() -> PrometheusApiClient.builder().baseUrl("ftp://host:21"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("http");
    // Missing scheme: URI parses "localhost" as the scheme, would fail only at request time.
    assertThatThrownBy(() -> PrometheusApiClient.builder().baseUrl("localhost:9090"))
        .isInstanceOf(IllegalArgumentException.class);
    // A Duration whose millis overflow int would silently become a negative timeout.
    assertThatThrownBy(() -> PrometheusApiClient.builder().connectionTimeout(Duration.ofDays(30)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> PrometheusApiClient.builder().retryBackoff(Duration.ofMillis(-1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void trailingSlashesAreStrippedFromBaseUrl() throws Exception {
    String base = "http://127.0.0.1:" + server.getAddress().getPort();
    PrometheusApiClient client = PrometheusApiClient.builder().baseUrl(base + "//").build();
    client.query("up");
    assertThat(captured.get().path).isEqualTo("/api/v1/query");
  }

  // --- async ------------------------------------------------------------------

  @Test
  void asyncRunsOnExecutorAndReturnsFuture() throws Exception {
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      PrometheusApiClient client = clientBuilder().build();
      CompletableFuture<Integer> future =
          client.async(pool, api -> api.query("up").asVector().getSamples().size());
      assertThat(future.get()).isEqualTo(1);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void asyncPropagatesApiErrorsAsCompletionException() throws Exception {
    responseStatus = 400;
    responseBody = "{\"status\":\"error\",\"errorType\":\"bad_data\",\"error\":\"bad\"}";
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      CompletableFuture<?> future = clientBuilder().build().async(pool, api -> api.query("up["));
      assertThatThrownBy(future::get).hasCauseInstanceOf(PrometheusApiException.class);
    } finally {
      pool.shutdownNow();
    }
  }

  // --- admin (destructive; require --web.enable-admin-api) --------------------

  @Test
  void snapshotPostsFormBodyAndReturnsName() throws Exception {
    responseBody = "{\"status\":\"success\",\"data\":{\"name\":\"20260717T120000Z-abc123\"}}";
    String name = clientBuilder().build().snapshot(true);
    assertThat(name).isEqualTo("20260717T120000Z-abc123");
    Captured request = captured.get();
    assertThat(request.method).isEqualTo("POST");
    assertThat(request.path).isEqualTo("/api/v1/admin/tsdb/snapshot");
    // Parameters travel in the form body, not the URL.
    assertThat(request.rawQuery).isNull();
    assertThat(request.body).isEqualTo("skip_head=true");
    assertThat(request.headers.getFirst("Content-Type"))
        .isEqualTo("application/x-www-form-urlencoded");
  }

  @Test
  void deleteSeriesPostsManyMatchersInFormBody() throws Exception {
    responseStatus = 204;
    responseBody = "";
    // Many long matchers: with URL-encoded parameters this would exceed URL length limits;
    // the form body has no such limit.
    List<String> matchers = new ArrayList<>();
    for (int i = 0; i < 100; i++) {
      matchers.add("some_long_metric_name_" + i + "{job=\"service-" + i + "\",env=\"prod\"}");
    }
    clientBuilder()
        .build()
        .deleteSeries(matchers, Instant.ofEpochSecond(1000), Instant.ofEpochSecond(2000));
    Captured request = captured.get();
    assertThat(request.method).isEqualTo("POST");
    assertThat(request.path).isEqualTo("/api/v1/admin/tsdb/delete_series");
    assertThat(request.rawQuery).isNull();
    assertThat(request.body)
        .contains("match%5B%5D=some_long_metric_name_0")
        .contains("match%5B%5D=some_long_metric_name_99")
        .contains("start=1000")
        .contains("end=2000");
    assertThat(request.body.length()).isGreaterThan(4000);
  }

  @Test
  void cleanTombstonesPostsAndAcceptsEmptyResponse() throws Exception {
    responseStatus = 204;
    responseBody = "";
    clientBuilder().build().cleanTombstones();
    assertThat(captured.get().method).isEqualTo("POST");
    assertThat(captured.get().path).isEqualTo("/api/v1/admin/tsdb/clean_tombstones");
  }

  @Test
  void bodylessResponseWithGzipHeaderIsHandled() throws Exception {
    // Prometheus answers admin calls with 204 No Content but still sets
    // Content-Encoding: gzip; an empty stream must not be fed to GZIPInputStream.
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          exchange.getResponseHeaders().set("Content-Encoding", "gzip");
          exchange.sendResponseHeaders(204, -1);
          exchange.close();
        });
    clientBuilder().build().cleanTombstones();
  }

  @Test
  void adminErrorIsRaised() {
    // e.g. admin API not enabled.
    responseStatus = 422;
    responseBody =
        "{\"status\":\"error\",\"errorType\":\"unavailable\",\"error\":\"admin apis disabled\"}";
    assertThatThrownBy(() -> clientBuilder().build().cleanTombstones())
        .isInstanceOf(PrometheusApiException.class);
  }

  @Test
  void adminOperationsLiveOnASeparateInterface() {
    // Code programming against the read interface must not see the destructive operations.
    assertThat(PrometheusApi.class.getMethods())
        .extracting(Method::getName)
        .doesNotContain("snapshot", "deleteSeries", "cleanTombstones");
    assertThat(clientBuilder().build()).isInstanceOf(PrometheusAdminApi.class);
  }

  // --- round-4 fixes ----------------------------------------------------------

  @Test
  void longLabelValuesRequestStaysGet() throws Exception {
    // Prometheus has no POST route for /api/v1/label/<name>/values: a long URL must be sent
    // as-is instead of "helpfully" falling back to POST and drawing a 405.
    responseBody = "{\"status\":\"success\",\"data\":[\"api\"]}";
    List<String> matchers = new ArrayList<>();
    for (int i = 0; i < 40; i++) {
      matchers.add("some_long_metric_name_" + i + "{job=\"service-" + i + "\",env=\"prod\"}");
    }
    clientBuilder()
        .build()
        .labelValues("job", matchers, Instant.ofEpochSecond(1000), Instant.ofEpochSecond(2000));
    Captured request = captured.get();
    assertThat(request.method).isEqualTo("GET");
    assertThat(request.path).isEqualTo("/api/v1/label/job/values");
    assertThat(request.rawQuery.length()).isGreaterThan(2000);
  }

  @Test
  void errorStatusWithSuccessBodyIsAnError() {
    // The HTTP status is authoritative: a 500 carrying a success envelope is a broken proxy,
    // not data (client_golang: "inconsistent body for response code").
    responseStatus = 500;
    responseBody = "{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":[]}}";
    assertThatThrownBy(() -> clientBuilder().build().query("up"))
        .isInstanceOfSatisfying(
            PrometheusApiException.class,
            e -> {
              assertThat(e.getHttpStatus()).isEqualTo(500);
              assertThat(e.getErrorType()).isEqualTo("bad_response");
            });
  }

  @Test
  void warningsSurviveOnErrorEnvelopes() {
    responseStatus = 400;
    responseBody =
        "{\"status\":\"error\",\"errorType\":\"bad_data\",\"error\":\"x\","
            + "\"warnings\":[\"warn-1\"]}";
    assertThatThrownBy(() -> clientBuilder().build().query("up{"))
        .isInstanceOfSatisfying(
            PrometheusApiException.class,
            e -> assertThat(e.getWarnings()).containsExactly("warn-1"));
  }

  @Test
  void mislabeledGzipBodyFailsWithIoException() {
    server.removeContext("/");
    server.createContext(
        "/",
        exchange -> {
          byte[] body = VECTOR_BODY.getBytes(UTF_8);
          exchange.getResponseHeaders().set("Content-Encoding", "gzip");
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body); // identity bytes despite the gzip header
          exchange.getResponseBody().close();
        });
    assertThatThrownBy(() -> clientBuilder().build().query("up"))
        .isInstanceOf(IOException.class)
        .isNotInstanceOf(PrometheusApiException.class);
  }

  @Test
  void rulesWithMatchersSendsMatchParams() throws Exception {
    responseBody = "{\"status\":\"success\",\"data\":{\"groups\":[]}}";
    clientBuilder().build().rules(Collections.singletonList("severity=\"page\""));
    Captured request = captured.get();
    assertThat(request.path).isEqualTo("/api/v1/rules");
    assertThat(request.method).isEqualTo("GET");
    assertThat(request.rawQuery).contains("match%5B%5D=");
  }

  @Test
  void tsdbStatusWithLimitAndTsdbBlocks() throws Exception {
    responseBody = "{\"status\":\"success\",\"data\":{\"headStats\":{\"numSeries\":7}}}";
    clientBuilder().build().tsdbStatus(5);
    assertThat(captured.get().path).isEqualTo("/api/v1/status/tsdb");
    assertThat(captured.get().rawQuery).contains("limit=5");

    responseBody =
        "{\"status\":\"success\",\"data\":{\"blocks\":[{\"ulid\":\"01ABC\","
            + "\"minTime\":1000,\"maxTime\":2000,\"stats\":{\"numSamples\":10,"
            + "\"numSeries\":2,\"numChunks\":3},\"compaction\":{\"level\":1,"
            + "\"sources\":[\"01ABC\"]},\"version\":1}]}}";
    ListResult<io.prometheus.metrics.apiclient.model.TsdbBlock> blocks =
        clientBuilder().build().tsdbBlocks();
    assertThat(captured.get().path).isEqualTo("/api/v1/status/tsdb/blocks");
    assertThat(blocks).hasSize(1);
    assertThat(blocks.get(0).getUlid()).isEqualTo("01ABC");
    assertThat(blocks.get(0).getNumSeries()).isEqualTo(2L);
    assertThat(blocks.get(0).getCompactionSources()).containsExactly("01ABC");
  }

  @Test
  void nullQueryFailsFastWithParameterName() {
    assertThatThrownBy(() -> clientBuilder().build().query(null))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("query");
  }

  // --- credentials are not leaked across redirects ---------------------------

  @Test
  void redirectsAreNotFollowedSoCredentialsDoNotLeak() throws Exception {
    // A second "attacker" server that records whether it ever receives the Authorization header.
    AtomicReference<String> leakedAuth = new AtomicReference<>();
    HttpServer attacker = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    attacker.createContext(
        "/",
        exchange -> {
          leakedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
          byte[] body = VECTOR_BODY.getBytes(UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    attacker.start();
    try {
      responseStatus = 302;
      responseBody = "";
      // The primary server (which holds the bearer token) redirects to the attacker.
      server.removeContext("/");
      server.createContext(
          "/",
          exchange -> {
            exchange
                .getResponseHeaders()
                .set("Location", "http://127.0.0.1:" + attacker.getAddress().getPort() + "/");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
          });

      // The client must NOT transparently follow the redirect; it surfaces it as an error.
      assertThatThrownBy(() -> clientBuilder().bearerToken("secret-token").build().query("up"))
          .isInstanceOf(PrometheusApiException.class);
      assertThat(leakedAuth.get()).as("Authorization must not reach the redirect target").isNull();
    } finally {
      attacker.stop(0);
    }
  }

  @Test
  void seriesAndLabelsShareTheSameErrorHandling() {
    responseStatus = 400;
    responseBody = "{\"status\":\"error\",\"errorType\":\"bad_data\",\"error\":\"bad matcher\"}";
    assertThatThrownBy(() -> clientBuilder().build().series(Collections.singletonList("up{")))
        .isInstanceOf(PrometheusApiException.class);
    assertThatThrownBy(() -> clientBuilder().build().labelNames())
        .isInstanceOf(PrometheusApiException.class);
    assertThatThrownBy(() -> clientBuilder().build().metadata())
        .isInstanceOf(PrometheusApiException.class);
  }

  private static String readAll(InputStream stream) throws java.io.IOException {
    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    byte[] chunk = new byte[8192];
    int read;
    while ((read = stream.read(chunk)) > 0) {
      buffer.write(chunk, 0, read);
    }
    stream.close();
    return new String(buffer.toByteArray(), UTF_8);
  }
}
