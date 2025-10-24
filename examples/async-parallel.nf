#!/usr/bin/env nextflow

/*
 * Example: Async and Parallel Requests with nf-requests
 *
 * This example demonstrates how to use the async request functions
 * and parallel batch processing to efficiently make multiple HTTP
 * requests without blocking the workflow.
 */

// Import the async request functions
include { asyncRequest; asyncRequestJson; requestAll } from 'plugin/nf-requests'

workflow {

    // Example 1: Single async request
    println "=== Example 1: Single Async Request ==="
    def future1 = asyncRequest('https://httpbin.org/get')
    println "Request initiated (non-blocking)..."

    // You can do other work here while the request is processing
    println "Doing other work while request is in progress..."

    // Get the result when needed
    def conn1 = future1.get()
    println "Status: ${conn1.getResponseCode()}"
    println "Response: ${conn1.getInputStream().getText()}"
    conn1.disconnect()

    println "\n"


    // Example 2: Multiple async requests processed in parallel
    println "=== Example 2: Multiple Async Requests ==="
    def urls = [
        'https://httpbin.org/get?id=1',
        'https://httpbin.org/get?id=2',
        'https://httpbin.org/get?id=3',
        'https://httpbin.org/get?id=4',
        'https://httpbin.org/get?id=5'
    ]

    // Start all requests asynchronously
    def futures = urls.collect { url -> asyncRequest(url) }
    println "Started ${futures.size()} requests in parallel..."

    // Wait for all to complete and process results
    futures.eachWithIndex { future, idx ->
        def conn = future.get()
        println "Request ${idx + 1}: Status ${conn.getResponseCode()}"
        conn.disconnect()
    }

    println "\n"


    // Example 3: Using requestAll for batch processing
    println "=== Example 3: Batch Requests with requestAll ==="
    def batchUrls = [
        'https://httpbin.org/get?batch=1',
        'https://httpbin.org/get?batch=2',
        'https://httpbin.org/get?batch=3'
    ]

    long startTime = System.currentTimeMillis()
    def connections = requestAll(batchUrls)
    long duration = System.currentTimeMillis() - startTime

    println "Completed ${connections.size()} requests in ${duration}ms"
    connections.eachWithIndex { conn, idx ->
        println "Batch ${idx + 1}: Status ${conn.getResponseCode()}"
        conn.disconnect()
    }

    println "\n"


    // Example 4: requestAll with different options per URL
    println "=== Example 4: Batch Requests with Different Options ==="
    def mixedRequests = [
        ['https://httpbin.org/get', [:]],
        ['https://httpbin.org/post', [method: 'POST', body: 'test']],
        ['https://httpbin.org/headers', [headers: ['X-Custom': 'value']]]
    ]

    def results = requestAll(mixedRequests)
    results.eachWithIndex { conn, idx ->
        println "Request ${idx + 1}: Status ${conn.getResponseCode()}, Method ${conn.getRequestMethod()}"
        conn.disconnect()
    }

    println "\n"


    // Example 5: Async JSON requests
    println "=== Example 5: Async JSON Parsing ==="
    def jsonFuture = asyncRequestJson('https://httpbin.org/json')
    println "JSON request started..."

    def jsonData = jsonFuture.get()
    println "JSON data received: ${jsonData.getClass().simpleName}"
    println "Keys: ${jsonData.keySet()}"

    println "\n"


    // Example 6: Parallel processing with connection pool limits
    println "=== Example 6: Connection Pool Throttling ==="
    println "Making 20 requests with connection pool (default pool size: 10)"

    def manyUrls = (1..20).collect { "https://httpbin.org/get?num=${it}" }

    startTime = System.currentTimeMillis()
    def manyConnections = requestAll(manyUrls)
    duration = System.currentTimeMillis() - startTime

    println "Completed ${manyConnections.size()} requests in ${duration}ms"
    println "Average: ${duration / manyConnections.size()}ms per request"

    // Check all succeeded
    def successCount = manyConnections.count { it.getResponseCode() == 200 }
    println "Successful requests: ${successCount}/${manyConnections.size()}"

    manyConnections*.disconnect()

    println "\n"


    // Example 7: Error handling with async requests
    println "=== Example 7: Error Handling ==="
    def goodFuture = asyncRequest('https://httpbin.org/get')
    def badFuture = asyncRequest('https://httpbin.org/status/500')

    // Good request
    def goodConn = goodFuture.get()
    println "Good request: ${goodConn.getResponseCode()}"
    goodConn.disconnect()

    // Bad request (but still returns a connection with error code)
    def badConn = badFuture.get()
    println "Bad request: ${badConn.getResponseCode()}"
    badConn.disconnect()

    println "\n"


    // Example 8: Combining async with workflow channels
    println "=== Example 8: Integration with Nextflow Channels ==="

    // Create a channel with API endpoints
    def apiEndpoints = Channel.of(
        'https://httpbin.org/get?endpoint=1',
        'https://httpbin.org/get?endpoint=2',
        'https://httpbin.org/get?endpoint=3'
    )

    // Process each endpoint - requests happen in parallel due to channel parallelism
    apiEndpoints
        .map { url ->
            def conn = asyncRequest(url).get()
            def status = conn.getResponseCode()
            conn.disconnect()
            return [url: url, status: status]
        }
        .view { result ->
            "Processed: ${result.url} -> Status: ${result.status}"
        }


    println "\n=== All async/parallel examples completed! ==="
}
