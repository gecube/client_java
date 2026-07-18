package io.prometheus.metrics.apiclient;

import java.net.HttpURLConnection;

/**
 * Observes each HTTP response before the body is consumed, for cross-system tracing and diagnostics
 * — for example logging a backend's {@code X-Request-Id} response header. Configured via {@link
 * PrometheusApiClient.Builder#responseListener(HttpResponseListener)}.
 *
 * <p>The listener must not consume the connection's streams; read headers and status only. A
 * listener that throws aborts the call with that exception.
 *
 * <p>Implementations are invoked concurrently from every thread using the client and must be
 * thread-safe. A listener that throws aborts the call with that exception and the connection is
 * closed.
 */
@FunctionalInterface
public interface HttpResponseListener {

  /** Called once per HTTP response, after the status and headers are available. */
  void onResponse(HttpURLConnection connection);
}
