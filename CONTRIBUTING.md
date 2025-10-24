# Contributing to nf-requests

Thank you for your interest in contributing to the nf-requests Nextflow plugin! This document provides guidelines and instructions for testing, development, and contributing to the project.

## Table of Contents

- [Development Setup](#development-setup)
- [Running Tests](#running-tests)
- [Test Structure](#test-structure)
- [Writing Tests](#writing-tests)
- [Code Style](#code-style)
- [Submitting Contributions](#submitting-contributions)

## Development Setup

### Prerequisites

- Java 17 or later
- Gradle 7.x or later
- Nextflow 24.10.0 or later

### Clone and Build

```bash
git clone https://github.com/seqeralabs/nf-requests.git
cd nf-requests
./gradlew build
```

## Running Tests

### Run All Tests

```bash
./gradlew test
```

### Run Specific Test Class

```bash
./gradlew test --tests RequestPoolManagerTest
./gradlew test --tests NfRequestsExtensionTest
```

### Run Specific Test Method

```bash
./gradlew test --tests "RequestPoolManagerTest.test pool initialization with default size"
```

### Run Tests with Logging

```bash
./gradlew test --info
./gradlew test --debug
```

### Generate Test Reports

Test reports are automatically generated after running tests:

```bash
open build/reports/tests/test/index.html
```

### Run Tests with Coverage

```bash
./gradlew test jacocoTestReport
open build/reports/jacoco/test/html/index.html
```

## Test Structure

The test suite is organized into several categories:

### Unit Tests

Test individual components in isolation:

- **RequestPoolManagerTest** - Connection pool management, threading, semaphores
- **HttpRequestBuilderTest** - Request builder pattern, options, defaults
- **SSLConfigurerTest** - SSL/TLS configuration, certificate validation
- **ResponseParserTest** - Response parsing, JSON/text extraction, charset handling

### Integration Tests

- **MockHttpServerIntegrationTest** - Controlled HTTP scenarios using WireMock
  - Response codes, headers, timeouts
  - Redirects, chunked encoding
  - Large responses, query parameters

- **NfRequestsExtensionTest** - Main plugin functionality
  - Sync and async requests
  - Batch processing
  - Configuration handling
  - All HTTP methods

### Error Handling Tests

- **ErrorHandlingTest** - Comprehensive error scenarios
  - Network errors (unknown host, connection refused)
  - HTTP errors (4xx, 5xx)
  - Timeout errors
  - Data parsing errors
  - Edge cases

### Security Tests

- **SecurityTest** - Security-focused verification
  - SSL/TLS certificate validation
  - Hostname verification
  - Data isolation
  - Injection protection

### Workflow Integration Tests

- **WorkflowIntegrationTest** - Real-world Nextflow patterns
  - Configuration from nextflow.config
  - REST API operations
  - Data transformation pipelines
  - Async workflow patterns

## Writing Tests

### Test Structure (Spock Framework)

```groovy
class MyComponentTest extends Specification {

    def setup() {
        // Run before each test
    }

    def cleanup() {
        // Run after each test
    }

    def 'test should do something'() {
        given: 'setup test data'
        def input = 'test'

        when: 'perform action'
        def result = component.process(input)

        then: 'verify expectations'
        result == 'expected'
    }
}
```

### Using WireMock for HTTP Mocking

```groovy
import com.github.tomakehurst.wiremock.WireMockServer
import static com.github.tomakehurst.wiremock.client.WireMock.*

class MyIntegrationTest extends Specification {

    WireMockServer wireMockServer

    def setup() {
        wireMockServer = new WireMockServer(
            WireMockConfiguration.options().dynamicPort()
        )
        wireMockServer.start()
    }

    def cleanup() {
        wireMockServer?.stop()
    }

    def 'test HTTP interaction'() {
        given:
        wireMockServer.stubFor(
            get(urlEqualTo("/test"))
                .willReturn(aResponse()
                    .withStatus(200)
                    .withBody("Success"))
        )

        when:
        def result = makeRequest("${wireMockServer.baseUrl()}/test")

        then:
        result == "Success"
    }
}
```

### Test Guidelines

1. **Descriptive Test Names**: Use clear, descriptive test names
   ```groovy
   def 'test async request completes successfully'() { ... }
   def 'test connection timeout throws exception'() { ... }
   ```

2. **Arrange-Act-Assert Pattern**: Use given-when-then blocks
   ```groovy
   given: 'test setup'
   when: 'action'
   then: 'verification'
   ```

3. **Test Isolation**: Each test should be independent
   - Clean up resources in `cleanup()` block
   - Don't rely on test execution order

4. **Mock External Dependencies**: Use WireMock for HTTP endpoints
   - Don't rely on external services for unit tests
   - Use real endpoints sparingly in integration tests

5. **Handle Async Operations**: Use proper timeouts
   ```groovy
   def future = asyncOperation()
   def result = future.get(10, TimeUnit.SECONDS)
   ```

6. **Test Both Success and Failure**: Cover happy and error paths
   ```groovy
   def 'test successful case'() { ... }
   def 'test error handling'() { ... }
   ```

## Test Coverage Goals

- **Unit Tests**: 80%+ code coverage
- **Integration Tests**: Cover all major workflows
- **Error Tests**: Test all error conditions
- **Security Tests**: Verify all security features

## Running Example Scripts

Test the example workflows:

```bash
# Build the plugin first
./gradlew build

# Run examples (requires Nextflow)
nextflow run examples/basic-request.nf -plugins nf-requests@0.1.0
nextflow run examples/async-parallel.nf -plugins nf-requests@0.1.0
nextflow run examples/json-api.nf -plugins nf-requests@0.1.0
```

## Code Style

### Groovy Conventions

- Use 4 spaces for indentation
- Follow standard Groovy naming conventions
- Add JavaDoc comments for public APIs
- Use `@CompileStatic` where possible for performance

### Example

```groovy
/**
 * Makes an HTTP request with the specified options.
 *
 * @param url The target URL
 * @param opts Request options (method, headers, body, etc.)
 * @return HttpURLConnection with the response
 * @throws RuntimeException if the request fails
 */
@Function
HttpURLConnection request(String url, Map opts = [:]) {
    // Implementation
}
```

## Debugging Tests

### Enable Verbose Logging

```bash
./gradlew test --info --stacktrace
```

### Debug in IDE

Most IDEs support debugging Spock tests directly:

1. Set breakpoints in test code
2. Right-click test → Debug
3. Step through execution

### Print Debug Information

```groovy
def 'test with debug output'() {
    given:
    def value = compute()
    println "Debug: value = ${value}"

    expect:
    value == expected
}
```

## Continuous Integration

Tests are automatically run on:
- Every pull request
- Every commit to main branch
- Scheduled nightly builds

Ensure all tests pass before submitting a pull request.

## Submitting Contributions

### Pull Request Process

1. **Fork the repository**
2. **Create a feature branch**
   ```bash
   git checkout -b feature/my-new-feature
   ```

3. **Make your changes**
   - Write code
   - Add tests
   - Update documentation

4. **Run tests locally**
   ```bash
   ./gradlew test
   ```

5. **Commit your changes**
   ```bash
   git commit -m "Add new feature"
   ```

6. **Push to your fork**
   ```bash
   git push origin feature/my-new-feature
   ```

7. **Open a pull request**
   - Describe your changes
   - Reference any related issues
   - Ensure CI tests pass

### Pull Request Checklist

- [ ] Tests added for new functionality
- [ ] All tests passing
- [ ] Code follows style guidelines
- [ ] Documentation updated
- [ ] Examples updated (if applicable)
- [ ] Changelog updated

## Common Issues

### Tests Fail with Network Errors

Some tests require internet connectivity. If you're behind a proxy or firewall:

```bash
# Set proxy for tests
export GRADLE_OPTS="-Dhttps.proxyHost=proxy.example.com -Dhttps.proxyPort=8080"
./gradlew test
```

### WireMock Port Conflicts

If WireMock tests fail with port conflicts:
- WireMock uses dynamic ports by default
- Ensure no other tests are running concurrently
- Check for processes using ports 8000-9000

### Timeout Failures

If tests timeout frequently:
- Increase timeout values in test configuration
- Check network connectivity
- Verify external services (httpbin.org, etc.) are accessible

## Getting Help

- **Issues**: [GitHub Issues](https://github.com/seqeralabs/nf-requests/issues)
- **Discussions**: [GitHub Discussions](https://github.com/seqeralabs/nf-requests/discussions)
- **Nextflow Community**: [Nextflow Slack](https://nextflow.io/slack.html)

## License

By contributing, you agree that your contributions will be licensed under the same Apache 2.0 License that covers the project.
