// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.upgrade;

import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.task.FileDownloadTask.IntegrityCheck;
import org.jackhuang.hmcl.upgrade.UpdateChecker.Checker;
import org.jackhuang.hmcl.application.UpdateApplication.UpdateStatus;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Verifies update-check concurrency, recovery, and status publication without a UI toolkit.
@NotNullByDefault
public final class UpdateCheckerTest {

    /// Rejects duplicate requests and publishes the fetched version after one queued task.
    @Test
    public void duplicateRequestsShareOneCheckAndPublishResult() {
        QueuedExecutor executor = new QueuedExecutor();
        AtomicInteger fetchCount = new AtomicInteger();
        AtomicReference<@Nullable UpdateChannel> fetchedChannel = new AtomicReference<>();
        AtomicReference<Boolean> fetchedPreview = new AtomicReference<>(false);
        RemoteVersion expected = version(UpdateChannel.STABLE);
        Checker checker = new Checker(executor, (channel, preview) -> {
            fetchCount.incrementAndGet();
            fetchedChannel.set(channel);
            fetchedPreview.set(preview);
            return expected;
        }, () -> true, false);
        List<UpdateStatus> changes = new ArrayList<>();
        Subscription subscription = checker.statusState().subscribe((previous, current) -> changes.add(current));
        try {
            checker.requestCheckUpdate(UpdateChannel.STABLE, false);
            checker.requestCheckUpdate(UpdateChannel.DEVELOPMENT, true);

            assertTrue(checker.getStatus().checking());
            assertEquals(1, executor.size());
            executor.runNext();

            assertEquals(UpdateChannel.STABLE, fetchedChannel.get());
            assertEquals(Boolean.FALSE, fetchedPreview.get());
            assertSame(expected, checker.getStatus().latestVersion());
            assertFalse(checker.getStatus().checking());
            assertEquals(2, changes.size());
            assertTrue(changes.get(0).checking());
            assertSame(expected, changes.get(1).latestVersion());
        } finally {
            subscription.close();
        }
    }

    /// Clears a failed result and allows a later request to recover successfully.
    @Test
    public void failedRequestCanBeRetried() {
        QueuedExecutor executor = new QueuedExecutor();
        AtomicInteger fetchCount = new AtomicInteger();
        RemoteVersion expected = version(UpdateChannel.STABLE);
        Checker checker = new Checker(executor, (channel, preview) -> {
            if (fetchCount.incrementAndGet() == 1) {
                throw new IOException("network unavailable");
            }
            return expected;
        }, () -> true, false);

        checker.requestCheckUpdate(UpdateChannel.STABLE, false);
        executor.runNext();
        assertInstanceOf(IOException.class, checker.getStatus().error());
        assertFalse(checker.getStatus().checking());

        checker.requestCheckUpdate(UpdateChannel.STABLE, false);
        assertTrue(checker.getStatus().checking());
        executor.runNext();

        assertSame(expected, checker.getStatus().latestVersion());
        assertNull(checker.getStatus().error());
        assertFalse(checker.getStatus().checking());
        assertEquals(2, fetchCount.get());
    }

    /// Stops retries when the cached integrity check already proves the launcher invalid.
    @Test
    public void knownIntegrityFailureBlocksUpdateQueries() {
        QueuedExecutor executor = new QueuedExecutor();
        AtomicInteger fetchCount = new AtomicInteger();
        Checker checker = new Checker(executor, (channel, preview) -> {
            fetchCount.incrementAndGet();
            return version(channel);
        }, () -> false, true);

        checker.requestCheckUpdate(UpdateChannel.STABLE, false);
        Throwable verificationFailure = checker.getStatus().error();
        assertInstanceOf(SelfVerificationException.class, verificationFailure);
        checker.requestCheckUpdate(UpdateChannel.STABLE, false);

        assertSame(verificationFailure, checker.getStatus().error());
        assertEquals(0, executor.size());
        assertEquals(0, fetchCount.get());
    }

    /// Converts executor rejection into a settled error rather than leaving the status busy.
    @Test
    public void rejectedExecutionSettlesStatus() {
        Executor executor = command -> {
            throw new RejectedExecutionException("executor stopped");
        };
        Checker checker = new Checker(executor, (channel, preview) -> version(channel), () -> true, false);

        checker.requestCheckUpdate(UpdateChannel.STABLE, false);

        assertFalse(checker.getStatus().checking());
        assertInstanceOf(RejectedExecutionException.class, checker.getStatus().error());
    }

    /// Publishes network completion on its executor thread for UI adapters to dispatch.
    @Test
    public void statusChangesUseTheInjectedExecutorThread() throws InterruptedException {
        QueuedExecutor executor = new QueuedExecutor();
        Checker checker = new Checker(executor, (channel, preview) -> version(channel), () -> true, false);
        AtomicReference<@Nullable Thread> publisher = new AtomicReference<>();
        Subscription subscription = checker.statusState().subscribe((previous, current) -> {
            if (!current.checking()) {
                publisher.set(Thread.currentThread());
            }
        });
        Thread worker = new Thread(executor::runNext, "update-check-test-worker");
        try {
            checker.requestCheckUpdate(UpdateChannel.STABLE, false);
            worker.start();
            worker.join();

            assertSame(worker, publisher.get());
            assertFalse(checker.getStatus().checking());
        } finally {
            subscription.close();
        }
    }

    /// Builds a stable version snapshot for checker tests.
    private static RemoteVersion version(UpdateChannel channel) {
        return new RemoteVersion(
                channel,
                Metadata.VERSION,
                "https://example.invalid/hmcl.jar",
                RemoteVersion.Type.JAR,
                new IntegrityCheck("SHA-1", "0".repeat(40)),
                false,
                false
        );
    }

    /// Queues executor tasks so each status transition can be asserted deterministically.
    @NotNullByDefault
    private static final class QueuedExecutor implements Executor {
        /// Pending tasks in submission order.
        private final Queue<Runnable> tasks = new ArrayDeque<>();

        /// Adds one command to the deterministic queue.
        @Override
        public void execute(Runnable command) {
            tasks.add(command);
        }

        /// Returns the number of tasks that have not run yet.
        int size() {
            return tasks.size();
        }

        /// Runs the next queued command.
        void runNext() {
            @Nullable Runnable task = tasks.poll();
            assertNotNull(task);
            task.run();
        }
    }
}
