// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.task;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies queue ordering, child-slot sharing, cancellation and stop-listener sequencing without JavaFX.
@NotNullByDefault
final class TaskExecutionQueueTest {

    /// Dispatches queue completion callbacks in one ordered background lane.
    private final ExecutorService completionDispatcher = Executors.newSingleThreadExecutor();
    /// Queue under test, using only a neutral executor for completion delivery.
    private final TaskExecutionQueue queue = new TaskExecutionQueue(completionDispatcher);

    /// Stops the completion dispatcher after each test.
    @AfterEach
    void closeDispatcher() {
        completionDispatcher.shutdownNow();
    }

    /// Keeps later independent tasks queued until the active body completes.
    @Test
    void serializesIndependentExecutionsAndDeduplicatesSubmission() throws Exception {
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        AtomicInteger order = new AtomicInteger();
        TaskExecutor firstExecutor = Task.runAsync(() -> {
            firstEntered.countDown();
            await(releaseFirst);
            assertEquals(0, order.getAndIncrement());
        }).executor();
        CompletableFuture<Boolean> first = queue.submit(firstExecutor, null);
        assertSame(first, queue.submit(firstExecutor, null));

        CompletableFuture<Boolean> second = queue.submit(
                Task.runAsync(() -> assertEquals(1, order.getAndIncrement())).executor(), null);
        try {
            await(firstEntered);
            assertFalse(second.isDone());
        } finally {
            releaseFirst.countDown();
        }

        assertTrue(first.get(10, TimeUnit.SECONDS));
        assertTrue(second.get(10, TimeUnit.SECONDS));
        assertEquals(2, order.get());
    }

    /// Starts a declared child inside its parent's slot while preserving FIFO for independent work.
    @Test
    void childSharesParentSlot() throws Exception {
        CountDownLatch parentEntered = new CountDownLatch(1);
        CountDownLatch childFinished = new CountDownLatch(1);
        CountDownLatch releaseChild = new CountDownLatch(1);
        AtomicInteger order = new AtomicInteger();
        TaskExecutor parentExecutor = Task.runAsync(() -> {
            parentEntered.countDown();
            await(childFinished);
            assertEquals(1, order.getAndIncrement());
        }).executor();
        CompletableFuture<Boolean> parent = queue.submit(parentExecutor, null);
        await(parentEntered);
        CompletableFuture<Boolean> next = queue.submit(
                Task.runAsync(() -> assertEquals(2, order.getAndIncrement())).executor(), null);
        CompletableFuture<Boolean> child = queue.submit(Task.runAsync(() -> {
            await(releaseChild);
            try {
                assertEquals(0, order.getAndIncrement());
            } finally {
                childFinished.countDown();
            }
        }).executor(), parentExecutor);
        try {
            assertFalse(next.isDone());
        } finally {
            releaseChild.countDown();
        }

        assertTrue(child.get(10, TimeUnit.SECONDS));
        assertTrue(parent.get(10, TimeUnit.SECONDS));
        assertTrue(next.get(10, TimeUnit.SECONDS));
        assertEquals(3, order.get());
    }

    /// Cancels queued work without running its body, while still completing its submission as failed.
    @Test
    void cancelledQueuedExecutorDoesNotRun() throws Exception {
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        AtomicInteger bodyRuns = new AtomicInteger();
        CompletableFuture<Boolean> first = queue.submit(Task.runAsync(() -> {
            firstEntered.countDown();
            await(releaseFirst);
        }).executor(), null);
        await(firstEntered);

        TaskExecutor cancelledExecutor = Task.runAsync(bodyRuns::incrementAndGet).executor();
        CompletableFuture<Boolean> cancelled = queue.submit(cancelledExecutor, null);
        cancelledExecutor.cancel();
        assertFalse(cancelled.isDone());
        releaseFirst.countDown();

        assertTrue(first.get(10, TimeUnit.SECONDS));
        assertFalse(cancelled.get(10, TimeUnit.SECONDS));
        assertEquals(0, bodyRuns.get());
    }

    /// Holds the queue slot until earlier stop listeners finish their cleanup.
    @Test
    void waitsForStopListenerCleanupBeforeAdvancing() throws Exception {
        CountDownLatch cleanupEntered = new CountDownLatch(1);
        CountDownLatch releaseCleanup = new CountDownLatch(1);
        AtomicInteger nextRuns = new AtomicInteger();
        TaskExecutor firstExecutor = Task.runAsync(() -> {
        }).executor();
        firstExecutor.addTaskListener(new TaskListener() {
            /// Blocks cleanup to verify the queue listener cannot release the slot early.
            @Override
            public void onStop(boolean success, TaskExecutor executor) {
                cleanupEntered.countDown();
                awaitUnchecked(releaseCleanup);
            }
        });
        CompletableFuture<Boolean> first = queue.submit(firstExecutor, null);
        CompletableFuture<Boolean> next = queue.submit(
                Task.runAsync(nextRuns::incrementAndGet).executor(), null);
        try {
            await(cleanupEntered);
            assertFalse(first.isDone());
            assertFalse(next.isDone());
            assertEquals(0, nextRuns.get());
        } finally {
            releaseCleanup.countDown();
        }

        assertTrue(first.get(10, TimeUnit.SECONDS));
        assertTrue(next.get(10, TimeUnit.SECONDS));
        assertEquals(1, nextRuns.get());
    }

    /// Rejects a child whose parent is not currently registered in the active group.
    @Test
    void rejectsAnInactiveParent() {
        TaskExecutor child = Task.runAsync(() -> {
        }).executor();
        TaskExecutor parent = Task.runAsync(() -> {
        }).executor();
        assertThrows(IllegalArgumentException.class, () -> queue.submit(child, parent));
    }

    /// Waits for a controlled phase, failing rather than hanging if scheduling stops progressing.
    private static void await(CountDownLatch latch) throws InterruptedException {
        assertTrue(latch.await(10, TimeUnit.SECONDS));
    }

    /// Awaits a latch from a task-stop callback, preserving interruption as a test failure.
    private static void awaitUnchecked(CountDownLatch latch) {
        try {
            await(latch);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }
}
