package io.prometheus.metrics.apiclient.model;

import java.util.Objects;

/**
 * Build information from {@code /api/v1/status/buildinfo} — the Java counterpart of {@code
 * client_golang}'s {@code v1.BuildinfoResult}.
 */
public final class BuildInfo {

  private final String version;
  private final String revision;
  private final String branch;
  private final String buildUser;
  private final String buildDate;
  private final String goVersion;

  /** Creates a build-info result. */
  public BuildInfo(
      String version,
      String revision,
      String branch,
      String buildUser,
      String buildDate,
      String goVersion) {
    this.version = version;
    this.revision = revision;
    this.branch = branch;
    this.buildUser = buildUser;
    this.buildDate = buildDate;
    this.goVersion = goVersion;
  }

  /** The Prometheus version, e.g. {@code "3.13.1"}. */
  public String getVersion() {
    return version;
  }

  /** The VCS revision. */
  public String getRevision() {
    return revision;
  }

  /** The VCS branch. */
  public String getBranch() {
    return branch;
  }

  /** The user that built the binary. */
  public String getBuildUser() {
    return buildUser;
  }

  /** The build date. */
  public String getBuildDate() {
    return buildDate;
  }

  /** The Go compiler version. */
  public String getGoVersion() {
    return goVersion;
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof BuildInfo)) {
      return false;
    }
    BuildInfo other = (BuildInfo) o;
    return version.equals(other.version)
        && revision.equals(other.revision)
        && branch.equals(other.branch)
        && buildUser.equals(other.buildUser)
        && buildDate.equals(other.buildDate)
        && goVersion.equals(other.goVersion);
  }

  @Override
  public int hashCode() {
    return Objects.hash(version, revision, branch, buildUser, buildDate, goVersion);
  }

  @Override
  public String toString() {
    return "BuildInfo{version="
        + version
        + ", revision="
        + revision
        + ", goVersion="
        + goVersion
        + "}";
  }
}
