package io.prometheus.metrics.apiclient.internal;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.prometheus.metrics.apiclient.PrometheusApiException;
import io.prometheus.metrics.apiclient.model.Histogram;
import io.prometheus.metrics.apiclient.model.HistogramBucket;
import io.prometheus.metrics.apiclient.model.ListResult;
import io.prometheus.metrics.apiclient.model.MatrixResult;
import io.prometheus.metrics.apiclient.model.Metadata;
import io.prometheus.metrics.apiclient.model.Metric;
import io.prometheus.metrics.apiclient.model.QueryResult;
import io.prometheus.metrics.apiclient.model.ResultType;
import io.prometheus.metrics.apiclient.model.Sample;
import io.prometheus.metrics.apiclient.model.SamplePair;
import io.prometheus.metrics.apiclient.model.SampleStream;
import io.prometheus.metrics.apiclient.model.ScalarResult;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Parses response fixtures recorded from real backends: Prometheus 3.13.1, VictoriaMetrics
 * v1.147.0, Mimir (2026-07), and Thanos v0.36.1.
 */
class ResponseParserTest {

  @ParameterizedTest
  @ValueSource(strings = {"prometheus", "victoriametrics", "mimir", "thanos", "cortex"})
  void parsesVectorFromEveryBackend(String backend) throws Exception {
    QueryResult result = ResponseParser.parseQueryResponse(200, fixture(backend, "query_vector"));
    assertThat(result.getResultType()).isEqualTo(ResultType.VECTOR);
    assertThat(result.asVector().getSamples()).isNotEmpty();
    Sample first = result.asVector().getSamples().get(0);
    assertThat(first.getMetric().getLabels().get("job")).isNotEmpty();
    assertThat(first.getMetric().getName()).isEqualTo("up");
    assertThat(first.getValue()).isEqualTo(1.0);
    assertThat(first.getTimestampMillis()).isGreaterThan(1_500_000_000_000L);
  }

  @ParameterizedTest
  @ValueSource(strings = {"prometheus", "victoriametrics", "mimir", "thanos", "cortex"})
  void parsesMatrixFromEveryBackend(String backend) throws Exception {
    QueryResult result =
        ResponseParser.parseQueryResponse(200, fixture(backend, "query_range_matrix"));
    assertThat(result.getResultType()).isEqualTo(ResultType.MATRIX);
    MatrixResult matrix = result.asMatrix();
    assertThat(matrix.getSeries()).isNotEmpty();
    SampleStream firstSeries = matrix.getSeries().get(0);
    assertThat(firstSeries.getValues()).isNotEmpty();
    assertThat(firstSeries.getValues().get(0).getTimestampMillis())
        .isGreaterThan(1_500_000_000_000L);
  }

  @ParameterizedTest
  @ValueSource(strings = {"prometheus", "mimir", "thanos", "cortex"})
  void parsesScalar(String backend) throws Exception {
    QueryResult result = ResponseParser.parseQueryResponse(200, fixture(backend, "query_scalar"));
    ScalarResult scalar = result.asScalar();
    assertThat(scalar.getValue()).isEqualTo(2.0);
  }

  @Test
  void victoriaMetricsReturnsScalarQueriesAsVector() throws Exception {
    // Compatibility difference: VictoriaMetrics evaluates "1+1" to a single-sample vector
    // where Prometheus, Mimir, and Thanos return a scalar.
    QueryResult result =
        ResponseParser.parseQueryResponse(200, fixture("victoriametrics", "query_scalar"));
    assertThat(result.getResultType()).isEqualTo(ResultType.VECTOR);
  }

  @ParameterizedTest
  @ValueSource(strings = {"prometheus", "mimir", "thanos", "cortex"})
  void parsesString(String backend) throws Exception {
    QueryResult result = ResponseParser.parseQueryResponse(200, fixture(backend, "query_string"));
    assertThat(result.asString().getValue()).isEqualTo("hello");
  }

  @Test
  void wrongCastThrowsIllegalState() throws Exception {
    QueryResult result =
        ResponseParser.parseQueryResponse(200, fixture("prometheus", "query_vector"));
    assertThatThrownBy(result::asMatrix)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("VECTOR");
  }

  @Test
  void prometheusErrorEnvelope() {
    assertThatThrownBy(
            () -> ResponseParser.parseQueryResponse(400, fixture("prometheus", "error_parse")))
        .isInstanceOf(PrometheusApiException.class)
        .satisfies(
            e -> {
              PrometheusApiException api = (PrometheusApiException) e;
              assertThat(api.getHttpStatus()).isEqualTo(400);
              assertThat(api.getErrorType()).isEqualTo("bad_data");
              assertThat(api.getMessage()).contains("parse error");
            });
  }

  @Test
  void victoriaMetricsErrorEnvelope() {
    // Compatibility difference: VictoriaMetrics responds 422 with errorType "422"
    // where Prometheus responds 400 with errorType "bad_data".
    assertThatThrownBy(
            () -> ResponseParser.parseQueryResponse(422, fixture("victoriametrics", "error_parse")))
        .isInstanceOf(PrometheusApiException.class)
        .satisfies(
            e -> {
              PrometheusApiException api = (PrometheusApiException) e;
              assertThat(api.getHttpStatus()).isEqualTo(422);
              assertThat(api.getErrorType()).isEqualTo("422");
            });
  }

  @ParameterizedTest
  @ValueSource(strings = {"prometheus", "victoriametrics", "mimir", "thanos", "cortex"})
  void parsesSeriesFromEveryBackend(String backend) throws Exception {
    ListResult<Metric> series = ResponseParser.parseSeriesResponse(200, fixture(backend, "series"));
    assertThat(series.getValues()).isNotEmpty();
    assertThat(series.getValues().get(0).getName()).isEqualTo("up");
    assertThat(series.getValues().get(0).getLabels().get("job")).isNotEmpty();
    assertThat(series.getWarnings()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"prometheus", "victoriametrics", "mimir", "thanos", "cortex"})
  void parsesLabelNamesFromEveryBackend(String backend) throws Exception {
    ListResult<String> labels =
        ResponseParser.parseStringListResponse(200, fixture(backend, "labels"));
    assertThat(labels).contains("__name__", "job", "instance");
  }

  @ParameterizedTest
  @ValueSource(strings = {"prometheus", "victoriametrics", "mimir", "thanos", "cortex"})
  void parsesLabelValuesFromEveryBackend(String backend) throws Exception {
    ListResult<String> values =
        ResponseParser.parseStringListResponse(200, fixture(backend, "label_values"));
    assertThat(values).contains("prometheus", "victoriametrics");
  }

  @Test
  void warningsSurfaceOnSeriesAndLabelResults() throws Exception {
    // Go returns Warnings on Series/LabelNames/LabelValues; the limit option makes
    // truncation warnings on these endpoints likely, so they must not be dropped.
    String seriesBody =
        "{\"status\":\"success\",\"data\":[{\"__name__\":\"up\"}],"
            + "\"warnings\":[\"results truncated due to limit\"],\"infos\":[\"info-1\"]}";
    ListResult<Metric> series = ResponseParser.parseSeriesResponse(200, seriesBody);
    assertThat(series.getWarnings()).containsExactly("results truncated due to limit");
    assertThat(series.getInfos()).containsExactly("info-1");
    assertThat(series.size()).isEqualTo(1);
    assertThat(series.isEmpty()).isFalse();
    assertThat(series.toString()).contains("up").contains("results truncated due to limit");

    String labelsBody = "{\"status\":\"success\",\"data\":[\"job\"],\"warnings\":[\"truncated\"]}";
    ListResult<String> labels = ResponseParser.parseStringListResponse(200, labelsBody);
    assertThat(labels.getValues()).containsExactly("job");
    assertThat(labels.getWarnings()).containsExactly("truncated");
  }

  @ParameterizedTest
  @ValueSource(strings = {"prometheus", "victoriametrics", "mimir", "thanos", "cortex"})
  void parsesMetadataFromEveryBackend(String backend) throws Exception {
    Map<String, List<Metadata>> metadata =
        ResponseParser.parseMetadataResponse(200, fixture(backend, "metadata"));
    assertThat(metadata).isNotEmpty();
    List<Metadata> firstFamily = metadata.values().iterator().next();
    assertThat(firstFamily).isNotEmpty();
    assertThat(firstFamily.get(0).getType()).isNotEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"prometheus", "mimir", "thanos", "cortex"})
  void executionErrorsAreDistinguishableFromParseErrors(String backend) throws Exception {
    // Same backend, two error classes: parse errors are 400/bad_data, execution
    // errors are 422/execution. errorType is the discriminator, not the HTTP status.
    PrometheusApiException parse = parseFailure(400, fixture(backend, "error_parse"));
    PrometheusApiException execution = parseFailure(422, fixture(backend, "error_execution"));
    assertThat(parse.getErrorType()).isEqualTo("bad_data");
    assertThat(execution.getErrorType()).isEqualTo("execution");
    assertThat(parse.getErrorType()).isNotEqualTo(execution.getErrorType());
  }

  @Test
  void victoriaMetricsErrorTypesAreNotDistinguishable() throws Exception {
    // Compatibility difference: VictoriaMetrics reports errorType "422" for both
    // classes — callers can only rely on errorType with Prometheus-native backends.
    PrometheusApiException parse = parseFailure(422, fixture("victoriametrics", "error_parse"));
    PrometheusApiException execution =
        parseFailure(422, fixture("victoriametrics", "error_execution"));
    assertThat(parse.getErrorType()).isEqualTo("422");
    assertThat(execution.getErrorType()).isEqualTo("422");
  }

  private PrometheusApiException parseFailure(int status, String body) {
    try {
      ResponseParser.parseQueryResponse(status, body);
    } catch (PrometheusApiException e) {
      return e;
    }
    throw new AssertionError("expected PrometheusApiException");
  }

  @Test
  void parsesNativeHistogramVector() throws Exception {
    QueryResult result =
        ResponseParser.parseQueryResponse(200, fixture("prometheus", "query_native_histogram"));
    Sample sample = result.asVector().getSamples().get(0);
    assertThat(sample.isHistogram()).isTrue();
    assertThat(sample.getValue()).isNaN();
    Histogram histogram = sample.getHistogram();
    assertThat(histogram).isNotNull();
    assertThat(histogram.getCount()).isEqualTo(24.0);
    assertThat(histogram.getSum()).isEqualTo(100.3);
    assertThat(histogram.getBuckets()).hasSize(2);
    HistogramBucket bucket = histogram.getBuckets().get(0);
    assertThat(bucket.getBoundaries()).isEqualTo(1);
    assertThat(bucket.getLowerBound()).isEqualTo(0.5);
    assertThat(bucket.getUpperBound()).isEqualTo(1.0);
    assertThat(bucket.getCount()).isEqualTo(2.0);
    assertThat(histogram.toString()).contains("count");
    assertThat(bucket.toString()).contains("0.5");
    assertThat(sample.toString()).contains("count");
  }

  @Test
  void floatSampleIsNotHistogram() throws Exception {
    QueryResult result =
        ResponseParser.parseQueryResponse(200, fixture("prometheus", "query_vector"));
    Sample sample = result.asVector().getSamples().get(0);
    assertThat(sample.isHistogram()).isFalse();
    assertThat(sample.getHistogram()).isNull();
  }

  @Test
  void reservedLabelsFromLabelReplaceAreCarriedSeparately() throws Exception {
    // label_replace(up, "__tmp", ...) legally produces a double-underscore label, which the
    // Labels type rejects — it must not break parsing, and must not be silently dropped.
    String body =
        "{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":"
            + "[{\"metric\":{\"__name__\":\"up\",\"__tmp\":\"x\",\"job\":\"api\"},"
            + "\"value\":[1784144612.388,\"1\"]}]}}";
    Sample sample = ResponseParser.parseQueryResponse(200, body).asVector().getSamples().get(0);
    assertThat(sample.getMetric().getName()).isEqualTo("up");
    assertThat(sample.getMetric().getLabels().get("job")).isEqualTo("api");
    assertThat(sample.getMetric().getReservedLabels()).containsEntry("__tmp", "x");
  }

  @Test
  void labelNamesRejectedByLabelsAreCarriedAsReserved() throws Exception {
    // label_replace(up, "._x", ...) is legal in Prometheus 3.x (UTF-8 label names), but the
    // Labels type rejects "._"-prefixed names — the response must still parse.
    String body =
        "{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":"
            + "[{\"metric\":{\"__name__\":\"up\",\"._x\":\"v\",\"job\":\"api\"},"
            + "\"value\":[1784144612.388,\"1\"]}]}}";
    Sample sample = ResponseParser.parseQueryResponse(200, body).asVector().getSamples().get(0);
    assertThat(sample.getMetric().getLabels().get("job")).isEqualTo("api");
    assertThat(sample.getMetric().getReservedLabels()).containsEntry("._x", "v");
  }

  @Test
  void labelNamesCollidingAfterNormalizationAreCarriedAsReserved() throws Exception {
    // Prometheus 3.x can return "a.b" and "a_b" side by side; Labels normalizes dots to
    // underscores and would throw "duplicate label name" — the second name is carried as a
    // reserved/raw label instead of failing the whole response.
    String body =
        "{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":"
            + "[{\"metric\":{\"__name__\":\"up\",\"a.b\":\"1\",\"a_b\":\"2\"},"
            + "\"value\":[1784144612.388,\"1\"]}]}}";
    Sample sample = ResponseParser.parseQueryResponse(200, body).asVector().getSamples().get(0);
    assertThat(sample.getMetric().getLabels().get("a.b")).isEqualTo("1");
    assertThat(sample.getMetric().getReservedLabels()).containsEntry("a_b", "2");
  }

  @Test
  void matrixMergesFloatAndHistogramSamplesByTimestamp() throws Exception {
    // A series migrating to native histograms mid-range has both "values" and "histograms";
    // SampleStream promises timestamp order, so the two sorted arrays are merged (on a
    // timestamp tie the float sample comes first).
    String body =
        "{\"status\":\"success\",\"data\":{\"resultType\":\"matrix\",\"result\":"
            + "[{\"metric\":{\"__name__\":\"m\"},"
            + "\"values\":[[1,\"1\"],[3,\"3\"]],"
            + "\"histograms\":[[2,{\"count\":\"1\",\"sum\":\"2\"}],"
            + "[3,{\"count\":\"4\",\"sum\":\"5\"}]]}]}}";
    SampleStream stream =
        ResponseParser.parseQueryResponse(200, body).asMatrix().getSeries().get(0);
    assertThat(stream.getValues())
        .extracting(SamplePair::getTimestampMillis)
        .containsExactly(1000L, 2000L, 3000L, 3000L);
    assertThat(stream.getValues())
        .extracting(SamplePair::isHistogram)
        .containsExactly(false, true, false, true);
    assertThat(stream.getValues().get(2).getValue()).isEqualTo(3.0);
    Histogram last = stream.getValues().get(3).getHistogram();
    assertThat(last).isNotNull();
    assertThat(last.getCount()).isEqualTo(4.0);
  }

  @Test
  void checkAdminSuccessThrowsOnErrorStatusEvenWithSuccessBody() {
    // A proxy or confused backend can pair an error status with a success envelope; the
    // status is authoritative and must not pass silently.
    assertThatThrownBy(() -> ResponseParser.checkAdminSuccess(503, "{\"status\":\"success\"}"))
        .isInstanceOf(PrometheusApiException.class)
        .satisfies(
            e -> {
              PrometheusApiException api = (PrometheusApiException) e;
              assertThat(api.getHttpStatus()).isEqualTo(503);
              assertThat(api.getErrorType()).isEqualTo("bad_response");
            });
  }

  @Test
  void checkAdminSuccessAcceptsSuccessAndRaisesErrorEnvelopes() throws Exception {
    ResponseParser.checkAdminSuccess(204, "");
    ResponseParser.checkAdminSuccess(200, "{\"status\":\"success\"}");
    assertThatThrownBy(
            () ->
                ResponseParser.checkAdminSuccess(
                    422, "{\"status\":\"error\",\"errorType\":\"unavailable\",\"error\":\"x\"}"))
        .isInstanceOf(PrometheusApiException.class)
        .satisfies(
            e -> assertThat(((PrometheusApiException) e).getErrorType()).isEqualTo("unavailable"));
  }

  @Test
  void errorTypeOfIsBestEffortAndNeverThrows() {
    assertThat(
            ResponseParser.errorTypeOf(
                "{\"status\":\"error\",\"errorType\":\"timeout\",\"error\":\"query timed out\"}"))
        .isEqualTo("timeout");
    assertThat(ResponseParser.errorTypeOf("{\"status\":\"success\",\"data\":[]}")).isNull();
    assertThat(ResponseParser.errorTypeOf("<html>Bad Gateway</html>")).isNull();
    assertThat(ResponseParser.errorTypeOf("[]")).isNull();
    assertThat(ResponseParser.errorTypeOf("")).isNull();
  }

  @Test
  void parsesSpecialSampleValues() {
    assertThat(ResponseParser.parseSampleValue("+Inf")).isEqualTo(Double.POSITIVE_INFINITY);
    assertThat(ResponseParser.parseSampleValue("-Inf")).isEqualTo(Double.NEGATIVE_INFINITY);
    assertThat(ResponseParser.parseSampleValue("NaN")).isNaN();
    assertThat(ResponseParser.parseSampleValue("1.5")).isEqualTo(1.5);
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
