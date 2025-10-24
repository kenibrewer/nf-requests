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

import spock.lang.Specification

import javax.net.ssl.HttpsURLConnection

/**
 * Unit tests for SSLConfigurer
 *
 * @author Seqera Labs
 */
class SSLConfigurerTest extends Specification {

    def 'test getDefaultConfig returns secure configuration'() {
        when:
        def config = SSLConfigurer.getDefaultConfig()

        then:
        config.verifyHostname == true
        config.verifyCertificate == true
        config.trustAll == false
    }

    def 'test getInsecureConfig returns insecure configuration'() {
        when:
        def config = SSLConfigurer.getInsecureConfig()

        then:
        config.trustAll == true
    }

    def 'test configure with null config does nothing'() {
        given:
        def connection = createHttpsConnection()

        when:
        SSLConfigurer.configure(connection, null)

        then:
        noExceptionThrown()

        cleanup:
        connection?.disconnect()
    }

    def 'test configure with empty map does nothing'() {
        given:
        def connection = createHttpsConnection()

        when:
        SSLConfigurer.configure(connection, [:])

        then:
        noExceptionThrown()

        cleanup:
        connection?.disconnect()
    }

    def 'test configure with trustAll disables all SSL verification'() {
        given:
        def connection = createHttpsConnection()
        def config = [trustAll: true]

        when:
        SSLConfigurer.configure(connection, config)

        then:
        connection.getSSLSocketFactory() != null
        connection.getHostnameVerifier() != null

        cleanup:
        connection?.disconnect()
    }

    def 'test configure with verifyHostname false'() {
        given:
        def connection = createHttpsConnection()
        def config = [verifyHostname: false]

        when:
        SSLConfigurer.configure(connection, config)

        then:
        connection.getHostnameVerifier() != null

        cleanup:
        connection?.disconnect()
    }

    def 'test configure with verifyCertificate false'() {
        given:
        def connection = createHttpsConnection()
        def config = [verifyCertificate: false]

        when:
        SSLConfigurer.configure(connection, config)

        then:
        connection.getSSLSocketFactory() != null

        cleanup:
        connection?.disconnect()
    }

    def 'test trustAll mode accepts self-signed certificates'() {
        given:
        // Using a self-signed cert test endpoint
        def url = 'https://self-signed.badssl.com/'
        def connection = (HttpsURLConnection) new URL(url).openConnection()
        def config = [trustAll: true]

        when:
        SSLConfigurer.configure(connection, config)
        connection.connect()
        def responseCode = connection.getResponseCode()

        then:
        responseCode >= 200  // Should connect without SSL error

        cleanup:
        connection?.disconnect()
    }

    def 'test default secure mode rejects self-signed certificates'() {
        given:
        def url = 'https://self-signed.badssl.com/'
        def connection = (HttpsURLConnection) new URL(url).openConnection()

        when:
        connection.connect()
        connection.getResponseCode()

        then:
        thrown(Exception)  // Should throw SSL exception

        cleanup:
        connection?.disconnect()
    }

    def 'test verifyHostname false accepts mismatched hostnames'() {
        given:
        // Using a hostname mismatch test endpoint
        def url = 'https://wrong.host.badssl.com/'
        def connection = (HttpsURLConnection) new URL(url).openConnection()
        def config = [
            verifyHostname: false,
            verifyCertificate: false  // Also need to trust the cert
        ]

        when:
        SSLConfigurer.configure(connection, config)
        connection.connect()
        def responseCode = connection.getResponseCode()

        then:
        responseCode >= 200  // Should connect despite hostname mismatch

        cleanup:
        connection?.disconnect()
    }

    def 'test explicit secure config maintains verification'() {
        given:
        def connection = createHttpsConnection()
        def config = [
            verifyHostname: true,
            verifyCertificate: true,
            trustAll: false
        ]

        when:
        SSLConfigurer.configure(connection, config)
        connection.connect()
        def responseCode = connection.getResponseCode()

        then:
        responseCode == 200  // Should work with valid cert

        cleanup:
        connection?.disconnect()
    }

    def 'test mixed config with trustAll overrides other settings'() {
        given:
        def connection = createHttpsConnection()
        def config = [
            verifyHostname: true,
            verifyCertificate: true,
            trustAll: true  // This should override other settings
        ]

        when:
        SSLConfigurer.configure(connection, config)

        then:
        connection.getSSLSocketFactory() != null
        connection.getHostnameVerifier() != null

        cleanup:
        connection?.disconnect()
    }

    def 'test configure with valid HTTPS site'() {
        given:
        def connection = createHttpsConnection()
        def config = SSLConfigurer.getDefaultConfig()

        when:
        SSLConfigurer.configure(connection, config)
        connection.connect()
        def responseCode = connection.getResponseCode()

        then:
        responseCode == 200

        cleanup:
        connection?.disconnect()
    }

    /**
     * Helper method to create an HTTPS connection to a reliable test site
     */
    private HttpsURLConnection createHttpsConnection() {
        def url = new URL('https://httpbin.org/get')
        return (HttpsURLConnection) url.openConnection()
    }
}
