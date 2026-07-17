package io.prometheus.metrics.apiclient.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JsonTest {

  @Test
  @SuppressWarnings("unchecked")
  void parsesNestedDocument() {
    Map<String, Object> parsed =
        (Map<String, Object>)
            Json.parse("{\"a\": [1, 2.5, -3e2], \"b\": {\"c\": true, \"d\": null}}");
    assertThat((List<Object>) parsed.get("a")).containsExactly(1.0, 2.5, -300.0);
    Map<String, Object> nested = (Map<String, Object>) parsed.get("b");
    assertThat(nested.get("c")).isEqualTo(Boolean.TRUE);
    assertThat(nested).containsEntry("d", null);
  }

  @Test
  void parsesStringEscapes() {
    Object parsed = Json.parse("\"a\\\"b\\\\c\\n\\u0041\"");
    assertThat(parsed).isEqualTo("a\"b\\c\nA");
  }

  @Test
  void rejectsTrailingData() {
    assertThatThrownBy(() -> Json.parse("{} extra"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("trailing data");
  }

  @Test
  void rejectsTruncatedDocument() {
    assertThatThrownBy(() -> Json.parse("{\"a\": [1, 2")).isInstanceOf(RuntimeException.class);
  }

  @Test
  void rejectsDeeplyNestedInputWithoutStackOverflow() {
    // A malicious or malfunctioning backend must not be able to crash the parser with a
    // StackOverflowError; deep nesting is rejected as a plain parse error instead.
    StringBuilder deeplyNested = new StringBuilder();
    for (int i = 0; i < 5000; i++) {
      deeplyNested.append('[');
    }
    assertThatThrownBy(() -> Json.parse(deeplyNested.toString()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("nesting depth");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"+1", "01", "00.5", ".", "1.", ".5", "-", "-.5", "1e", "5e+", "1e-", "1.e5"})
  void rejectsMalformedNumbers(String document) {
    // The JSON number grammar forbids all of these; a greedy token + Double.parseDouble
    // used to accept most of them.
    assertThatThrownBy(() -> Json.parse(document))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("offset");
  }

  @Test
  void parsesValidEdgeNumbers() {
    assertThat(Json.parse("0")).isEqualTo(0.0);
    assertThat(Json.parse("-0")).isEqualTo(-0.0);
    assertThat(Json.parse("-0.5")).isEqualTo(-0.5);
    assertThat(Json.parse("1e10")).isEqualTo(1e10);
    assertThat(Json.parse("1E+10")).isEqualTo(1e10);
    assertThat(Json.parse("123.456e-7")).isEqualTo(123.456e-7);
  }

  @ParameterizedTest
  @ValueSource(strings = {"\"\\u+12f\"", "\"\\u12g4\"", "\"\\u003\"", "\"\\uzzzz\""})
  void rejectsBadUnicodeEscapes(String document) {
    // Integer.parseInt accepts a sign, so a "+12f" escape payload used to produce garbage.
    assertThatThrownBy(() -> Json.parse(document))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("offset");
  }

  @ParameterizedTest
  @ValueSource(strings = {"\"abc", "\"abc\\", "\"abc\\u12"})
  void rejectsUnterminatedStringWithParserError(String document) {
    // Input ending mid-string used to escape as a StringIndexOutOfBoundsException.
    assertThatThrownBy(() -> Json.parse(document))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unterminated string");
  }

  @Test
  void acceptsResponseShapedNesting() {
    // The real Prometheus envelope is only a few levels deep and must still parse.
    Object parsed =
        Json.parse(
            "{\"status\":\"success\",\"data\":{\"resultType\":\"matrix\","
                + "\"result\":[{\"metric\":{\"__name__\":\"up\"},\"values\":[[1.5,\"1\"]]}]}}");
    assertThat(parsed).isInstanceOf(Map.class);
  }
}
