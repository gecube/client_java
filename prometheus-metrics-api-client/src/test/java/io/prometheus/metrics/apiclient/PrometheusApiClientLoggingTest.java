package io.prometheus.metrics.apiclient;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * Retry logging goes through the class's static JUL logger — global state — so this test lives in
 * its own {@link Isolated} class: under parallel execution, retries from other tests would
 * otherwise pollute the captured records.
 */
@Isolated
class PrometheusApiClientLoggingTest {

  private static final String VECTOR_BODY =
      "{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":"
          + "[{\"metric\":{\"__name__\":\"up\",\"job\":\"api\"},\"value\":[1784144612.388,\"1\"]}]}}";

  private HttpServer server;

  @BeforeEach
  void startServer() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.start();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  @Test
  void retriesAreLoggedAtFineLevel() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    server.createContext(
        "/",
        exchange -> {
          if (calls.incrementAndGet() < 3) {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
            return;
          }
          byte[] body = VECTOR_BODY.getBytes(UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.getResponseBody().close();
        });
    List<LogRecord> records = Collections.synchronizedList(new ArrayList<>());
    Handler handler =
        new Handler() {
          @Override
          public void publish(LogRecord record) {
            records.add(record);
          }

          @Override
          public void flush() {}

          @Override
          public void close() {}
        };
    handler.setLevel(Level.FINE);
    Logger clientLogger = Logger.getLogger(PrometheusApiClient.class.getName());
    Level previousLevel = clientLogger.getLevel();
    clientLogger.addHandler(handler);
    clientLogger.setLevel(Level.FINE);
    try {
      PrometheusApiClient client =
          PrometheusApiClient.builder()
              .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
              .maxRetries(3)
              .retryBackoff(Duration.ofMillis(1))
              .build();
      assertThat(client.query("up").asVector().getSamples()).hasSize(1);
    } finally {
      clientLogger.removeHandler(handler);
      clientLogger.setLevel(previousLevel);
    }
    assertThat(records).hasSize(2);
    assertThat(records.get(0).getLevel()).isEqualTo(Level.FINE);
    assertThat(records.get(0).getMessage())
        .contains("/api/v1/query")
        .contains("503")
        .contains("attempt 1 of 3");
  }
}
