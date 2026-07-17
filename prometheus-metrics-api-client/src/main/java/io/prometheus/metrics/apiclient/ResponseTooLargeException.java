package io.prometheus.metrics.apiclient;

import java.io.IOException;

/**
 * Thrown when a response body exceeds the {@link
 * PrometheusApiClient.Builder#maxResponseBytes(long)} cap. Unlike other {@link IOException}s, this
 * failure is deterministic — the same request would exceed the cap again — so it is never retried.
 */
public final class ResponseTooLargeException extends IOException {

  private static final long serialVersionUID = 1L;

  ResponseTooLargeException(String message) {
    super(message);
  }
}
