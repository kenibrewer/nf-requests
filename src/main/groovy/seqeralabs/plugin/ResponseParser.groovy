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

import groovy.json.JsonSlurper
import groovy.transform.CompileStatic
import groovy.util.logging.Slf4j

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Utility class for parsing HTTP response content.
 *
 * Provides methods to parse JSON, extract text with proper encoding,
 * and handle various response content types.
 *
 * @author Seqera Labs
 */
@Slf4j
@CompileStatic
class ResponseParser {

    /**
     * Parses a JSON response from an HttpURLConnection.
     *
     * @param connection The HTTP connection with the response
     * @return The parsed JSON object (Map, List, or primitive)
     * @throws IOException If an I/O error occurs
     */
    static Object parseJson(HttpURLConnection connection) throws IOException {
        String text = getText(connection)

        try {
            JsonSlurper slurper = new JsonSlurper()
            return slurper.parseText(text)
        } catch (Exception e) {
            log.error "Failed to parse JSON response: ${e.message}"
            throw new IOException("Failed to parse JSON response", e)
        }
    }

    /**
     * Extracts text from an HttpURLConnection response with automatic charset detection.
     *
     * @param connection The HTTP connection with the response
     * @return The response text
     * @throws IOException If an I/O error occurs
     */
    static String getText(HttpURLConnection connection) throws IOException {
        return getText(connection, null)
    }

    /**
     * Extracts text from an HttpURLConnection response with specified encoding.
     *
     * @param connection The HTTP connection with the response
     * @param encoding The character encoding to use (null for auto-detection)
     * @return The response text
     * @throws IOException If an I/O error occurs
     */
    static String getText(HttpURLConnection connection, String encoding) throws IOException {
        InputStream inputStream = null
        try {
            // Check response code to determine which stream to use
            int responseCode = connection.getResponseCode()

            if (responseCode >= 200 && responseCode < 400) {
                inputStream = connection.getInputStream()
            } else {
                // For error responses, try to read from error stream
                inputStream = connection.getErrorStream()
                if (inputStream == null) {
                    inputStream = connection.getInputStream()
                }
            }

            // Detect charset after we've determined the stream to use
            Charset charset = encoding ? Charset.forName(encoding) : detectCharsetSafe(connection, responseCode)

            return inputStream.getText(charset.name())
        } finally {
            inputStream?.close()
        }
    }

    /**
     * Gets the raw response bytes from an HttpURLConnection.
     *
     * @param connection The HTTP connection with the response
     * @return The response bytes
     * @throws IOException If an I/O error occurs
     */
    static byte[] getBytes(HttpURLConnection connection) throws IOException {
        InputStream inputStream = null
        ByteArrayOutputStream buffer = new ByteArrayOutputStream()

        try {
            int responseCode = connection.getResponseCode()

            if (responseCode >= 200 && responseCode < 400) {
                inputStream = connection.getInputStream()
            } else {
                inputStream = connection.getErrorStream()
                if (inputStream == null) {
                    inputStream = connection.getInputStream()
                }
            }

            byte[] data = new byte[8192]
            int bytesRead
            while ((bytesRead = inputStream.read(data, 0, data.length)) != -1) {
                buffer.write(data, 0, bytesRead)
            }

            return buffer.toByteArray()
        } finally {
            inputStream?.close()
        }
    }

    /**
     * Gets the response code from an HttpURLConnection.
     *
     * @param connection The HTTP connection with the response
     * @return The HTTP response code
     * @throws IOException If an I/O error occurs
     */
    static int getResponseCode(HttpURLConnection connection) throws IOException {
        return connection.getResponseCode()
    }

    /**
     * Gets response headers as a map.
     *
     * @param connection The HTTP connection with the response
     * @return Map of header names to values
     */
    static Map<String, List<String>> getHeaders(HttpURLConnection connection) {
        return connection.getHeaderFields()
    }

    /**
     * Gets a specific response header value.
     *
     * @param connection The HTTP connection with the response
     * @param name The header name (case-insensitive)
     * @return The header value, or null if not found
     */
    static String getHeader(HttpURLConnection connection, String name) {
        return connection.getHeaderField(name)
    }

    /**
     * Checks if the response was successful (2xx status code).
     *
     * @param connection The HTTP connection with the response
     * @return true if response code is 2xx, false otherwise
     * @throws IOException If an I/O error occurs
     */
    static boolean isSuccess(HttpURLConnection connection) throws IOException {
        int code = connection.getResponseCode()
        return code >= 200 && code < 300
    }

    /**
     * Detects the character encoding from the Content-Type header.
     *
     * @param connection The HTTP connection with the response
     * @return The detected Charset, or UTF-8 as default
     */
    private static Charset detectCharset(HttpURLConnection connection) {
        String contentType = connection.getContentType()

        if (contentType) {
            // Look for charset parameter in Content-Type header
            // Example: "text/html; charset=utf-8"
            String[] parts = contentType.split(';')
            for (String part : parts) {
                String trimmed = part.trim()
                if (trimmed.toLowerCase().startsWith('charset=')) {
                    String charsetName = trimmed.substring(8).trim()
                    // Remove quotes if present
                    charsetName = charsetName.replaceAll('^["\']|["\']$', '')

                    try {
                        return Charset.forName(charsetName)
                    } catch (Exception e) {
                        log.warn "Unsupported charset: ${charsetName}, using UTF-8"
                    }
                }
            }
        }

        log.trace "No charset found in Content-Type, using UTF-8"
        return StandardCharsets.UTF_8
    }

    /**
     * Safely detects charset without calling methods that might fail on error responses.
     *
     * @param connection The HTTP connection
     * @param responseCode The HTTP response code
     * @return The detected Charset, or UTF-8 as default
     */
    private static Charset detectCharsetSafe(HttpURLConnection connection, int responseCode) {
        try {
            // For successful responses, use normal detection
            if (responseCode >= 200 && responseCode < 400) {
                return detectCharset(connection)
            }

            // For error responses, try to get Content-Type header directly without triggering getInputStream()
            String contentType = connection.getHeaderField('Content-Type')
            if (contentType) {
                String[] parts = contentType.split(';')
                for (String part : parts) {
                    String trimmed = part.trim()
                    if (trimmed.toLowerCase().startsWith('charset=')) {
                        String charsetName = trimmed.substring(8).trim()
                        charsetName = charsetName.replaceAll('^["\']|["\']$', '')

                        try {
                            return Charset.forName(charsetName)
                        } catch (Exception e) {
                            log.warn "Unsupported charset: ${charsetName}, using UTF-8"
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.debug "Could not detect charset, using UTF-8: ${e.message}"
        }

        return StandardCharsets.UTF_8
    }

    /**
     * Creates a response map with common properties.
     *
     * @param connection The HTTP connection with the response
     * @param includeBody Whether to include the response body
     * @return Map with response properties
     * @throws IOException If an I/O error occurs
     */
    static Map<String, Object> toMap(HttpURLConnection connection, boolean includeBody = true) throws IOException {
        Map<String, Object> result = [
            statusCode: connection.getResponseCode(),
            statusMessage: connection.getResponseMessage(),
            headers: connection.getHeaderFields(),
            contentType: connection.getContentType(),
            contentLength: connection.getContentLength(),
            url: connection.getURL().toString()
        ]

        if (includeBody) {
            result.body = getText(connection)
        }

        return result
    }
}
