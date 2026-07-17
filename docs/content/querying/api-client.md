---
title: HTTP API Client
weight: 1
---

Most of `client_java` is about _exposing_ metrics. The
`prometheus-metrics-api-client` module is the other direction: a typed Java client for the
[Prometheus HTTP API](https://prometheus.io/docs/prometheus/latest/querying/api/), for reading
data back with PromQL. It is the Java counterpart of the query client that the reference Go
client ships as
[`client_golang/api/prometheus/v1`](https://github.com/prometheus/client_golang/tree/main/api/prometheus/v1).

The client works against Prometheus and against backends that implement the same HTTP API
("API-compatible backends").

The `PrometheusApiClient` class is the entry point.

## Example

{{< tabs "uniqueid" >}}
{{< tab "Gradle" >}}

```groovy
implementation 'io.prometheus:prometheus-metrics-api-client:$version'
```

{{< /tab >}}
{{< tab "Maven" >}}

```xml
<dependency>
    <groupId>io.prometheus</groupId>
    <artifactId>prometheus-metrics-api-client</artifactId>
    <version>$version</version>
</dependency>
```

{{< /tab >}}
{{< /tabs >}}

```java
import io.prometheus.metrics.apiclient.PrometheusApi;
import io.prometheus.metrics.apiclient.PrometheusApiClient;
import io.prometheus.metrics.apiclient.TimeRange;
import io.prometheus.metrics.apiclient.model.Sample;
import io.prometheus.metrics.apiclient.model.SampleStream;
import java.time.Duration;
import java.time.Instant;

public class QueryExample {

    public static void main(String[] args) throws Exception {
        PrometheusApi client = PrometheusApiClient.builder()
                .baseUrl("http://localhost:9090")
                .build();

        // Instant query.
        for (Sample sample : client.query("up").asVector()) {
            System.out.println(
                    sample.getMetric().getName()
                            + sample.getMetric().getLabels()
                            + " = " + sample.getValue());
        }

        // Range query.
        Instant end = Instant.now();
        TimeRange range = TimeRange.of(end.minusSeconds(3600), end, Duration.ofSeconds(30));
        for (SampleStream series : client.queryRange("rate(http_requests_total[5m])", range)
                .asMatrix()) {
            System.out.println(series.getMetric() + " has " + series.getValues().size()
                    + " points");
        }
    }
}
```

## Result model

An instant or range query returns a `QueryResult`. Where the Go client type-switches on
`model.Value`, in Java you inspect the result type and downcast:

```java
QueryResult result = client.query("up");
switch (result.getResultType()) {
    case VECTOR:
        result.asVector().getSamples().forEach(System.out::println);
        break;
    case MATRIX:
        result.asMatrix().getSeries().forEach(System.out::println);
        break;
    case SCALAR:
        System.out.println(result.asScalar().getValue());
        break;
    case STRING:
        System.out.println(result.asString().getValue());
        break;
    default:
        break;
}
```

The model mirrors `client_golang`'s `api/prometheus/v1` in Java terms:

| `client_golang`                | `prometheus-metrics-api-client`                         |
|--------------------------------|--------------------------------------------------------|
| `model.Value` (interface)      | `QueryResult` (abstract) + `ResultType`                |
| `model.Vector` / `Matrix`      | `VectorResult` / `MatrixResult` (both `Iterable`)      |
| `model.Scalar` / `String`      | `ScalarResult` / `StringResult`                        |
| `model.Sample`                 | `Sample`                                               |
| `model.SampleStream`           | `SampleStream`                                          |
| `model.SamplePair`             | `SamplePair`                                            |
| `model.Metric` (label map)     | `Metric` (name + `Labels`)                             |
| `v1.Range`                     | `TimeRange`                                             |
| `(value, warnings, error)`     | warnings on the result + `PrometheusApiException`       |

Unlike Go, where `model.Metric` is a label map that includes `__name__`, the metric name is not a
label in `client_java` — the `Labels` type rejects `__name__`. `Metric` therefore carries the
name separately from the `Labels`; `getName()` is `null` when a query aggregated the name away
(for example after `sum()` or `rate()`).

Timestamps are epoch milliseconds carried as `long`, never `double` — see
[Timestamp encoding](#timestamp-encoding) below.

## Series, labels, and metadata

```java
// Series matching selectors.
ListResult<Metric> series = client.series(Collections.singletonList("up{job=\"api\"}"));

// Label names and values.
ListResult<String> labelNames = client.labelNames();
ListResult<String> jobs = client.labelValues("job");

// Metric metadata (type, help, unit), keyed by metric family name.
Map<String, List<Metadata>> metadata = client.metadata();
```

`ListResult` is an unmodifiable `List` of the values that additionally carries the server's
`warnings` and `infos` annotations (`getWarnings()` / `getInfos()`). `queryExemplars`, `rules`,
`alerts`, and `targetsMetadata` also return a `ListResult` carrying server warnings and infos.

## Per-query options

Instant and range queries accept optional per-query parameters — the counterpart of
`client_golang`'s `WithLimit` / `WithTimeout` / `WithStats` / `WithLookbackDelta`. `limit` (which
caps an otherwise-unbounded response) also applies to `series`, `labels`, and label values:

```java
QueryOptions options = QueryOptions.builder()
        .limit(1000)                        // cap the number of results
        .timeout(Duration.ofSeconds(30))    // server-side evaluation timeout
        .stats("all")
        .build();
QueryResult result = client.query("up", Instant.now(), options);

Instant end = Instant.now();
Instant start = end.minus(Duration.ofHours(1));
ListResult<Metric> series = client.series(Collections.singletonList("up"), start, end,
        QueryOptions.builder().limit(1000).build());
```

## Retries

The builder can retry idempotent read requests; admin writes are never retried. A read is retried
on connection failures and on the retryable statuses 429, 502, 503, and 504, with two deliberate
exceptions:

- A 503 whose body is a Prometheus query-timeout error (`errorType: "timeout"`) is not retried, so
  a query that timed out server-side is not re-executed against an overloaded server.
- A violation of the response-size cap (`maxResponseBytes`) is not retried.

A client-side read timeout, by contrast, surfaces as a transport `IOException` and is retried
like any other connection failure — pin the evaluation time (`query(promql, time)`) if
re-execution semantics matter. There is no per-call cancellation: timeouts are the only way to
bound a call, and cancelling an `async()` future does not abort the in-flight request.

A `Retry-After` header is honored in both its delta-seconds and HTTP-date forms, capped at
30 seconds. Retry attempts are logged at `FINE`:

```java
PrometheusApi client = PrometheusApiClient.builder()
        .baseUrl("http://prometheus:9090")
        .maxRetries(3)
        .retryBackoff(Duration.ofMillis(200))
        .build();
```

## Native histograms

A vector or matrix sample carries either a floating-point value or a native histogram. Check
`isHistogram()`:

```java
for (Sample sample : client.query("http_request_duration_seconds").asVector()) {
    if (sample.isHistogram()) {
        Histogram histogram = sample.getHistogram();
        System.out.println(histogram.getCount() + " observations, sum " + histogram.getSum());
    } else {
        System.out.println(sample.getValue());
    }
}
```

In a range query, a series that switched between float and native-histogram samples carries both
kinds in `getValues()`, merged in timestamp order; `getFloatValues()` and `getHistograms()` are
the split views (the shape of Go's `Values` / `Histograms`).

## Rules, alerts, targets, and status

The client mirrors the rest of the read surface of `client_golang`'s `api/prometheus/v1`:

```java
List<RuleGroup> rules = client.rules();          // recording and alerting rules
List<RuleGroup> paged = client.rules(Collections.singletonList("severity=\"page\""));
List<Alert> alerts = client.alerts();            // active alerts
TargetsResult targets = client.targets();        // active and dropped scrape targets
AlertManagers managers = client.alertManagers();

Instant end = Instant.now();
Instant start = end.minus(Duration.ofHours(1));
List<ExemplarSeries> exemplars = client.queryExemplars("rate(x[5m])", start, end);
List<TargetMetadata> targetMeta = client.targetsMetadata("{job=\"api\"}", "", 10);

BuildInfo build = client.buildInfo();            // version, revision, ...
Map<String, String> flags = client.flags();
String configYaml = client.config();
TsdbStatus tsdb = client.tsdbStatus(20);         // top-20 cardinality lists
List<TsdbBlock> blocks = client.tsdbBlocks();    // on-disk TSDB blocks
String pretty = client.formatQuery("up+on()up"); // "up + on () up"
```

`walReplay` is also available. The destructive TSDB admin operations — `snapshot`,
`deleteSeries`, `cleanTombstones` — live on the separate `PrometheusAdminApi` interface, so code
programming against `PrometheusApi` cannot reach them by accident (`PrometheusApiClient`
implements both). They require the backend to run with `--web.enable-admin-api`:

```java
PrometheusAdminApi admin = PrometheusApiClient.builder()
        .baseUrl("http://prometheus:9090")
        .build();

Instant end = Instant.now();
Instant start = end.minus(Duration.ofHours(1));
admin.deleteSeries(Collections.singletonList("test_metric"), start, end);
admin.cleanTombstones();
```

### Health probes

`isHealthy()` and `isReady()` call the Prometheus-specific endpoints `/-/healthy` and `/-/ready`,
resolved relative to the base URL. Some backends expose health at the server root instead —
Mimir and Cortex answer on `/ready`, clustered VictoriaMetrics on `/health` — so on those
backends these probes return `false` even when the backend is fine; probe those endpoints
directly instead. Probes are not retried.

## Asynchronous calls

Any call can be run on an executor, returning a `CompletableFuture`:

```java
ExecutorService executor = Executors.newFixedThreadPool(4);
CompletableFuture<QueryResult> future = client.async(executor, api -> api.query("up"));
future.thenAccept(result -> System.out.println(result.getResultType()));
```

The transport is blocking, so each call occupies a thread of the executor for its duration — the
same model as an HTTP client's async dispatcher.

## Authentication and multi-tenancy

```java
PrometheusApi client = PrometheusApiClient.builder()
        .baseUrl("http://mimir:9009/prometheus") // include any path prefix the backend needs
        .basicAuth("user", "password")           // or .bearerToken("...")
        .header("X-Scope-OrgID", "tenant-1")     // arbitrary headers, e.g. Mimir/Cortex tenancy
        .connectionTimeout(Duration.ofSeconds(5))
        .readTimeout(Duration.ofSeconds(30))
        .build();
```

The `baseUrl` includes any path prefix the backend serves the API under — Grafana Mimir, for
example, serves it under `/prometheus`.

## Customizing the transport (TLS, tracing, proxy)

Static headers and auth are set on the builder. Anything that needs access to the underlying
connection — mutual TLS, a custom trust store, a hostname verifier, a proxy, or **per-request**
headers such as trace-context propagation — is done with a `HttpConnectionFactory`, which the
client calls once per request. It uses only the JDK's `javax.net.ssl`, so no dependency
is added.

Mutual TLS (a client certificate) and a private CA:

```java
SSLContext sslContext = SSLContext.getInstance("TLS");
sslContext.init(keyManagers, trustManagers, null); // keyManagers hold the client certificate
SSLSocketFactory socketFactory = sslContext.getSocketFactory();

PrometheusApi client = PrometheusApiClient.builder()
        .baseUrl("https://prometheus.example:9090")
        .connectionFactory(url -> {
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            if (connection instanceof HttpsURLConnection) {
                ((HttpsURLConnection) connection).setSSLSocketFactory(socketFactory);
            }
            return connection;
        })
        .build();
```

Because the factory runs on every request, it is also where dynamic per-request headers go — for
example injecting the current trace context so a query joins a distributed trace:

```java
PrometheusApi client = PrometheusApiClient.builder()
        .baseUrl("http://localhost:9090")
        .connectionFactory(url -> {
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            W3CTraceContextPropagator.getInstance().inject(Context.current(), connection,
                    HttpURLConnection::setRequestProperty);
            return connection;
        })
        .build();
```

You do not have to do this by hand if you run the OpenTelemetry Java agent: it auto-instruments
`java.net.HttpURLConnection`, so the client's requests are traced and the trace context is
propagated with no code and no OpenTelemetry dependency in this module.

## Error handling

Two failure families are distinguished by the exception type:

- **API errors** — the backend returned an error envelope — surface as
  `PrometheusApiException`, carrying the HTTP status, the `errorType` field, and any `warnings`
  the error envelope carried (`getWarnings()`). The HTTP status is authoritative: an error
  status with a success-shaped body is reported as `bad_response`, never as data.
- **Transport failures** — the backend was unreachable — surface as the usual `IOException`
  subclasses (`ConnectException`, `SocketTimeoutException`, `UnknownHostException`, ...).

```java
try {
    QueryResult result = client.query("up");
    // ...
} catch (PrometheusApiException e) {
    // The backend rejected the query.
    System.err.println("HTTP " + e.getHttpStatus() + " (" + e.getErrorType() + "): "
            + e.getMessage());
} catch (IOException e) {
    // The backend could not be reached.
    System.err.println("transport error: " + e.getMessage());
}
```

Note that the HTTP status alone does not identify the error class: Prometheus itself answers `422`
for execution errors and `400` for parse errors, and distinguishes them by `errorType`
(`execution` vs `bad_data`). API-compatible backends differ here — VictoriaMetrics reports
`errorType` `"422"` for both — so branch on the type only for behavior specific to a backend you
control.

## Backend compatibility

The client targets the Prometheus HTTP API. Several other systems implement the same API and
differ from Prometheus in small ways; the test suite records the differences it has encountered,
for example:

- **VictoriaMetrics** returns a scalar query (for example `1 + 1`) as a single-sample vector, not
  as a `scalar` result, and reports `errorType` `"422"` for all query errors.
- **Grafana Mimir** serves the API under a path prefix (`/prometheus`) and expects the tenant in
  the `X-Scope-OrgID` header when multi-tenancy is enabled. The same applies to Cortex.
- Not every backend implements every endpoint (the introspection and status endpoints vary the
  most). An unimplemented endpoint typically answers 404 with a plain-text body, which the client
  surfaces as a `PrometheusApiException` with `errorType` `bad_response`.
- Some backends serialize empty lists as `null` (e.g. `"alerts": null`) or report a different
  shape for `status/tsdb`; the parser tolerates both.

## Timestamp encoding {#timestamp-encoding}

The client always encodes query timestamps (`time`, `start`, `end`, `step`) as plain decimal
seconds. Request timestamps are sent with millisecond precision; sub-millisecond components of an
`Instant` are not transmitted (Go sends nanosecond precision). The decimal encoding matters:
formatting an epoch-seconds value with `Double.toString` produces
scientific notation for magnitudes at or above 10⁷ — a current epoch second such as
`1.784144612388E9`. Prometheus happens to accept that (Go's `strconv.ParseFloat` is lenient), but
stricter API-compatible backends reject it: VictoriaMetrics (v1.145 and later) responds `422`. This
class of bug — a client that works only against vanilla Prometheus — is exactly what a shared,
tested client removes. See
[linkedin/cruise-control#2389](https://github.com/linkedin/cruise-control/issues/2389) for a
real-world occurrence.

## Dependencies and JDK

The module follows the zero-dependency approach of the rest of `client_java`: it uses the built-in
`HttpURLConnection` and an internal JSON parser, and pulls in only `prometheus-metrics-model` (for
the `Labels` type). It requires Java 8 or later.
