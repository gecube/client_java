package io.prometheus.metrics.apiclient.internal;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import io.prometheus.metrics.apiclient.model.Alert;
import io.prometheus.metrics.apiclient.model.AlertManagers;
import io.prometheus.metrics.apiclient.model.BuildInfo;
import io.prometheus.metrics.apiclient.model.Exemplar;
import io.prometheus.metrics.apiclient.model.ExemplarSeries;
import io.prometheus.metrics.apiclient.model.ListResult;
import io.prometheus.metrics.apiclient.model.NameValue;
import io.prometheus.metrics.apiclient.model.Rule;
import io.prometheus.metrics.apiclient.model.RuleGroup;
import io.prometheus.metrics.apiclient.model.RuntimeInfo;
import io.prometheus.metrics.apiclient.model.Target;
import io.prometheus.metrics.apiclient.model.TargetMetadata;
import io.prometheus.metrics.apiclient.model.TargetsResult;
import io.prometheus.metrics.apiclient.model.TsdbStatus;
import io.prometheus.metrics.apiclient.model.WalReplayStatus;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Parses recorded fixtures for the introspection, status, and exemplar endpoints. */
class IntrospectionResponseTest {

  @Test
  void parsesBuildInfo() throws Exception {
    BuildInfo info = ResponseParser.parseBuildInfoResponse(200, fixture("status_buildinfo"));
    assertThat(info.getVersion()).isEqualTo("3.13.1");
    assertThat(info.getGoVersion()).startsWith("go1.");
    assertThat(info.getRevision()).isNotEmpty();
    assertThat(info.getBranch()).isNotEmpty();
    assertThat(info.getBuildUser()).isNotEmpty();
    assertThat(info.getBuildDate()).isNotEmpty();
    assertThat(info.toString()).contains("3.13.1");
    // equals/hashCode contract.
    BuildInfo same = ResponseParser.parseBuildInfoResponse(200, fixture("status_buildinfo"));
    assertThat(info).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(info).isNotEqualTo(new BuildInfo("x", "x", "x", "x", "x", "x"));
    assertThat(info).isNotEqualTo("not a build info");
  }

  @Test
  void parsesFlags() throws Exception {
    Map<String, String> flags = ResponseParser.parseFlagsResponse(200, fixture("status_flags"));
    assertThat(flags).isNotEmpty();
    assertThat(flags).containsKey("agent");
    assertThat(flags.values()).allMatch(v -> v != null);
  }

  @Test
  void parsesConfigYaml() throws Exception {
    String yaml = ResponseParser.parseConfigResponse(200, fixture("status_config"));
    assertThat(yaml).contains("global:").contains("scrape_interval");
  }

  @Test
  void parsesFormatQuery() throws Exception {
    String formatted = ResponseParser.parseStringDataResponse(200, fixture("format_query"));
    assertThat(formatted).isEqualTo("up + on () up");
  }

  @Test
  void parsesTargets() throws Exception {
    TargetsResult result = ResponseParser.parseTargetsResponse(200, fixture("targets"));
    assertThat(result.getActive()).isNotEmpty();
    Target target = result.getActive().get(0);
    assertThat(target.getHealth()).isEqualTo("up");
    assertThat(target.getScrapeUrl()).startsWith("http");
    assertThat(target.getLabels().get("job")).isNotEmpty();
    assertThat(target.getDiscoveredLabels()).containsKey("__address__");
    assertThat(target.getLastError()).isEqualTo("");
    assertThat(target.getScrapePool()).isNotEmpty();
    assertThat(target.getLastScrape()).isNotEmpty();
    assertThat(target.toString()).contains("health");
    assertThat(result.toString()).contains("active");
  }

  @Test
  void parsesTargetsMetadata() throws Exception {
    List<TargetMetadata> metadata =
        ResponseParser.parseTargetsMetadataResponse(200, fixture("targets_metadata"));
    assertThat(metadata).isNotEmpty();
    TargetMetadata entry = metadata.get(0);
    assertThat(entry.getMetric()).isNotEmpty();
    assertThat(entry.getTarget().get("job")).isEqualTo("prometheus");
    assertThat(entry.getMetadata().getType()).isNotEmpty();
    assertThat(entry.toString()).contains(entry.getMetric());
  }

  @Test
  void parsesAlertManagersEvenWhenEmpty() throws Exception {
    AlertManagers managers =
        ResponseParser.parseAlertManagersResponse(200, fixture("alertmanagers"));
    assertThat(managers.getActive()).isEmpty();
    assertThat(managers.getDropped()).isEmpty();
    assertThat(managers.toString()).contains("active");
  }

  @Test
  void parsesEmptyRulesAndAlertsFromStand() throws Exception {
    assertThat(ResponseParser.parseRulesResponse(200, fixture("rules"))).isEmpty();
    assertThat(ResponseParser.parseAlertsResponse(200, fixture("alerts"))).isEmpty();
    assertThat(ResponseParser.parseExemplarsResponse(200, fixture("query_exemplars"))).isEmpty();
  }

  @Test
  void parsesPopulatedRules() throws Exception {
    // Recorded from a live Prometheus 3.13.1 running a recording rule and a firing alert.
    List<RuleGroup> groups = ResponseParser.parseRulesResponse(200, fixture("rules_populated"));
    assertThat(groups).hasSize(1);
    RuleGroup group = groups.get(0);
    assertThat(group.getName()).isEqualTo("example");
    assertThat(group.getFile()).isNotEmpty();
    assertThat(group.getInterval()).isEqualTo(2.0);
    assertThat(group.getRules()).hasSize(2);
    assertThat(group.toString()).contains("example");

    Rule recording = group.getRules().get(0);
    assertThat(recording.getType()).isEqualTo(Rule.Type.RECORDING);
    assertThat(recording.getName()).isEqualTo("job:up:sum");
    assertThat(recording.getHealth()).isEqualTo("ok");
    assertThat(recording.getLabels().get("team")).isEqualTo("infra");
    assertThat(recording.getDuration()).isEqualTo(0.0);
    assertThat(recording.getAlerts()).isEmpty();

    Rule alerting = group.getRules().get(1);
    assertThat(alerting.getType()).isEqualTo(Rule.Type.ALERTING);
    assertThat(alerting.getName()).isEqualTo("AlwaysFiring");
    assertThat(alerting.getQuery()).contains(">");
    assertThat(alerting.getHealth()).isEqualTo("ok");
    assertThat(alerting.getLabels().get("severity")).isEqualTo("page");
    assertThat(alerting.getAnnotations().get("summary")).isNotEmpty();
    assertThat(alerting.getAlerts()).hasSize(1);
    assertThat(alerting.getAlerts().get(0).getState()).isEqualTo("firing");
    assertThat(alerting.toString()).contains("ALERTING");
  }

  @Test
  void parsesPopulatedAlerts() throws Exception {
    // Recorded from a live Prometheus 3.13.1 with a firing alert.
    List<Alert> alerts = ResponseParser.parseAlertsResponse(200, fixture("alerts_populated"));
    assertThat(alerts).hasSize(1);
    Alert alert = alerts.get(0);
    assertThat(alert.getLabels().get("alertname")).isEqualTo("AlwaysFiring");
    assertThat(alert.getAnnotations().get("summary")).isNotEmpty();
    assertThat(alert.getState()).isEqualTo("firing");
    assertThat(alert.getActiveAt()).isNotEmpty();
    assertThat(alert.getValue()).isEqualTo("1e+00");
    assertThat(alert.toString()).contains("firing");
  }

  @Test
  void parsesWalReplay() throws Exception {
    WalReplayStatus status =
        ResponseParser.parseWalReplayResponse(200, fixture("status_walreplay"));
    assertThat(status.getMin()).isEqualTo(0L);
    assertThat(status.getMax()).isEqualTo(0L);
    assertThat(status.getCurrent()).isEqualTo(0L);
    assertThat(status.toString()).contains("current");
  }

  @Test
  void parsesRuntimeInfo() throws Exception {
    RuntimeInfo info = ResponseParser.parseRuntimeInfoResponse(200, fixture("status_runtimeinfo"));
    assertThat(info.getStartTime()).isNotEmpty();
    assertThat(info.getCwd()).isNotEmpty();
    assertThat(info.isReloadConfigSuccess()).isTrue();
    assertThat(info.getLastConfigTime()).isNotEmpty();
    assertThat(info.getGoroutineCount()).isGreaterThan(0);
    assertThat(info.getGomaxProcs()).isGreaterThan(0);
    assertThat(info.getCorruptionCount()).isGreaterThanOrEqualTo(0);
    assertThat(info.getStorageRetention()).isNotEmpty();
    assertThat(info.toString()).contains("startTime");
  }

  @Test
  void parsesTsdbStatus() throws Exception {
    TsdbStatus status = ResponseParser.parseTsdbStatusResponse(200, fixture("status_tsdb"));
    assertThat(status.getNumSeries()).isGreaterThan(0);
    assertThat(status.getNumLabelPairs()).isGreaterThan(0);
    assertThat(status.getChunkCount()).isGreaterThan(0);
    assertThat(status.getMinTime()).isGreaterThan(0);
    assertThat(status.getMaxTime()).isGreaterThan(0);
    assertThat(status.getSeriesCountByMetricName()).isNotEmpty();
    NameValue top = status.getSeriesCountByMetricName().get(0);
    assertThat(top.getName()).isNotEmpty();
    assertThat(top.getValue()).isGreaterThan(0);
    assertThat(top.toString()).contains("=");
    assertThat(status.getLabelValueCountByLabelName()).isNotNull();
    assertThat(status.getMemoryInBytesByLabelName()).isNotNull();
    assertThat(status.getSeriesCountByLabelValuePair()).isNotNull();
    assertThat(status.toString()).contains("numSeries");
  }

  @Test
  void parsesSnapshotName() throws Exception {
    String name =
        ResponseParser.parseSnapshotResponse(
            200, "{\"status\":\"success\",\"data\":{\"name\":\"20260717-abc\"}}");
    assertThat(name).isEqualTo("20260717-abc");
  }

  @Test
  void warningsSurfaceOnListShapedEndpoints() throws Exception {
    // These endpoints used to return plain lists and drop the envelope's warnings/infos.
    String annotations = "\"warnings\":[\"w\"],\"infos\":[\"i\"]";

    ListResult<ExemplarSeries> exemplars =
        ResponseParser.parseExemplarsResponse(
            200, "{\"status\":\"success\",\"data\":[]," + annotations + "}");
    assertThat(exemplars.getWarnings()).containsExactly("w");
    assertThat(exemplars.getInfos()).containsExactly("i");

    ListResult<RuleGroup> rules =
        ResponseParser.parseRulesResponse(
            200, "{\"status\":\"success\",\"data\":{\"groups\":[]}," + annotations + "}");
    assertThat(rules.getWarnings()).containsExactly("w");
    assertThat(rules.getInfos()).containsExactly("i");

    ListResult<Alert> alerts =
        ResponseParser.parseAlertsResponse(
            200, "{\"status\":\"success\",\"data\":{\"alerts\":[]}," + annotations + "}");
    assertThat(alerts.getWarnings()).containsExactly("w");
    assertThat(alerts.getInfos()).containsExactly("i");

    ListResult<TargetMetadata> targetsMetadata =
        ResponseParser.parseTargetsMetadataResponse(
            200, "{\"status\":\"success\",\"data\":[]," + annotations + "}");
    assertThat(targetsMetadata.getWarnings()).containsExactly("w");
    assertThat(targetsMetadata.getInfos()).containsExactly("i");
  }

  @Test
  void labelsThatTheLabelsTypeCannotRepresentAreSkippedNotFatal() throws Exception {
    // Alert/rule/exemplar label maps land in the Labels type, which rejects reserved names
    // like "__foo". Skipping the one weird label preserves the rest of the response instead
    // of failing the whole call.
    String body =
        "{\"status\":\"success\",\"data\":{\"alerts\":[{\"labels\":"
            + "{\"__foo\":\"x\",\"alertname\":\"A\"},\"annotations\":{},"
            + "\"state\":\"firing\",\"value\":\"1\"}]}}";
    ListResult<Alert> alerts = ResponseParser.parseAlertsResponse(200, body);
    assertThat(alerts).hasSize(1);
    assertThat(alerts.get(0).getLabels().get("alertname")).isEqualTo("A");
    assertThat(alerts.get(0).getLabels().size()).isEqualTo(1);
  }

  @Test
  void parsesPopulatedExemplars() throws Exception {
    List<ExemplarSeries> series =
        ResponseParser.parseExemplarsResponse(200, fixture("query_exemplars_populated"));
    assertThat(series).hasSize(1);
    ExemplarSeries s = series.get(0);
    assertThat(s.getSeries().getName()).isEqualTo("request_duration_seconds_bucket");
    assertThat(s.getExemplars()).hasSize(1);
    Exemplar exemplar = s.getExemplars().get(0);
    assertThat(exemplar.getLabels().get("trace_id")).isEqualTo("abc123");
    assertThat(exemplar.getValue()).isEqualTo(0.42);
    assertThat(exemplar.getTimestampMillis()).isEqualTo(1784316000123L);
    assertThat(exemplar.toString()).contains("trace_id");
    assertThat(s.toString()).contains("exemplars");
  }

  private String fixture(String name) throws IOException {
    String path = "/fixtures/prometheus/" + name + ".json";
    InputStream stream = getClass().getResourceAsStream(path);
    assertThat(stream).as("fixture " + path).isNotNull();
    try {
      ByteArrayOutputStream buffer = new ByteArrayOutputStream();
      byte[] chunk = new byte[8192];
      int read;
      while ((read = stream.read(chunk)) > 0) {
        buffer.write(chunk, 0, read);
      }
      return new String(buffer.toByteArray(), UTF_8);
    } finally {
      stream.close();
    }
  }

  @Test
  void ruleStateAndEvaluationFieldsAreParsed() throws Exception {
    ListResult<RuleGroup> groups =
        ResponseParser.parseRulesResponse(200, fixture("rules_populated"));
    Rule alerting = null;
    for (RuleGroup group : groups) {
      for (Rule rule : group.getRules()) {
        if (rule.getType() == Rule.Type.ALERTING) {
          alerting = rule;
        }
      }
    }
    assertThat(alerting).isNotNull();
    assertThat(alerting.getState()).isNotEmpty(); // "firing" in the recorded fixture
    assertThat(alerting.getLastEvaluation()).isNotEmpty();
    assertThat(alerting.getEvaluationTime()).isGreaterThanOrEqualTo(0.0);
    assertThat(alerting.getLastError()).isEmpty();
  }

  @Test
  void targetGlobalUrlAndScrapeDurationAreParsed() throws Exception {
    TargetsResult targets = ResponseParser.parseTargetsResponse(200, fixture("targets"));
    Target first = targets.getActive().get(0);
    assertThat(first.getGlobalUrl()).isNotEmpty();
    assertThat(first.getLastScrapeDuration()).isGreaterThan(0.0);
  }

  @Test
  void runtimeInfoGogcIsParsed() throws Exception {
    RuntimeInfo info = ResponseParser.parseRuntimeInfoResponse(200, fixture("status_runtimeinfo"));
    assertThat(info.getGogc()).isNotEmpty();
  }
}
