#!/usr/bin/env nextflow

/*
 * Example: Working with JSON APIs using nf-requests
 *
 * This example demonstrates how to interact with REST APIs that
 * use JSON for request and response data, including automatic
 * JSON parsing and serialization.
 */

// Import JSON-focused functions
include { requestJson; asyncRequestJson; request } from 'plugin/nf-requests'

// Helper to convert Groovy object to JSON string
import groovy.json.JsonOutput

workflow {

    // Example 1: Simple GET request with JSON response
    println "=== Example 1: GET JSON Data ==="
    def jsonData = requestJson('https://httpbin.org/json')
    println "Received JSON object with keys: ${jsonData.keySet()}"
    println "Data type: ${jsonData.getClass().simpleName}"

    println "\n"


    // Example 2: POST JSON data
    println "=== Example 2: POST JSON Data ==="

    // Create a Groovy map
    def requestData = [
        name: 'Nextflow Pipeline',
        version: '1.0',
        features: ['parallel', 'scalable', 'reproducible'],
        config: [
            memory: '8 GB',
            cpus: 4
        ]
    ]

    // Convert to JSON string
    def jsonBody = JsonOutput.toJson(requestData)
    println "Sending: ${jsonBody}"

    // Make POST request
    def response = requestJson('https://httpbin.org/post', [
        method: 'POST',
        body: jsonBody,
        headers: ['Content-Type': 'application/json']
    ])

    println "Response received:"
    println "  URL: ${response.url}"
    println "  JSON data echoed back: ${response.json}"

    println "\n"


    // Example 3: Working with a mock REST API
    println "=== Example 3: RESTful API Interactions ==="

    // GET a user by ID
    def user = requestJson('https://jsonplaceholder.typicode.com/users/1')
    println "User: ${user.name} (${user.email})"
    println "Company: ${user.company.name}"

    println "\n"


    // Example 4: Fetching and processing multiple JSON resources
    println "=== Example 4: Processing Multiple JSON Resources ==="

    def userIds = [1, 2, 3]
    def users = userIds.collect { id ->
        requestJson("https://jsonplaceholder.typicode.com/users/${id}")
    }

    users.each { u ->
        println "  - ${u.name}: ${u.email}"
    }

    println "\n"


    // Example 5: Async JSON requests
    println "=== Example 5: Async JSON Requests ==="

    def postIds = [1, 2, 3, 4, 5]
    def futures = postIds.collect { id ->
        asyncRequestJson("https://jsonplaceholder.typicode.com/posts/${id}")
    }

    println "Fetching ${futures.size()} posts asynchronously..."

    def posts = futures.collect { it.get() }
    posts.each { post ->
        println "  Post ${post.id}: ${post.title}"
    }

    println "\n"


    // Example 6: Creating a resource via POST
    println "=== Example 6: Creating a Resource (POST) ==="

    def newPost = [
        title: 'Nextflow Workflow Results',
        body: 'This is a post created from a Nextflow workflow',
        userId: 1
    ]

    def createResponse = requestJson('https://jsonplaceholder.typicode.com/posts', [
        method: 'POST',
        body: JsonOutput.toJson(newPost),
        headers: ['Content-Type': 'application/json']
    ])

    println "Created post with ID: ${createResponse.id}"
    println "Title: ${createResponse.title}"

    println "\n"


    // Example 7: Updating a resource via PUT
    println "=== Example 7: Updating a Resource (PUT) ==="

    def updateData = [
        id: 1,
        title: 'Updated Title from Nextflow',
        body: 'Updated content',
        userId: 1
    ]

    def updateResponse = requestJson('https://jsonplaceholder.typicode.com/posts/1', [
        method: 'PUT',
        body: JsonOutput.toJson(updateData),
        headers: ['Content-Type': 'application/json']
    ])

    println "Updated post:"
    println "  ID: ${updateResponse.id}"
    println "  Title: ${updateResponse.title}"

    println "\n"


    // Example 8: Deleting a resource
    println "=== Example 8: Deleting a Resource (DELETE) ==="

    def conn = request('https://jsonplaceholder.typicode.com/posts/1', [
        method: 'DELETE'
    ])

    println "Delete status: ${conn.getResponseCode()}"
    conn.disconnect()

    println "\n"


    // Example 9: Handling pagination
    println "=== Example 9: Paginated API Results ==="

    def page1 = requestJson('https://jsonplaceholder.typicode.com/posts?_page=1&_limit=5')
    def page2 = requestJson('https://jsonplaceholder.typicode.com/posts?_page=2&_limit=5')

    println "Page 1 (${page1.size()} items):"
    page1.each { println "  - ${it.title}" }

    println "\nPage 2 (${page2.size()} items):"
    page2.each { println "  - ${it.title}" }

    println "\n"


    // Example 10: Error handling with JSON APIs
    println "=== Example 10: Error Handling ==="

    try {
        def notFound = requestJson('https://jsonplaceholder.typicode.com/posts/999999')
        println "Result: ${notFound}"
    } catch (Exception e) {
        println "Caught exception: ${e.message}"
    }

    // Better approach: check status code first
    def testConn = request('https://jsonplaceholder.typicode.com/posts/999999')
    if (testConn.getResponseCode() == 404) {
        println "Resource not found (404)"
    }
    testConn.disconnect()

    println "\n"


    // Example 11: Working with nested JSON structures
    println "=== Example 11: Nested JSON Structures ==="

    def userWithPosts = requestJson('https://jsonplaceholder.typicode.com/users/1')
    println "User details:"
    println "  Name: ${userWithPosts.name}"
    println "  Address: ${userWithPosts.address.street}, ${userWithPosts.address.city}"
    println "  Geo: Lat ${userWithPosts.address.geo.lat}, Lng ${userWithPosts.address.geo.lng}"
    println "  Company: ${userWithPosts.company.name}"
    println "  Catchphrase: ${userWithPosts.company.catchPhrase}"

    println "\n"


    // Example 12: Combining JSON API with Nextflow channels
    println "=== Example 12: JSON API + Nextflow Channels ==="

    Channel.of(1, 2, 3, 4, 5)
        .map { userId ->
            requestJson("https://jsonplaceholder.typicode.com/users/${userId}")
        }
        .map { user ->
            [
                name: user.name,
                email: user.email,
                domain: user.email.tokenize('@')[1]
            ]
        }
        .view { "User: ${it.name} (${it.domain})" }


    println "\n=== All JSON API examples completed! ==="
}
