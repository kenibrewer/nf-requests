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
import spock.lang.Unroll

import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Tests for NfRequestsExtension
 *
 * @author Seqera Labs
 */
class NfRequestsExtensionTest extends Specification {

    NfRequestsExtension extension
    Session session

    def setup() {
        // Create a mock session
        session = Mock(Session) {
            getConfig() >> [:]
        }

        // Initialize extension
        extension = new NfRequestsExtension()
        extension.init(session)
    }

    def cleanup() {
        // Clean up the pool manager
        extension.getPoolManager()?.shutdown()
    }

    def 'test basic GET request to httpbin'() {
        given:
        def url = 'https://httpbin.org/get'

        when:
        def connection = extension.request(url)

        then:
        connection != null
        connection.getResponseCode() == 200
        ResponseParser.getText(connection).contains('httpbin')

        cleanup:
        connection?.disconnect()
    }

    def 'test POST request with body'() {
        given:
        def url = 'https://httpbin.org/post'
        def body = 'test data'
        def opts = [
            method: 'POST',
            body: body,
            headers: ['Content-Type': 'text/plain']
        ]

        when:
        def connection = extension.request(url, opts)
        def responseText = ResponseParser.getText(connection)

        then:
        connection.getResponseCode() == 200
        responseText.contains('test data')

        cleanup:
        connection?.disconnect()
    }

    def 'test request with custom headers'() {
        given:
        def url = 'https://httpbin.org/headers'
        def opts = [
            headers: [
                'X-Custom-Header': 'test-value',
                'User-Agent': 'nf-requests-test'
            ]
        ]

        when:
        def connection = extension.request(url, opts)
        def responseText = ResponseParser.getText(connection)

        then:
        connection.getResponseCode() == 200
        responseText.contains('X-Custom-Header')
        responseText.contains('test-value')

        cleanup:
        connection?.disconnect()
    }

    def 'test async request'() {
        given:
        def url = 'https://httpbin.org/get'

        when:
        CompletableFuture<HttpURLConnection> future = extension.asyncRequest(url)
        def connection = future.get(10, TimeUnit.SECONDS)

        then:
        connection != null
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test batch requests with requestAll'() {
        given:
        def urls = [
            'https://httpbin.org/get?id=1',
            'https://httpbin.org/get?id=2',
            'https://httpbin.org/get?id=3'
        ]

        when:
        def connections = extension.requestAll(urls)

        then:
        connections.size() == 3
        connections.every { it.getResponseCode() == 200 }

        cleanup:
        connections*.disconnect()
    }

    def 'test batch requests with mixed opts'() {
        given:
        def requests = [
            ['https://httpbin.org/get?id=1', [:]],
            ['https://httpbin.org/get?id=2', [headers: ['X-Test': 'value']]],
            ['https://httpbin.org/post', [method: 'POST', body: 'test']]
        ]

        when:
        def connections = extension.requestAll(requests)

        then:
        connections.size() == 3
        connections.every { it.getResponseCode() == 200 }

        cleanup:
        connections*.disconnect()
    }

    def 'test requestJson'() {
        given:
        def url = 'https://httpbin.org/json'

        when:
        def json = extension.requestJson(url)

        then:
        json != null
        json instanceof Map
    }

    def 'test requestText'() {
        given:
        def url = 'https://httpbin.org/html'

        when:
        def text = extension.requestText(url)

        then:
        text != null
        text.contains('html')
    }

    def 'test asyncRequestJson'() {
        given:
        def url = 'https://httpbin.org/json'

        when:
        CompletableFuture<Object> future = extension.asyncRequestJson(url)
        def json = future.get(10, TimeUnit.SECONDS)

        then:
        json != null
        json instanceof Map
    }

    def 'test asyncRequestText'() {
        given:
        def url = 'https://httpbin.org/html'

        when:
        CompletableFuture<String> future = extension.asyncRequestText(url)
        def text = future.get(10, TimeUnit.SECONDS)

        then:
        text != null
        text.contains('html')
    }

    def 'test connection pool limits concurrent requests'() {
        given:
        def poolSize = 5
        session = Mock(Session) {
            getConfig() >> [requests: [poolSize: poolSize]]
        }
        extension = new NfRequestsExtension()
        extension.init(session)

        def urls = (1..20).collect { "https://httpbin.org/get?id=${it}" }

        when:
        def connections = extension.requestAll(urls)

        then:
        connections.size() == 20
        connections.every { it.getResponseCode() == 200 }
        // Verify pool manager is configured correctly
        extension.getPoolManager().getPoolSize() == poolSize

        cleanup:
        connections*.disconnect()
        extension.getPoolManager()?.shutdown()
    }

    @Unroll
    def 'test different HTTP methods: #method'() {
        given:
        def url = "https://httpbin.org/${method.toLowerCase()}"
        def opts = [method: method]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()

        where:
        method << ['GET', 'POST', 'PUT', 'DELETE', 'PATCH']
    }

    def 'test timeout configuration'() {
        given:
        // Use a non-routable IP to trigger connect timeout
        def url = 'http://192.0.2.1'  // TEST-NET-1, guaranteed non-routable
        def opts = [
            connectTimeout: 1000,
            readTimeout: 2000
        ]

        when:
        extension.request(url, opts)

        then:
        thrown(RuntimeException)
    }

    def 'test SSL configuration with trustAll'() {
        given:
        // Using a site with valid SSL for testing
        def url = 'https://httpbin.org/get'
        def opts = [
            ssl: [trustAll: true]
        ]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test error handling for invalid URL'() {
        given:
        def url = 'not-a-valid-url'

        when:
        extension.request(url)

        then:
        thrown(RuntimeException)
    }

    def 'test error handling for non-existent domain'() {
        given:
        def url = 'https://this-domain-definitely-does-not-exist-12345.com'
        def opts = [connectTimeout: 1000]

        when:
        extension.request(url, opts)

        then:
        thrown(RuntimeException)
    }

    def 'test 404 error response'() {
        given:
        def url = 'https://httpbin.org/status/404'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 404

        cleanup:
        connection?.disconnect()
    }

    def 'test JSON parsing error handling'() {
        given:
        def url = 'https://httpbin.org/html'  // Returns HTML, not JSON

        when:
        extension.requestJson(url)

        then:
        thrown(RuntimeException)
    }

    def 'test custom user agent'() {
        given:
        def url = 'https://httpbin.org/user-agent'
        def opts = [userAgent: 'CustomAgent/1.0']

        when:
        def connection = extension.request(url, opts)
        def responseText = ResponseParser.getText(connection)

        then:
        responseText.contains('CustomAgent/1.0')

        cleanup:
        connection?.disconnect()
    }

    def 'test redirect following'() {
        given:
        def url = 'https://httpbin.org/redirect/2'
        def opts = [followRedirects: true]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test configuration from session'() {
        given:
        session = Mock(Session) {
            getConfig() >> [
                requests: [
                    poolSize: 20,
                    connectTimeout: 5000,
                    readTimeout: 60000,
                    userAgent: 'CustomUserAgent'
                ]
            ]
        }
        extension = new NfRequestsExtension()
        extension.init(session)

        expect:
        extension.getPoolManager().getPoolSize() == 20

        cleanup:
        extension.getPoolManager()?.shutdown()
    }

    def 'test default configuration values applied'() {
        given:
        def url = 'https://httpbin.org/get'

        when:
        def connection = extension.request(url)

        then:
        connection.getConnectTimeout() == 10000  // Default
        connection.getReadTimeout() == 30000     // Default
        connection.getInstanceFollowRedirects() == true
        connection.getRequestProperty('User-Agent') == 'nf-requests/0.1.0'

        cleanup:
        connection?.disconnect()
    }

    def 'test per-request options override defaults'() {
        given:
        def url = 'https://httpbin.org/get'
        def opts = [
            connectTimeout: 2000,
            readTimeout: 5000,
            followRedirects: false,
            userAgent: 'OverrideAgent/1.0'
        ]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getConnectTimeout() == 2000
        connection.getReadTimeout() == 5000
        connection.getInstanceFollowRedirects() == false
        connection.getRequestProperty('User-Agent') == 'OverrideAgent/1.0'

        cleanup:
        connection?.disconnect()
    }

    def 'test requestAll preserves order'() {
        given:
        def urls = [
            'https://httpbin.org/get?id=1',
            'https://httpbin.org/get?id=2',
            'https://httpbin.org/get?id=3'
        ]

        when:
        def connections = extension.requestAll(urls)
        def responses = connections.collect { conn ->
            def text = ResponseParser.getText(conn)
            conn.disconnect()
            return text
        }

        then:
        responses[0].contains('id=1')
        responses[1].contains('id=2')
        responses[2].contains('id=3')
    }

    def 'test empty URL list with requestAll'() {
        when:
        def connections = extension.requestAll([])

        then:
        connections.isEmpty()
    }

    def 'test single URL with requestAll'() {
        given:
        def urls = ['https://httpbin.org/get']

        when:
        def connections = extension.requestAll(urls)

        then:
        connections.size() == 1
        connections[0].getResponseCode() == 200

        cleanup:
        connections*.disconnect()
    }

    def 'test requestAll with mixed success and error responses'() {
        given:
        def urls = [
            'https://httpbin.org/status/200',
            'https://httpbin.org/status/404',
            'https://httpbin.org/status/500'
        ]

        when:
        def connections = extension.requestAll(urls)

        then:
        connections.size() == 3
        connections[0].getResponseCode() == 200
        connections[1].getResponseCode() == 404
        connections[2].getResponseCode() == 500

        cleanup:
        connections*.disconnect()
    }

    def 'test POST with JSON content type'() {
        given:
        def url = 'https://httpbin.org/post'
        def jsonBody = '{"key": "value", "number": 123}'
        def opts = [
            method: 'POST',
            body: jsonBody,
            headers: ['Content-Type': 'application/json']
        ]

        when:
        def connection = extension.request(url, opts)
        def response = ResponseParser.parseJson(connection)

        then:
        connection.getResponseCode() == 200
        response.json.key == 'value'
        response.json.number == 123

        cleanup:
        connection?.disconnect()
    }

    def 'test PATCH request'() {
        given:
        def url = 'https://httpbin.org/patch'
        def opts = [method: 'PATCH', body: 'patch data']

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200
        connection.getRequestMethod() == 'PATCH'

        cleanup:
        connection?.disconnect()
    }

    def 'test async completion timing'() {
        given:
        def url = 'https://httpbin.org/get'
        def startTime = System.currentTimeMillis()

        when:
        def future = extension.asyncRequest(url)
        def requestStarted = System.currentTimeMillis() - startTime < 100  // Request started quickly

        def connection = future.get()

        then:
        requestStarted  // Async request should return quickly
        connection.getResponseCode() == 200
        // Verify it returns a CompletableFuture that completes successfully
        future.isDone()

        cleanup:
        connection?.disconnect()
    }

    def 'test concurrent requests do not block each other'() {
        given:
        def urls = (1..5).collect { "https://httpbin.org/delay/1?id=${it}" }
        def startTime = System.currentTimeMillis()

        when:
        def futures = urls.collect { url -> extension.asyncRequest(url) }
        def connections = futures*.get()
        def duration = System.currentTimeMillis() - startTime

        then:
        connections.size() == 5
        connections.every { it.getResponseCode() == 200 }
        // With parallelism, 5 requests with 1 second delay should take ~1-2 seconds, not 5
        duration < 3000

        cleanup:
        connections*.disconnect()
    }

    def 'test requestJson with nested JSON structure'() {
        given:
        def url = 'https://jsonplaceholder.typicode.com/users/1'

        when:
        def user = extension.requestJson(url)

        then:
        user.name != null
        user.email != null
        user.address != null
        user.address.street != null
        user.address.geo != null
        user.address.geo.lat != null
    }

    def 'test requestText with HTML content'() {
        given:
        def url = 'https://httpbin.org/html'

        when:
        def html = extension.requestText(url)

        then:
        html != null
        html.contains('<html>')
        html.contains('</html>')
    }

    def 'test asyncRequestText completes successfully'() {
        given:
        def url = 'https://httpbin.org/get'

        when:
        def future = extension.asyncRequestText(url)
        def text = future.get()

        then:
        text != null
        text.contains('httpbin')
    }

    def 'test config with followRedirects from session'() {
        given:
        session = Mock(Session) {
            getConfig() >> [
                requests: [
                    followRedirects: false
                ]
            ]
        }
        extension = new NfRequestsExtension()
        extension.init(session)

        when:
        def connection = extension.request('https://httpbin.org/get')

        then:
        !connection.getInstanceFollowRedirects()

        cleanup:
        connection?.disconnect()
        extension.getPoolManager()?.shutdown()
    }

    def 'test getPoolManager returns valid instance'() {
        expect:
        extension.getPoolManager() != null
        extension.getPoolManager() instanceof RequestPoolManager
    }
}
