/*
 * Copyright 2025, Seqera Labs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package seqeralabs.plugin

import groovy.transform.CompileStatic
import groovy.util.logging.Slf4j

import javax.net.ssl.HttpsURLConnection
import java.lang.reflect.Field

/**
 * Builder class for creating and configuring HTTP requests.
 *
 * Provides a fluent API for setting up HttpURLConnection objects with
 * various options including method, headers, body, timeouts, and SSL configuration.
 *
 * @author Seqera Labs
 */
@Slf4j
@CompileStatic
class HttpRequestBuilder {

    private String url
    private String method = 'GET'
    private Map<String, String> headers = [:]
    private String body
    private int connectTimeout = 10000  // 10 seconds default
    private int readTimeout = 30000     // 30 seconds default
    private boolean followRedirects = true
    private String userAgent = "nf-requests/0.1.0"
    private Map<String, Object> sslConfig = [:]

    /**
     * Creates a new HttpRequestBuilder for the given URL.
     *
     * @param url The target URL
     */
    HttpRequestBuilder(String url) {
        this.url = url
    }

    /**
     * Sets the HTTP method.
     *
     * @param method The HTTP method (GET, POST, PUT, DELETE, etc.)
     * @return This builder for chaining
     */
    HttpRequestBuilder method(String method) {
        this.method = method?.toUpperCase() ?: 'GET'
        return this
    }

    /**
     * Sets a single header.
     *
     * @param name Header name
     * @param value Header value
     * @return This builder for chaining
     */
    HttpRequestBuilder header(String name, String value) {
        this.headers[name] = value
        return this
    }

    /**
     * Sets multiple headers.
     *
     * @param headers Map of header name-value pairs
     * @return This builder for chaining
     */
    HttpRequestBuilder headers(Map<String, String> headers) {
        if (headers) {
            this.headers.putAll(headers)
        }
        return this
    }

    /**
     * Sets the request body.
     *
     * @param body The request body as a string
     * @return This builder for chaining
     */
    HttpRequestBuilder body(String body) {
        this.body = body
        return this
    }

    /**
     * Sets the connection timeout in milliseconds.
     *
     * @param timeout Timeout in milliseconds
     * @return This builder for chaining
     */
    HttpRequestBuilder connectTimeout(int timeout) {
        this.connectTimeout = timeout
        return this
    }

    /**
     * Sets the read timeout in milliseconds.
     *
     * @param timeout Timeout in milliseconds
     * @return This builder for chaining
     */
    HttpRequestBuilder readTimeout(int timeout) {
        this.readTimeout = timeout
        return this
    }

    /**
     * Sets whether to follow redirects.
     *
     * @param follow true to follow redirects, false otherwise
     * @return This builder for chaining
     */
    HttpRequestBuilder followRedirects(boolean follow) {
        this.followRedirects = follow
        return this
    }

    /**
     * Sets the User-Agent header.
     *
     * @param userAgent The User-Agent string
     * @return This builder for chaining
     */
    HttpRequestBuilder userAgent(String userAgent) {
        this.userAgent = userAgent
        return this
    }

    /**
     * Sets SSL configuration options.
     *
     * @param config Map of SSL configuration options
     * @return This builder for chaining
     */
    HttpRequestBuilder sslConfig(Map<String, Object> config) {
        if (config) {
            this.sslConfig.putAll(config)
        }
        return this
    }

    /**
     * Sets the HTTP method on a connection, using reflection to support non-standard
     * methods like PATCH that are not supported by HttpURLConnection.setRequestMethod().
     *
     * @param connection The HTTP connection
     * @param method The HTTP method to set
     */
    private static void setHttpMethod(HttpURLConnection connection, String method) throws IOException {
        try {
            connection.setRequestMethod(method)
        } catch (ProtocolException e) {
            // Java's HttpURLConnection doesn't support PATCH natively, use reflection
            try {
                Field methodField
                HttpURLConnection delegate = connection

                // Handle HttpsURLConnectionImpl which wraps the delegate
                if (connection.class.name == 'sun.net.www.protocol.https.HttpsURLConnectionImpl') {
                    Field delegateField = connection.class.getDeclaredField('delegate')
                    delegateField.setAccessible(true)
                    delegate = delegateField.get(connection) as HttpURLConnection
                }

                // Set the method field directly
                methodField = HttpURLConnection.class.getDeclaredField('method')
                methodField.setAccessible(true)
                methodField.set(delegate, method)
            } catch (Exception reflectionException) {
                throw new IOException("Failed to set HTTP method: ${method}", reflectionException)
            }
        }
    }

    /**
     * Builds and returns the configured HttpURLConnection.
     *
     * @return The configured HttpURLConnection
     * @throws IOException If an I/O error occurs
     */
    HttpURLConnection build() throws IOException {
        log.debug "Building HTTP request: ${method} ${url}"

        URL urlObject = new URL(url)
        HttpURLConnection connection = (HttpURLConnection) urlObject.openConnection()

        // Set HTTP method (use reflection for PATCH support)
        setHttpMethod(connection, method)

        // Set timeouts
        connection.setConnectTimeout(connectTimeout)
        connection.setReadTimeout(readTimeout)

        // Set redirect behavior
        connection.setInstanceFollowRedirects(followRedirects)

        // Set User-Agent
        connection.setRequestProperty('User-Agent', userAgent)

        // Set custom headers
        headers.each { name, value ->
            connection.setRequestProperty(name, value)
        }

        // Configure SSL if HTTPS
        if (connection instanceof HttpsURLConnection && sslConfig) {
            SSLConfigurer.configure((HttpsURLConnection) connection, sslConfig)
        }

        // Set request body if provided
        if (body) {
            connection.setDoOutput(true)

            // Set Content-Type if not already set
            if (!headers.containsKey('Content-Type')) {
                connection.setRequestProperty('Content-Type', 'application/x-www-form-urlencoded')
            }

            // Set Content-Length using both methods for compatibility
            byte[] bodyBytes = body.getBytes('UTF-8')
            int contentLength = bodyBytes.length
            connection.setRequestProperty('Content-Length', String.valueOf(contentLength))
            connection.setFixedLengthStreamingMode(contentLength)

            // Write body
            connection.getOutputStream().withCloseable { os ->
                os.write(bodyBytes)
                os.flush()
            }
        }

        log.trace "HTTP request configured: method=${method}, timeout=${connectTimeout}ms/${readTimeout}ms"
        return connection
    }

    /**
     * Factory method to create a builder from options map.
     *
     * @param url The target URL
     * @param opts Options map
     * @return A configured HttpRequestBuilder
     */
    static HttpRequestBuilder fromOpts(String url, Map opts = [:]) {
        HttpRequestBuilder builder = new HttpRequestBuilder(url)

        // Handle null opts
        if (opts == null) {
            return builder
        }

        if (opts.method) {
            builder.method(opts.method as String)
        }

        if (opts.headers) {
            builder.headers(opts.headers as Map<String, String>)
        }

        if (opts.body) {
            builder.body(opts.body as String)
        }

        if (opts.connectTimeout) {
            builder.connectTimeout(opts.connectTimeout as int)
        }

        if (opts.readTimeout) {
            builder.readTimeout(opts.readTimeout as int)
        }

        if (opts.containsKey('followRedirects')) {
            builder.followRedirects(opts.followRedirects as boolean)
        }

        if (opts.userAgent) {
            builder.userAgent(opts.userAgent as String)
        }

        if (opts.ssl) {
            builder.sslConfig(opts.ssl as Map<String, Object>)
        }

        return builder
    }
}
