package io.prometheus.metrics.apiclient;

import java.io.IOException;

/**
 * A single call against a {@link PrometheusApi}, for use with {@link
 * PrometheusApiClient#async(java.util.concurrent.Executor, ApiCall)}.
 *
 * @param <T> the result type of the call
 */
@FunctionalInterface
public interface ApiCall<T> {

  /** Performs the call. */
  T call(PrometheusApi api) throws IOException;
}
