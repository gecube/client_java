package io.prometheus.metrics.apiclient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Error response from the Prometheus HTTP API — the Java counterpart of {@code client_golang}'s
 * {@code v1.Error}.
 *
 * <p>Carries the HTTP status and the {@code errorType} / {@code error} fields of the JSON error
 * envelope. Note that API-compatible backends disagree on both: for the same malformed query,
 * Prometheus and Mimir respond {@code 400} with {@code errorType: "bad_data"}, while
 * VictoriaMetrics responds {@code 422} with {@code errorType: "422"} — callers should not parse the
 * message text.
 */
public final class PrometheusApiException extends IOException {

  /** Parse errors, {@code 400} on Prometheus. */
  public static final String ERROR_TYPE_BAD_DATA = "bad_data";

  /** Query execution errors, {@code 422} on Prometheus. */
  public static final String ERROR_TYPE_EXECUTION = "execution";

  /** Query evaluation timeouts, {@code 503} on Prometheus. */
  public static final String ERROR_TYPE_TIMEOUT = "timeout";

  /** Canceled queries, {@code 499} on Prometheus. */
  public static final String ERROR_TYPE_CANCELED = "canceled";

  /** Internal server errors. */
  public static final String ERROR_TYPE_INTERNAL = "internal";

  /** Endpoints disabled or unavailable on the backend. */
  public static final String ERROR_TYPE_UNAVAILABLE = "unavailable";

  /** Synthesized by this client for responses it cannot parse. */
  public static final String ERROR_TYPE_BAD_RESPONSE = "bad_response";

  private static final long serialVersionUID = 1L;

  private final int httpStatus;
  @Nullable private final String errorType;
  private final List<String> warnings;

  /** Creates an exception for an API error envelope. */
  public PrometheusApiException(
      int httpStatus, @Nullable String errorType, @Nullable String message) {
    this(httpStatus, errorType, message, Collections.emptyList());
  }

  /** Creates an exception for an API error envelope that carried warnings. */
  public PrometheusApiException(
      int httpStatus, @Nullable String errorType, @Nullable String message, List<String> warnings) {
    super(message);
    this.httpStatus = httpStatus;
    this.errorType = errorType;
    this.warnings = Collections.unmodifiableList(new ArrayList<>(warnings));
  }

  /** HTTP status code of the error response, e.g. {@code 400} or {@code 422}. */
  public int getHttpStatus() {
    return httpStatus;
  }

  /** The {@code errorType} field of the error envelope, e.g. {@code "bad_data"}. May be null. */
  @Nullable
  public String getErrorType() {
    return errorType;
  }

  /**
   * Server warnings attached to the error envelope; empty if none. Go delivers warnings alongside
   * errors as a separate return value; here they ride on the exception.
   */
  public List<String> getWarnings() {
    return warnings;
  }
}
