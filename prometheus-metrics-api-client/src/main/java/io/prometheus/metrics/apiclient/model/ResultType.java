package io.prometheus.metrics.apiclient.model;

/**
 * The {@code resultType} of a query response — the Java counterpart of {@code client_golang}'s
 * {@code model.ValueType}.
 */
public enum ResultType {
  VECTOR("vector"),
  MATRIX("matrix"),
  SCALAR("scalar"),
  STRING("string");

  private final String jsonName;

  ResultType(String jsonName) {
    this.jsonName = jsonName;
  }

  /** The name used on the wire, e.g. {@code "vector"}. */
  public String getJsonName() {
    return jsonName;
  }

  /** Resolves a wire name like {@code "matrix"} to the corresponding constant. */
  public static ResultType fromJsonName(String name) {
    for (ResultType type : values()) {
      if (type.jsonName.equals(name)) {
        return type;
      }
    }
    throw new IllegalArgumentException("unknown resultType: " + name);
  }
}
