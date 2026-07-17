package io.prometheus.metrics.apiclient.model;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;

/**
 * A list-shaped API result (series, label names, label values) together with the server's {@code
 * warnings} and {@code infos} annotations. It is an unmodifiable {@link List} of the values;
 * equality follows the {@code List} contract, so the warnings and infos do not take part in it.
 *
 * <p>Go returns warnings as a second return value on these calls; Java has no multiple returns, so
 * the warnings ride on the result — the same convention as {@link QueryResult}.
 *
 * @param <T> the element type
 */
public final class ListResult<T> extends AbstractList<T> implements RandomAccess {

  private final List<T> values;
  private final List<String> warnings;
  private final List<String> infos;

  /** Creates a list result. */
  public ListResult(List<T> values, List<String> warnings, List<String> infos) {
    this.values =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(values, "values")));
    this.warnings =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(warnings, "warnings")));
    this.infos =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(infos, "infos")));
  }

  /** The values; empty if nothing matched. */
  public List<T> getValues() {
    return values;
  }

  /** Server warnings attached to the response; empty if none. */
  public List<String> getWarnings() {
    return warnings;
  }

  /** Server info annotations attached to the response; empty if none. */
  public List<String> getInfos() {
    return infos;
  }

  /** The value at the given index. */
  @Override
  public T get(int index) {
    return values.get(index);
  }

  /** The number of values. */
  @Override
  public int size() {
    return values.size();
  }

  @Override
  public Iterator<T> iterator() {
    return values.iterator();
  }

  @Override
  public String toString() {
    return warnings.isEmpty() ? values.toString() : values + " (warnings: " + warnings + ")";
  }
}
