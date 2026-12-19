// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.java;

import org.jackhuang.hmcl.util.platform.NativePlatform;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies immutable, ordered Java runtime snapshots and thread-safe membership updates.
@NotNullByDefault
public final class JavaRuntimeRegistryTest {
    /// Initial discovery wakes waiters even when it finds no runtimes.
    @Test
    public void initialWaitersReceiveTheFirstSnapshot() throws Exception {
        JavaRuntimeRegistry registry = new JavaRuntimeRegistry();
        State<JavaRuntimeRegistry.@Nullable Snapshot> state = registry.snapshotState();
        assertNull(state.get());

        CountDownLatch waiting = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<JavaRuntimeRegistry.Snapshot> result = executor.submit(() -> {
                waiting.countDown();
                return registry.awaitSnapshot();
            });
            assertTrue(waiting.await(5, TimeUnit.SECONDS));
            assertFalse(result.isDone());
            registry.replace(List.of());

            JavaRuntimeRegistry.Snapshot snapshot = result.get(5, TimeUnit.SECONDS);
            assertSame(state.get(), snapshot);
            assertTrue(snapshot.sorted().isEmpty());
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    /// The committed index is immutable and the runtime ordering is computed once per snapshot.
    @Test
    public void snapshotsExposeImmutableIndexAndNaturalOrdering() {
        JavaRuntimeRegistry registry = new JavaRuntimeRegistry();
        JavaRuntime java11 = runtime("java-11", 11, false);
        JavaRuntime managed17 = runtime("managed-java-17", 17, true);
        JavaRuntime java8 = runtime("java-8", 8, false);
        registry.replace(List.of(java11, managed17, java8));

        JavaRuntimeRegistry.Snapshot snapshot = registry.snapshotState().get();
        assertEquals(List.of(managed17, java8, java11), snapshot.sorted());
        assertSame(java11, snapshot.byPath().get(java11.getBinary()));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.byPath().put(Path.of("java-21"), runtime("java-21", 21, false)));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.sorted().add(runtime("java-21", 21, false)));
    }

    /// Refreshing metadata at one path publishes by identity; duplicate additions and missing removals are no-ops.
    @Test
    public void publishesRefreshesAndSuppressesRedundantMembershipCommands() throws Exception {
        JavaRuntimeRegistry registry = new JavaRuntimeRegistry();
        State<JavaRuntimeRegistry.@Nullable Snapshot> state = registry.snapshotState();
        AtomicInteger changes = new AtomicInteger();
        Thread publisher = Thread.currentThread();
        var subscription = state.subscribe((previous, current) -> {
            assertSame(publisher, Thread.currentThread());
            changes.incrementAndGet();
        });
        try {
            JavaRuntime original = runtime("java", 17, false);
            registry.replace(List.of(original));
            JavaRuntimeRegistry.Snapshot initial = state.get();

            JavaRuntime refreshed = runtime("java", 21, true);
            registry.replace(List.of(refreshed));
            JavaRuntimeRegistry.Snapshot latest = state.get();
            assertNotSame(initial, latest);
            assertSame(refreshed, latest.byPath().get(refreshed.getBinary()));
            assertEquals(2, changes.get());

            registry.add(runtime("java", 25, false));
            registry.remove(Path.of("missing-java"));
            assertSame(latest, state.get());
            assertSame(refreshed, state.get().byPath().get(refreshed.getBinary()));
            assertEquals(2, changes.get());

            registry.remove(refreshed.getBinary());
            assertTrue(state.get().sorted().isEmpty());
            assertEquals(3, changes.get());
        } finally {
            subscription.close();
        }
    }

    /// Concurrent add and remove commands retain every independent edit without exposing mutable collections.
    @Test
    public void concurrentMembershipCommandsDoNotLoseUpdates() throws Exception {
        JavaRuntimeRegistry registry = new JavaRuntimeRegistry();
        registry.replace(List.of());
        int workers = 8;
        int runtimesPerWorker = 75;
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        try {
            CountDownLatch startAdds = new CountDownLatch(1);
            List<Future<?>> additions = new ArrayList<>();
            for (int worker = 0; worker < workers; worker++) {
                int workerIndex = worker;
                additions.add(executor.submit(() -> {
                    startAdds.await();
                    for (int index = 0; index < runtimesPerWorker; index++)
                        registry.add(runtime(path(workerIndex, index), 8 + workerIndex, false));
                    return null;
                }));
            }
            startAdds.countDown();
            for (Future<?> addition : additions)
                addition.get(30, TimeUnit.SECONDS);
            assertEquals(workers * runtimesPerWorker, registry.awaitSnapshot().sorted().size());

            CountDownLatch startRemovals = new CountDownLatch(1);
            List<Future<?>> removals = new ArrayList<>();
            for (int worker = 0; worker < workers; worker++) {
                int workerIndex = worker;
                removals.add(executor.submit(() -> {
                    startRemovals.await();
                    for (int index = 0; index < runtimesPerWorker; index++)
                        registry.remove(Path.of(path(workerIndex, index)));
                    return null;
                }));
            }
            startRemovals.countDown();
            for (Future<?> removal : removals)
                removal.get(30, TimeUnit.SECONDS);
            assertTrue(registry.awaitSnapshot().sorted().isEmpty());
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    /// Creates inert runtime metadata for a path without launching a Java executable.
    private static JavaRuntime runtime(String path, int version, boolean managed) {
        JavaInfo info = new JavaInfo(NativePlatform.LINUX_X86_64, Integer.toString(version), "test");
        return new JavaRuntime(Path.of(path), info, managed, true);
    }

    /// Returns a unique fake executable path for a worker's membership edits.
    private static String path(int worker, int index) {
        return "java-" + worker + "-" + index;
    }
}
