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

/**
 * Integration tests for Nextflow workflow scenarios
 *
 * These tests verify that the plugin works correctly within
 * Nextflow workflows and with Nextflow-specific features.
 *
 * @author Seqera Labs
 */
class WorkflowIntegrationTest extends Specification {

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

    // ========== Configuration Tests ==========

    def 'test plugin initialization from session config'() {
        given:
        def customSession = Mock(Session) {
            getConfig() >> [
                requests: [
                    poolSize: 15,
                    connectTimeout: 7000,
                    readTimeout: 45000,
                    followRedirects: false,
                    userAgent: 'MyWorkflow/1.0'
                ]
            ]
        }

        when:
        def customExtension = new NfRequestsExtension()
        customExtension.init(customSession)

        then:
        customExtension.getPoolManager().getPoolSize() == 15

        cleanup:
        customExtension.getPoolManager()?.shutdown()
    }

    def 'test plugin with minimal config'() {
        given:
        def minimalSession = Mock(Session) {
            getConfig() >> [:]
        }

        when:
        def minimalExtension = new NfRequestsExtension()
        minimalExtension.init(minimalSession)

        then:
        minimalExtension.getPoolManager() != null
        minimalExtension.getPoolManager().getPoolSize() == 10  // default

        cleanup:
        minimalExtension.getPoolManager()?.shutdown()
    }

    def 'test partial config uses defaults for missing values'() {
        given:
        def partialSession = Mock(Session) {
            getConfig() >> [
                requests: [
                    poolSize: 20
                    // Other values should use defaults
                ]
            ]
        }

        when:
        def partialExtension = new NfRequestsExtension()
        partialExtension.init(partialSession)

        def connection = partialExtension.request('https://httpbin.org/get')

        then:
        partialExtension.getPoolManager().getPoolSize() == 20
        connection.getConnectTimeout() == 10000  // default
        connection.getReadTimeout() == 30000     // default

        cleanup:
        connection?.disconnect()
        partialExtension.getPoolManager()?.shutdown()
    }

    // ========== Real-world Workflow Patterns ==========

    def 'test fetching API data for workflow inputs'() {
        given:
        def url = 'https://jsonplaceholder.typicode.com/users'

        when:
        def users = extension.requestJson(url)

        then:
        users instanceof List
        users.size() > 0
        users[0].name != null
        users[0].email != null
    }

    def 'test data transformation pipeline'() {
        given:
        def url = 'https://jsonplaceholder.typicode.com/users/1'

        when:
        def user = extension.requestJson(url)
        def transformed = [
            fullName: user.name,
            emailDomain: user.email.tokenize('@')[1],
            city: user.address.city,
            company: user.company.name
        ]

        then:
        transformed.fullName != null
        transformed.emailDomain != null
        transformed.city != null
        transformed.company != null
    }

    def 'test collecting multiple API resources'() {
        given:
        def userIds = [1, 2, 3]

        when:
        def users = userIds.collect { id ->
            extension.requestJson("https://jsonplaceholder.typicode.com/users/${id}")
        }

        then:
        users.size() == 3
        users.every { it.name != null && it.email != null }
    }

    def 'test parallel data fetching for large datasets'() {
        given:
        def ids = (1..10)
        def urls = ids.collect { "https://jsonplaceholder.typicode.com/posts/${it}" }

        when:
        long startTime = System.currentTimeMillis()
        def futures = urls.collect { url -> extension.asyncRequestJson(url) }
        def posts = futures*.get()
        long duration = System.currentTimeMillis() - startTime

        then:
        posts.size() == 10
        posts.every { it.title != null }
        // Parallel execution should be faster than sequential
        duration < 10000  // Should complete in reasonable time

        and:
        "Fetching 10 posts took ${duration}ms"
    }

    def 'test error handling in data pipelines'() {
        given:
        def urls = [
            'https://jsonplaceholder.typicode.com/users/1',
            'https://this-will-fail-definitely-123456.com',
            'https://jsonplaceholder.typicode.com/users/3'
        ]

        when:
        def results = urls.collect { url ->
            try {
                return [success: true, data: extension.requestJson(url, [connectTimeout: 2000])]
            } catch (Exception e) {
                return [success: false, error: e.message]
            }
        }

        then:
        results[0].success == true
        results[1].success == false
        results[2].success == true
        results[0].data.name != null
        results[2].data.name != null
    }

    // ========== REST API Integration Patterns ==========

    def 'test REST CRUD operations'() {
        given:
        def baseUrl = 'https://jsonplaceholder.typicode.com/posts'

        when:
        // CREATE
        def createResponse = extension.requestJson(baseUrl, [
            method: 'POST',
            body: '{"title": "test", "body": "content", "userId": 1}',
            headers: ['Content-Type': 'application/json']
        ])

        // READ
        def readResponse = extension.requestJson("${baseUrl}/1")

        // UPDATE
        def updateResponse = extension.requestJson("${baseUrl}/1", [
            method: 'PUT',
            body: '{"id": 1, "title": "updated", "body": "new content", "userId": 1}',
            headers: ['Content-Type': 'application/json']
        ])

        // DELETE
        def deleteConn = extension.request("${baseUrl}/1", [method: 'DELETE'])

        then:
        createResponse.id != null
        readResponse.title != null
        updateResponse.title == 'updated'
        deleteConn.getResponseCode() == 200

        cleanup:
        deleteConn?.disconnect()
    }

    def 'test paginated API consumption'() {
        given:
        def page1 = extension.requestJson('https://jsonplaceholder.typicode.com/posts?_page=1&_limit=10')
        def page2 = extension.requestJson('https://jsonplaceholder.typicode.com/posts?_page=2&_limit=10')

        expect:
        page1.size() == 10
        page2.size() == 10
        page1[0].id != page2[0].id
    }

    def 'test API authentication with headers'() {
        given:
        def url = 'https://httpbin.org/bearer'
        def opts = [
            headers: ['Authorization': 'Bearer test-token']
        ]

        when:
        def response = extension.requestJson(url, opts)

        then:
        response.authenticated == true
        response.token == 'test-token'
    }

    // ========== Data Processing Patterns ==========

    def 'test filtering API results'() {
        given:
        def users = extension.requestJson('https://jsonplaceholder.typicode.com/users')

        when:
        def filtered = users.findAll { user ->
            user.email.endsWith('.biz') || user.email.endsWith('.com')
        }

        then:
        filtered.size() > 0
        filtered.every { it.email.endsWith('.biz') || it.email.endsWith('.com') }
    }

    def 'test mapping API data to workflow format'() {
        given:
        def posts = extension.requestJson('https://jsonplaceholder.typicode.com/posts?_limit=5')

        when:
        def simplified = posts.collect { post ->
            [
                id: post.id,
                title: post.title.take(30) + '...',
                length: post.body.length()
            ]
        }

        then:
        simplified.size() == 5
        simplified.every { it.id != null && it.title != null && it.length > 0 }
    }

    def 'test aggregating data from multiple sources'() {
        given:
        def user = extension.requestJson('https://jsonplaceholder.typicode.com/users/1')
        def posts = extension.requestJson('https://jsonplaceholder.typicode.com/posts?userId=1')

        when:
        def aggregated = [
            user: user.name,
            email: user.email,
            totalPosts: posts.size(),
            postTitles: posts.collect { it.title }
        ]

        then:
        aggregated.user != null
        aggregated.totalPosts > 0
        aggregated.postTitles.size() == aggregated.totalPosts
    }

    // ========== Async Workflow Patterns ==========

    def 'test async data fetching with callback pattern'() {
        given:
        def urls = (1..5).collect { "https://jsonplaceholder.typicode.com/users/${it}" }
        def results = []

        when:
        def futures = urls.collect { url ->
            extension.asyncRequestJson(url).thenApply { data ->
                results << data
                return data
            }
        }

        futures*.get()  // Wait for completion

        then:
        results.size() == 5
        results.every { it.name != null }
    }

    def 'test async error recovery'() {
        given:
        def urls = [
            'https://jsonplaceholder.typicode.com/users/1',
            'https://invalid-url-definitely-fails-12345.com',
            'https://jsonplaceholder.typicode.com/users/2'
        ]

        when:
        def futures = urls.collect { url ->
            extension.asyncRequestJson(url, [connectTimeout: 2000])
                .exceptionally { error ->
                    return [error: true, message: error.message]
                }
        }

        def results = futures*.get()

        then:
        results.size() == 3
        results[0].error == null
        results[1].error == true
        results[2].error == null
    }

    // ========== Real-world Use Cases ==========

    def 'test downloading workflow metadata'() {
        given:
        def url = 'https://api.github.com/repos/nextflow-io/nextflow/releases/latest'

        when:
        def release = extension.requestJson(url, [
            headers: ['User-Agent': 'nf-requests-test']
        ])

        then:
        release.tag_name != null
        release.name != null
        release.published_at != null
    }

    def 'test health check endpoints'() {
        given:
        def endpoints = [
            'https://httpbin.org/get',
            'https://www.google.com',
            'https://api.github.com'
        ]

        when:
        def health = endpoints.collect { url ->
            try {
                def conn = extension.request(url, [connectTimeout: 3000])
                def status = conn.getResponseCode()
                conn.disconnect()
                return [url: url, status: status, healthy: status < 400]
            } catch (Exception e) {
                return [url: url, status: -1, healthy: false, error: e.message]
            }
        }

        then:
        health.size() == 3
        health.every { it.url != null }
    }

    def 'test webhook notifications'() {
        given:
        def webhookUrl = 'https://httpbin.org/post'
        def payload = [
            workflow: 'test-pipeline',
            status: 'completed',
            timestamp: new Date().toString()
        ]

        when:
        def response = extension.requestJson(webhookUrl, [
            method: 'POST',
            body: groovy.json.JsonOutput.toJson(payload),
            headers: ['Content-Type': 'application/json']
        ])

        then:
        response.json.workflow == 'test-pipeline'
        response.json.status == 'completed'
    }
}
