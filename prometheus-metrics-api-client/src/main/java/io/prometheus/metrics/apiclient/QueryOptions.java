package io.prometheus.metrics.apiclient;

import java.time.Duration;
import java.util.Objects;
import javax.annotation.Nullable;

/**
 * Optional per-query parameters — the Java counterpart of {@code client_golang}'s {@code v1.Option}
 * funcs ({@code WithLimit}, {@code WithTimeout}, {@code WithStats}, {@code WithLookbackDelta}).
 *
 * <p>All fields are optional; unset fields are not sent. Not every endpoint honors every field:
 * {@code limit} applies to the query, series, and label endpoints; {@code timeout}, {@code stats},
 * and {@code lookbackDelta} apply to {@code query} and {@code query_range} only.
 */
public final class QueryOptions {

  private final int limit;
  @Nullable private final Duration timeout;
  @Nullable private final String stats;
  @Nullable private final Duration lookbackDelta;

  private QueryOptions(Builder builder) {
    this.limit = builder.limit;
    this.timeout = builder.timeout;
    this.stats = builder.stats;
    this.lookbackDelta = builder.lookbackDelta;
  }

  /** The maximum number of results, or 0 for no limit. */
  public int getLimit() {
    return limit;
  }

  /** The server-side evaluation timeout, or null for the server default. */
  @Nullable
  public Duration getTimeout() {
    return timeout;
  }

  /** The statistics to request (e.g. {@code "all"}), or null. */
  @Nullable
  public String getStats() {
    return stats;
  }

  /** The lookback delta override, or null for the server default. */
  @Nullable
  public Duration getLookbackDelta() {
    return lookbackDelta;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof QueryOptions)) {
      return false;
    }
    QueryOptions other = (QueryOptions) o;
    return limit == other.limit
        && Objects.equals(timeout, other.timeout)
        && Objects.equals(stats, other.stats)
        && Objects.equals(lookbackDelta, other.lookbackDelta);
  }

  @Override
  public int hashCode() {
    return Objects.hash(limit, timeout, stats, lookbackDelta);
  }

  @Override
  public String toString() {
    return "QueryOptions{limit="
        + limit
        + ", timeout="
        + timeout
        + ", stats="
        + stats
        + ", lookbackDelta="
        + lookbackDelta
        + "}";
  }

  /** Creates a builder. */
  public static Builder builder() {
    return new Builder();
  }

  /** Builder for {@link QueryOptions}. */
  public static final class Builder {

    private int limit;
    @Nullable private Duration timeout;
    @Nullable private String stats;
    @Nullable private Duration lookbackDelta;

    private Builder() {}

    /** Caps the number of results returned; a value of 0 (the default) means no limit. */
    public Builder limit(int limit) {
      if (limit < 0) {
        throw new IllegalArgumentException("limit must not be negative: " + limit);
      }
      this.limit = limit;
      return this;
    }

    /**
     * Sets the server-side evaluation timeout (distinct from the client read timeout). Must be
     * positive and a whole number of milliseconds: the timeout is encoded with millisecond
     * precision, so a sub-millisecond remainder would be silently truncated.
     */
    public Builder timeout(Duration timeout) {
      this.timeout = requirePositiveWholeMillis(timeout, "timeout");
      return this;
    }

    /** Requests query statistics in the response, e.g. {@code "all"}. */
    public Builder stats(String stats) {
      this.stats = stats;
      return this;
    }

    /**
     * Overrides the lookback delta for this query. Must be positive and a whole number of
     * milliseconds: the delta is encoded with millisecond precision, so a sub-millisecond remainder
     * would be silently truncated.
     */
    public Builder lookbackDelta(Duration lookbackDelta) {
      this.lookbackDelta = requirePositiveWholeMillis(lookbackDelta, "lookbackDelta");
      return this;
    }

    /** Builds the options. */
    public QueryOptions build() {
      return new QueryOptions(this);
    }

    private static Duration requirePositiveWholeMillis(Duration value, String name) {
      Objects.requireNonNull(value, name);
      if (value.toMillis() <= 0) {
        throw new IllegalArgumentException(name + " must be at least 1ms: " + value);
      }
      if (!Duration.ofMillis(value.toMillis()).equals(value)) {
        throw new IllegalArgumentException(
            name
                + " must be a whole number of milliseconds (it is encoded with millisecond"
                + " precision): "
                + value);
      }
      return value;
    }
  }
}
