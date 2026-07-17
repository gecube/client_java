package io.prometheus.metrics.apiclient.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * Minimal recursive-descent JSON parser, sufficient for Prometheus HTTP API responses.
 *
 * <p>Values map to {@code Map<String, Object>}, {@code List<Object>}, {@code String}, {@code
 * Double}, {@code Boolean}, and {@code null}. Internal — not part of the module's public API.
 */
public final class Json {

  // Prometheus API responses nest only a handful of levels deep; this cap keeps a malicious or
  // malfunctioning backend from causing a StackOverflowError with deeply nested input.
  private static final int MAX_DEPTH = 100;

  private final String input;
  private int pos;
  private int depth;

  private Json(String input) {
    this.input = input;
  }

  /** Parses a complete JSON document; the result is null for a literal {@code null} document. */
  @Nullable
  public static Object parse(String text) {
    Json parser = new Json(text);
    Object value = parser.value();
    parser.skipWhitespace();
    if (parser.pos < parser.input.length()) {
      throw parser.error("trailing data");
    }
    return value;
  }

  private IllegalArgumentException error(String message) {
    return new IllegalArgumentException("JSON error at offset " + pos + ": " + message);
  }

  private void enter() {
    if (++depth > MAX_DEPTH) {
      throw error("maximum nesting depth exceeded");
    }
  }

  private void skipWhitespace() {
    while (pos < input.length() && Character.isWhitespace(input.charAt(pos))) {
      pos++;
    }
  }

  private char peek() {
    if (pos >= input.length()) {
      throw error("unexpected end of input");
    }
    return input.charAt(pos);
  }

  @Nullable
  private Object value() {
    skipWhitespace();
    char c = peek();
    if (c == '{') {
      return object();
    }
    if (c == '[') {
      return array();
    }
    if (c == '"') {
      return string();
    }
    if (c == 't') {
      return literal("true", true);
    }
    if (c == 'f') {
      return literal("false", false);
    }
    if (c == 'n') {
      return literal("null", null);
    }
    return number();
  }

  @Nullable
  private Object literal(String word, @Nullable Object result) {
    if (!input.startsWith(word, pos)) {
      throw error("expected " + word);
    }
    pos += word.length();
    return result;
  }

  private Map<String, Object> object() {
    enter();
    Map<String, Object> map = new LinkedHashMap<>();
    pos++; // '{'
    skipWhitespace();
    if (peek() == '}') {
      pos++;
      depth--;
      return map;
    }
    while (true) {
      skipWhitespace();
      final String key = string();
      skipWhitespace();
      if (peek() != ':') {
        throw error("expected ':'");
      }
      pos++;
      map.put(key, value());
      skipWhitespace();
      char c = peek();
      pos++;
      if (c == '}') {
        depth--;
        return map;
      }
      if (c != ',') {
        throw error("expected ',' or '}'");
      }
    }
  }

  private List<Object> array() {
    enter();
    List<Object> list = new ArrayList<>();
    pos++; // '['
    skipWhitespace();
    if (peek() == ']') {
      pos++;
      depth--;
      return list;
    }
    while (true) {
      list.add(value());
      skipWhitespace();
      char c = peek();
      pos++;
      if (c == ']') {
        depth--;
        return list;
      }
      if (c != ',') {
        throw error("expected ',' or ']'");
      }
    }
  }

  private String string() {
    if (peek() != '"') {
      throw error("expected string");
    }
    pos++;
    StringBuilder builder = new StringBuilder();
    while (true) {
      if (pos >= input.length()) {
        throw error("unterminated string");
      }
      char c = input.charAt(pos++);
      if (c == '"') {
        return builder.toString();
      }
      if (c != '\\') {
        builder.append(c);
        continue;
      }
      if (pos >= input.length()) {
        throw error("unterminated string");
      }
      char escape = input.charAt(pos++);
      switch (escape) {
        case '"':
          builder.append('"');
          break;
        case '\\':
          builder.append('\\');
          break;
        case '/':
          builder.append('/');
          break;
        case 'b':
          builder.append('\b');
          break;
        case 'f':
          builder.append('\f');
          break;
        case 'n':
          builder.append('\n');
          break;
        case 'r':
          builder.append('\r');
          break;
        case 't':
          builder.append('\t');
          break;
        case 'u':
          // Exactly 4 hex digits; Integer.parseInt would also accept a signed payload like
          // "+12f" and produce garbage.
          if (pos + 4 > input.length()) {
            throw error("unterminated string");
          }
          builder.append(
              (char)
                  ((hexDigit(input.charAt(pos)) << 12)
                      | (hexDigit(input.charAt(pos + 1)) << 8)
                      | (hexDigit(input.charAt(pos + 2)) << 4)
                      | hexDigit(input.charAt(pos + 3))));
          pos += 4;
          break;
        default:
          throw error("bad escape \\" + escape);
      }
    }
  }

  private int hexDigit(char c) {
    if (c >= '0' && c <= '9') {
      return c - '0';
    }
    if (c >= 'a' && c <= 'f') {
      return c - 'a' + 10;
    }
    if (c >= 'A' && c <= 'F') {
      return c - 'A' + 10;
    }
    throw error("bad \\u escape");
  }

  // Strict JSON number grammar: -?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?. A greedy
  // token + Double.parseDouble would also accept non-JSON forms like "+1", "01", "1.", or "1e".
  private Object number() {
    int start = pos;
    if (peek() == '-') {
      pos++;
    }
    if (pos >= input.length() || !isDigit(input.charAt(pos))) {
      if (pos == start) {
        // Not even the start of a number: any unexpected value (a bare word, a leading '+'
        // or '.', ...).
        throw error("expected value");
      }
      throw error("malformed number"); // a lone '-'
    }
    if (input.charAt(pos) == '0') {
      pos++; // a leading zero must stand alone: "0", "0.5", not "01"
    } else {
      skipDigits();
    }
    if (pos < input.length() && isDigit(input.charAt(pos))) {
      throw error("malformed number"); // leading zero, e.g. "01" or "00.5"
    }
    if (pos < input.length() && input.charAt(pos) == '.') {
      pos++;
      if (pos >= input.length() || !isDigit(input.charAt(pos))) {
        throw error("malformed number"); // trailing '.', e.g. "1."
      }
      skipDigits();
    }
    if (pos < input.length() && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
      pos++;
      if (pos < input.length() && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) {
        pos++;
      }
      if (pos >= input.length() || !isDigit(input.charAt(pos))) {
        throw error("malformed number"); // incomplete exponent, e.g. "1e" or "5e+"
      }
      skipDigits();
    }
    return Double.parseDouble(input.substring(start, pos));
  }

  private void skipDigits() {
    while (pos < input.length() && isDigit(input.charAt(pos))) {
      pos++;
    }
  }

  private static boolean isDigit(char c) {
    return c >= '0' && c <= '9';
  }
}
