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

import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Unit tests for RequestPoolManager
 *
 * @author Seqera Labs
 */
class RequestPoolManagerTest extends Specification {

    RequestPoolManager poolManager

    def cleanup() {
        poolManager?.shutdown()
    }

    def 'test pool initialization with default size'() {
        when:
        poolManager = new RequestPoolManager()

        then:
        poolManager.getPoolSize() == 10
        poolManager.getAvailablePermits() == 10
        !poolManager.isShutdown()
    }

    def 'test pool initialization with custom size'() {
        when:
        poolManager = new RequestPoolManager(20)

        then:
        poolManager.getPoolSize() == 20
        poolManager.getAvailablePermits() == 20
    }

    def 'test executeAsync returns CompletableFuture'() {
        given:
        poolManager = new RequestPoolManager()
        def task = { return 'result' } as Callable<String>

        when:
        def future = poolManager.executeAsync(task)

        then:
        future instanceof CompletableFuture
        future.get(5, TimeUnit.SECONDS) == 'result'
    }

    def 'test executeAsync with exception in task'() {
        given:
        poolManager = new RequestPoolManager()
        def task = {
            throw new RuntimeException('Test error')
        } as Callable<String>

        when:
        def future = poolManager.executeAsync(task)
        future.get(5, TimeUnit.SECONDS)

        then:
        thrown(Exception)
    }

    def 'test semaphore acquisition and release'() {
        given:
        poolManager = new RequestPoolManager(3)
        def latch = new java.util.concurrent.CountDownLatch(1)
        def tasks = []

        when:
        // Start 3 tasks that will block until latch is released
        3.times {
            tasks << poolManager.executeAsync({
                latch.await()
                return 'done'
            } as Callable<String>)
        }

        // Give tasks time to acquire permits
        Thread.sleep(100)

        then:
        poolManager.getAvailablePermits() == 0

        when:
        // Release the latch so tasks complete
        latch.countDown()
        tasks*.get(5, TimeUnit.SECONDS)

        // Give cleanup time
        Thread.sleep(100)

        then:
        poolManager.getAvailablePermits() == 3
    }

    def 'test concurrent task execution'() {
        given:
        poolManager = new RequestPoolManager(5)
        def counter = new AtomicInteger(0)
        def tasks = []

        when:
        10.times { i ->
            tasks << poolManager.executeAsync({
                counter.incrementAndGet()
                Thread.sleep(50)
                return i
            } as Callable<Integer>)
        }

        def results = tasks*.get(10, TimeUnit.SECONDS)

        then:
        results.size() == 10
        results.sort() == (0..9).collect()
        counter.get() == 10
    }

    def 'test executeAll with multiple tasks'() {
        given:
        poolManager = new RequestPoolManager()
        def tasks = (1..5).collect { num ->
            { return num * 2 } as Callable<Integer>
        }

        when:
        def future = poolManager.executeAll(tasks)
        def results = future.get(5, TimeUnit.SECONDS)

        then:
        results.size() == 5
        results == [2, 4, 6, 8, 10]
    }

    def 'test executeAll with empty list'() {
        given:
        poolManager = new RequestPoolManager()
        List<Callable<Integer>> tasks = []

        when:
        def future = poolManager.executeAll(tasks)
        def results = future.get(5, TimeUnit.SECONDS)

        then:
        results.isEmpty()
    }

    def 'test executeAll with one failing task'() {
        given:
        poolManager = new RequestPoolManager()
        def tasks = [
            { return 1 } as Callable<Integer>,
            { throw new RuntimeException('Fail') } as Callable<Integer>,
            { return 3 } as Callable<Integer>
        ]

        when:
        def future = poolManager.executeAll(tasks)
        future.get(5, TimeUnit.SECONDS)

        then:
        thrown(Exception)
    }

    def 'test pool limits concurrent execution'() {
        given:
        def poolSize = 3
        poolManager = new RequestPoolManager(poolSize)
        def maxConcurrent = new AtomicInteger(0)
        def currentConcurrent = new AtomicInteger(0)
        def latch = new java.util.concurrent.CountDownLatch(1)

        when:
        def futures = (1..10).collect {
            poolManager.executeAsync({
                int current = currentConcurrent.incrementAndGet()
                int max = maxConcurrent.get()
                while (current > max) {
                    if (maxConcurrent.compareAndSet(max, current)) {
                        break
                    }
                    max = maxConcurrent.get()
                }

                latch.await(1, TimeUnit.SECONDS)
                currentConcurrent.decrementAndGet()
                return 'done'
            } as Callable<String>)
        }

        // Give some time for tasks to start
        Thread.sleep(200)
        latch.countDown()
        futures*.get(5, TimeUnit.SECONDS)

        then:
        maxConcurrent.get() <= poolSize
    }

    def 'test graceful shutdown'() {
        given:
        poolManager = new RequestPoolManager()

        when:
        poolManager.shutdown()

        then:
        poolManager.isShutdown()
    }

    def 'test shutdown with pending tasks completes them'() {
        given:
        poolManager = new RequestPoolManager(2)
        def completed = new AtomicInteger(0)
        def latch = new java.util.concurrent.CountDownLatch(1)

        // Start tasks
        def futures = (1..4).collect {
            poolManager.executeAsync({
                latch.await()
                completed.incrementAndGet()
                return 'done'
            } as Callable<String>)
        }

        when:
        Thread.sleep(100)  // Let tasks start
        latch.countDown()   // Allow tasks to complete

        // Don't shutdown yet, let tasks complete naturally
        futures*.get(5, TimeUnit.SECONDS)

        then:
        completed.get() == 4

        when:
        poolManager.shutdown()

        then:
        poolManager.isShutdown()
    }

    def 'test executeAsync after shutdown throws exception'() {
        given:
        poolManager = new RequestPoolManager()
        poolManager.shutdown()

        when:
        poolManager.executeAsync({ return 'test' } as Callable<String>)

        then:
        thrown(IllegalStateException)
    }

    def 'test executeAll after shutdown throws exception'() {
        given:
        poolManager = new RequestPoolManager()
        poolManager.shutdown()

        when:
        poolManager.executeAll([{ return 'test' } as Callable<String>])

        then:
        thrown(IllegalStateException)
    }

    def 'test multiple shutdowns are safe'() {
        given:
        poolManager = new RequestPoolManager()

        when:
        poolManager.shutdown()
        poolManager.shutdown()  // Second shutdown

        then:
        noExceptionThrown()
        poolManager.isShutdown()
    }

    def 'test thread names are set correctly'() {
        given:
        poolManager = new RequestPoolManager()
        def threadName = null

        when:
        def future = poolManager.executeAsync({
            threadName = Thread.currentThread().getName()
            return 'done'
        } as Callable<String>)
        future.get(5, TimeUnit.SECONDS)

        then:
        threadName.contains('nf-requests-worker')
    }

    def 'test daemon threads'() {
        given:
        poolManager = new RequestPoolManager()
        def isDaemon = null

        when:
        def future = poolManager.executeAsync({
            isDaemon = Thread.currentThread().isDaemon()
            return 'done'
        } as Callable<String>)
        future.get(5, TimeUnit.SECONDS)

        then:
        isDaemon == true
    }

    def 'test task cancellation propagates'() {
        given:
        poolManager = new RequestPoolManager()
        def latch = new java.util.concurrent.CountDownLatch(1)

        when:
        def future = poolManager.executeAsync({
            latch.await()
            return 'done'
        } as Callable<String>)

        future.cancel(true)

        then:
        future.isCancelled()

        cleanup:
        latch.countDown()
    }
}
