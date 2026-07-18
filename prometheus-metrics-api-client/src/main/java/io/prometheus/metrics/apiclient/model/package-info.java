/**
 * The typed result model for the Prometheus HTTP API client — query results (vector, matrix,
 * scalar, string, native histograms), series, rules, alerts, targets, and status information.
 *
 * <p>Constructors of these classes are public so the response parser can build them; user code is
 * not expected to construct results, and constructor signatures may change while the module API is
 * experimental.
 */
package io.prometheus.metrics.apiclient.model;
