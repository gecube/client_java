package io.prometheus.metrics.apiclient.model;

import java.util.Objects;

/**
 * Metadata of a metric family from {@code /api/v1/metadata} — the Java counterpart of {@code
 * client_golang}'s {@code v1.Metadata}.
 *
 * <p>The {@code type} is kept as a string on purpose: backends report values outside the classic
 * set (counter, gauge, histogram, summary, unknown), e.g. stateset or info.
 */
public final class Metadata {

  private final String type;
  private final String help;
  private final String unit;

  /** Creates a metadata entry. */
  public Metadata(String type, String help, String unit) {
    this.type = Objects.requireNonNull(type, "type");
    this.help = Objects.requireNonNull(help, "help");
    this.unit = Objects.requireNonNull(unit, "unit");
  }

  /** The metric type as reported by the backend, e.g. {@code "counter"}. */
  public String getType() {
    return type;
  }

  /** The help text; may be empty. */
  public String getHelp() {
    return help;
  }

  /** The unit; empty when the backend does not report one. */
  public String getUnit() {
    return unit;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof Metadata)) {
      return false;
    }
    Metadata other = (Metadata) o;
    return type.equals(other.type) && help.equals(other.help) && unit.equals(other.unit);
  }

  @Override
  public int hashCode() {
    return Objects.hash(type, help, unit);
  }

  @Override
  public String toString() {
    return "Metadata{type=" + type + ", help=" + help + ", unit=" + unit + "}";
  }
}
