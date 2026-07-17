package io.prometheus.metrics.apiclient.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.prometheus.metrics.apiclient.QueryOptions;
import io.prometheus.metrics.apiclient.TimeRange;
import io.prometheus.metrics.model.snapshots.Labels;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;
import org.junit.jupiter.api.Test;

/** Contract tests for the value classes of the result model. */
class ModelTest {

  private static final Labels JOB_API = Labels.of("job", "api");
  private static final Labels JOB_DB = Labels.of("job", "db");

  @Test
  void listResultIsAnUnmodifiableList() {
    ListResult<String> result =
        new ListResult<>(
            Arrays.asList("a", "b"), Collections.singletonList("warn"), Collections.emptyList());

    assertThat(result).isInstanceOf(List.class).containsExactly("a", "b").hasSize(2);
    assertThat(result).isInstanceOf(RandomAccess.class); // wraps an ArrayList
    assertThat(result.get(1)).isEqualTo("b");
    // List-contract equality: warnings do not take part in it.
    assertThat(result).isEqualTo(Arrays.asList("a", "b"));
    assertThat(result.getValues()).containsExactly("a", "b");
    assertThat(result.getWarnings()).containsExactly("warn");
    assertThat(result.getInfos()).isEmpty();
    assertThat(result.toString()).contains("a").contains("warn");
    assertThatThrownBy(() -> result.add("c")).isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> result.remove("a")).isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void metricEqualityAndAccessors() {
    Metric a = new Metric("up", JOB_API);
    Metric same = new Metric("up", JOB_API);
    Metric otherName = new Metric("down", JOB_API);
    Metric otherLabels = new Metric("up", JOB_DB);
    Metric aggregated = new Metric(null, JOB_API);

    assertThat(a.getName()).isEqualTo("up");
    assertThat(a.getLabels().get("job")).isEqualTo("api");
    assertThat(aggregated.getName()).isNull();

    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(a).isNotEqualTo(otherName);
    assertThat(a).isNotEqualTo(otherLabels);
    assertThat(a).isNotEqualTo(aggregated);
    assertThat(a).isNotEqualTo("not a metric");
    assertThat(a).isNotEqualTo(null);
    assertThat(a.toString()).contains("up").contains("job");
    assertThat(aggregated.toString()).contains("job");
  }

  @Test
  void sampleEqualityAndAccessors() {
    Metric metric = new Metric("up", JOB_API);
    Sample a = new Sample(metric, 1.0, 1784144612388L);
    Sample same = new Sample(metric, 1.0, 1784144612388L);
    Sample otherValue = new Sample(metric, 2.0, 1784144612388L);
    Sample otherTs = new Sample(metric, 1.0, 1784144612000L);
    Sample otherMetric = new Sample(new Metric("down", JOB_API), 1.0, 1784144612388L);

    assertThat(a.getMetric()).isEqualTo(metric);
    assertThat(a.getValue()).isEqualTo(1.0);
    assertThat(a.getTimestampMillis()).isEqualTo(1784144612388L);

    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(a).isNotEqualTo(otherValue);
    assertThat(a).isNotEqualTo(otherTs);
    assertThat(a).isNotEqualTo(otherMetric);
    assertThat(a).isNotEqualTo("not a sample");
    assertThat(a.toString()).contains("up").contains("1.0");
  }

  @Test
  void samplePairEqualityAndAccessors() {
    SamplePair a = new SamplePair(1784144612388L, 1.5);
    SamplePair same = new SamplePair(1784144612388L, 1.5);
    SamplePair otherTs = new SamplePair(1784144612000L, 1.5);
    SamplePair otherValue = new SamplePair(1784144612388L, 2.5);

    assertThat(a.getTimestampMillis()).isEqualTo(1784144612388L);
    assertThat(a.getValue()).isEqualTo(1.5);

    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(a).isNotEqualTo(otherTs);
    assertThat(a).isNotEqualTo(otherValue);
    assertThat(a).isNotEqualTo("not a pair");
    assertThat(a.toString()).contains("1.5");
  }

  @Test
  void metadataEqualityAndAccessors() {
    Metadata a = new Metadata("counter", "help text", "bytes");
    Metadata same = new Metadata("counter", "help text", "bytes");
    Metadata otherType = new Metadata("gauge", "help text", "bytes");
    Metadata otherHelp = new Metadata("counter", "other", "bytes");
    Metadata otherUnit = new Metadata("counter", "help text", "seconds");

    assertThat(a.getType()).isEqualTo("counter");
    assertThat(a.getHelp()).isEqualTo("help text");
    assertThat(a.getUnit()).isEqualTo("bytes");

    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(a).isNotEqualTo(otherType);
    assertThat(a).isNotEqualTo(otherHelp);
    assertThat(a).isNotEqualTo(otherUnit);
    assertThat(a).isNotEqualTo("not metadata");
    assertThat(a.toString()).contains("counter").contains("bytes");
  }

  @Test
  void sampleStreamAccessors() {
    SamplePair pair = new SamplePair(1784144612000L, 1.0);
    SampleStream stream =
        new SampleStream(new Metric("up", JOB_API), Collections.singletonList(pair));
    assertThat(stream.getMetric().getName()).isEqualTo("up");
    assertThat(stream.getValues()).containsExactly(pair);
    assertThat(stream.toString()).contains("up").contains("1 points");
  }

  @Test
  void sampleStreamEquality() {
    Metric metric = new Metric("up", JOB_API);
    List<SamplePair> values = Collections.singletonList(new SamplePair(1784144612000L, 1.0));
    SampleStream a = new SampleStream(metric, values);
    SampleStream same = new SampleStream(metric, values);

    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(a).isNotEqualTo(new SampleStream(new Metric("down", JOB_API), values));
    assertThat(a).isNotEqualTo(new SampleStream(metric, Collections.emptyList()));
    assertThat(a).isNotEqualTo("not a stream");
    assertThat(a).isNotEqualTo(null);
  }

  @Test
  void sampleStreamSplitsFloatAndHistogramViews() {
    SamplePair floatPair = new SamplePair(1000L, 1.0);
    SamplePair histogramPair =
        new SamplePair(
            2000L,
            new Histogram(
                5.0, 2.0, Collections.singletonList(new HistogramBucket(0, 1.0, 2.0, 5.0))));
    SampleStream stream =
        new SampleStream(new Metric("up", JOB_API), Arrays.asList(floatPair, histogramPair));
    assertThat(stream.getValues()).containsExactly(floatPair, histogramPair);
    assertThat(stream.getFloatValues()).containsExactly(floatPair);
    assertThat(stream.getHistograms()).containsExactly(histogramPair);
  }

  @Test
  void scalarAndStringAccessors() {
    ScalarResult scalar =
        new ScalarResult(1784144612000L, 42.0, Collections.emptyList(), Collections.emptyList());
    assertThat(scalar.getResultType()).isEqualTo(ResultType.SCALAR);
    assertThat(scalar.getTimestampMillis()).isEqualTo(1784144612000L);
    assertThat(scalar.getValue()).isEqualTo(42.0);

    StringResult string =
        new StringResult(1784144612000L, "hello", Collections.emptyList(), Collections.emptyList());
    assertThat(string.getResultType()).isEqualTo(ResultType.STRING);
    assertThat(string.getTimestampMillis()).isEqualTo(1784144612000L);
    assertThat(string.getValue()).isEqualTo("hello");
  }

  @Test
  void warningsAndInfosSurfaceOnResults() {
    VectorResult vector =
        new VectorResult(
            Collections.emptyList(),
            Arrays.asList("warn-1", "warn-2"),
            Collections.singletonList("info-1"));
    assertThat(vector.getWarnings()).containsExactly("warn-1", "warn-2");
    assertThat(vector.getInfos()).containsExactly("info-1");
    assertThat(vector.getSamples()).isEmpty();
    assertThat((Iterable<Sample>) vector).isEmpty(); // Iterable view
  }

  @Test
  void vectorAndMatrixAreIterable() {
    Sample sample = new Sample(new Metric("up", JOB_API), 1.0, 1784144612000L);
    VectorResult vector =
        new VectorResult(
            Collections.singletonList(sample), Collections.emptyList(), Collections.emptyList());
    assertThat((Iterable<Sample>) vector).containsExactly(sample);

    SampleStream stream =
        new SampleStream(
            new Metric("up", JOB_API),
            Collections.singletonList(new SamplePair(1784144612000L, 1.0)));
    MatrixResult matrix =
        new MatrixResult(
            Collections.singletonList(stream), Collections.emptyList(), Collections.emptyList());
    assertThat((Iterable<SampleStream>) matrix).containsExactly(stream);
    assertThat(matrix.getResultType()).isEqualTo(ResultType.MATRIX);
    assertThat(matrix.getSeries()).containsExactly(stream);
  }

  @Test
  void vectorAndMatrixEqualityIncludesWarningsAndInfos() {
    List<Sample> samples =
        Collections.singletonList(new Sample(new Metric("up", JOB_API), 1.0, 1784144612000L));
    List<String> none = Collections.emptyList();
    List<String> warn = Collections.singletonList("warn");

    VectorResult vector = new VectorResult(samples, none, none);
    assertThat(vector).isEqualTo(new VectorResult(samples, none, none));
    assertThat(vector).hasSameHashCodeAs(new VectorResult(samples, none, none));
    assertThat(vector).isNotEqualTo(new VectorResult(Collections.emptyList(), none, none));
    assertThat(vector).isNotEqualTo(new VectorResult(samples, warn, none));
    assertThat(vector).isNotEqualTo(new VectorResult(samples, none, warn));
    assertThat(vector).isNotEqualTo("not a vector");
    assertThat(vector).isNotEqualTo(null);
    assertThat(vector.toString()).contains("1 samples");

    List<SampleStream> series =
        Collections.singletonList(
            new SampleStream(
                new Metric("up", JOB_API),
                Collections.singletonList(new SamplePair(1784144612000L, 1.0))));
    MatrixResult matrix = new MatrixResult(series, none, none);
    assertThat(matrix).isEqualTo(new MatrixResult(series, none, none));
    assertThat(matrix).hasSameHashCodeAs(new MatrixResult(series, none, none));
    assertThat(matrix).isNotEqualTo(new MatrixResult(Collections.emptyList(), none, none));
    assertThat(matrix).isNotEqualTo(new MatrixResult(series, warn, none));
    assertThat(matrix).isNotEqualTo(new MatrixResult(series, none, warn));
    assertThat(matrix).isNotEqualTo("not a matrix");
    assertThat(matrix.toString()).contains("1 series");
  }

  @Test
  void scalarAndStringEqualityIncludesWarningsAndInfos() {
    List<String> none = Collections.emptyList();
    List<String> warn = Collections.singletonList("warn");

    ScalarResult scalar = new ScalarResult(1000L, 42.0, none, none);
    assertThat(scalar).isEqualTo(new ScalarResult(1000L, 42.0, none, none));
    assertThat(scalar).hasSameHashCodeAs(new ScalarResult(1000L, 42.0, none, none));
    assertThat(scalar).isNotEqualTo(new ScalarResult(2000L, 42.0, none, none));
    assertThat(scalar).isNotEqualTo(new ScalarResult(1000L, 43.0, none, none));
    assertThat(scalar).isNotEqualTo(new ScalarResult(1000L, 42.0, warn, none));
    assertThat(scalar).isNotEqualTo(new ScalarResult(1000L, 42.0, none, warn));
    assertThat(scalar).isNotEqualTo("not a scalar");
    assertThat(scalar).isNotEqualTo(null);
    assertThat(scalar.toString()).contains("42.0").contains("1000");

    StringResult string = new StringResult(1000L, "x", none, none);
    assertThat(string).isEqualTo(new StringResult(1000L, "x", none, none));
    assertThat(string).hasSameHashCodeAs(new StringResult(1000L, "x", none, none));
    assertThat(string).isNotEqualTo(new StringResult(2000L, "x", none, none));
    assertThat(string).isNotEqualTo(new StringResult(1000L, "y", none, none));
    assertThat(string).isNotEqualTo(new StringResult(1000L, "x", warn, none));
    assertThat(string).isNotEqualTo(scalar);
    assertThat(string).isNotEqualTo("not a string result");
    assertThat(string.toString()).contains("x").contains("1000");
  }

  @Test
  void wrongCastReportsActualType() {
    ScalarResult scalar =
        new ScalarResult(0L, 1.0, Collections.emptyList(), Collections.emptyList());
    assertThat(scalar.asScalar()).isSameAs(scalar);
    assertThatThrownBy(scalar::asVector)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("SCALAR");
    assertThatThrownBy(scalar::asMatrix).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(scalar::asString).isInstanceOf(IllegalStateException.class);

    StringResult string =
        new StringResult(0L, "x", Collections.emptyList(), Collections.emptyList());
    assertThat(string.asString()).isSameAs(string);
    assertThatThrownBy(string::asScalar).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void histogramBucketEqualityAndAccessors() {
    HistogramBucket a = new HistogramBucket(1, 0.5, 1.0, 2.0);
    HistogramBucket same = new HistogramBucket(1, 0.5, 1.0, 2.0);
    assertThat(a.getBoundaries()).isEqualTo(1);
    assertThat(a.getLowerBound()).isEqualTo(0.5);
    assertThat(a.getUpperBound()).isEqualTo(1.0);
    assertThat(a.getCount()).isEqualTo(2.0);
    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(a).isNotEqualTo(new HistogramBucket(3, 0.5, 1.0, 2.0));
    assertThat(a).isNotEqualTo(new HistogramBucket(1, 0.6, 1.0, 2.0));
    assertThat(a).isNotEqualTo(new HistogramBucket(1, 0.5, 1.1, 2.0));
    assertThat(a).isNotEqualTo(new HistogramBucket(1, 0.5, 1.0, 9.0));
    assertThat(a).isNotEqualTo("not a bucket");
    assertThat(a.toString()).contains("0.5");
  }

  @Test
  void histogramBucketToStringFollowsBoundariesFlag() {
    // 0 = open left, closed right; 1 = closed left, open right; 2 = open both; 3 = closed both.
    assertThat(new HistogramBucket(0, 0.5, 1.0, 2.0).toString()).contains("(0.5, 1.0]");
    assertThat(new HistogramBucket(1, 0.5, 1.0, 2.0).toString()).contains("[0.5, 1.0)");
    assertThat(new HistogramBucket(2, 0.5, 1.0, 2.0).toString()).contains("(0.5, 1.0)");
    assertThat(new HistogramBucket(3, 0.5, 1.0, 2.0).toString()).contains("[0.5, 1.0]");
  }

  @Test
  void histogramSamplePairAndSample() {
    Histogram histogram =
        new Histogram(
            24.0, 100.3, Collections.singletonList(new HistogramBucket(1, 0.5, 1.0, 2.0)));
    SamplePair floatPair = new SamplePair(1000L, 1.5);
    SamplePair histPair = new SamplePair(1000L, histogram);
    assertThat(floatPair.isHistogram()).isFalse();
    assertThat(floatPair.getHistogram()).isNull();
    assertThat(histPair.isHistogram()).isTrue();
    assertThat(histPair.getHistogram()).isEqualTo(histogram);
    assertThat(histPair.getValue()).isNaN();
    assertThat(histPair).isNotEqualTo(floatPair);
    assertThat(histPair).isEqualTo(new SamplePair(1000L, histogram));
    assertThat(histPair.hashCode()).isEqualTo(new SamplePair(1000L, histogram).hashCode());
    assertThat(histPair.toString()).contains("count");

    Sample histSample = new Sample(new Metric("h", JOB_API), histogram, 1000L);
    assertThat(histSample.isHistogram()).isTrue();
    assertThat(histSample.getHistogram()).isEqualTo(histogram);
    assertThat(histSample.getValue()).isNaN();
    assertThat(histSample).isNotEqualTo(new Sample(new Metric("h", JOB_API), 1.0, 1000L));
    assertThat(histSample.toString()).contains("count");
    assertThat(histogram.getBuckets()).hasSize(1);
    assertThat(histogram.getCount()).isEqualTo(24.0);
    assertThat(histogram.getSum()).isEqualTo(100.3);
  }

  @Test
  void nameValueEqualityAndAccessors() {
    NameValue a = new NameValue("up", 42L);
    assertThat(a.getName()).isEqualTo("up");
    assertThat(a.getValue()).isEqualTo(42L);
    assertThat(a).isEqualTo(new NameValue("up", 42L)).hasSameHashCodeAs(new NameValue("up", 42L));
    assertThat(a).isNotEqualTo(new NameValue("down", 42L));
    assertThat(a).isNotEqualTo(new NameValue("up", 43L));
    assertThat(a).isNotEqualTo("not a pair");
    assertThat(a.toString()).isEqualTo("up=42");
  }

  @Test
  void exemplarAndExemplarSeriesEquality() {
    Labels traceLabels = Labels.of("trace_id", "abc");
    Exemplar a = new Exemplar(traceLabels, 1.5, 1000L);
    Exemplar same = new Exemplar(traceLabels, 1.5, 1000L);

    assertThat(a.getLabels().get("trace_id")).isEqualTo("abc");
    assertThat(a.getValue()).isEqualTo(1.5);
    assertThat(a.getTimestampMillis()).isEqualTo(1000L);
    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(a).isNotEqualTo(new Exemplar(Labels.of("trace_id", "def"), 1.5, 1000L));
    assertThat(a).isNotEqualTo(new Exemplar(traceLabels, 2.5, 1000L));
    assertThat(a).isNotEqualTo(new Exemplar(traceLabels, 1.5, 2000L));
    assertThat(a).isNotEqualTo("not an exemplar");
    assertThat(a).isNotEqualTo(null);

    Metric metric = new Metric("up", JOB_API);
    List<Exemplar> exemplars = Collections.singletonList(a);
    ExemplarSeries series = new ExemplarSeries(metric, exemplars);
    ExemplarSeries sameSeries = new ExemplarSeries(metric, exemplars);
    assertThat(series).isEqualTo(sameSeries).hasSameHashCodeAs(sameSeries);
    assertThat(series).isNotEqualTo(new ExemplarSeries(new Metric("down", JOB_API), exemplars));
    assertThat(series).isNotEqualTo(new ExemplarSeries(metric, Collections.emptyList()));
    assertThat(series).isNotEqualTo("not a series");
  }

  @Test
  void alertRuleAndRuleGroupEquality() {
    Map<String, String> ann = Collections.singletonMap("summary", "s");
    Alert alert = new Alert(JOB_API, ann, "firing", "2026-01-01", "1");
    Alert sameAlert = new Alert(JOB_API, ann, "firing", "2026-01-01", "1");

    assertThat(alert).isEqualTo(sameAlert).hasSameHashCodeAs(sameAlert);
    assertThat(alert).isNotEqualTo(new Alert(JOB_DB, ann, "firing", "2026-01-01", "1"));
    assertThat(alert).isNotEqualTo(new Alert(JOB_API, ann, "pending", "2026-01-01", "1"));
    assertThat(alert).isNotEqualTo(new Alert(JOB_API, ann, "firing", null, "1"));
    assertThat(alert).isNotEqualTo(new Alert(JOB_API, ann, "firing", "2026-01-01", "2"));
    assertThat(alert).isNotEqualTo("not an alert");
    assertThat(alert).isNotEqualTo(null);

    List<Alert> alerts = Collections.singletonList(alert);
    Rule rule =
        new Rule(
            Rule.Type.ALERTING,
            "HighLoad",
            "up == 0",
            JOB_API,
            "ok",
            "firing",
            "",
            300.0,
            0.01,
            "t0",
            ann,
            alerts);
    Rule sameRule =
        new Rule(
            Rule.Type.ALERTING,
            "HighLoad",
            "up == 0",
            JOB_API,
            "ok",
            "firing",
            "",
            300.0,
            0.01,
            "t0",
            ann,
            alerts);
    Rule recording =
        new Rule(
            Rule.Type.RECORDING,
            "HighLoad",
            "up == 0",
            JOB_API,
            "ok",
            "",
            "",
            300.0,
            0.01,
            "t0",
            ann,
            alerts);
    Rule otherDuration =
        new Rule(
            Rule.Type.ALERTING,
            "HighLoad",
            "up == 0",
            JOB_API,
            "ok",
            "firing",
            "",
            600.0,
            0.01,
            "t0",
            ann,
            alerts);
    assertThat(rule).isEqualTo(sameRule).hasSameHashCodeAs(sameRule);
    assertThat(rule).isNotEqualTo(recording);
    assertThat(rule).isNotEqualTo(otherDuration);
    assertThat(rule).isNotEqualTo("not a rule");
    assertThat(rule).isNotEqualTo(null);

    List<Rule> rules = Collections.singletonList(rule);
    RuleGroup group = new RuleGroup("g", "rules.yml", 30.0, rules);
    RuleGroup sameGroup = new RuleGroup("g", "rules.yml", 30.0, rules);
    assertThat(group).isEqualTo(sameGroup).hasSameHashCodeAs(sameGroup);
    assertThat(group).isNotEqualTo(new RuleGroup("other", "rules.yml", 30.0, rules));
    assertThat(group).isNotEqualTo(new RuleGroup("g", "rules.yml", 60.0, rules));
    assertThat(group).isNotEqualTo(new RuleGroup("g", "rules.yml", 30.0, Collections.emptyList()));
    assertThat(group).isNotEqualTo("not a group");
  }

  @Test
  void targetTargetsResultAndTargetMetadataEquality() {
    Map<String, String> discovered = Collections.singletonMap("__address__", "host:9090");
    Target a =
        new Target(
            discovered,
            JOB_API,
            "pool",
            "http://h/metrics",
            "http://g/metrics",
            "",
            "t0",
            0.05,
            "up");
    Target same =
        new Target(
            discovered,
            JOB_API,
            "pool",
            "http://h/metrics",
            "http://g/metrics",
            "",
            "t0",
            0.05,
            "up");
    Target otherLabels =
        new Target(
            discovered,
            JOB_DB,
            "pool",
            "http://h/metrics",
            "http://g/metrics",
            "",
            "t0",
            0.05,
            "up");
    Target down =
        new Target(
            discovered,
            JOB_API,
            "pool",
            "http://h/metrics",
            "http://g/metrics",
            "",
            "t0",
            0.05,
            "down");

    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(a).isNotEqualTo(otherLabels);
    assertThat(a).isNotEqualTo(down);
    assertThat(a).isNotEqualTo("not a target");
    assertThat(a).isNotEqualTo(null);

    List<Target> active = Collections.singletonList(a);
    List<Target> noTargets = Collections.emptyList();
    TargetsResult result = new TargetsResult(active, noTargets);
    assertThat(result).isEqualTo(new TargetsResult(active, noTargets));
    assertThat(result).hasSameHashCodeAs(new TargetsResult(active, noTargets));
    assertThat(result).isNotEqualTo(new TargetsResult(noTargets, active));
    assertThat(result).isNotEqualTo("not a result");

    Metadata meta = new Metadata("gauge", "help", "");
    TargetMetadata tm = new TargetMetadata(JOB_API, "up", meta);
    assertThat(tm).isEqualTo(new TargetMetadata(JOB_API, "up", meta));
    assertThat(tm).hasSameHashCodeAs(new TargetMetadata(JOB_API, "up", meta));
    assertThat(tm).isNotEqualTo(new TargetMetadata(JOB_API, "down", meta));
    assertThat(tm).isNotEqualTo(new TargetMetadata(JOB_DB, "up", meta));
    assertThat(tm).isNotEqualTo("not target metadata");
  }

  @Test
  void statusResultsEquality() {
    List<NameValue> top = Collections.singletonList(new NameValue("up", 10L));
    TsdbStatus tsdb = new TsdbStatus(1L, 2L, 3L, 4L, 5L, top, top, top, top);
    TsdbStatus sameTsdb = new TsdbStatus(1L, 2L, 3L, 4L, 5L, top, top, top, top);
    assertThat(tsdb).isEqualTo(sameTsdb).hasSameHashCodeAs(sameTsdb);
    assertThat(tsdb).isNotEqualTo(new TsdbStatus(9L, 2L, 3L, 4L, 5L, top, top, top, top));
    assertThat(tsdb)
        .isNotEqualTo(new TsdbStatus(1L, 2L, 3L, 4L, 5L, Collections.emptyList(), top, top, top));
    assertThat(tsdb).isNotEqualTo("not a tsdb status");
    assertThat(tsdb).isNotEqualTo(null);

    RuntimeInfo info = new RuntimeInfo("t0", "/cwd", true, "t1", 0L, 32L, 4L, "75", "", "15d");
    RuntimeInfo sameInfo = new RuntimeInfo("t0", "/cwd", true, "t1", 0L, 32L, 4L, "75", "", "15d");
    RuntimeInfo otherInfo =
        new RuntimeInfo("t0", "/cwd", false, "t1", 0L, 32L, 4L, "75", "", "15d");
    assertThat(info).isEqualTo(sameInfo).hasSameHashCodeAs(sameInfo);
    assertThat(info).isNotEqualTo(otherInfo);
    assertThat(info)
        .isNotEqualTo(new RuntimeInfo("t0", "/cwd", true, "t1", 0L, 32L, 8L, "75", "", "15d"));
    assertThat(info).isNotEqualTo("not runtime info");

    WalReplayStatus wal = new WalReplayStatus(1L, 10L, 5L);
    WalReplayStatus sameWal = new WalReplayStatus(1L, 10L, 5L);
    assertThat(wal).isEqualTo(sameWal).hasSameHashCodeAs(sameWal);
    assertThat(wal).isNotEqualTo(new WalReplayStatus(1L, 10L, 6L));
    assertThat(wal).isNotEqualTo(new WalReplayStatus(2L, 10L, 5L));
    assertThat(wal).isNotEqualTo("not a wal status");

    List<String> urls = Collections.singletonList("http://am:9093");
    List<String> noUrls = Collections.emptyList();
    AlertManagers managers = new AlertManagers(urls, noUrls);
    assertThat(managers).isEqualTo(new AlertManagers(urls, noUrls));
    assertThat(managers).hasSameHashCodeAs(new AlertManagers(urls, noUrls));
    assertThat(managers).isNotEqualTo(new AlertManagers(noUrls, urls));
    assertThat(managers).isNotEqualTo("not alertmanagers");
  }

  @Test
  void resultTypeRoundTrips() {
    for (ResultType type : ResultType.values()) {
      assertThat(ResultType.fromJsonName(type.getJsonName())).isEqualTo(type);
    }
    assertThatThrownBy(() -> ResultType.fromJsonName("bogus"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("bogus");
  }

  @Test
  void timeRangeValidatesInputs() {
    Instant start = Instant.ofEpochSecond(1000);
    Instant end = Instant.ofEpochSecond(2000);
    TimeRange range = TimeRange.of(start, end, Duration.ofSeconds(15));
    assertThat(range.getStart()).isEqualTo(start);
    assertThat(range.getEnd()).isEqualTo(end);
    assertThat(range.getStep()).isEqualTo(Duration.ofSeconds(15));
    assertThat(range.toString()).contains("start").contains("step");

    assertThatThrownBy(() -> TimeRange.of(end, start, Duration.ofSeconds(15)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("before");
    assertThatThrownBy(() -> TimeRange.of(start, end, Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at least 1ms");
    assertThatThrownBy(() -> TimeRange.of(start, end, Duration.ofSeconds(-1)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at least 1ms");
    // A positive but sub-millisecond step would be encoded as step=0 — rejected.
    assertThatThrownBy(() -> TimeRange.of(start, end, Duration.ofNanos(500_000)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at least 1ms");
    // A step with a sub-millisecond remainder would be silently truncated on the wire — rejected.
    assertThatThrownBy(() -> TimeRange.of(start, end, Duration.ofNanos(1_500_000)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("whole number of milliseconds");
  }

  @Test
  void tsdbBlockEqualityAndAccessors() {
    List<String> sources = Collections.singletonList("01SRC");
    TsdbBlock a = new TsdbBlock("01ABC", 1000L, 2000L, 10L, 2L, 3L, 1L, sources, 1L);
    TsdbBlock same = new TsdbBlock("01ABC", 1000L, 2000L, 10L, 2L, 3L, 1L, sources, 1L);

    assertThat(a.getUlid()).isEqualTo("01ABC");
    assertThat(a.getMinTimeMillis()).isEqualTo(1000L);
    assertThat(a.getMaxTimeMillis()).isEqualTo(2000L);
    assertThat(a.getNumSamples()).isEqualTo(10L);
    assertThat(a.getNumSeries()).isEqualTo(2L);
    assertThat(a.getNumChunks()).isEqualTo(3L);
    assertThat(a.getCompactionLevel()).isEqualTo(1L);
    assertThat(a.getCompactionSources()).containsExactly("01SRC");
    assertThat(a.getVersion()).isEqualTo(1L);

    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(a).isNotEqualTo(new TsdbBlock("01DEF", 1000L, 2000L, 10L, 2L, 3L, 1L, sources, 1L));
    assertThat(a).isNotEqualTo(new TsdbBlock("01ABC", 1000L, 2000L, 10L, 9L, 3L, 1L, sources, 1L));
    assertThat(a)
        .isNotEqualTo(
            new TsdbBlock("01ABC", 1000L, 2000L, 10L, 2L, 3L, 2L, Collections.emptyList(), 1L));
    assertThat(a).isNotEqualTo("not a block");
    assertThat(a).isNotEqualTo(null);
    assertThat(a.toString()).contains("01ABC").contains("2");
  }

  @Test
  void timeRangeEquality() {
    Instant start = Instant.ofEpochSecond(1000);
    Instant end = Instant.ofEpochSecond(2000);
    TimeRange a = TimeRange.of(start, end, Duration.ofSeconds(15));
    TimeRange same = TimeRange.of(start, end, Duration.ofSeconds(15));

    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(a).isNotEqualTo(TimeRange.of(start.plusSeconds(1), end, Duration.ofSeconds(15)));
    assertThat(a).isNotEqualTo(TimeRange.of(start, end.plusSeconds(1), Duration.ofSeconds(15)));
    assertThat(a).isNotEqualTo(TimeRange.of(start, end, Duration.ofSeconds(30)));
    assertThat(a).isNotEqualTo("not a range");
    assertThat(a).isNotEqualTo(null);
  }

  @Test
  void queryOptionsEquality() {
    QueryOptions a =
        QueryOptions.builder()
            .limit(10)
            .timeout(Duration.ofSeconds(30))
            .stats("all")
            .lookbackDelta(Duration.ofMinutes(5))
            .build();
    QueryOptions same =
        QueryOptions.builder()
            .limit(10)
            .timeout(Duration.ofSeconds(30))
            .stats("all")
            .lookbackDelta(Duration.ofMinutes(5))
            .build();

    assertThat(a).isEqualTo(same).hasSameHashCodeAs(same);
    assertThat(QueryOptions.builder().build()).isEqualTo(QueryOptions.builder().build());
    assertThat(a).isNotEqualTo(QueryOptions.builder().limit(10).build());
    assertThat(a).isNotEqualTo(QueryOptions.builder().limit(9).build());
    assertThat(a).isNotEqualTo("not options");
    assertThat(a).isNotEqualTo(null);
    assertThat(a.toString()).contains("limit=10").contains("all");
  }

  @Test
  void queryOptionsValidateDurations() {
    QueryOptions.Builder builder = QueryOptions.builder();
    assertThatThrownBy(() -> builder.timeout(Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at least 1ms");
    assertThatThrownBy(() -> builder.timeout(Duration.ofSeconds(-1)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at least 1ms");
    // A sub-millisecond remainder would be silently truncated on the wire — rejected.
    assertThatThrownBy(() -> builder.timeout(Duration.ofNanos(1_500_000)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("whole number of milliseconds");
    assertThatThrownBy(() -> builder.lookbackDelta(Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at least 1ms");
    assertThatThrownBy(() -> builder.lookbackDelta(Duration.ofMillis(-5)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at least 1ms");
    assertThatThrownBy(() -> builder.lookbackDelta(Duration.ofNanos(1_500_000)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("whole number of milliseconds");
  }
}
