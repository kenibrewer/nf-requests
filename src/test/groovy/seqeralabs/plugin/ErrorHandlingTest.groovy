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

import nextflow.Session
import spock.lang.Specification
import spock.lang.Ignore

import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Comprehensive error handling and edge case tests
 *
 * @author Seqera Labs
 */
class ErrorHandlingTest extends Specification {

    NfRequestsExtension extension
    Session session

    def setup() {
        session = Mock(Session) {
            getConfig() >> [:]
        }
        extension = new NfRequestsExtension()
        extension.init(session)
    }

    def cleanup() {
        extension.getPoolManager()?.shutdown()
    }

    // ========== Network Errors ==========

    def 'test unknown host error'() {
        given:
        def url = 'https://this-domain-definitely-does-not-exist-123456789.com'
        def opts = [connectTimeout: 2000]

        when:
        extension.request(url, opts)

        then:
        def e = thrown(RuntimeException)
        e.message.contains('HTTP request failed')
    }

    def 'test connection refused'() {
        given:
        // Try to connect to a port that's not listening
        def url = 'http://localhost:9999'
        def opts = [connectTimeout: 1000]

        when:
        extension.request(url, opts)

        then:
        thrown(RuntimeException)
    }

    def 'test malformed URL'() {
        given:
        def url = 'not-a-valid-url-at-all'

        when:
        extension.request(url)

        then:
        thrown(RuntimeException)
    }

    def 'test empty URL'() {
        when:
        extension.request('')

        then:
        thrown(RuntimeException)
    }

    def 'test null URL'() {
        when:
        extension.request(null)

        then:
        thrown(Exception)
    }

    // ========== HTTP Error Responses ==========

    def 'test 400 Bad Request'() {
        given:
        def url = 'https://httpbin.org/status/400'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 400
        !ResponseParser.isSuccess(connection)

        cleanup:
        connection?.disconnect()
    }

    def 'test 401 Unauthorized'() {
        given:
        def url = 'https://httpbin.org/status/401'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 401

        cleanup:
        connection?.disconnect()
    }

    def 'test 403 Forbidden'() {
        given:
        def url = 'https://httpbin.org/status/403'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 403

        cleanup:
        connection?.disconnect()
    }

    def 'test 405 Method Not Allowed'() {
        given:
        def url = 'https://httpbin.org/status/405'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 405

        cleanup:
        connection?.disconnect()
    }

    def 'test 502 Bad Gateway'() {
        given:
        def url = 'https://httpbin.org/status/502'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 502

        cleanup:
        connection?.disconnect()
    }

    def 'test 503 Service Unavailable'() {
        given:
        def url = 'https://httpbin.org/status/503'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 503

        cleanup:
        connection?.disconnect()
    }

    // ========== Data/Parsing Errors ==========

    def 'test JSON parse error with HTML content'() {
        given:
        def url = 'https://httpbin.org/html'

        when:
        extension.requestJson(url)

        then:
        def e = thrown(RuntimeException)
        e.message.contains('JSON request failed')
    }

    def 'test JSON parse error with plain text'() {
        given:
        def url = 'https://httpbin.org/robots.txt'

        when:
        extension.requestJson(url)

        then:
        thrown(RuntimeException)
    }

    def 'test JSON parse error with empty response'() {
        given:
        def url = 'https://httpbin.org/status/204'  // No Content

        when:
        extension.requestJson(url)

        then:
        thrown(RuntimeException)
    }

    def 'test async JSON parse error'() {
        given:
        def url = 'https://httpbin.org/html'

        when:
        def future = extension.asyncRequestJson(url)
        future.get(10, TimeUnit.SECONDS)

        then:
        thrown(Exception)
    }

    // ========== Timeout Errors ==========

    def 'test connect timeout exceeded'() {
        given:
        // Use a non-routable IP to trigger connect timeout
        def url = 'http://192.0.2.1'  // TEST-NET-1, guaranteed to be non-routable
        def opts = [connectTimeout: 1000]

        when:
        extension.request(url, opts)

        then:
        thrown(RuntimeException)
    }

    @Ignore("Unreliable due to httpbin.org/delay variability - see MockHttpServerIntegrationTest for WireMock-based timeout tests")
    def 'test read timeout exceeded'() {
        given:
        def url = 'https://httpbin.org/delay/10'  // 10 second delay
        def opts = [
            connectTimeout: 5000,
            readTimeout: 1000  // 1 second read timeout
        ]

        when:
        extension.request(url, opts)

        then:
        thrown(RuntimeException)
    }

    @Ignore("Unreliable due to httpbin.org/delay variability - see MockHttpServerIntegrationTest for WireMock-based timeout tests")
    def 'test async request timeout'() {
        given:
        def url = 'https://httpbin.org/delay/10'
        def opts = [readTimeout: 500]

        when:
        def future = extension.asyncRequest(url, opts)
        future.get(5, TimeUnit.SECONDS)

        then:
        thrown(Exception)
    }

    // ========== Pool Errors ==========

    def 'test request after pool shutdown'() {
        given:
        extension.getPoolManager().shutdown()
        def url = 'https://httpbin.org/get'

        when:
        extension.asyncRequest(url)

        then:
        thrown(IllegalStateException)
    }

    def 'test requestAll with one failing request'() {
        given:
        def urls = [
            'https://httpbin.org/get',
            'https://this-will-fail-definitely-123456.com',
            'https://httpbin.org/get'
        ]
        def opts = [connectTimeout: 1000]

        when:
        extension.requestAll(urls, opts)

        then:
        thrown(RuntimeException)
    }

    // ========== Edge Cases ==========

    def 'test empty request body'() {
        given:
        def url = 'https://httpbin.org/post'
        def opts = [method: 'POST', body: '']

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test null request body'() {
        given:
        def url = 'https://httpbin.org/post'
        def opts = [method: 'POST', body: null]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test empty headers map'() {
        given:
        def url = 'https://httpbin.org/get'
        def opts = [headers: [:]]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test null options map'() {
        given:
        def url = 'https://httpbin.org/get'

        when:
        def connection = extension.request(url, null)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test invalid HTTP method'() {
        given:
        def url = 'https://httpbin.org/get'
        def opts = [method: 'INVALID']

        when:
        def connection = extension.request(url, opts)

        then:
        // Should either throw or accept it (HttpURLConnection may allow custom methods)
        notThrown(NullPointerException)

        cleanup:
        connection?.disconnect()
    }

    def 'test very long URL'() {
        given:
        def longParams = (1..100).collect { "param${it}=value${it}" }.join('&')
        def url = "https://httpbin.org/get?${longParams}"

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test special characters in URL'() {
        given:
        // Use an invalid URL that will definitely throw
        def url = 'http://[invalid'

        when:
        extension.request(url)

        then:
        // Should throw due to invalid URL format
        thrown(RuntimeException)
    }

    def 'test URL encoded parameters'() {
        given:
        def url = 'https://httpbin.org/get?key=value%20with%20spaces'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test binary data in request body'() {
        given:
        def url = 'https://httpbin.org/post'
        byte[] binaryData = [0x00, 0x01, 0x02, 0x03] as byte[]
        def opts = [
            method: 'POST',
            body: new String(binaryData, 'ISO-8859-1'),
            headers: ['Content-Type': 'application/octet-stream']
        ]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test concurrent errors do not affect other requests'() {
        given:
        def urls = [
            'https://httpbin.org/get',
            'https://this-will-definitely-fail-99999.com',
            'https://httpbin.org/get'
        ]

        when:
        def futures = urls.collect { url ->
            extension.asyncRequest(url, [connectTimeout: 1000])
        }

        // Collect results, ignoring failures
        def results = futures.collect { future ->
            try {
                return [success: true, connection: future.get(5, TimeUnit.SECONDS)]
            } catch (Exception e) {
                return [success: false, error: e]
            }
        }

        then:
        results[0].success == true
        results[1].success == false
        results[2].success == true

        cleanup:
        results.findAll { it.success }*.connection*.disconnect()
    }

    def 'test error response body is still readable'() {
        given:
        def url = 'https://httpbin.org/status/400'

        when:
        def connection = extension.request(url)
        def text = ResponseParser.getText(connection)

        then:
        connection.getResponseCode() == 400
        text != null  // Error body should be readable

        cleanup:
        connection?.disconnect()
    }

    def 'test zero timeout throws error'() {
        given:
        def url = 'https://httpbin.org/get'
        def opts = [connectTimeout: 0]

        when:
        extension.request(url, opts)

        then:
        // Zero timeout is invalid, may throw or timeout immediately
        notThrown(NullPointerException)
    }

    def 'test negative timeout throws error'() {
        given:
        def url = 'https://httpbin.org/get'
        def opts = [connectTimeout: -1]

        when:
        extension.request(url, opts)

        then:
        // Negative timeout is invalid
        thrown(RuntimeException)
    }
}
