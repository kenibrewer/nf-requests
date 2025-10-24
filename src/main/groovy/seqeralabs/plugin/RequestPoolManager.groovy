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

import groovy.transform.CompileStatic
import groovy.util.logging.Slf4j

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Callable

/**
 * Manages HTTP request connection pooling and concurrent request throttling.
 *
 * This class provides a thread pool for executing HTTP requests asynchronously
 * and uses a semaphore to limit the number of concurrent connections to prevent
 * overwhelming servers.
 *
 * @author Seqera Labs
 */
@Slf4j
@CompileStatic
class RequestPoolManager {

    private ExecutorService executorService
    private Semaphore semaphore
    private int poolSize
    private volatile boolean shutdown = false

    /**
     * Creates a new RequestPoolManager with the specified pool size.
     *
     * @param poolSize Maximum number of concurrent HTTP connections (default: 10)
     */
    RequestPoolManager(int poolSize = 10) {
        this.poolSize = poolSize
        this.executorService = Executors.newFixedThreadPool(poolSize, { runnable ->
            Thread thread = new Thread(runnable)
            thread.setName("nf-requests-worker-${thread.getId()}")
            thread.setDaemon(true)
            return thread
        } as java.util.concurrent.ThreadFactory)
        this.semaphore = new Semaphore(poolSize)
        log.debug "RequestPoolManager initialized with pool size: ${poolSize}"
    }

    /**
     * Executes a task asynchronously with connection pooling.
     *
     * @param task The task to execute
     * @return A CompletableFuture that completes with the task result
     */
    <T> CompletableFuture<T> executeAsync(Callable<T> task) {
        if (shutdown) {
            throw new IllegalStateException("RequestPoolManager has been shut down")
        }

        CompletableFuture<T> future = new CompletableFuture<>()

        executorService.submit({
            try {
                // Acquire permit to limit concurrent connections
                semaphore.acquire()
                log.trace "Acquired connection permit (available: ${semaphore.availablePermits()})"

                try {
                    T result = task.call()
                    future.complete(result)
                } catch (Exception e) {
                    log.error("Error executing async request", e)
                    future.completeExceptionally(e)
                } finally {
                    // Always release the permit
                    semaphore.release()
                    log.trace "Released connection permit (available: ${semaphore.availablePermits()})"
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt()
                future.completeExceptionally(e)
            }
        } as Runnable)

        return future
    }

    /**
     * Executes multiple tasks in parallel with connection pooling.
     *
     * @param tasks List of tasks to execute
     * @return A CompletableFuture that completes with a list of results
     */
    <T> CompletableFuture<List<T>> executeAll(List<Callable<T>> tasks) {
        if (shutdown) {
            throw new IllegalStateException("RequestPoolManager has been shut down")
        }

        log.debug "Executing ${tasks.size()} tasks in parallel"

        List<CompletableFuture<T>> futures = tasks.collect { task ->
            executeAsync(task)
        }

        // Wait for all futures to complete
        return CompletableFuture.allOf(futures as CompletableFuture[])
            .thenApply({ _ ->
                futures.collect { future -> future.get() }
            })
    }

    /**
     * Returns the number of available connection permits.
     *
     * @return Number of available permits
     */
    int getAvailablePermits() {
        return semaphore.availablePermits()
    }

    /**
     * Returns the configured pool size.
     *
     * @return Pool size
     */
    int getPoolSize() {
        return poolSize
    }

    /**
     * Checks if the pool manager has been shut down.
     *
     * @return true if shut down, false otherwise
     */
    boolean isShutdown() {
        return shutdown
    }

    /**
     * Shuts down the executor service gracefully.
     * Waits up to 30 seconds for tasks to complete.
     */
    void shutdown() {
        if (shutdown) {
            return
        }

        log.debug "Shutting down RequestPoolManager"
        shutdown = true
        executorService.shutdown()

        try {
            if (!executorService.awaitTermination(30, TimeUnit.SECONDS)) {
                log.warn "Executor did not terminate in time, forcing shutdown"
                executorService.shutdownNow()

                if (!executorService.awaitTermination(10, TimeUnit.SECONDS)) {
                    log.error "Executor did not terminate after force shutdown"
                }
            }
        } catch (InterruptedException e) {
            log.error "Shutdown interrupted", e
            executorService.shutdownNow()
            Thread.currentThread().interrupt()
        }

        log.debug "RequestPoolManager shut down complete"
    }
}
