package io.prometheus.metrics.apiclient.internal;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import io.prometheus.metrics.apiclient.model.TargetsResult;
import io.prometheus.metrics.apiclient.model.TsdbStatus;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Parses introspection/status responses recorded from API-compatible backends (VictoriaMetrics
 * v1.147.0, Mimir, Thanos v0.36.1, Cortex v1.19.0), pinning down which endpoints each implements
 * and that the implemented ones parse. Endpoints a backend does not implement answer 404/400 with a
 * non-envelope body, which the client surfaces as a {@code bad_response} PrometheusApiException —
 * that behavior is covered by the wire-level tests.
 */
class BackendCompatMatrixTest {

  @Test
  void rulesAndAlertsParseOnBackendsThatImplementThem() throws Exception {
    // VictoriaMetrics, Mimir, and Thanos implement /api/v1/rules and /api/v1/alerts
    // (empty on a fresh stand); Cortex (v1.19) answers 404 unless the ruler is routed.
    for (String backend : new String[] {"victoriametrics", "mimir", "thanos"}) {
      assertThat(ResponseParser.parseRulesResponse(200, fixture(backend, "rules_compat")))
          .isEmpty();
      assertThat(ResponseParser.parseAlertsResponse(200, fixture(backend, "alerts_compat")))
          .isEmpty();
    }
  }

  @Test
  void mimirSuccessEnvelopeWithEmptyErrorFieldsParses() throws Exception {
    // Mimir includes "errorType":"" and "error":"" in success envelopes; the parser must
    // key off the status field only.
    assertThat(ResponseParser.parseRulesResponse(200, fixture("mimir", "rules_compat"))).isEmpty();
  }

  @Test
  void buildInfoParsesAcrossBackends() throws Exception {
    for (String backend : new String[] {"victoriametrics", "mimir", "thanos"}) {
      assertThat(
              ResponseParser.parseBuildInfoResponse(
                      200, fixture(backend, "status_buildinfo_compat"))
                  .getVersion())
          .isNotNull();
    }
  }

  @Test
  void victoriaMetricsTargetsParse() throws Exception {
    TargetsResult targets =
        ResponseParser.parseTargetsResponse(200, fixture("victoriametrics", "targets_compat"));
    assertThat(targets.getActive()).isNotEmpty();
    assertThat(targets.getActive().get(0).getDiscoveredLabels()).containsKey("__address__");
  }

  @Test
  void thanosTargetsParse() throws Exception {
    TargetsResult targets =
        ResponseParser.parseTargetsResponse(200, fixture("thanos", "targets_compat"));
    assertThat(targets.getActive()).isNotEmpty();
  }

  @Test
  void victoriaMetricsTsdbShapeIsToleratedWithoutHeadStats() throws Exception {
    // Compatibility difference: VictoriaMetrics reports totalSeries/totalLabelValuePairs at the
    // top level instead of Prometheus's headStats block. Head stats read as zero; the
    // cardinality lists still parse (extra per-entry fields are ignored).
    TsdbStatus status =
        ResponseParser.parseTsdbStatusResponse(
            200, fixture("victoriametrics", "status_tsdb_compat"));
    assertThat(status.getNumSeries()).isEqualTo(0L);
    assertThat(status.getSeriesCountByMetricName()).isNotEmpty();
  }

  @Test
  void thanosFlagsAndRuntimeInfoParse() throws Exception {
    Map<String, String> flags =
        ResponseParser.parseFlagsResponse(200, fixture("thanos", "status_flags_compat"));
    assertThat(flags).isNotEmpty();
    assertThat(
            ResponseParser.parseRuntimeInfoResponse(
                200, fixture("thanos", "status_runtimeinfo_compat")))
        .isNotNull();
  }

  @Test
  void mimirFormatQueryParses() throws Exception {
    assertThat(ResponseParser.parseStringDataResponse(200, fixture("mimir", "format_query_compat")))
        .isEqualTo("up + on () up");
  }

  @Test
  void emptyExemplarsParseAcrossBackends() throws Exception {
    for (String backend : new String[] {"victoriametrics", "mimir", "thanos"}) {
      assertThat(
              ResponseParser.parseExemplarsResponse(
                  200, fixture(backend, "query_exemplars_compat")))
          .isEmpty();
    }
  }

  private String fixture(String backend, String name) throws IOException {
    String path = "/fixtures/" + backend + "/" + name + ".json";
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
}
