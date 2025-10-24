#!/usr/bin/env nextflow

/*
 * Example: Basic HTTP Requests with nf-requests
 *
 * This example demonstrates the basic usage of the nf-requests plugin
 * for making HTTP GET and POST requests from within Nextflow workflows.
 */

// Import the request functions from the plugin
include { request; requestText; requestJson } from 'plugin/nf-requests'

workflow {

    // Example 1: Simple GET request
    println "=== Example 1: Simple GET Request ==="
    def conn1 = request('https://httpbin.org/get')
    println "Status: ${conn1.getResponseCode()}"
    println "Response: ${conn1.getInputStream().getText()}"
    conn1.disconnect()

    println "\n"


    // Example 2: GET request with custom headers
    println "=== Example 2: GET with Custom Headers ==="
    def conn2 = request('https://httpbin.org/headers', [
        headers: [
            'X-Custom-Header': 'my-value',
            'User-Agent': 'Nextflow-Workflow/1.0'
        ]
    ])
    println "Status: ${conn2.getResponseCode()}"
    println "Response: ${conn2.getInputStream().getText()}"
    conn2.disconnect()

    println "\n"


    // Example 3: POST request with body
    println "=== Example 3: POST Request with Body ==="
    def postBody = 'key1=value1&key2=value2'
    def conn3 = request('https://httpbin.org/post', [
        method: 'POST',
        body: postBody,
        headers: ['Content-Type': 'application/x-www-form-urlencoded']
    ])
    println "Status: ${conn3.getResponseCode()}"
    println "Response: ${conn3.getInputStream().getText()}"
    conn3.disconnect()

    println "\n"


    // Example 4: POST JSON data
    println "=== Example 4: POST JSON Data ==="
    def jsonBody = '{"name": "Nextflow", "type": "workflow"}'
    def conn4 = request('https://httpbin.org/post', [
        method: 'POST',
        body: jsonBody,
        headers: ['Content-Type': 'application/json']
    ])
    println "Status: ${conn4.getResponseCode()}"
    println "Response: ${conn4.getInputStream().getText()}"
    conn4.disconnect()

    println "\n"


    // Example 5: Using requestText helper (automatically gets response as text)
    println "=== Example 5: Using requestText Helper ==="
    def text = requestText('https://httpbin.org/html')
    println "Response length: ${text.length()} characters"
    println "Contains 'html': ${text.contains('html')}"

    println "\n"


    // Example 6: Using requestJson helper (automatically parses JSON)
    println "=== Example 6: Using requestJson Helper ==="
    def json = requestJson('https://httpbin.org/json')
    println "JSON response: ${json}"

    println "\n"


    // Example 7: PUT request
    println "=== Example 7: PUT Request ==="
    def conn5 = request('https://httpbin.org/put', [
        method: 'PUT',
        body: 'updated data',
        headers: ['Content-Type': 'text/plain']
    ])
    println "Status: ${conn5.getResponseCode()}"
    conn5.disconnect()

    println "\n"


    // Example 8: DELETE request
    println "=== Example 8: DELETE Request ==="
    def conn6 = request('https://httpbin.org/delete', [
        method: 'DELETE'
    ])
    println "Status: ${conn6.getResponseCode()}"
    conn6.disconnect()

    println "\n"


    // Example 9: Custom timeout settings
    println "=== Example 9: Custom Timeouts ==="
    def conn7 = request('https://httpbin.org/delay/1', [
        connectTimeout: 5000,  // 5 seconds
        readTimeout: 10000     // 10 seconds
    ])
    println "Status: ${conn7.getResponseCode()}"
    conn7.disconnect()


    println "\n=== All examples completed successfully! ==="
}
