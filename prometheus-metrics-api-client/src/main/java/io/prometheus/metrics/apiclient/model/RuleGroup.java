package io.prometheus.metrics.apiclient.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A group of rules from {@code /api/v1/rules}. */
public final class RuleGroup {

  private final String name;
  private final String file;
  private final double interval;
  private final List<Rule> rules;

  /** Creates a rule group. */
  public RuleGroup(String name, String file, double interval, List<Rule> rules) {
    this.name = Objects.requireNonNull(name, "name");
    this.file = Objects.requireNonNull(file, "file");
    this.interval = interval;
    this.rules =
        Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(rules, "rules")));
  }

  /** The group name. */
  public String getName() {
    return name;
  }

  /** The file the group was loaded from. */
  public String getFile() {
    return file;
  }

  /** The evaluation interval in seconds. */
  public double getInterval() {
    return interval;
  }

  /** The rules in this group, recording and alerting. */
  public List<Rule> getRules() {
    return rules;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof RuleGroup)) {
      return false;
    }
    RuleGroup other = (RuleGroup) o;
    return name.equals(other.name)
        && file.equals(other.file)
        && Double.compare(interval, other.interval) == 0
        && rules.equals(other.rules);
  }

  @Override
  public int hashCode() {
    return Objects.hash(name, file, interval, rules);
  }

  @Override
  public String toString() {
    return "RuleGroup{" + name + ", rules=" + rules.size() + "}";
  }
}
