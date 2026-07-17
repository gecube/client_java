package io.prometheus.metrics.apiclient.model;

import java.util.Objects;

/** A name/count pair, used in the cardinality lists of {@link TsdbStatus}. */
public final class NameValue {

  private final String name;
  private final long value;

  /** Creates a name/value pair. */
  public NameValue(String name, long value) {
    this.name = Objects.requireNonNull(name, "name");
    this.value = value;
  }

  /** The name. */
  public String getName() {
    return name;
  }

  /** The count. */
  public long getValue() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof NameValue)) {
      return false;
    }
    NameValue other = (NameValue) o;
    return value == other.value && name.equals(other.name);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, value);
  }

  @Override
  public String toString() {
    return name + "=" + value;
  }
}
