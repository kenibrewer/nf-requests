# nf-requests plugin

A Nextflow plugin that provides HTTP/HTTPS request functionality for workflows, enabling seamless integration with REST APIs, webhooks, and external services.

## Features

- Synchronous and asynchronous HTTP requests
- Automatic JSON parsing and serialization
- Connection pooling for efficient parallel requests
- Custom headers, timeouts, and SSL configuration
- Support for all HTTP methods (GET, POST, PUT, DELETE, PATCH, etc.)
- Built-in error handling and response parsing
- Integration with Nextflow channels for data-driven requests

## Installation

Add the plugin to your Nextflow pipeline:

```groovy
plugins {
    id 'nf-requests@0.1.0'
}
```

Or use it directly in your pipeline:

```bash
nextflow run your-pipeline.nf -plugins nf-requests@0.1.0
```

## Quick Start

```groovy
include { requestJson } from 'plugin/nf-requests'

workflow {
    // Fetch JSON data from an API
    def data = requestJson('https://api.example.com/data')
    println "Received: ${data}"
}
```

## Usage

### Basic Requests

```groovy
include { request; requestText; requestJson } from 'plugin/nf-requests'

workflow {
    // Simple GET request
    def conn = request('https://api.example.com/endpoint')
    println "Status: ${conn.getResponseCode()}"
    conn.disconnect()

    // GET request as text
    def text = requestText('https://api.example.com/data.txt')

    // GET request with JSON parsing
    def json = requestJson('https://api.example.com/data.json')
}
```

### POST Requests

```groovy
import groovy.json.JsonOutput

include { request; requestJson } from 'plugin/nf-requests'

workflow {
    // POST with JSON body
    def payload = [name: 'Pipeline', status: 'running']
    def response = requestJson('https://api.example.com/status', [
        method: 'POST',
        body: JsonOutput.toJson(payload),
        headers: ['Content-Type': 'application/json']
    ])
}
```

### Custom Headers and Options

```groovy
include { request } from 'plugin/nf-requests'

workflow {
    def conn = request('https://api.example.com/data', [
        method: 'GET',
        headers: [
            'Authorization': 'Bearer YOUR_TOKEN',
            'X-Custom-Header': 'value'
        ],
        connectTimeout: 5000,  // 5 seconds
        readTimeout: 30000     // 30 seconds
    ])
}
```

### Async and Parallel Requests

```groovy
include { asyncRequest; asyncRequestJson; requestAll } from 'plugin/nf-requests'

workflow {
    // Single async request
    def future = asyncRequestJson('https://api.example.com/data')
    // Do other work...
    def data = future.get()  // Wait for completion

    // Parallel batch requests
    def urls = [
        'https://api.example.com/data/1',
        'https://api.example.com/data/2',
        'https://api.example.com/data/3'
    ]
    def connections = requestAll(urls)

    // Batch requests with different options
    def mixed = [
        ['https://api.example.com/get', [:]],
        ['https://api.example.com/post', [method: 'POST', body: 'data']]
    ]
    def results = requestAll(mixed)
}
```

### Integration with Channels

```groovy
include { requestJson } from 'plugin/nf-requests'

workflow {
    Channel.of(1, 2, 3, 4, 5)
        .map { id ->
            requestJson("https://api.example.com/items/${id}")
        }
        .map { item ->
            [id: item.id, name: item.name]
        }
        .view()
}
```

## Configuration

Configure the plugin globally in your `nextflow.config`:

```groovy
plugins {
    id 'nf-requests@0.1.0'
}

requests {
    poolSize = 20              // Connection pool size (default: 10)
    connectTimeout = 10000     // Connect timeout in ms (default: 10000)
    readTimeout = 30000        // Read timeout in ms (default: 30000)
    followRedirects = true     // Follow HTTP redirects (default: true)
    userAgent = 'MyPipeline/1.0'  // Custom User-Agent (default: nf-requests/0.1.0)
}
```

## Available Functions

| Function | Description | Returns |
|----------|-------------|---------|
| `request(url, opts)` | Synchronous HTTP request | HttpURLConnection |
| `asyncRequest(url, opts)` | Asynchronous HTTP request | CompletableFuture<HttpURLConnection> |
| `requestAll(urls, opts)` | Parallel batch requests | List<HttpURLConnection> |
| `requestJson(url, opts)` | Synchronous request with JSON parsing | Object (Map/List) |
| `requestText(url, opts)` | Synchronous request as text | String |
| `asyncRequestJson(url, opts)` | Async request with JSON parsing | CompletableFuture<Object> |
| `asyncRequestText(url, opts)` | Async request as text | CompletableFuture<String> |

## Request Options

| Option | Type | Default | Description |
|--------|------|---------|-------------|
| `method` | String | 'GET' | HTTP method (GET, POST, PUT, DELETE, etc.) |
| `headers` | Map | {} | Custom HTTP headers |
| `body` | String | null | Request body for POST/PUT requests |
| `connectTimeout` | Integer | 10000 | Connection timeout in milliseconds |
| `readTimeout` | Integer | 30000 | Read timeout in milliseconds |
| `followRedirects` | Boolean | true | Follow HTTP redirects |
| `userAgent` | String | 'nf-requests/0.1.0' | User-Agent header |
| `encoding` | String | 'UTF-8' | Character encoding for text responses |

## Examples

See the [examples](examples/) directory for complete working examples:

- [basic-request.nf](examples/basic-request.nf) - Basic HTTP requests with various methods
- [json-api.nf](examples/json-api.nf) - Working with JSON REST APIs
- [async-parallel.nf](examples/async-parallel.nf) - Async and parallel request patterns

## Building

To build the plugin:
```bash
make assemble
```

## Testing with Nextflow

The plugin can be tested without a local Nextflow installation:

1. Build and install the plugin to your local Nextflow installation: `make install`
2. Run a pipeline with the plugin: `nextflow run hello -plugins nf-requests@0.1.0`

## Publishing

Plugins can be published to a central plugin registry to make them accessible to the Nextflow community. 


Follow these steps to publish the plugin to the Nextflow Plugin Registry:

1. Create a file named `$HOME/.gradle/gradle.properties`, where $HOME is your home directory. Add the following properties:

    * `pluginRegistry.accessToken`: Your Nextflow Plugin Registry access token. 

2. Use the following command to package and create a release for your plugin on GitHub: `make release`.


> [!NOTE]
> The Nextflow Pluging registry is currently avaialable as private beta technology. Contact info@nextflow.io to learn how to get access to it.
> 