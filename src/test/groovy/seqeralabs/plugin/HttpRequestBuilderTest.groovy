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
import spock.lang.Unroll

/**
 * Unit tests for HttpRequestBuilder
 *
 * @author Seqera Labs
 */
class HttpRequestBuilderTest extends Specification {

    def 'test builder initialization with URL'() {
        when:
        def builder = new HttpRequestBuilder('https://example.com')

        then:
        builder != null
    }

    def 'test default method is GET'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/get')

        when:
        def connection = builder.build()

        then:
        connection.getRequestMethod() == 'GET'

        cleanup:
        connection?.disconnect()
    }

    @Unroll
    def 'test method setting: #method'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/anything')
                .method(method)

        when:
        def connection = builder.build()

        then:
        connection.getRequestMethod() == expected

        cleanup:
        connection?.disconnect()

        where:
        method    || expected
        'GET'     || 'GET'
        'POST'    || 'POST'
        'PUT'     || 'PUT'
        'DELETE'  || 'DELETE'
        'PATCH'   || 'PATCH'
        'get'     || 'GET'
        'post'    || 'POST'
    }

    def 'test null method defaults to GET'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/get')
                .method(null)

        when:
        def connection = builder.build()

        then:
        connection.getRequestMethod() == 'GET'

        cleanup:
        connection?.disconnect()
    }

    def 'test header setting'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/headers')
                .header('X-Custom-Header', 'test-value')
                .header('X-Another-Header', 'another-value')

        when:
        def connection = builder.build()

        then:
        connection.getRequestProperty('X-Custom-Header') == 'test-value'
        connection.getRequestProperty('X-Another-Header') == 'another-value'

        cleanup:
        connection?.disconnect()
    }

    def 'test headers map setting'() {
        given:
        def headers = [
            'X-Header-1': 'value1',
            'X-Header-2': 'value2',
            'X-Header-3': 'value3'
        ]
        def builder = new HttpRequestBuilder('https://httpbin.org/headers')
                .headers(headers)

        when:
        def connection = builder.build()

        then:
        connection.getRequestProperty('X-Header-1') == 'value1'
        connection.getRequestProperty('X-Header-2') == 'value2'
        connection.getRequestProperty('X-Header-3') == 'value3'

        cleanup:
        connection?.disconnect()
    }

    def 'test headers with null map does not fail'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/headers')
                .headers(null)

        when:
        def connection = builder.build()

        then:
        noExceptionThrown()

        cleanup:
        connection?.disconnect()
    }

    def 'test timeout configuration'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/delay/1')
                .connectTimeout(5000)
                .readTimeout(10000)

        when:
        def connection = builder.build()

        then:
        connection.getConnectTimeout() == 5000
        connection.getReadTimeout() == 10000

        cleanup:
        connection?.disconnect()
    }

    def 'test default timeouts'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/get')

        when:
        def connection = builder.build()

        then:
        connection.getConnectTimeout() == 10000  // 10 seconds default
        connection.getReadTimeout() == 30000     // 30 seconds default

        cleanup:
        connection?.disconnect()
    }

    def 'test follow redirects setting'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/redirect/2')
                .followRedirects(false)

        when:
        def connection = builder.build()

        then:
        !connection.getInstanceFollowRedirects()

        cleanup:
        connection?.disconnect()
    }

    def 'test default follow redirects is true'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/get')

        when:
        def connection = builder.build()

        then:
        connection.getInstanceFollowRedirects()

        cleanup:
        connection?.disconnect()
    }

    def 'test user agent setting'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/user-agent')
                .userAgent('CustomAgent/1.0')

        when:
        def connection = builder.build()

        then:
        connection.getRequestProperty('User-Agent') == 'CustomAgent/1.0'

        cleanup:
        connection?.disconnect()
    }

    def 'test default user agent'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/user-agent')

        when:
        def connection = builder.build()

        then:
        connection.getRequestProperty('User-Agent') == 'nf-requests/0.1.0'

        cleanup:
        connection?.disconnect()
    }

    def 'test body setting with POST'() {
        given:
        def body = 'test body content'
        def builder = new HttpRequestBuilder('https://httpbin.org/post')
                .method('POST')
                .body(body)

        when:
        def connection = builder.build()

        then:
        connection.getDoOutput()
        connection.getRequestProperty('Content-Length') == String.valueOf(body.getBytes('UTF-8').length)

        cleanup:
        connection?.disconnect()
    }

    def 'test body sets default Content-Type if not provided'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/post')
                .method('POST')
                .body('test')

        when:
        def connection = builder.build()

        then:
        connection.getRequestProperty('Content-Type') == 'application/x-www-form-urlencoded'

        cleanup:
        connection?.disconnect()
    }

    def 'test body does not override explicit Content-Type'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/post')
                .method('POST')
                .header('Content-Type', 'application/json')
                .body('{"key":"value"}')

        when:
        def connection = builder.build()

        then:
        connection.getRequestProperty('Content-Type') == 'application/json'

        cleanup:
        connection?.disconnect()
    }

    def 'test fromOpts factory with all options'() {
        given:
        def opts = [
            method: 'POST',
            headers: ['X-Custom': 'value'],
            body: 'test body',
            connectTimeout: 5000,
            readTimeout: 15000,
            followRedirects: false,
            userAgent: 'TestAgent/1.0',
            ssl: [trustAll: true]
        ]

        when:
        def builder = HttpRequestBuilder.fromOpts('https://httpbin.org/post', opts)
        def connection = builder.build()

        then:
        connection.getRequestMethod() == 'POST'
        connection.getRequestProperty('X-Custom') == 'value'
        connection.getConnectTimeout() == 5000
        connection.getReadTimeout() == 15000
        !connection.getInstanceFollowRedirects()
        connection.getRequestProperty('User-Agent') == 'TestAgent/1.0'

        cleanup:
        connection?.disconnect()
    }

    def 'test fromOpts with empty map'() {
        when:
        def builder = HttpRequestBuilder.fromOpts('https://httpbin.org/get', [:])
        def connection = builder.build()

        then:
        connection.getRequestMethod() == 'GET'

        cleanup:
        connection?.disconnect()
    }

    def 'test fromOpts with null opts'() {
        when:
        def builder = HttpRequestBuilder.fromOpts('https://httpbin.org/get', null)
        def connection = builder.build()

        then:
        noExceptionThrown()
        connection.getRequestMethod() == 'GET'

        cleanup:
        connection?.disconnect()
    }

    def 'test builder fluent API chaining'() {
        when:
        def builder = new HttpRequestBuilder('https://httpbin.org/anything')
                .method('POST')
                .header('X-Test', 'value')
                .body('content')
                .connectTimeout(5000)
                .readTimeout(10000)
                .followRedirects(true)
                .userAgent('TestAgent')

        then:
        builder != null

        when:
        def connection = builder.build()

        then:
        connection != null

        cleanup:
        connection?.disconnect()
    }

    def 'test SSL config is passed through'() {
        given:
        def sslConfig = [trustAll: true]
        def builder = new HttpRequestBuilder('https://httpbin.org/get')
                .sslConfig(sslConfig)

        when:
        def connection = builder.build()

        then:
        noExceptionThrown()

        cleanup:
        connection?.disconnect()
    }

    def 'test null SSL config does not fail'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/get')
                .sslConfig(null)

        when:
        def connection = builder.build()

        then:
        noExceptionThrown()

        cleanup:
        connection?.disconnect()
    }

    def 'test invalid URL throws exception'() {
        given:
        def builder = new HttpRequestBuilder('not-a-valid-url')

        when:
        builder.build()

        then:
        thrown(IOException)
    }

    def 'test HTTP URL (not HTTPS) works'() {
        given:
        def builder = new HttpRequestBuilder('http://httpbin.org/get')

        when:
        def connection = builder.build()

        then:
        connection != null
        connection.getURL().getProtocol() == 'http'

        cleanup:
        connection?.disconnect()
    }

    def 'test multiple header accumulation'() {
        given:
        def builder = new HttpRequestBuilder('https://httpbin.org/headers')
                .header('X-Header-1', 'value1')
                .headers(['X-Header-2': 'value2', 'X-Header-3': 'value3'])
                .header('X-Header-4', 'value4')

        when:
        def connection = builder.build()

        then:
        connection.getRequestProperty('X-Header-1') == 'value1'
        connection.getRequestProperty('X-Header-2') == 'value2'
        connection.getRequestProperty('X-Header-3') == 'value3'
        connection.getRequestProperty('X-Header-4') == 'value4'

        cleanup:
        connection?.disconnect()
    }
}
