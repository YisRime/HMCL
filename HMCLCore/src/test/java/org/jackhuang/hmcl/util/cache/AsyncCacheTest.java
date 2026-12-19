// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.cache;

import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises cache publication, query ownership, failure recovery and subscription disposal without a UI runtime.
@NotNullByDefault
final class AsyncCacheTest {
    /// Concurrent nonblocking reads share one request and only the corresponding key observes its result.
    @Test
    void sharesRequestsAndPublishesOnLoadingThread() throws Exception {
        QueuedExecutor executor = new QueuedExecutor();
        AtomicInteger queries = new AtomicInteger();
        AsyncCache<String, String, IOException> cache = new AsyncCache<>(key -> key + queries.incrementAndGet(),
                (key, failure) -> fail(failure), "loading", executor);
        State<String> state = cache.state("profile");
        assertEquals(0, executor.size());
        List<String> values = new ArrayList<>();
        AtomicReference<@Nullable Thread> notificationThread = new AtomicReference<>();
        Subscription subscription = state.subscribe((previous, current) -> {
            values.add(current);
            notificationThread.set(Thread.currentThread());
        });
        AtomicInteger otherKeyChanges = new AtomicInteger();
        try (Subscription other = cache.state("other", true).subscribe((previous, current) -> otherKeyChanges.incrementAndGet())) {
            CompletableFuture.allOf(java.util.stream.IntStream.range(0, 16)
                    .mapToObj(ignored -> CompletableFuture.runAsync(() -> assertEquals("loading", state.get())))
                    .toArray(CompletableFuture<?>[]::new)).get(10, TimeUnit.SECONDS);
            assertEquals(1, executor.size());
            assertEquals(0, queries.get());
            assertEquals(Optional.empty(), cache.getImmediately("profile"));
            executor.runNext();
            assertEquals(List.of("profile1"), values);
            assertSame(Thread.currentThread(), notificationThread.get());
            assertEquals(0, otherKeyChanges.get());
            assertEquals("profile1", state.get());
            assertEquals(0, executor.size());
        }
        subscription.close();
        cache.invalidate("profile");
        assertEquals(0, executor.size());
        cache.put("profile", "replacement");
        assertEquals(List.of("profile1"), values);
    }

    /// Quiet observers consume cached updates without starting work, including after invalidation.
    @Test
    void quietViewsNeverQuery() {
        QueuedExecutor executor = new QueuedExecutor();
        AsyncOptionalCache<String, String, IOException> cache = new AsyncOptionalCache<>(
                key -> fail("Quiet state must not load"), (key, failure) -> fail(failure), executor);
        State<Optional<String>> quiet = cache.state("profile", true);
        List<Optional<String>> changes = new ArrayList<>();
        try (Subscription ignored = quiet.subscribe((previous, current) -> changes.add(current))) {
            assertEquals(Optional.empty(), quiet.get());
            cache.invalidate("profile");
            cache.put("profile", "saved");
            cache.invalidate("profile");
            assertEquals(Optional.of("saved"), quiet.get());
            assertEquals(List.of(Optional.of("saved")), changes);
            assertEquals(Optional.of("saved"), cache.getImmediately("profile"));
            assertEquals(0, executor.size());
        }
    }

    /// An explicit cache update supersedes an older load, and successful absence is cached instead of retried.
    @Test
    void explicitUpdatesWinAndAbsenceIsCached() {
        QueuedExecutor executor = new QueuedExecutor();
        AtomicInteger queries = new AtomicInteger();
        AsyncOptionalCache<String, String, IOException> cache = new AsyncOptionalCache<>(key -> {
            queries.incrementAndGet();
            return key.equals("missing") ? Optional.empty() : Optional.of("old-response");
        }, (key, failure) -> fail(failure), executor);
        State<Optional<String>> state = cache.state("profile");
        List<Optional<String>> changes = new ArrayList<>();
        try (Subscription ignored = state.subscribe((previous, current) -> changes.add(current))) {
            cache.put("profile", "new-credentials");
            executor.runNext();
            assertEquals(Optional.of("new-credentials"), cache.getImmediately("profile"));
            assertEquals(List.of(Optional.of("new-credentials")), changes);
            assertEquals(Optional.of("new-credentials"), state.get());
            State<Optional<String>> missing = cache.state("missing");
            assertEquals(Optional.empty(), missing.get());
            executor.runNext();
            assertEquals(Optional.empty(), missing.get());
            assertEquals(2, queries.get());
            assertEquals(0, executor.size());
        }
    }

    /// Failed refreshes retain stale data and can recover later without scheduling an automatic retry loop.
    @Test
    void retainsStaleDataAfterFailureAndCanRecover() {
        QueuedExecutor executor = new QueuedExecutor();
        AtomicInteger attempts = new AtomicInteger();
        List<Throwable> failures = new ArrayList<>();
        IOException failure = new IOException("temporary profile failure");
        AsyncCache<String, String, IOException> cache = new AsyncCache<>(key -> {
            if (attempts.incrementAndGet() == 1)
                throw failure;
            return "refreshed";
        }, (key, error) -> failures.add(error), "loading", executor);
        cache.put("profile", "stored");
        List<String> changes = new ArrayList<>();
        try (Subscription ignored = cache.state("profile").subscribe((previous, current) -> changes.add(current))) {
            cache.invalidate("profile");
            assertEquals(Optional.of("stored"), cache.getImmediately("profile"));
            executor.runNext();
            assertEquals(List.of(failure), failures);
            assertEquals(0, executor.size());
            assertTrue(changes.isEmpty());
            assertEquals(Optional.of("stored"), cache.getImmediately("profile"));
            cache.invalidate("profile");
            executor.runNext();
            assertEquals(List.of("refreshed"), changes);
        }
    }

    /// Inline executors and reentrant listeners retain the latest committed value instead of restoring a fallback.
    @Test
    void supportsInlineLoadingAndReentrantUpdates() {
        AtomicInteger attempts = new AtomicInteger();
        AsyncCache<String, String, IOException> cache = new AsyncCache<>(key -> "value" + attempts.incrementAndGet(),
                (key, failure) -> fail(failure), "loading", Runnable::run);
        List<String> changes = new ArrayList<>();
        State<String> state = cache.state("profile");
        try (Subscription ignored = state.subscribe((previous, current) -> {
            changes.add(current);
            if (current.equals("value1"))
                cache.put("profile", "explicit");
        })) {
            assertEquals(List.of("value1", "explicit"), changes);
            assertEquals("explicit", state.get());
            cache.invalidate("profile");
            assertEquals("value2", state.get());
            assertEquals(List.of("value1", "explicit", "value2"), changes);
        }
        assertEquals("value3", cache.state("other").get());
    }

    /// Scheduling and source exceptions release pending ownership, while direct reads preserve checked exceptions.
    @Test
    void handlesRejectedExecutorAndCheckedFailures() {
        AtomicInteger rejected = new AtomicInteger();
        AsyncCache<String, String, IOException> cache = new AsyncCache<>(key -> "value", (key, failure) -> {
            assertInstanceOf(RejectedExecutionException.class, failure);
            rejected.incrementAndGet();
        }, "fallback", runnable -> {
            throw new RejectedExecutionException("executor stopped");
        });
        assertEquals("fallback", cache.state("profile").get());
        assertEquals("fallback", cache.state("profile").get());
        assertEquals(2, rejected.get());
        assertEquals("value", cache.get("profile"));
        IOException failure = new IOException("source failed");
        AsyncCache<String, String, IOException> failing = new AsyncCache<>(key -> {
            throw failure;
        }, (key, error) -> { }, "fallback", Runnable::run);
        assertEquals("fallback", failing.get("profile"));
        assertSame(failure, assertThrows(IOException.class, () -> failing.getDirectly("profile")));
    }

    /// A slow observer does not hold the cache lock or prevent another thread from committing an explicit update.
    @Test
    void listenersDoNotHoldTheCacheLock() throws Exception {
        AsyncCache<String, String, IOException> cache = new AsyncCache<>(key -> "loaded",
                (key, failure) -> fail(failure), "loading", Runnable::run);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (Subscription ignored = cache.state("profile", true).subscribe((previous, current) -> {
            if (current.equals("first")) {
                entered.countDown();
                try {
                    assertTrue(release.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(e);
                }
            }
        })) {
            CompletableFuture<Void> publisher = CompletableFuture.runAsync(() -> cache.put("profile", "first"));
            try {
                assertTrue(entered.await(10, TimeUnit.SECONDS));
                CompletableFuture.runAsync(() -> cache.put("profile", "second")).get(10, TimeUnit.SECONDS);
                assertEquals(Optional.of("second"), cache.getImmediately("profile"));
            } finally {
                release.countDown();
            }
            publisher.get(10, TimeUnit.SECONDS);
        }
    }

    /// Deterministic executor that exposes when asynchronous queries are scheduled without using timing delays.
    @NotNullByDefault
    private static final class QueuedExecutor implements Executor {
        /// Pending source tasks in submission order.
        private final Queue<Runnable> tasks = new ArrayDeque<>();

        /// Queues work without running it inline.
        @Override
        public synchronized void execute(Runnable command) {
            tasks.add(command);
        }

        /// Returns the number of scheduled source requests.
        private synchronized int size() {
            return tasks.size();
        }

        /// Runs the next task outside the executor's monitor.
        private void runNext() {
            Runnable task;
            synchronized (this) {
                task = tasks.remove();
            }
            task.run();
        }
    }
}
