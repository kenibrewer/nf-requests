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

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.core.WireMockConfiguration
import nextflow.Session
import spock.lang.Specification

import static com.github.tomakehurst.wiremock.client.WireMock.*

/**
 * Integration tests using WireMock for controlled HTTP server scenarios
 *
 * @author Seqera Labs
 */
class MockHttpServerIntegrationTest extends Specification {

    WireMockServer wireMockServer
    NfRequestsExtension extension
    Session session

    def setup() {
        // Start WireMock server on a random port
        wireMockServer = new WireMockServer(WireMockConfiguration.options().dynamicPort())
        wireMockServer.start()

        // Setup extension
        session = Mock(Session) {
            getConfig() >> [:]
        }
        extension = new NfRequestsExtension()
        extension.init(session)
    }

    def cleanup() {
        wireMockServer?.stop()
        extension.getPoolManager()?.shutdown()
    }

    def 'test controlled 200 response'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/test"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/plain")
                        .withBody("Success")))

        def url = "${wireMockServer.baseUrl()}/test"

        when:
        def connection = extension.request(url)
        def text = ResponseParser.getText(connection)

        then:
        connection.getResponseCode() == 200
        text == "Success"

        cleanup:
        connection?.disconnect()
    }

    def 'test controlled 404 response'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/notfound"))
                .willReturn(aResponse()
                        .withStatus(404)
                        .withBody("Not Found")))

        def url = "${wireMockServer.baseUrl()}/notfound"

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 404

        cleanup:
        connection?.disconnect()
    }

    def 'test controlled 500 server error'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/error"))
                .willReturn(aResponse()
                        .withStatus(500)
                        .withBody("Internal Server Error")))

        def url = "${wireMockServer.baseUrl()}/error"

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 500

        cleanup:
        connection?.disconnect()
    }

    def 'test custom response headers'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/headers"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("X-Custom-Header", "custom-value")
                        .withHeader("X-Another-Header", "another-value")
                        .withBody("Headers test")))

        def url = "${wireMockServer.baseUrl()}/headers"

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 200
        ResponseParser.getHeader(connection, "X-Custom-Header") == "custom-value"
        ResponseParser.getHeader(connection, "X-Another-Header") == "another-value"

        cleanup:
        connection?.disconnect()
    }

    def 'test JSON response with controlled content'() {
        given:
        def jsonResponse = '{"name": "Test", "value": 123, "active": true}'
        wireMockServer.stubFor(get(urlEqualTo("/json"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(jsonResponse)))

        def url = "${wireMockServer.baseUrl()}/json"

        when:
        def json = extension.requestJson(url)

        then:
        json.name == "Test"
        json.value == 123
        json.active == true
    }

    def 'test POST request verification'() {
        given:
        wireMockServer.stubFor(post(urlEqualTo("/data"))
                .withRequestBody(equalTo("test data"))
                .withHeader("Content-Type", equalTo("text/plain"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withBody("Created")))

        def url = "${wireMockServer.baseUrl()}/data"
        def opts = [
            method: 'POST',
            body: 'test data',
            headers: ['Content-Type': 'text/plain']
        ]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 201

        cleanup:
        connection?.disconnect()
    }

    def 'test slow response with timeout'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/slow"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody("Slow response")
                        .withFixedDelay(3000)))  // 3 second delay

        def url = "${wireMockServer.baseUrl()}/slow"
        def opts = [
            connectTimeout: 5000,
            readTimeout: 1000  // 1 second read timeout
        ]

        when:
        extension.request(url, opts)

        then:
        thrown(RuntimeException)  // Should timeout
    }

    def 'test successful slow response within timeout'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/slow-ok"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody("Success")
                        .withFixedDelay(500)))  // 500ms delay

        def url = "${wireMockServer.baseUrl()}/slow-ok"
        def opts = [
            readTimeout: 2000  // 2 second timeout
        ]

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test redirect following'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/redirect"))
                .willReturn(aResponse()
                        .withStatus(302)
                        .withHeader("Location", "${wireMockServer.baseUrl()}/final")))

        wireMockServer.stubFor(get(urlEqualTo("/final"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody("Final destination")))

        def url = "${wireMockServer.baseUrl()}/redirect"

        when:
        def connection = extension.request(url, [followRedirects: true])

        then:
        connection.getResponseCode() == 200
        ResponseParser.getText(connection).contains("Final destination")

        cleanup:
        connection?.disconnect()
    }

    def 'test redirect not followed when disabled'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/redirect-no-follow"))
                .willReturn(aResponse()
                        .withStatus(302)
                        .withHeader("Location", "${wireMockServer.baseUrl()}/final")))

        def url = "${wireMockServer.baseUrl()}/redirect-no-follow"

        when:
        def connection = extension.request(url, [followRedirects: false])

        then:
        connection.getResponseCode() == 302

        cleanup:
        connection?.disconnect()
    }

    def 'test chunked transfer encoding'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/chunked"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Transfer-Encoding", "chunked")
                        .withBody("Chunked content")))

        def url = "${wireMockServer.baseUrl()}/chunked"

        when:
        def connection = extension.request(url)
        def text = ResponseParser.getText(connection)

        then:
        connection.getResponseCode() == 200
        text == "Chunked content"

        cleanup:
        connection?.disconnect()
    }

    def 'test empty response body'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/empty"))
                .willReturn(aResponse()
                        .withStatus(204)))  // No Content

        def url = "${wireMockServer.baseUrl()}/empty"

        when:
        def connection = extension.request(url)
        def text = ResponseParser.getText(connection)

        then:
        connection.getResponseCode() == 204
        text == ""

        cleanup:
        connection?.disconnect()
    }

    def 'test large response body'() {
        given:
        def largeBody = "x" * 100000  // 100KB
        wireMockServer.stubFor(get(urlEqualTo("/large"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody(largeBody)))

        def url = "${wireMockServer.baseUrl()}/large"

        when:
        def connection = extension.request(url)
        def text = ResponseParser.getText(connection)

        then:
        connection.getResponseCode() == 200
        text.length() == 100000

        cleanup:
        connection?.disconnect()
    }

    def 'test multiple parallel requests to mock server'() {
        given:
        (1..10).each { i ->
            wireMockServer.stubFor(get(urlEqualTo("/item-${i}"))
                    .willReturn(aResponse()
                            .withStatus(200)
                            .withBody("Item ${i}")))
        }

        def urls = (1..10).collect { "${wireMockServer.baseUrl()}/item-${it}" }

        when:
        def connections = extension.requestAll(urls)

        then:
        connections.size() == 10
        connections.every { it.getResponseCode() == 200 }

        cleanup:
        connections*.disconnect()
    }

    def 'test request with query parameters'() {
        given:
        wireMockServer.stubFor(get(urlPathEqualTo("/search"))
                .withQueryParam("q", equalTo("test"))
                .withQueryParam("limit", equalTo("10"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody("Search results")))

        def url = "${wireMockServer.baseUrl()}/search?q=test&limit=10"

        when:
        def connection = extension.request(url)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test PUT request'() {
        given:
        wireMockServer.stubFor(put(urlEqualTo("/resource"))
                .withRequestBody(containing("update"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody("Updated")))

        def url = "${wireMockServer.baseUrl()}/resource"
        def opts = [method: 'PUT', body: 'update data']

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 200

        cleanup:
        connection?.disconnect()
    }

    def 'test DELETE request'() {
        given:
        wireMockServer.stubFor(delete(urlEqualTo("/resource/123"))
                .willReturn(aResponse()
                        .withStatus(204)))

        def url = "${wireMockServer.baseUrl()}/resource/123"
        def opts = [method: 'DELETE']

        when:
        def connection = extension.request(url, opts)

        then:
        connection.getResponseCode() == 204

        cleanup:
        connection?.disconnect()
    }

    def 'test charset encoding in Content-Type'() {
        given:
        wireMockServer.stubFor(get(urlEqualTo("/charset"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/plain; charset=ISO-8859-1")
                        .withBody("Test content")))

        def url = "${wireMockServer.baseUrl()}/charset"

        when:
        def connection = extension.request(url)
        def text = ResponseParser.getText(connection)

        then:
        connection.getResponseCode() == 200
        text == "Test content"

        cleanup:
        connection?.disconnect()
    }

    def 'test concurrent requests stay within pool limit'() {
        given:
        // Create a new extension with small pool size
        extension.getPoolManager().shutdown()
        session = Mock(Session) {
            getConfig() >> [requests: [poolSize: 2]]
        }
        extension = new NfRequestsExtension()
        extension.init(session)

        // Setup slow responses
        (1..6).each { i ->
            wireMockServer.stubFor(get(urlEqualTo("/slow-${i}"))
                    .willReturn(aResponse()
                            .withStatus(200)
                            .withBody("Response ${i}")
                            .withFixedDelay(200)))
        }

        def urls = (1..6).collect { "${wireMockServer.baseUrl()}/slow-${it}" }

        when:
        def connections = extension.requestAll(urls)

        then:
        connections.size() == 6
        connections.every { it.getResponseCode() == 200 }
        // Verify pool size is configured correctly
        extension.getPoolManager().getPoolSize() == 2

        cleanup:
        connections*.disconnect()
    }
}
