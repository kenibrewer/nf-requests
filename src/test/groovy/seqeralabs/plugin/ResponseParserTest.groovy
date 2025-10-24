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

/**
 * Unit tests for ResponseParser
 *
 * @author Seqera Labs
 */
class ResponseParserTest extends Specification {

    def 'test parseJson with valid JSON object'() {
        given:
        def connection = createConnection('https://httpbin.org/json')

        when:
        def result = ResponseParser.parseJson(connection)

        then:
        result != null
        result instanceof Map

        cleanup:
        connection?.disconnect()
    }

    def 'test parseJson with JSON array'() {
        given:
        def connection = createConnection('https://jsonplaceholder.typicode.com/users')

        when:
        def result = ResponseParser.parseJson(connection)

        then:
        result != null
        result instanceof List
        result.size() > 0

        cleanup:
        connection?.disconnect()
    }

    def 'test parseJson with invalid JSON throws exception'() {
        given:
        def connection = createConnection('https://httpbin.org/html')

        when:
        ResponseParser.parseJson(connection)

        then:
        thrown(IOException)

        cleanup:
        connection?.disconnect()
    }

    def 'test getText returns string'() {
        given:
        def connection = createConnection('https://httpbin.org/html')

        when:
        def text = ResponseParser.getText(connection)

        then:
        text != null
        text instanceof String
        text.contains('html')

        cleanup:
        connection?.disconnect()
    }

    def 'test getText with explicit encoding'() {
        given:
        def connection = createConnection('https://httpbin.org/get')

        when:
        def text = ResponseParser.getText(connection, 'UTF-8')

        then:
        text != null
        text instanceof String

        cleanup:
        connection?.disconnect()
    }

    def 'test getText with error response (4xx)'() {
        given:
        def connection = createConnection('https://httpbin.org/status/404')

        when:
        def text = ResponseParser.getText(connection)

        then:
        text != null  // Should read from error stream

        cleanup:
        connection?.disconnect()
    }

    def 'test getText with server error (5xx)'() {
        given:
        def connection = createConnection('https://httpbin.org/status/500')

        when:
        def text = ResponseParser.getText(connection)

        then:
        text != null

        cleanup:
        connection?.disconnect()
    }

    def 'test getBytes returns byte array'() {
        given:
        def connection = createConnection('https://httpbin.org/bytes/100')

        when:
        def bytes = ResponseParser.getBytes(connection)

        then:
        bytes != null
        bytes.length == 100

        cleanup:
        connection?.disconnect()
    }

    def 'test getResponseCode'() {
        given:
        def connection = createConnection('https://httpbin.org/status/201')

        when:
        def code = ResponseParser.getResponseCode(connection)

        then:
        code == 201

        cleanup:
        connection?.disconnect()
    }

    def 'test getHeaders returns map'() {
        given:
        def connection = createConnection('https://httpbin.org/response-headers?X-Test=value')

        when:
        def headers = ResponseParser.getHeaders(connection)

        then:
        headers != null
        headers instanceof Map
        headers.size() > 0

        cleanup:
        connection?.disconnect()
    }

    def 'test getHeader retrieves specific header'() {
        given:
        def connection = createConnection('https://httpbin.org/get')

        when:
        def contentType = ResponseParser.getHeader(connection, 'Content-Type')

        then:
        contentType != null
        contentType.contains('json') || contentType.contains('html')

        cleanup:
        connection?.disconnect()
    }

    def 'test getHeader with non-existent header returns null'() {
        given:
        def connection = createConnection('https://httpbin.org/get')

        when:
        def header = ResponseParser.getHeader(connection, 'X-Nonexistent-Header')

        then:
        header == null

        cleanup:
        connection?.disconnect()
    }

    def 'test isSuccess with 200 response'() {
        given:
        def connection = createConnection('https://httpbin.org/status/200')

        when:
        def success = ResponseParser.isSuccess(connection)

        then:
        success == true

        cleanup:
        connection?.disconnect()
    }

    def 'test isSuccess with 201 response'() {
        given:
        def connection = createConnection('https://httpbin.org/status/201')

        when:
        def success = ResponseParser.isSuccess(connection)

        then:
        success == true

        cleanup:
        connection?.disconnect()
    }

    def 'test isSuccess with 400 response'() {
        given:
        def connection = createConnection('https://httpbin.org/status/400')

        when:
        def success = ResponseParser.isSuccess(connection)

        then:
        success == false

        cleanup:
        connection?.disconnect()
    }

    def 'test isSuccess with 500 response'() {
        given:
        def connection = createConnection('https://httpbin.org/status/500')

        when:
        def success = ResponseParser.isSuccess(connection)

        then:
        success == false

        cleanup:
        connection?.disconnect()
    }

    def 'test toMap creates response map'() {
        given:
        def connection = createConnection('https://httpbin.org/get')

        when:
        def map = ResponseParser.toMap(connection, true)

        then:
        map != null
        map.statusCode == 200
        map.statusMessage != null
        map.headers != null
        map.contentType != null
        map.url != null
        map.body != null

        cleanup:
        connection?.disconnect()
    }

    def 'test toMap without body'() {
        given:
        def connection = createConnection('https://httpbin.org/get')

        when:
        def map = ResponseParser.toMap(connection, false)

        then:
        map != null
        map.statusCode == 200
        map.body == null

        cleanup:
        connection?.disconnect()
    }

    def 'test charset detection from Content-Type header'() {
        given:
        def connection = createConnection('https://httpbin.org/get')

        when:
        def text = ResponseParser.getText(connection)

        then:
        text != null
        // Should successfully decode with detected or default UTF-8 charset

        cleanup:
        connection?.disconnect()
    }

    def 'test empty response body'() {
        given:
        def connection = createConnection('https://httpbin.org/status/204')  // No Content

        when:
        def text = ResponseParser.getText(connection)

        then:
        text != null  // May be empty string, but should not throw

        cleanup:
        connection?.disconnect()
    }

    def 'test large response handling'() {
        given:
        def connection = createConnection('https://httpbin.org/bytes/10000')

        when:
        def bytes = ResponseParser.getBytes(connection)

        then:
        bytes != null
        bytes.length == 10000

        cleanup:
        connection?.disconnect()
    }

    def 'test JSON with nested structures'() {
        given:
        def connection = createConnection('https://jsonplaceholder.typicode.com/users/1')

        when:
        def result = ResponseParser.parseJson(connection)

        then:
        result != null
        result.address != null
        result.address.geo != null

        cleanup:
        connection?.disconnect()
    }

    def 'test multiple calls to getText on same connection'() {
        given:
        def connection = createConnection('https://httpbin.org/get')

        when:
        def text1 = ResponseParser.getText(connection)

        then:
        text1 != null

        when:
        // Second call should fail because stream is consumed
        def text2 = ResponseParser.getText(connection)

        then:
        // HTTP streams can only be read once - expect an exception
        thrown(IOException)

        cleanup:
        connection?.disconnect()
    }

    /**
     * Helper method to create an HTTP connection
     */
    private HttpURLConnection createConnection(String urlString) {
        def url = new URL(urlString)
        def connection = (HttpURLConnection) url.openConnection()
        connection.setRequestMethod('GET')
        connection.setConnectTimeout(10000)
        connection.setReadTimeout(30000)
        connection.connect()
        return connection
    }
}
