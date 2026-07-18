package io.prometheus.metrics.apiclient;

import io.prometheus.metrics.apiclient.internal.ResponseParser;
import io.prometheus.metrics.apiclient.internal.Timestamps;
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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;
import javax.annotation.Nullable;

/**
 * Default {@link PrometheusApi} implementation on {@code HttpURLConnection}, following the
 * zero-dependency approach of {@code prometheus-metrics-exporter-pushgateway}.
 *
 * <p>Requests use GET and fall back to form-encoded POST when the URL grows too long. Timestamps
 * are always encoded as plain decimal seconds (never scientific notation), so requests are accepted
 * by strict API-compatible backends as well as Prometheus itself.
 *
 * <p>Instances are immutable and safe to share across threads; every call opens its own connection
 * and holds no mutable state. For TLS customization (including mutual TLS) supply a {@link
 * HttpConnectionFactory} to the builder.
 */
public final class PrometheusApiClient implements PrometheusApi, PrometheusAdminApi {

  private static final Logger logger = Logger.getLogger(PrometheusApiClient.class.getName());

  private static final int MAX_GET_URL_LENGTH = 2000;
  private static final int HTTP_URI_TOO_LONG = 414;
  private static final String USER_AGENT = userAgent();
  private static final HttpConnectionFactory DEFAULT_CONNECTION_FACTORY =
      url -> (HttpURLConnection) url.openConnection();
  private static final HttpResponseListener NO_OP_LISTENER = connection -> {};

  private static String userAgent() {
    String version = PrometheusApiClient.class.getPackage().getImplementationVersion();
    return version == null
        ? "prometheus-metrics-api-client"
        : "prometheus-metrics-api-client/" + version;
  }

  private final String baseUrl;
  private final Map<String, String> requestHeaders;
  private final int connectTimeoutMillis;
  private final int readTimeoutMillis;
  private final HttpConnectionFactory connectionFactory;
  private final int maxRetries;
  private final long retryBackoffMillis;
  private final long maxResponseBytes;
  private final HttpResponseListener responseListener;

  private PrometheusApiClient(Builder builder) {
    this.baseUrl = builder.requireBaseUrl();
    this.requestHeaders = Collections.unmodifiableMap(new LinkedHashMap<>(builder.requestHeaders));
    this.connectTimeoutMillis = builder.connectTimeoutMillis;
    this.readTimeoutMillis = builder.readTimeoutMillis;
    this.connectionFactory = builder.connectionFactory;
    this.maxRetries = builder.maxRetries;
    this.retryBackoffMillis = builder.retryBackoffMillis;
    this.maxResponseBytes = builder.maxResponseBytes;
    this.responseListener = builder.responseListener;
  }

  @Override
  public boolean isHealthy() throws IOException {
    return probe("/-/healthy");
  }

  @Override
  public boolean isReady() throws IOException {
    return probe("/-/ready");
  }

  private boolean probe(String endpoint) throws IOException {
    int status = readResponse(open(baseUrl + endpoint, "GET", null)).status;
    return status >= 200 && status < 300;
  }

  @Override
  public QueryResult query(String promql) throws IOException {
    Params params = new Params().add("query", promql);
    return getWithPostFallback("/api/v1/query", params, ResponseParser::parseQueryResponse);
  }

  @Override
  public QueryResult query(String promql, Instant time) throws IOException {
    return query(promql, time, null);
  }

  @Override
  public QueryResult query(String promql, Instant time, @Nullable QueryOptions options)
      throws IOException {
    Objects.requireNonNull(time, "time");
    Params params =
        new Params()
            .add("query", promql)
            .add("time", Timestamps.format(time.toEpochMilli()))
            .addOptions(options, true);
    return getWithPostFallback("/api/v1/query", params, ResponseParser::parseQueryResponse);
  }

  @Override
  public QueryResult queryRange(String promql, TimeRange range) throws IOException {
    return queryRange(promql, range, null);
  }

  @Override
  public QueryResult queryRange(String promql, TimeRange range, @Nullable QueryOptions options)
      throws IOException {
    Objects.requireNonNull(range, "range");
    Params params =
        new Params()
            .add("query", promql)
            .add("start", Timestamps.format(range.getStart().toEpochMilli()))
            .add("end", Timestamps.format(range.getEnd().toEpochMilli()))
            .add("step", Timestamps.format(range.getStep().toMillis()))
            .addOptions(options, true);
    return getWithPostFallback("/api/v1/query_range", params, ResponseParser::parseQueryResponse);
  }

  @Override
  public ListResult<Metric> series(List<String> matchers) throws IOException {
    return getWithPostFallback(
        "/api/v1/series", new Params().addMatchers(matchers), ResponseParser::parseSeriesResponse);
  }

  @Override
  public ListResult<Metric> series(List<String> matchers, Instant start, Instant end)
      throws IOException {
    return series(matchers, start, end, null);
  }

  @Override
  public ListResult<Metric> series(
      List<String> matchers, Instant start, Instant end, @Nullable QueryOptions options)
      throws IOException {
    Params params =
        new Params().addMatchers(matchers).addRange(start, end).addOptions(options, false);
    return getWithPostFallback("/api/v1/series", params, ResponseParser::parseSeriesResponse);
  }

  @Override
  public ListResult<String> labelNames() throws IOException {
    return getWithPostFallback(
        "/api/v1/labels", new Params(), ResponseParser::parseStringListResponse);
  }

  @Override
  public ListResult<String> labelNames(List<String> matchers, Instant start, Instant end)
      throws IOException {
    return labelNames(matchers, start, end, null);
  }

  @Override
  public ListResult<String> labelNames(
      List<String> matchers, Instant start, Instant end, @Nullable QueryOptions options)
      throws IOException {
    Params params =
        new Params().addMatchers(matchers).addRange(start, end).addOptions(options, false);
    return getWithPostFallback("/api/v1/labels", params, ResponseParser::parseStringListResponse);
  }

  @Override
  public ListResult<String> labelValues(String labelName) throws IOException {
    return get(
        labelValuesEndpoint(labelName), new Params(), ResponseParser::parseStringListResponse);
  }

  @Override
  public ListResult<String> labelValues(
      String labelName, List<String> matchers, Instant start, Instant end) throws IOException {
    return labelValues(labelName, matchers, start, end, null);
  }

  @Override
  public ListResult<String> labelValues(
      String labelName,
      List<String> matchers,
      Instant start,
      Instant end,
      @Nullable QueryOptions options)
      throws IOException {
    Params params =
        new Params().addMatchers(matchers).addRange(start, end).addOptions(options, false);
    return get(labelValuesEndpoint(labelName), params, ResponseParser::parseStringListResponse);
  }

  @Override
  public Map<String, List<Metadata>> metadata() throws IOException {
    return get("/api/v1/metadata", new Params(), ResponseParser::parseMetadataResponse);
  }

  @Override
  public Map<String, List<Metadata>> metadata(String metricName, int limitPerFamily)
      throws IOException {
    Params params =
        new Params()
            .add("metric", metricName)
            .add("limit_per_metric", Integer.toString(limitPerFamily));
    return get("/api/v1/metadata", params, ResponseParser::parseMetadataResponse);
  }

  @Override
  public ListResult<ExemplarSeries> queryExemplars(String promql, Instant start, Instant end)
      throws IOException {
    Params params = new Params().add("query", promql).addRange(start, end);
    return getWithPostFallback(
        "/api/v1/query_exemplars", params, ResponseParser::parseExemplarsResponse);
  }

  @Override
  public ListResult<RuleGroup> rules() throws IOException {
    return get("/api/v1/rules", new Params(), ResponseParser::parseRulesResponse);
  }

  @Override
  public ListResult<RuleGroup> rules(List<String> matchers) throws IOException {
    Params params = new Params().addMatchers(matchers);
    return get("/api/v1/rules", params, ResponseParser::parseRulesResponse);
  }

  @Override
  public ListResult<Alert> alerts() throws IOException {
    return get("/api/v1/alerts", new Params(), ResponseParser::parseAlertsResponse);
  }

  @Override
  public TargetsResult targets() throws IOException {
    return get("/api/v1/targets", new Params(), ResponseParser::parseTargetsResponse);
  }

  @Override
  public ListResult<TargetMetadata> targetsMetadata(
      @Nullable String matchTarget, @Nullable String metric, int limit) throws IOException {
    Params params = new Params();
    if (matchTarget != null && !matchTarget.isEmpty()) {
      params.add("match_target", matchTarget);
    }
    if (metric != null && !metric.isEmpty()) {
      params.add("metric", metric);
    }
    if (limit > 0) {
      params.add("limit", Integer.toString(limit));
    }
    return get("/api/v1/targets/metadata", params, ResponseParser::parseTargetsMetadataResponse);
  }

  @Override
  public AlertManagers alertManagers() throws IOException {
    return get("/api/v1/alertmanagers", new Params(), ResponseParser::parseAlertManagersResponse);
  }

  @Override
  public BuildInfo buildInfo() throws IOException {
    return get("/api/v1/status/buildinfo", new Params(), ResponseParser::parseBuildInfoResponse);
  }

  @Override
  public RuntimeInfo runtimeInfo() throws IOException {
    return get(
        "/api/v1/status/runtimeinfo", new Params(), ResponseParser::parseRuntimeInfoResponse);
  }

  @Override
  public TsdbStatus tsdbStatus() throws IOException {
    return get("/api/v1/status/tsdb", new Params(), ResponseParser::parseTsdbStatusResponse);
  }

  @Override
  public TsdbStatus tsdbStatus(int limit) throws IOException {
    Params params = new Params();
    if (limit > 0) {
      params.add("limit", Integer.toString(limit));
    }
    return get("/api/v1/status/tsdb", params, ResponseParser::parseTsdbStatusResponse);
  }

  @Override
  public ListResult<TsdbBlock> tsdbBlocks() throws IOException {
    return get("/api/v1/status/tsdb/blocks", new Params(), ResponseParser::parseTsdbBlocksResponse);
  }

  @Override
  public Map<String, String> flags() throws IOException {
    return get("/api/v1/status/flags", new Params(), ResponseParser::parseFlagsResponse);
  }

  @Override
  public String config() throws IOException {
    return get("/api/v1/status/config", new Params(), ResponseParser::parseConfigResponse);
  }

  @Override
  public String formatQuery(String promql) throws IOException {
    Params params = new Params().add("query", promql);
    return getWithPostFallback(
        "/api/v1/format_query", params, ResponseParser::parseStringDataResponse);
  }

  @Override
  public WalReplayStatus walReplay() throws IOException {
    return get("/api/v1/status/walreplay", new Params(), ResponseParser::parseWalReplayResponse);
  }

  @Override
  public String snapshot(boolean skipHead) throws IOException {
    Params params = new Params().add("skip_head", Boolean.toString(skipHead));
    String endpoint = "/api/v1/admin/tsdb/snapshot";
    return parse(endpoint, post(endpoint, params), ResponseParser::parseSnapshotResponse);
  }

  @Override
  public void deleteSeries(List<String> matchers, Instant start, Instant end) throws IOException {
    Params params = new Params().addMatchers(matchers).addRange(start, end);
    String endpoint = "/api/v1/admin/tsdb/delete_series";
    Response response = post(endpoint, params);
    try {
      ResponseParser.checkAdminSuccess(response.status, response.body);
    } catch (PrometheusApiException e) {
      throw withEndpoint(endpoint, e);
    }
  }

  @Override
  public void cleanTombstones() throws IOException {
    String endpoint = "/api/v1/admin/tsdb/clean_tombstones";
    Response response = post(endpoint, new Params());
    try {
      ResponseParser.checkAdminSuccess(response.status, response.body);
    } catch (PrometheusApiException e) {
      throw withEndpoint(endpoint, e);
    }
  }

  private Response post(String endpoint, Params params) throws IOException {
    // Parameters go in the form body, not the URL: a delete_series call can carry many long
    // matchers, and URLs have length limits that a request body does not.
    String form = params.encode();
    return readResponse(open(baseUrl + endpoint, "POST", form.isEmpty() ? "" : form));
  }

  private static String labelValuesEndpoint(String labelName) {
    Objects.requireNonNull(labelName, "labelName");
    // URLEncoder targets form encoding: '+' means space. In a path segment, encode
    // the space as %20 instead.
    return "/api/v1/label/" + urlEncode(labelName).replace("+", "%20") + "/values";
  }

  /**
   * Runs a read call against a GET-only endpoint and parses the response, attaching the endpoint to
   * API errors. Long URLs are sent as-is: Prometheus registers no POST route for these endpoints
   * (label values, metadata, targets metadata, the status family), and its HTTP server accepts URLs
   * far beyond typical proxy limits.
   */
  private <T> T get(String endpoint, Params params, BodyParser<T> parser) throws IOException {
    return parse(endpoint, call(endpoint, params, false), parser);
  }

  /**
   * Like {@link #get}, for the endpoints that also accept a form-encoded POST on Prometheus (query,
   * query_range, series, labels, query_exemplars, format_query): a long query falls back to POST on
   * the URL-length heuristic or a server 414.
   */
  private <T> T getWithPostFallback(String endpoint, Params params, BodyParser<T> parser)
      throws IOException {
    return parse(endpoint, call(endpoint, params, true), parser);
  }

  /**
   * Funnels every response through the parser with a safety net: a structurally malformed body that
   * slips past the envelope check (e.g. a success envelope with a missing or wrong-typed {@code
   * data}) surfaces as a typed {@link PrometheusApiException} rather than an unchecked exception,
   * and carries an excerpt of the offending body. API errors are prefixed with the endpoint, so a
   * caller issuing several queries can tell which one failed.
   */
  private <T> T parse(String endpoint, Response response, BodyParser<T> parser)
      throws PrometheusApiException {
    try {
      return parser.parse(response.status, response.body);
    } catch (PrometheusApiException e) {
      throw withEndpoint(endpoint, e);
    } catch (RuntimeException e) {
      PrometheusApiException wrapped =
          new PrometheusApiException(
              response.status,
              "bad_response",
              endpoint
                  + ": malformed response: "
                  + e.getMessage()
                  + "; body: "
                  + ResponseParser.excerpt(response.body));
      wrapped.initCause(e);
      throw wrapped;
    }
  }

  private static PrometheusApiException withEndpoint(String endpoint, PrometheusApiException e) {
    String message = e.getMessage() == null ? "request failed" : e.getMessage();
    PrometheusApiException wrapped =
        new PrometheusApiException(
            e.getHttpStatus(), e.getErrorType(), endpoint + ": " + message, e.getWarnings());
    wrapped.initCause(e);
    return wrapped;
  }

  @FunctionalInterface
  private interface BodyParser<T> {
    T parse(int status, String body) throws PrometheusApiException;
  }

  private Response call(String endpoint, Params params, boolean postCapable) throws IOException {
    // GET is idempotent, and a long-query POST to a read endpoint is still a read, so retrying is
    // safe here — unlike the admin post() path, which is never retried.
    for (int attempt = 0; ; attempt++) {
      int nextAttempt = attempt + 1;
      try {
        Response response = callOnce(endpoint, params, postCapable);
        if (isRetryable(response) && attempt < maxRetries) {
          logger.log(
              Level.FINE,
              () ->
                  "retrying "
                      + endpoint
                      + " after status "
                      + response.status
                      + " (attempt "
                      + nextAttempt
                      + " of "
                      + maxRetries
                      + ")");
          sleepBeforeRetry(nextAttempt, response.retryAfter);
          continue;
        }
        return response;
      } catch (IOException e) {
        if (e instanceof ResponseTooLargeException
            || e instanceof InterruptedIOException
            || attempt >= maxRetries) {
          // A response-size-cap violation is deterministic (retrying re-downloads the same
          // oversized body only to fail again), and an interrupt is a cancellation, not a
          // transport failure.
          throw e;
        }
        logger.log(
            Level.FINE,
            () ->
                "retrying "
                    + endpoint
                    + " after "
                    + e
                    + " (attempt "
                    + nextAttempt
                    + " of "
                    + maxRetries
                    + ")");
        sleepBeforeRetry(nextAttempt, null);
      }
    }
  }

  private Response callOnce(String endpoint, Params params, boolean postCapable)
      throws IOException {
    String form = params.encode();
    if (form.isEmpty()) {
      return readResponse(open(baseUrl + endpoint, "GET", null));
    }
    String getUrl = baseUrl + endpoint + "?" + form;
    if (!postCapable) {
      return readResponse(open(getUrl, "GET", null));
    }
    if (getUrl.length() > MAX_GET_URL_LENGTH) {
      return readResponse(open(baseUrl + endpoint, "POST", form));
    }
    Response response = readResponse(open(getUrl, "GET", null));
    if (response.status == HTTP_URI_TOO_LONG) {
      // The URL-length heuristic guessed wrong for this server or intermediary; adapt to the
      // server's response instead. (This is deliberately NOT client_golang's strategy — its
      // DoGetFallback sends POST first and falls back to GET on 403/405/501. GET-first keeps
      // normal-sized queries cacheable and visible in access logs; the tradeoff is that a
      // method-restricted gateway rejecting the long-query POST is surfaced as an error here
      // rather than retried as GET.)
      return readResponse(open(baseUrl + endpoint, "POST", form));
    }
    return response;
  }

  private Response readResponse(HttpURLConnection connection) throws IOException {
    int status = connection.getResponseCode();
    try {
      responseListener.onResponse(connection);
    } catch (RuntimeException e) {
      // The listener aborted the call before the body was consumed; release the socket.
      connection.disconnect();
      throw e;
    }
    String retryAfter = connection.getHeaderField("Retry-After");
    InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
    // A body-less response (e.g. a bare 414 or 429) is not an error at this layer: the caller
    // may still adapt to the status (POST fallback, retry with Retry-After). If it reaches the
    // parser, the empty body surfaces as a bad_response with the status attached.
    String body;
    if (stream == null) {
      // With no stream there is nothing to drain, so the socket cannot go back to the keep-alive
      // pool; release it now instead of leaving that to the garbage collector.
      connection.disconnect();
      body = "";
    } else {
      body = readBody(connection, stream);
    }
    return new Response(status, body, retryAfter);
  }

  private static boolean isRetryable(Response response) {
    int status = response.status;
    if (status != 429 && status != 502 && status != 503 && status != 504) {
      return false;
    }
    // Prometheus reports query-evaluation timeouts as 503 with errorType "timeout". Retrying one
    // re-executes an expensive query against a server that just proved to be overloaded,
    // multiplying exactly the load that caused the timeout — surface it instead.
    return status != 503
        || !PrometheusApiException.ERROR_TYPE_TIMEOUT.equals(
            ResponseParser.errorTypeOf(response.body));
  }

  private void sleepBeforeRetry(int attempt, @Nullable String retryAfterHeader) throws IOException {
    long sleepMillis = retryBackoffMillis * attempt;
    if (retryAfterHeader != null) {
      // Honor the server's Retry-After (delta-seconds or HTTP-date form) if it asks for longer
      // than our own backoff, capped so a hostile or misconfigured server cannot park the client.
      long serverMillis = parseRetryAfterMillis(retryAfterHeader.trim());
      if (serverMillis > 0) {
        sleepMillis = Math.max(sleepMillis, Math.min(serverMillis, 30_000L));
      }
    }
    try {
      Thread.sleep(sleepMillis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      InterruptedIOException interrupted =
          new InterruptedIOException("interrupted while backing off before retry");
      interrupted.initCause(e);
      throw interrupted;
    }
  }

  /** Returns the wait the header asks for in milliseconds, or 0 if it cannot be parsed. */
  private static long parseRetryAfterMillis(String retryAfter) {
    try {
      return Long.parseLong(retryAfter) * 1000L;
    } catch (NumberFormatException ignored) {
      // Fall through to the HTTP-date form.
    }
    try {
      long target =
          ZonedDateTime.parse(retryAfter, DateTimeFormatter.RFC_1123_DATE_TIME)
              .toInstant()
              .toEpochMilli();
      return target - System.currentTimeMillis();
    } catch (DateTimeParseException ignored) {
      return 0;
    }
  }

  private HttpURLConnection open(String url, String method, @Nullable String body)
      throws IOException {
    HttpURLConnection connection = connectionFactory.create(URI.create(url).toURL());
    connection.setConnectTimeout(connectTimeoutMillis);
    connection.setReadTimeout(readTimeoutMillis);
    // Do not follow redirects: HttpURLConnection would re-send the Authorization header (and
    // other configured headers such as X-Scope-OrgID) to the redirect target, even on a
    // different host, leaking credentials to a backend that returns a crafted 3xx. The
    // Prometheus HTTP API does not use redirects, so surfacing them as errors is correct.
    connection.setInstanceFollowRedirects(false);
    connection.setRequestMethod(method);
    setDefaultHeader(connection, "User-Agent", USER_AGENT);
    setDefaultHeader(connection, "Accept", "application/json");
    setDefaultHeader(connection, "Accept-Encoding", "gzip");
    for (Map.Entry<String, String> header : requestHeaders.entrySet()) {
      connection.setRequestProperty(header.getKey(), header.getValue());
    }
    if (body != null) {
      connection.setDoOutput(true);
      connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
      byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
      // Announce the length up front so HttpURLConnection streams the body instead of buffering
      // an internal copy of it for retransmission. This also disables the JDK's silent re-send
      // when a pooled keep-alive socket turns out stale — acceptable: reads can opt into
      // maxRetries, and admin writes must never be re-sent silently.
      connection.setFixedLengthStreamingMode(bytes.length);
      OutputStream out = connection.getOutputStream();
      try {
        out.write(bytes);
      } finally {
        out.close();
      }
    }
    return connection;
  }

  /**
   * Sets a header only if the connection factory has not already set it, so that a custom {@link
   * HttpConnectionFactory} can override the client's defaults.
   */
  private static void setDefaultHeader(HttpURLConnection connection, String name, String value) {
    if (connection.getRequestProperty(name) == null) {
      connection.setRequestProperty(name, value);
    }
  }

  @SuppressWarnings("JdkObsolete") // URLEncoder.encode(String, Charset) needs Java 10+
  private static String urlEncode(String value) {
    try {
      return URLEncoder.encode(value, "UTF-8");
    } catch (UnsupportedEncodingException e) {
      throw new IllegalStateException("UTF-8 is always supported", e);
    }
  }

  private String readBody(HttpURLConnection connection, InputStream stream) throws IOException {
    InputStream in = stream;
    if (isGzip(connection.getContentEncoding())) {
      // A body-less response (e.g. the 204 of the admin endpoints) may still carry
      // Content-Encoding: gzip, and GZIPInputStream rejects an empty stream — peek first.
      PushbackInputStream pushback = new PushbackInputStream(stream, 1);
      try {
        int first = pushback.read();
        if (first == -1) {
          pushback.close();
          return "";
        }
        pushback.unread(first);
        in = new GZIPInputStream(pushback);
      } catch (IOException e) {
        // The gzip header could not be read (mislabeled or truncated body): close the socket
        // here, or it would leak — it can never return to the keep-alive pool half-read.
        try {
          pushback.close();
        } catch (IOException ignored) {
          // Closing a broken stream is best-effort.
        }
        throw e;
      }
    }
    try {
      ByteArrayOutputStream buffer = new ByteArrayOutputStream();
      byte[] chunk = new byte[8192];
      int read;
      long total = 0;
      while ((read = in.read(chunk)) > 0) {
        total += read;
        if (maxResponseBytes > 0 && total > maxResponseBytes) {
          throw new ResponseTooLargeException(
              "response body exceeds the configured maximum of " + maxResponseBytes + " bytes");
        }
        buffer.write(chunk, 0, read);
      }
      return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    } finally {
      in.close();
    }
  }

  private static boolean isGzip(@Nullable String contentEncoding) {
    if (contentEncoding == null) {
      return false;
    }
    // RFC 9110 keeps "x-gzip" as an alias for "gzip".
    String encoding = contentEncoding.trim();
    return encoding.equalsIgnoreCase("gzip") || encoding.equalsIgnoreCase("x-gzip");
  }

  /** Ordered request parameters; supports repeated names like {@code match[]}. */
  private static final class Params {

    private final List<String[]> pairs = new ArrayList<>();

    Params add(String name, String value) {
      pairs.add(new String[] {name, Objects.requireNonNull(value, name)});
      return this;
    }

    Params addMatchers(List<String> matchers) {
      Objects.requireNonNull(matchers, "matchers");
      for (String matcher : matchers) {
        add("match[]", matcher);
      }
      return this;
    }

    Params addRange(Instant start, Instant end) {
      Objects.requireNonNull(start, "start");
      Objects.requireNonNull(end, "end");
      add("start", Timestamps.format(start.toEpochMilli()));
      add("end", Timestamps.format(end.toEpochMilli()));
      return this;
    }

    Params addOptions(@Nullable QueryOptions options, boolean full) {
      if (options == null) {
        return this;
      }
      if (options.getLimit() > 0) {
        add("limit", Integer.toString(options.getLimit()));
      }
      if (full) {
        // Durations are sent as plain decimal seconds: the server tries float parsing first,
        // and unlike Go duration strings ("1.5s" is rejected by the server's duration regex)
        // float seconds are accepted unconditionally.
        if (options.getTimeout() != null) {
          add("timeout", Timestamps.format(options.getTimeout().toMillis()));
        }
        if (options.getStats() != null) {
          add("stats", options.getStats());
        }
        if (options.getLookbackDelta() != null) {
          add("lookback_delta", Timestamps.format(options.getLookbackDelta().toMillis()));
        }
      }
      return this;
    }

    String encode() {
      StringBuilder form = new StringBuilder();
      for (String[] pair : pairs) {
        if (form.length() > 0) {
          form.append('&');
        }
        form.append(urlEncode(pair[0])).append('=').append(urlEncode(pair[1]));
      }
      return form.toString();
    }
  }

  private static final class Response {

    final int status;
    final String body;
    @Nullable final String retryAfter;

    Response(int status, String body, @Nullable String retryAfter) {
      this.status = status;
      this.body = body;
      this.retryAfter = retryAfter;
    }
  }

  /** Creates a builder. */
  public static Builder builder() {
    return new Builder();
  }

  /** Builder for {@link PrometheusApiClient}. */
  public static final class Builder {

    @Nullable private String baseUrl;
    private final Map<String, String> requestHeaders = new LinkedHashMap<>();
    private int connectTimeoutMillis = 10_000;
    private int readTimeoutMillis = 60_000;
    private HttpConnectionFactory connectionFactory = DEFAULT_CONNECTION_FACTORY;
    private int maxRetries;
    private long retryBackoffMillis = 500;
    private long maxResponseBytes;
    private HttpResponseListener responseListener = NO_OP_LISTENER;

    private Builder() {}

    /**
     * Base URL of the backend, e.g. {@code http://prometheus:9090} — including any path prefix the
     * backend requires, e.g. {@code http://mimir:9009/prometheus}. The scheme must be {@code http}
     * or {@code https}. Credentials in the URL ({@code user:password@}) are rejected, because
     * {@code HttpURLConnection} would silently ignore them; use {@link #basicAuth} instead.
     */
    public Builder baseUrl(String baseUrl) {
      Objects.requireNonNull(baseUrl, "baseUrl");
      URI uri = URI.create(baseUrl);
      String scheme = uri.getScheme();
      if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
        throw new IllegalArgumentException(
            "baseUrl must start with http:// or https://, got: " + baseUrl);
      }
      if (uri.getUserInfo() != null) {
        throw new IllegalArgumentException(
            "baseUrl must not contain credentials: HttpURLConnection silently ignores the "
                + "user:password@ part of a URL; use basicAuth(...) instead");
      }
      String trimmed = baseUrl;
      while (trimmed.endsWith("/")) {
        trimmed = trimmed.substring(0, trimmed.length() - 1);
      }
      this.baseUrl = trimmed;
      return this;
    }

    /**
     * Enables HTTP basic authentication. Replaces any {@code Authorization} header configured
     * earlier, including one from {@link #bearerToken}.
     */
    public Builder basicAuth(String user, String password) {
      String credentials = user + ":" + password;
      String encoded =
          Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
      requestHeaders.put("Authorization", "Basic " + encoded);
      return this;
    }

    /**
     * Enables bearer token authentication. Replaces any {@code Authorization} header configured
     * earlier, including one from {@link #basicAuth}.
     */
    public Builder bearerToken(String token) {
      requestHeaders.put("Authorization", "Bearer " + token);
      return this;
    }

    /** Adds a request header sent with every call, e.g. {@code X-Scope-OrgID} for Mimir. */
    public Builder header(String name, String value) {
      requestHeaders.put(name, value);
      return this;
    }

    /** Connect timeout; the default is 10 seconds. */
    public Builder connectionTimeout(Duration connectionTimeout) {
      this.connectTimeoutMillis = toTimeoutMillis(connectionTimeout, "connectionTimeout");
      return this;
    }

    /** Read timeout; the default is 60 seconds. */
    public Builder readTimeout(Duration readTimeout) {
      this.readTimeoutMillis = toTimeoutMillis(readTimeout, "readTimeout");
      return this;
    }

    private static int toTimeoutMillis(Duration timeout, String name) {
      Objects.requireNonNull(timeout, name);
      long millis = timeout.toMillis();
      if (millis <= 0 || millis > Integer.MAX_VALUE) {
        throw new IllegalArgumentException(
            name + " must be positive and at most " + Integer.MAX_VALUE + "ms, got: " + timeout);
      }
      return (int) millis;
    }

    /**
     * Customizes how connections are opened, for example to configure mutual TLS, a custom trust
     * store, a hostname verifier, or a proxy. See {@link HttpConnectionFactory}.
     */
    public Builder connectionFactory(HttpConnectionFactory connectionFactory) {
      this.connectionFactory = Objects.requireNonNull(connectionFactory, "connectionFactory");
      return this;
    }

    /**
     * Retries idempotent read requests on connection failures and retryable statuses (429, 502,
     * 503, 504); the default is 0 (no retries). Never retried: admin write operations, health
     * probes, a 503 carrying a Prometheus query-timeout error (retrying would re-execute an
     * expensive query against an overloaded server), and deterministic failures such as {@link
     * ResponseTooLargeException}.
     */
    public Builder maxRetries(int maxRetries) {
      if (maxRetries < 0) {
        throw new IllegalArgumentException("maxRetries must not be negative");
      }
      this.maxRetries = maxRetries;
      return this;
    }

    /**
     * The backoff before retry attempt {@code n} is {@code n} times this; the default is 500ms. A
     * server's {@code Retry-After} (delta-seconds or HTTP-date) is honored when it asks for longer,
     * capped at 30 seconds.
     */
    public Builder retryBackoff(Duration backoff) {
      Objects.requireNonNull(backoff, "backoff");
      if (backoff.isNegative() || backoff.toMillis() > 3_600_000L) {
        throw new IllegalArgumentException("backoff must be between 0 and 1 hour, got: " + backoff);
      }
      this.retryBackoffMillis = backoff.toMillis();
      return this;
    }

    /**
     * Caps the size of a response body in bytes (after decompression); a response exceeding the cap
     * fails with an {@link java.io.IOException}. The default is 0, meaning no cap. Set this when
     * talking to backends you do not fully control, so an unexpectedly huge (or hostile) response
     * cannot exhaust the client's memory.
     */
    public Builder maxResponseBytes(long maxResponseBytes) {
      if (maxResponseBytes < 0) {
        throw new IllegalArgumentException("maxResponseBytes must not be negative");
      }
      this.maxResponseBytes = maxResponseBytes;
      return this;
    }

    /**
     * Observes each HTTP response before the body is consumed — e.g. to log a backend's {@code
     * X-Request-Id} header for cross-system tracing. See {@link HttpResponseListener}.
     */
    public Builder responseListener(HttpResponseListener responseListener) {
      this.responseListener = Objects.requireNonNull(responseListener, "responseListener");
      return this;
    }

    private String requireBaseUrl() {
      String url = baseUrl;
      if (url == null) {
        throw new IllegalStateException("baseUrl is required");
      }
      return url;
    }

    /** Builds the client. */
    public PrometheusApiClient build() {
      requireBaseUrl();
      return new PrometheusApiClient(this);
    }
  }
}
