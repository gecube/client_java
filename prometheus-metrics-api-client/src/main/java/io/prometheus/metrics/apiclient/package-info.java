/**
 * A typed Java client for the Prometheus HTTP API, the counterpart of the query client that the
 * reference Go client ships as {@code client_golang/api/prometheus/v1}. Works against Prometheus
 * and against API-compatible backends.
 *
 * <p>{@link io.prometheus.metrics.apiclient.PrometheusApiClient} is the entry point; {@link
 * io.prometheus.metrics.apiclient.PrometheusApi} is the interface it implements. Results are in
 * {@link io.prometheus.metrics.apiclient.model}.
 *
 * <p><b>API stability:</b> this module is new; until it is marked stable, its API may change
 * between minor releases as the surface settles with real-world use.
 */
package io.prometheus.metrics.apiclient;
