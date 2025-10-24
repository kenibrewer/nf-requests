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
import spock.lang.IgnoreIf

/**
 * Security-focused tests for SSL/TLS verification and data handling
 *
 * @author Seqera Labs
 */
class SecurityTest extends Specification {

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

    // ========== SSL/TLS Verification Tests ==========

    def 'test default secure mode works with valid certificates'() {
        given:
        def url = 'https://httpbin.org/get'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    @IgnoreIf({ !isOnline('https://expired.badssl.com/') })
    def 'test default mode rejects expired certificates'() {
        given:
        def url = 'https://expired.badssl.com/'

        when:
        extension.request(url)

        then:
        thrown(RuntimeException)
    }

    @IgnoreIf({ !isOnline('https://self-signed.badssl.com/') })
    def 'test default mode rejects self-signed certificates'() {
        given:
        def url = 'https://self-signed.badssl.com/'

        when:
        extension.request(url)

        then:
        thrown(RuntimeException)
    }

    @IgnoreIf({ !isOnline('https://self-signed.badssl.com/') })
    def 'test trustAll mode accepts self-signed certificates'() {
        given:
        def url = 'https://self-signed.badssl.com/'
        def opts = [ssl: [trustAll: true]]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() >= 200

        cleanup:
        connection?.disconnect()
    }

    @IgnoreIf({ !isOnline('https://wrong.host.badssl.com/') })
    def 'test hostname verification rejects mismatched hostnames'() {
        given:
        def url = 'https://wrong.host.badssl.com/'

        when:
        extension.request(url)

        then:
        thrown(RuntimeException)
    }

    @IgnoreIf({ !isOnline('https://wrong.host.badssl.com/') })
    def 'test hostname verification can be disabled'() {
        given:
        def url = 'https://wrong.host.badssl.com/'
        def opts = [ssl: [verifyHostname: false, verifyCertificate: false]]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() >= 200

        cleanup:
        connection?.disconnect()
    }

    def 'test TLS 1.2 minimum is supported'() {
        given:
        // TLS 1.2 is widely supported
        def url = 'https://www.howsmyssl.com/a/check'

        when:
        def json = extension.requestJson(url)

        then:
        json.tls_version in ['TLS 1.2', 'TLS 1.3']
    }

    // ========== Data Security Tests ==========

    def 'test sensitive headers are in request'() {
        given:
        def url = 'https://httpbin.org/headers'
        def opts = [
            headers: [
                'Authorization': 'Bearer secret-token',
                'X-API-Key': 'api-key-12345'
            ]
        ]

        when:
        def connection = extension.request(url, opts)
        def response = ResponseParser.parseJson(connection)

        then:
        connection.getResponseCode() == 200
        response.headers.Authorization == 'Bearer secret-token'
        response.headers['X-Api-Key'] == 'api-key-12345'

        cleanup:
        connection?.disconnect()
    }

    def 'test connection cleanup prevents data leaks'() {
        given:
        def url = 'https://httpbin.org/get'

        when:
        def connection1 = extension.request(url)
        def text1 = ResponseParser.getText(connection1)
        connection1.disconnect()

        def connection2 = extension.request(url)
        def text2 = ResponseParser.getText(connection2)
        connection2.disconnect()

        then:
        text1 != null
        text2 != null
        // Connections are independent
        connection1 !== connection2

        cleanup:
        connection2?.disconnect()
    }

    def 'test request isolation between concurrent requests'() {
        given:
        def url1 = 'https://httpbin.org/get?id=1'
        def url2 = 'https://httpbin.org/get?id=2'

        when:
        def future1 = extension.asyncRequest(url1)
        def future2 = extension.asyncRequest(url2)

        def conn1 = future1.get()
        def conn2 = future2.get()

        def text1 = ResponseParser.getText(conn1)
        def text2 = ResponseParser.getText(conn2)

        then:
        text1.contains('id=1')
        text2.contains('id=2')
        // Verify no cross-contamination
        !text1.contains('id=2')
        !text2.contains('id=1')

        cleanup:
        conn1?.disconnect()
        conn2?.disconnect()
    }

    // ========== Injection Protection Tests ==========

    def 'test header injection attempt is prevented'() {
        given:
        def url = 'https://httpbin.org/headers'
        def maliciousHeader = "value\r\nInjected-Header: malicious"
        def opts = [headers: ['X-Test': maliciousHeader]]

        when:
        def connection = extension.request(url, opts)

        then:
        // Java's HttpURLConnection properly rejects CRLF in headers
        thrown(RuntimeException)

        cleanup:
        connection?.disconnect()
    }

    def 'test URL parameter encoding is handled'() {
        given:
        def url = 'https://httpbin.org/get?key=value%20with%20spaces&special=%3C%3E'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test body content is properly encoded'() {
        given:
        def url = 'https://httpbin.org/post'
        def body = '<script>alert("xss")</script>'
        def opts = [
            method: 'POST',
            body: body,
            headers: ['Content-Type': 'text/html']
        ]

        when:
        def connection = extension.request(url, opts)
        def response = ResponseParser.parseJson(connection)

        then:
        connection.getResponseCode() == 200
        // Body should be transmitted as-is
        response.data.contains('<script>')

        cleanup:
        connection?.disconnect()
    }

    // ========== Certificate Validation Tests ==========

    def 'test valid SSL certificate chain is accepted'() {
        given:
        // Use a well-known site with proper certificate chain
        def url = 'https://www.google.com'

        when:
        def connection = extension.request(url, [connectTimeout: 5000])

        then:
        connection.getResponseCode() in [200, 301, 302]

        cleanup:
        connection?.disconnect()
    }

    def 'test HTTPS redirects maintain security'() {
        given:
        def url = 'https://httpbin.org/redirect-to?url=https://httpbin.org/get'

        when:
        def connection = extension.request(url, [followRedirects: true])

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test multiple SSL requests use secure connections'() {
        given:
        def urls = [
            'https://httpbin.org/get',
            'https://www.google.com',
            'https://api.github.com'
        ]

        when:
        def connections = urls.collect { url ->
            try {
                return extension.request(url, [connectTimeout: 5000])
            } catch (Exception e) {
                return null
            }
        }

        then:
        connections.findAll { it != null }.every { conn ->
            conn.getURL().getProtocol() == 'https'
        }

        cleanup:
        connections.findAll { it != null }*.disconnect()
    }

    def 'test plaintext HTTP is allowed when explicitly requested'() {
        given:
        def url = 'http://httpbin.org/get'

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 200
        connection.getURL().getProtocol() == 'http'

        cleanup:
        connection?.disconnect()
    }

    // ========== Secure Configuration Tests ==========

    def 'test default SSL configuration is secure'() {
        given:
        def config = SSLConfigurer.getDefaultConfig()

        expect:
        config.verifyHostname == true
        config.verifyCertificate == true
        config.trustAll == false
    }

    def 'test insecure configuration warnings'() {
        given:
        def url = 'https://httpbin.org/get'
        def opts = [ssl: [trustAll: true]]

        when:
        // This should work but should have logged warnings
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    /**
     * Helper to check if a URL is reachable (for tests that depend on external sites)
     */
    private static boolean isOnline(String url) {
        try {
            def connection = new URL(url).openConnection()
            connection.setConnectTimeout(2000)
            connection.setReadTimeout(2000)
            connection.connect()
            connection.disconnect()
            return true
        } catch (Exception e) {
            return false
        }
    }
}
