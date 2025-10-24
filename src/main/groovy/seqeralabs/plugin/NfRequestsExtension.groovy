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
import nextflow.Session
import nextflow.plugin.extension.Function
import nextflow.plugin.extension.PluginExtensionPoint

import java.util.concurrent.CompletableFuture
import java.util.concurrent.Callable

/**
 * Provides HTTP/HTTPS request functions for Nextflow workflows.
 *
 * Supports synchronous and asynchronous requests with connection pooling,
 * custom headers, timeouts, SSL configuration, and automatic response parsing.
 *
 * @author Seqera Labs
 */
@Slf4j
@CompileStatic
class NfRequestsExtension extends PluginExtensionPoint {

    private RequestPoolManager poolManager
    private int defaultConnectTimeout = 10000  // 10 seconds
    private int defaultReadTimeout = 30000     // 30 seconds
    private boolean defaultFollowRedirects = true
    private String defaultUserAgent = "nf-requests/0.1.0"

    @Override
    protected void init(Session session) {
        log.debug "Initializing nf-requests plugin"

        // Read configuration from session config
        def config = session.config?.navigate('requests') as Map

        int poolSize = config?.poolSize as Integer ?: 10
        poolManager = new RequestPoolManager(poolSize)

        // Set default timeouts from config
        if (config?.connectTimeout) {
            defaultConnectTimeout = config.connectTimeout as int
        }
        if (config?.readTimeout) {
            defaultReadTimeout = config.readTimeout as int
        }
        if (config?.containsKey('followRedirects')) {
            defaultFollowRedirects = config.followRedirects as boolean
        }
        if (config?.userAgent) {
            defaultUserAgent = config.userAgent as String
        }

        log.info "nf-requests initialized: poolSize=${poolSize}, connectTimeout=${defaultConnectTimeout}ms, readTimeout=${defaultReadTimeout}ms"

        // Register shutdown hook to clean up thread pool
        Runtime.getRuntime().addShutdownHook(new Thread({
            log.debug "Shutting down nf-requests plugin"
            poolManager.shutdown()
        }))
    }

    /**
     * Makes a synchronous HTTP request.
     *
     * @param url The target URL
     * @param opts Options map (method, headers, body, connectTimeout, readTimeout, ssl, etc.)
     * @return HttpURLConnection with the response
     */
    @Function
    HttpURLConnection request(String url, Map opts = [:]) {
        log.debug "Making synchronous request to: ${url}"

        try {
            // Apply defaults
            Map<String, Object> options = applyDefaults(opts)

            // Build and execute request
            HttpRequestBuilder builder = HttpRequestBuilder.fromOpts(url, options)
            HttpURLConnection connection = builder.build()

            // Connect and get response (triggers the actual HTTP call)
            connection.connect()

            log.trace "Request completed: ${url}, status=${connection.getResponseCode()}"
            return connection
        } catch (Exception e) {
            log.error("Request failed: ${url}", e)
            throw new RuntimeException("HTTP request failed: ${e.message}", e)
        }
    }

    /**
     * Makes an asynchronous HTTP request using the connection pool.
     *
     * @param url The target URL
     * @param opts Options map (method, headers, body, connectTimeout, readTimeout, ssl, etc.)
     * @return CompletableFuture<HttpURLConnection> that completes with the response
     */
    @Function
    CompletableFuture<HttpURLConnection> asyncRequest(String url, Map opts = [:]) {
        log.debug "Making async request to: ${url}"

        Map<String, Object> options = applyDefaults(opts)

        return poolManager.executeAsync({
            HttpRequestBuilder builder = HttpRequestBuilder.fromOpts(url, options)
            HttpURLConnection connection = builder.build()
            connection.connect()
            log.trace "Async request completed: ${url}, status=${connection.getResponseCode()}"
            return connection
        } as Callable<HttpURLConnection>)
    }

    /**
     * Makes multiple HTTP requests in parallel using the connection pool.
     *
     * @param urls List of URLs or list of [url, opts] tuples
     * @param opts Default options to apply to all requests
     * @return List of HttpURLConnection responses (in the same order as input)
     */
    @Function
    List<HttpURLConnection> requestAll(List urls, Map opts = [:]) {
        log.debug "Making batch request to ${urls.size()} URLs"

        List<Callable<HttpURLConnection>> tasks = urls.collect { item ->
            String url
            Map itemOpts = opts

            // Handle both simple URL strings and [url, opts] tuples
            if (item instanceof List && item.size() >= 2) {
                url = item[0] as String
                itemOpts = (item[1] as Map) + opts  // Merge with defaults
            } else {
                url = item as String
            }

            Map<String, Object> options = applyDefaults(itemOpts)

            return {
                HttpRequestBuilder builder = HttpRequestBuilder.fromOpts(url, options)
                HttpURLConnection connection = builder.build()
                connection.connect()
                log.trace "Batch request completed: ${url}, status=${connection.getResponseCode()}"
                return connection
            } as Callable<HttpURLConnection>
        }

        try {
            CompletableFuture<List<HttpURLConnection>> future = poolManager.executeAll(tasks)
            return future.get()  // Block until all requests complete
        } catch (Exception e) {
            log.error("Batch request failed", e)
            throw new RuntimeException("Batch request failed: ${e.message}", e)
        }
    }

    /**
     * Makes an HTTP request and automatically parses the JSON response.
     *
     * @param url The target URL
     * @param opts Options map (method, headers, body, connectTimeout, readTimeout, ssl, etc.)
     * @return Parsed JSON object (Map, List, or primitive)
     */
    @Function
    Object requestJson(String url, Map opts = [:]) {
        log.debug "Making JSON request to: ${url}"

        try {
            HttpURLConnection connection = request(url, opts)
            Object result = ResponseParser.parseJson(connection)
            connection.disconnect()
            return result
        } catch (Exception e) {
            log.error("JSON request failed: ${url}", e)
            throw new RuntimeException("JSON request failed: ${e.message}", e)
        }
    }

    /**
     * Makes an HTTP request and returns the response as text.
     *
     * @param url The target URL
     * @param opts Options map (method, headers, body, connectTimeout, readTimeout, ssl, encoding, etc.)
     * @return Response text
     */
    @Function
    String requestText(String url, Map opts = [:]) {
        log.debug "Making text request to: ${url}"

        try {
            HttpURLConnection connection = request(url, opts)
            String encoding = opts.encoding as String
            String result = ResponseParser.getText(connection, encoding)
            connection.disconnect()
            return result
        } catch (Exception e) {
            log.error("Text request failed: ${url}", e)
            throw new RuntimeException("Text request failed: ${e.message}", e)
        }
    }

    /**
     * Makes an async HTTP request and automatically parses the JSON response.
     *
     * @param url The target URL
     * @param opts Options map (method, headers, body, connectTimeout, readTimeout, ssl, etc.)
     * @return CompletableFuture that completes with the parsed JSON
     */
    @Function
    CompletableFuture<Object> asyncRequestJson(String url, Map opts = [:]) {
        log.debug "Making async JSON request to: ${url}"

        return asyncRequest(url, opts).thenApply({ HttpURLConnection connection ->
            try {
                Object result = ResponseParser.parseJson(connection)
                connection.disconnect()
                return result
            } catch (Exception e) {
                log.error("Async JSON parsing failed: ${url}", e)
                throw new RuntimeException("JSON parsing failed: ${e.message}", e)
            }
        })
    }

    /**
     * Makes an async HTTP request and returns the response as text.
     *
     * @param url The target URL
     * @param opts Options map (method, headers, body, connectTimeout, readTimeout, ssl, encoding, etc.)
     * @return CompletableFuture that completes with the response text
     */
    @Function
    CompletableFuture<String> asyncRequestText(String url, Map opts = [:]) {
        log.debug "Making async text request to: ${url}"

        String encoding = opts.encoding as String
        return asyncRequest(url, opts).thenApply({ HttpURLConnection connection ->
            try {
                String result = ResponseParser.getText(connection, encoding)
                connection.disconnect()
                return result
            } catch (Exception e) {
                log.error("Async text parsing failed: ${url}", e)
                throw new RuntimeException("Text parsing failed: ${e.message}", e)
            }
        })
    }

    /**
     * Applies default configuration values to request options.
     *
     * @param opts User-provided options
     * @return Options with defaults applied
     */
    private Map<String, Object> applyDefaults(Map opts) {
        Map<String, Object> result = new HashMap<>(opts ?: [:])

        if (!result.containsKey('connectTimeout')) {
            result.connectTimeout = defaultConnectTimeout
        }
        if (!result.containsKey('readTimeout')) {
            result.readTimeout = defaultReadTimeout
        }
        if (!result.containsKey('followRedirects')) {
            result.followRedirects = defaultFollowRedirects
        }
        if (!result.containsKey('userAgent')) {
            result.userAgent = defaultUserAgent
        }

        return result
    }

    /**
     * Gets the current connection pool manager (for testing/debugging).
     *
     * @return The RequestPoolManager instance
     */
    protected RequestPoolManager getPoolManager() {
        return poolManager
    }
}
