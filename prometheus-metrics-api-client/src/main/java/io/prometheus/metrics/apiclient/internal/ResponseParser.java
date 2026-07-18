package io.prometheus.metrics.apiclient.internal;

import io.prometheus.metrics.apiclient.PrometheusApiException;
import io.prometheus.metrics.apiclient.model.Alert;
import io.prometheus.metrics.apiclient.model.AlertManagers;
import io.prometheus.metrics.apiclient.model.BuildInfo;
import io.prometheus.metrics.apiclient.model.Exemplar;
import io.prometheus.metrics.apiclient.model.ExemplarSeries;
import io.prometheus.metrics.apiclient.model.Histogram;
import io.prometheus.metrics.apiclient.model.HistogramBucket;
import io.prometheus.metrics.apiclient.model.ListResult;
import io.prometheus.metrics.apiclient.model.MatrixResult;
import io.prometheus.metrics.apiclient.model.Metadata;
import io.prometheus.metrics.apiclient.model.Metric;
import io.prometheus.metrics.apiclient.model.NameValue;
import io.prometheus.metrics.apiclient.model.QueryResult;
import io.prometheus.metrics.apiclient.model.ResultType;
import io.prometheus.metrics.apiclient.model.Rule;
import io.prometheus.metrics.apiclient.model.RuleGroup;
import io.prometheus.metrics.apiclient.model.RuntimeInfo;
import io.prometheus.metrics.apiclient.model.Sample;
import io.prometheus.metrics.apiclient.model.SamplePair;
import io.prometheus.metrics.apiclient.model.SampleStream;
import io.prometheus.metrics.apiclient.model.ScalarResult;
import io.prometheus.metrics.apiclient.model.StringResult;
import io.prometheus.metrics.apiclient.model.Target;
import io.prometheus.metrics.apiclient.model.TargetMetadata;
import io.prometheus.metrics.apiclient.model.TargetsResult;
import io.prometheus.metrics.apiclient.model.TsdbBlock;
import io.prometheus.metrics.apiclient.model.TsdbStatus;
import io.prometheus.metrics.apiclient.model.VectorResult;
import io.prometheus.metrics.apiclient.model.WalReplayStatus;
import io.prometheus.metrics.model.snapshots.Labels;
import io.prometheus.metrics.model.snapshots.PrometheusNaming;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Parses Prometheus HTTP API response envelopes into the typed result model.
 *
 * <p>Unknown envelope fields (VictoriaMetrics' {@code stats}, Thanos' {@code analysis}, ...) are
 * ignored. Internal — not part of the module's public API.
 */
public final class ResponseParser {

  private ResponseParser() {}

  /** Parses a query response body, throwing {@link PrometheusApiException} on error envelopes. */
  public static QueryResult parseQueryResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> envelope = parseEnvelope(httpStatus, body);
    Map<String, Object> data = asMap(envelope.get("data"), "data");
    List<String> warnings = stringList(envelope.get("warnings"));
    List<String> infos = stringList(envelope.get("infos"));
    String resultTypeName = (String) data.get("resultType");
    if (resultTypeName == null) {
      throw new PrometheusApiException(httpStatus, "bad_response", "missing resultType");
    }
    ResultType resultType = ResultType.fromJsonName(resultTypeName);
    Object result = data.get("result");
    switch (resultType) {
      case VECTOR:
        return parseVector(result, warnings, infos);
      case MATRIX:
        return parseMatrix(result, warnings, infos);
      case SCALAR:
        return parseScalar(result, warnings, infos);
      case STRING:
        return parseString(result, warnings, infos);
      default:
        throw new IllegalStateException("unhandled result type " + resultType);
    }
  }

  /** Parses a {@code /api/v1/series} response body into metric identities plus warnings. */
  public static ListResult<Metric> parseSeriesResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> envelope = parseEnvelope(httpStatus, body);
    List<Metric> series = new ArrayList<>();
    for (Object entry : listOrEmpty(envelope.get("data"))) {
      series.add(parseMetric(entry));
    }
    return new ListResult<>(
        series, stringList(envelope.get("warnings")), stringList(envelope.get("infos")));
  }

  /** Parses a {@code /api/v1/labels} or {@code /api/v1/label/<name>/values} response body. */
  public static ListResult<String> parseStringListResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> envelope = parseEnvelope(httpStatus, body);
    List<String> values = new ArrayList<>();
    for (Object entry : listOrEmpty(envelope.get("data"))) {
      values.add((String) entry);
    }
    return new ListResult<>(
        values, stringList(envelope.get("warnings")), stringList(envelope.get("infos")));
  }

  /** Parses a {@code /api/v1/metadata} response body, keyed by metric family name. */
  public static Map<String, List<Metadata>> parseMetadataResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> envelope = parseEnvelope(httpStatus, body);
    Map<String, List<Metadata>> result = new LinkedHashMap<>();
    for (Map.Entry<String, Object> family : asMap(envelope.get("data"), "data").entrySet()) {
      List<Metadata> entries = new ArrayList<>();
      for (Object rawEntry : asList(family.getValue(), "metadata entry")) {
        Map<String, Object> entry = asMap(rawEntry, "metadata entry");
        entries.add(
            new Metadata(
                stringOrEmpty(entry.get("type")),
                stringOrEmpty(entry.get("help")),
                stringOrEmpty(entry.get("unit"))));
      }
      result.put(family.getKey(), entries);
    }
    return result;
  }

  /** An excerpt of a response body for exception messages. */
  public static String excerpt(String body) {
    String trimmed = body.trim();
    return trimmed.length() <= 256 ? trimmed : trimmed.substring(0, 256) + "...(truncated)";
  }

  private static String stringOrEmpty(@Nullable Object value) {
    return value instanceof String ? (String) value : "";
  }

  private static double doubleOrZero(@Nullable Object value) {
    return value instanceof Double ? (Double) value : 0.0;
  }

  /** Parses a {@code /api/v1/query_exemplars} response body plus warnings. */
  public static ListResult<ExemplarSeries> parseExemplarsResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> envelope = parseEnvelope(httpStatus, body);
    List<ExemplarSeries> result = new ArrayList<>();
    for (Object rawSeries : listOrEmpty(envelope.get("data"))) {
      Map<String, Object> series = asMap(rawSeries, "exemplar series");
      List<Exemplar> exemplars = new ArrayList<>();
      for (Object rawExemplar : asList(series.get("exemplars"), "exemplars")) {
        Map<String, Object> exemplar = asMap(rawExemplar, "exemplar");
        exemplars.add(
            new Exemplar(
                parseLabels(exemplar.get("labels")),
                parseSampleValue(exemplar.get("value")),
                toEpochMillis(exemplar.get("timestamp"))));
      }
      result.add(new ExemplarSeries(parseMetric(series.get("seriesLabels")), exemplars));
    }
    return new ListResult<>(
        result, stringList(envelope.get("warnings")), stringList(envelope.get("infos")));
  }

  /** Parses a {@code /api/v1/rules} response body plus warnings. */
  public static ListResult<RuleGroup> parseRulesResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> envelope = parseEnvelope(httpStatus, body);
    Map<String, Object> data = asMap(envelope.get("data"), "data");
    List<RuleGroup> groups = new ArrayList<>();
    for (Object rawGroup : listOrEmpty(data.get("groups"))) {
      Map<String, Object> group = asMap(rawGroup, "group");
      List<Rule> rules = new ArrayList<>();
      for (Object rawRule : asList(group.get("rules"), "rules")) {
        rules.add(parseRule(asMap(rawRule, "rule")));
      }
      groups.add(
          new RuleGroup(
              stringOrEmpty(group.get("name")),
              stringOrEmpty(group.get("file")),
              doubleOrZero(group.get("interval")),
              rules));
    }
    return new ListResult<>(
        groups, stringList(envelope.get("warnings")), stringList(envelope.get("infos")));
  }

  private static Rule parseRule(Map<String, Object> rule) {
    Rule.Type type =
        "recording".equals(rule.get("type")) ? Rule.Type.RECORDING : Rule.Type.ALERTING;
    List<Alert> alerts = new ArrayList<>();
    if (rule.get("alerts") instanceof List) {
      for (Object rawAlert : (List<?>) rule.get("alerts")) {
        alerts.add(parseAlert(asMap(rawAlert, "alert")));
      }
    }
    return new Rule(
        type,
        stringOrEmpty(rule.get("name")),
        stringOrEmpty(rule.get("query")),
        parseLabels(rule.get("labels")),
        stringOrEmpty(rule.get("health")),
        stringOrEmpty(rule.get("state")),
        stringOrEmpty(rule.get("lastError")),
        doubleOrZero(rule.get("duration")),
        doubleOrZero(rule.get("evaluationTime")),
        stringOrEmpty(rule.get("lastEvaluation")),
        parseLabelMap(rule.get("annotations")),
        alerts);
  }

  /** Parses a {@code /api/v1/alerts} response body plus warnings. */
  public static ListResult<Alert> parseAlertsResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> envelope = parseEnvelope(httpStatus, body);
    Map<String, Object> data = asMap(envelope.get("data"), "data");
    List<Alert> alerts = new ArrayList<>();
    for (Object rawAlert : listOrEmpty(data.get("alerts"))) {
      alerts.add(parseAlert(asMap(rawAlert, "alert")));
    }
    return new ListResult<>(
        alerts, stringList(envelope.get("warnings")), stringList(envelope.get("infos")));
  }

  private static Alert parseAlert(Map<String, Object> alert) {
    return new Alert(
        parseLabels(alert.get("labels")),
        parseLabelMap(alert.get("annotations")),
        stringOrEmpty(alert.get("state")),
        alert.get("activeAt") instanceof String ? (String) alert.get("activeAt") : null,
        stringOrEmpty(alert.get("value")));
  }

  /** Parses a {@code /api/v1/targets} response body. */
  public static TargetsResult parseTargetsResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> data = asMap(parseEnvelope(httpStatus, body).get("data"), "data");
    return new TargetsResult(
        parseTargets(data.get("activeTargets")), parseTargets(data.get("droppedTargets")));
  }

  private static List<Target> parseTargets(@Nullable Object raw) {
    List<Target> targets = new ArrayList<>();
    if (raw instanceof List) {
      for (Object rawTarget : (List<?>) raw) {
        Map<String, Object> target = asMap(rawTarget, "target");
        targets.add(
            new Target(
                parseLabelMap(target.get("discoveredLabels")),
                parseLabels(target.get("labels")),
                stringOrEmpty(target.get("scrapePool")),
                stringOrEmpty(target.get("scrapeUrl")),
                stringOrEmpty(target.get("globalUrl")),
                stringOrEmpty(target.get("lastError")),
                stringOrEmpty(target.get("lastScrape")),
                doubleOrZero(target.get("lastScrapeDuration")),
                stringOrEmpty(target.get("health"))));
      }
    }
    return targets;
  }

  /** Parses a {@code /api/v1/targets/metadata} response body plus warnings. */
  public static ListResult<TargetMetadata> parseTargetsMetadataResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> envelope = parseEnvelope(httpStatus, body);
    List<TargetMetadata> result = new ArrayList<>();
    for (Object rawEntry : listOrEmpty(envelope.get("data"))) {
      Map<String, Object> entry = asMap(rawEntry, "metadata entry");
      result.add(
          new TargetMetadata(
              parseLabels(entry.get("target")),
              stringOrEmpty(entry.get("metric")),
              new Metadata(
                  stringOrEmpty(entry.get("type")),
                  stringOrEmpty(entry.get("help")),
                  stringOrEmpty(entry.get("unit")))));
    }
    return new ListResult<>(
        result, stringList(envelope.get("warnings")), stringList(envelope.get("infos")));
  }

  /** Parses a {@code /api/v1/alertmanagers} response body. */
  public static AlertManagers parseAlertManagersResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> data = asMap(parseEnvelope(httpStatus, body).get("data"), "data");
    return new AlertManagers(
        parseAlertManagerUrls(data.get("activeAlertmanagers")),
        parseAlertManagerUrls(data.get("droppedAlertmanagers")));
  }

  private static List<String> parseAlertManagerUrls(@Nullable Object raw) {
    List<String> urls = new ArrayList<>();
    if (raw instanceof List) {
      for (Object entry : (List<?>) raw) {
        urls.add(stringOrEmpty(asMap(entry, "alertmanager").get("url")));
      }
    }
    return urls;
  }

  /** Parses a {@code /api/v1/status/buildinfo} response body. */
  public static BuildInfo parseBuildInfoResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> data = asMap(parseEnvelope(httpStatus, body).get("data"), "data");
    return new BuildInfo(
        stringOrEmpty(data.get("version")),
        stringOrEmpty(data.get("revision")),
        stringOrEmpty(data.get("branch")),
        stringOrEmpty(data.get("buildUser")),
        stringOrEmpty(data.get("buildDate")),
        stringOrEmpty(data.get("goVersion")));
  }

  /** Parses a {@code /api/v1/status/tsdb/blocks} response body plus warnings. */
  public static ListResult<TsdbBlock> parseTsdbBlocksResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> envelope = parseEnvelope(httpStatus, body);
    Map<String, Object> data = asMap(envelope.get("data"), "data");
    List<TsdbBlock> blocks = new ArrayList<>();
    if (data.get("blocks") instanceof List) {
      for (Object rawBlock : (List<?>) data.get("blocks")) {
        Map<String, Object> block = asMap(rawBlock, "block");
        Map<String, Object> stats =
            block.get("stats") instanceof Map
                ? asMap(block.get("stats"), "stats")
                : Collections.<String, Object>emptyMap();
        Map<String, Object> compaction =
            block.get("compaction") instanceof Map
                ? asMap(block.get("compaction"), "compaction")
                : Collections.<String, Object>emptyMap();
        blocks.add(
            new TsdbBlock(
                stringOrEmpty(block.get("ulid")),
                (long) doubleOrZero(block.get("minTime")),
                (long) doubleOrZero(block.get("maxTime")),
                (long) doubleOrZero(stats.get("numSamples")),
                (long) doubleOrZero(stats.get("numSeries")),
                (long) doubleOrZero(stats.get("numChunks")),
                (long) doubleOrZero(compaction.get("level")),
                stringList(compaction.get("sources")),
                (long) doubleOrZero(block.get("version"))));
      }
    }
    return new ListResult<>(
        blocks, stringList(envelope.get("warnings")), stringList(envelope.get("infos")));
  }

  /** Parses a {@code /api/v1/status/flags} response body into a flag-name to value map. */
  public static Map<String, String> parseFlagsResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> data = asMap(parseEnvelope(httpStatus, body).get("data"), "data");
    Map<String, String> flags = new LinkedHashMap<>();
    for (Map.Entry<String, Object> flag : data.entrySet()) {
      flags.put(flag.getKey(), stringOrEmpty(flag.getValue()));
    }
    return flags;
  }

  /** Parses a {@code /api/v1/status/config} response body into the raw YAML string. */
  public static String parseConfigResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> data = asMap(parseEnvelope(httpStatus, body).get("data"), "data");
    return stringOrEmpty(data.get("yaml"));
  }

  /** Parses a response whose {@code data} field is itself a string, e.g. {@code format_query}. */
  public static String parseStringDataResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Object data = parseEnvelope(httpStatus, body).get("data");
    return data instanceof String ? (String) data : "";
  }

  /** Parses a {@code /api/v1/status/runtimeinfo} response body. */
  public static RuntimeInfo parseRuntimeInfoResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> data = asMap(parseEnvelope(httpStatus, body).get("data"), "data");
    return new RuntimeInfo(
        stringOrEmpty(data.get("startTime")),
        stringOrEmpty(data.get("CWD")),
        Boolean.TRUE.equals(data.get("reloadConfigSuccess")),
        stringOrEmpty(data.get("lastConfigTime")),
        (long) doubleOrZero(data.get("corruptionCount")),
        (long) doubleOrZero(data.get("goroutineCount")),
        (long) doubleOrZero(data.get("GOMAXPROCS")),
        stringOrEmpty(data.get("GOGC")),
        stringOrEmpty(data.get("GODEBUG")),
        stringOrEmpty(data.get("storageRetention")));
  }

  /** Parses a {@code /api/v1/status/tsdb} response body. */
  public static TsdbStatus parseTsdbStatusResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> data = asMap(parseEnvelope(httpStatus, body).get("data"), "data");
    // Prometheus nests head-block stats under headStats; some API-compatible backends report a
    // different shape (e.g. top-level totalSeries) — the head stats are then reported as zero
    // while the cardinality lists below still parse.
    Map<String, Object> head =
        data.get("headStats") instanceof Map
            ? asMap(data.get("headStats"), "headStats")
            : Collections.<String, Object>emptyMap();
    return new TsdbStatus(
        (long) doubleOrZero(head.get("numSeries")),
        (long) doubleOrZero(head.get("numLabelPairs")),
        (long) doubleOrZero(head.get("chunkCount")),
        (long) doubleOrZero(head.get("minTime")),
        (long) doubleOrZero(head.get("maxTime")),
        parseNameValues(data.get("seriesCountByMetricName")),
        parseNameValues(data.get("labelValueCountByLabelName")),
        parseNameValues(data.get("memoryInBytesByLabelName")),
        parseNameValues(data.get("seriesCountByLabelValuePair")));
  }

  private static List<NameValue> parseNameValues(@Nullable Object raw) {
    List<NameValue> result = new ArrayList<>();
    if (raw instanceof List) {
      for (Object entry : (List<?>) raw) {
        Map<String, Object> pair = asMap(entry, "name/value");
        result.add(
            new NameValue(stringOrEmpty(pair.get("name")), (long) doubleOrZero(pair.get("value"))));
      }
    }
    return result;
  }

  /** Parses a {@code /api/v1/status/walreplay} response body. */
  public static WalReplayStatus parseWalReplayResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> data = asMap(parseEnvelope(httpStatus, body).get("data"), "data");
    return new WalReplayStatus(
        (long) doubleOrZero(data.get("min")),
        (long) doubleOrZero(data.get("max")),
        (long) doubleOrZero(data.get("current")));
  }

  /** Parses a snapshot response body and returns the snapshot directory name. */
  public static String parseSnapshotResponse(int httpStatus, String body)
      throws PrometheusApiException {
    Map<String, Object> data = asMap(parseEnvelope(httpStatus, body).get("data"), "data");
    return stringOrEmpty(data.get("name"));
  }

  /**
   * Verifies that an admin request succeeded. A 2xx with an empty body (a {@code 204}) is success;
   * otherwise the body is checked for an error envelope. Any HTTP status ≥ 400 throws, even if a
   * proxy or confused backend put a success envelope in the body — the status is authoritative.
   */
  public static void checkAdminSuccess(int httpStatus, String body) throws PrometheusApiException {
    // parseEnvelope treats the HTTP status as authoritative, so it throws for every error
    // status regardless of body shape; a 2xx with an empty body (204) is the success case.
    if (httpStatus >= 400 || !body.trim().isEmpty()) {
      parseEnvelope(httpStatus, body);
    }
  }

  /** Best-effort {@code errorType} of an error-envelope body, or null if there is none. */
  // Used by the client's retry policy to recognize server-side query timeouts; never throws.
  @Nullable
  public static String errorTypeOf(String body) {
    try {
      Object parsed = Json.parse(body);
      if (!(parsed instanceof Map)) {
        return null;
      }
      Object errorType = ((Map<?, ?>) parsed).get("errorType");
      return errorType instanceof String ? (String) errorType : null;
    } catch (RuntimeException ignored) {
      return null;
    }
  }

  private static Labels parseLabels(@Nullable Object raw) {
    Labels.Builder builder = Labels.builder();
    if (raw instanceof Map) {
      Set<String> acceptedNormalizedNames = new HashSet<>();
      for (Map.Entry<?, ?> label : ((Map<?, ?>) raw).entrySet()) {
        String key = (String) label.getKey();
        // Labels cannot represent reserved names ("__"-prefixed, "._"-prefixed, ...) or a name
        // whose dot-to-underscore normalization collides with an accepted name. Unlike Metric
        // there is no raw side channel here, so such entries are skipped: losing one weird label
        // is the lesser evil compared to failing the whole response.
        if (representableInLabels(key, acceptedNormalizedNames)) {
          builder.label(key, stringOrEmpty(label.getValue()));
        }
      }
    }
    return builder.build();
  }

  /** Parses a label map as a raw map, tolerating reserved meta-labels like {@code __address__}. */
  private static Map<String, String> parseLabelMap(@Nullable Object raw) {
    Map<String, String> map = new LinkedHashMap<>();
    if (raw instanceof Map) {
      for (Map.Entry<?, ?> label : ((Map<?, ?>) raw).entrySet()) {
        map.put((String) label.getKey(), stringOrEmpty(label.getValue()));
      }
    }
    return map;
  }

  private static Map<String, Object> parseEnvelope(int httpStatus, String body)
      throws PrometheusApiException {
    Object parsed;
    try {
      parsed = Json.parse(body);
    } catch (RuntimeException e) {
      // Keep (an excerpt of) the raw body: without it, a proxy's HTML error page or a
      // half-written response is undebuggable from the exception alone.
      throw new PrometheusApiException(
          httpStatus,
          "bad_response",
          "cannot parse response body: " + e.getMessage() + "; body: " + excerpt(body));
    }
    Map<String, Object> envelope = asMap(parsed, "response");
    if (!"success".equals(envelope.get("status"))) {
      throw new PrometheusApiException(
          httpStatus,
          (String) envelope.get("errorType"),
          (String) envelope.get("error"),
          stringList(envelope.get("warnings")));
    }
    if (httpStatus >= 400) {
      // The HTTP status is authoritative: an error status carrying a success envelope is a
      // broken proxy or backend, not a success (client_golang: "inconsistent body for response
      // code"). Trusting the body here would turn a 500 into silent data.
      throw new PrometheusApiException(
          httpStatus,
          "bad_response",
          "inconsistent body for response code " + httpStatus + ": " + excerpt(body));
    }
    return envelope;
  }

  private static ScalarResult parseScalar(
      @Nullable Object result, List<String> warnings, List<String> infos) {
    List<Object> pair = asList(result, "result");
    return new ScalarResult(
        toEpochMillis(pair.get(0)), parseSampleValue(pair.get(1)), warnings, infos);
  }

  private static StringResult parseString(
      @Nullable Object result, List<String> warnings, List<String> infos) {
    List<Object> pair = asList(result, "result");
    return new StringResult(toEpochMillis(pair.get(0)), (String) pair.get(1), warnings, infos);
  }

  private static VectorResult parseVector(
      @Nullable Object result, List<String> warnings, List<String> infos) {
    List<Sample> samples = new ArrayList<>();
    for (Object entry : asList(result, "result")) {
      Map<String, Object> series = asMap(entry, "result entry");
      Metric metric = parseMetric(series.get("metric"));
      if (series.get("histogram") instanceof List) {
        List<Object> pair = asList(series.get("histogram"), "histogram");
        samples.add(new Sample(metric, parseHistogram(pair.get(1)), toEpochMillis(pair.get(0))));
      } else {
        List<Object> pair = asList(series.get("value"), "value");
        samples.add(new Sample(metric, parseSampleValue(pair.get(1)), toEpochMillis(pair.get(0))));
      }
    }
    return new VectorResult(samples, warnings, infos);
  }

  private static MatrixResult parseMatrix(
      @Nullable Object result, List<String> warnings, List<String> infos) {
    List<SampleStream> streams = new ArrayList<>();
    for (Object entry : asList(result, "result")) {
      Map<String, Object> series = asMap(entry, "result entry");
      List<SamplePair> floats = new ArrayList<>();
      if (series.get("values") instanceof List) {
        for (Object rawPair : (List<?>) series.get("values")) {
          List<Object> pair = asList(rawPair, "values entry");
          floats.add(new SamplePair(toEpochMillis(pair.get(0)), parseSampleValue(pair.get(1))));
        }
      }
      List<SamplePair> histograms = new ArrayList<>();
      if (series.get("histograms") instanceof List) {
        for (Object rawPair : (List<?>) series.get("histograms")) {
          List<Object> pair = asList(rawPair, "histograms entry");
          histograms.add(new SamplePair(toEpochMillis(pair.get(0)), parseHistogram(pair.get(1))));
        }
      }
      streams.add(
          new SampleStream(
              parseMetric(series.get("metric")), mergeByTimestamp(floats, histograms)));
    }
    return new MatrixResult(streams, warnings, infos);
  }

  /**
   * Merges the {@code values} and {@code histograms} arrays of one series into a single
   * timestamp-ordered list. A series migrating to native histograms mid-range legitimately has
   * both, and {@link SampleStream} promises timestamp order. Each input is already sorted, so this
   * is a two-pointer merge; on equal timestamps the float sample comes first.
   */
  private static List<SamplePair> mergeByTimestamp(
      List<SamplePair> floats, List<SamplePair> histograms) {
    if (histograms.isEmpty()) {
      return floats;
    }
    if (floats.isEmpty()) {
      return histograms;
    }
    List<SamplePair> merged = new ArrayList<>(floats.size() + histograms.size());
    int f = 0;
    int h = 0;
    while (f < floats.size() && h < histograms.size()) {
      if (floats.get(f).getTimestampMillis() <= histograms.get(h).getTimestampMillis()) {
        merged.add(floats.get(f++));
      } else {
        merged.add(histograms.get(h++));
      }
    }
    merged.addAll(floats.subList(f, floats.size()));
    merged.addAll(histograms.subList(h, histograms.size()));
    return merged;
  }

  private static Histogram parseHistogram(@Nullable Object raw) {
    Map<String, Object> histogram = asMap(raw, "histogram");
    List<HistogramBucket> buckets = new ArrayList<>();
    if (histogram.get("buckets") instanceof List) {
      for (Object rawBucket : (List<?>) histogram.get("buckets")) {
        List<Object> bucket = asList(rawBucket, "bucket");
        buckets.add(
            new HistogramBucket(
                (int) Math.round(doubleOrZero(bucket.get(0))),
                parseSampleValue(bucket.get(1)),
                parseSampleValue(bucket.get(2)),
                parseSampleValue(bucket.get(3))));
      }
    }
    return new Histogram(
        parseSampleValue(histogram.get("count")), parseSampleValue(histogram.get("sum")), buckets);
  }

  private static Metric parseMetric(@Nullable Object metric) {
    String name = null;
    Labels.Builder builder = Labels.builder();
    Map<String, String> reservedLabels = new LinkedHashMap<>();
    Set<String> acceptedNormalizedNames = new HashSet<>();
    for (Map.Entry<String, Object> label : asMap(metric, "metric").entrySet()) {
      String key = label.getKey();
      if ("__name__".equals(key)) {
        name = (String) label.getValue();
      } else if (representableInLabels(key, acceptedNormalizedNames)) {
        builder.label(key, (String) label.getValue());
      } else {
        // Names that Labels cannot represent can still legitimately appear in a result:
        // reserved names like label_replace(up, "__tmp", ...) or "._x", and names whose
        // dot-to-underscore normalization collides with an already-accepted name ("a.b" next
        // to "a_b", possible with Prometheus 3.x UTF-8 label names). Rather than failing the
        // whole response they are carried separately on the Metric.
        reservedLabels.put(key, (String) label.getValue());
      }
    }
    return new Metric(name, builder.build(), reservedLabels);
  }

  /**
   * Whether {@link Labels} can accept this name given the names accepted so far: it must pass
   * {@link PrometheusNaming#isValidLabelName}, and its normalized (dot-to-underscore) form — the
   * form {@code Labels} dedupes by — must not collide with an accepted name. Accepted names are
   * added to {@code acceptedNormalizedNames}.
   */
  private static boolean representableInLabels(String name, Set<String> acceptedNormalizedNames) {
    return PrometheusNaming.isValidLabelName(name)
        && acceptedNormalizedNames.add(PrometheusNaming.prometheusName(name));
  }

  /** Parses a sample value string, including {@code "+Inf"}, {@code "-Inf"}, and {@code "NaN"}. */
  static double parseSampleValue(@Nullable Object raw) {
    if (!(raw instanceof String)) {
      throw new IllegalArgumentException("expected a sample value string");
    }
    String value = (String) raw;
    if ("+Inf".equals(value)) {
      return Double.POSITIVE_INFINITY;
    }
    if ("-Inf".equals(value)) {
      return Double.NEGATIVE_INFINITY;
    }
    if ("NaN".equals(value)) {
      return Double.NaN;
    }
    return Double.parseDouble(value);
  }

  private static long toEpochMillis(@Nullable Object jsonSeconds) {
    if (!(jsonSeconds instanceof Double)) {
      throw new IllegalArgumentException("expected a numeric timestamp");
    }
    return Math.round(((Double) jsonSeconds) * 1000.0);
  }

  private static List<String> stringList(@Nullable Object raw) {
    List<String> result = new ArrayList<>();
    if (raw instanceof List) {
      for (Object entry : (List<?>) raw) {
        result.add((String) entry);
      }
    }
    return result;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> asMap(@Nullable Object value, String what) {
    if (!(value instanceof Map)) {
      throw new IllegalArgumentException("expected JSON object for " + what);
    }
    return (Map<String, Object>) value;
  }

  /**
   * A list value that may legitimately be {@code null} on the wire: Go backends marshal a nil slice
   * as {@code null} rather than {@code []} (e.g. Thanos's {@code "alerts": null}).
   */
  private static List<Object> listOrEmpty(@Nullable Object value) {
    if (value == null) {
      return Collections.emptyList();
    }
    return asList(value, "list");
  }

  private static List<Object> asList(@Nullable Object value, String what) {
    if (!(value instanceof List)) {
      throw new IllegalArgumentException("expected JSON array for " + what);
    }
    @SuppressWarnings("unchecked")
    List<Object> list = (List<Object>) value;
    return list;
  }
}
