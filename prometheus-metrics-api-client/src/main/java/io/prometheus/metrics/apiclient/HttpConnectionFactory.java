package io.prometheus.metrics.apiclient;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Creates the {@link HttpURLConnection} for each request, so callers can customize the transport —
 * most importantly TLS.
 *
 * <p>The default implementation is {@code url -> (HttpURLConnection) url.openConnection()}. Provide
 * your own via {@link PrometheusApiClient.Builder#connectionFactory(HttpConnectionFactory)} to
 * configure mutual TLS (an {@code SSLSocketFactory} built from a {@code KeyManager} holding the
 * client certificate), a custom trust store, a hostname verifier, or a proxy — none of which add a
 * dependency, since {@code javax.net.ssl} is part of the JDK. For example, for mutual TLS:
 *
 * <pre>{@code
 * SSLContext sslContext = SSLContext.getInstance("TLS");
 * sslContext.init(keyManagers, trustManagers, null); // keyManagers hold the client certificate
 * SSLSocketFactory socketFactory = sslContext.getSocketFactory();
 * PrometheusApiClient client = PrometheusApiClient.builder()
 *     .baseUrl("https://prometheus.example:9090")
 *     .connectionFactory(url -> {
 *       HttpURLConnection connection = (HttpURLConnection) url.openConnection();
 *       if (connection instanceof HttpsURLConnection) {
 *         ((HttpsURLConnection) connection).setSSLSocketFactory(socketFactory);
 *       }
 *       return connection;
 *     })
 *     .build();
 * }</pre>
 *
 * <p>Implementations are invoked concurrently from every thread using the client and must be
 * thread-safe.
 */
@FunctionalInterface
public interface HttpConnectionFactory {

  /** Opens a connection to the given URL. The client sets method, headers, and timeouts on it. */
  HttpURLConnection create(URL url) throws IOException;
}
