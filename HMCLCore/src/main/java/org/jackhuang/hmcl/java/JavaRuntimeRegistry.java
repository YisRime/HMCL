// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.java;

import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;

/// Owns discovered Java runtimes and publishes immutable, sorted snapshots on the mutating thread.
///
/// The initial snapshot is absent until discovery publishes a result, including an empty result.
/// Membership commands wait for that first result and update it atomically. Observers receive
/// replacement runtime objects even when their executable paths compare equal to older objects.
@NotNullByDefault
public final class JavaRuntimeRegistry {
    /// Current discovery result, with identity equality to preserve updated metadata at an existing path.
    private final MutableState<@Nullable Snapshot> snapshot = new MutableState<>(null, (previous, current) -> previous == current);
    /// Releases waiting business operations when discovery has published its first result.
    private final CountDownLatch initialized = new CountDownLatch(1);

    /// Creates an uninitialized registry without starting discovery or retaining UI objects.
    public JavaRuntimeRegistry() {
    }

    /// Returns an observable discovery result without blocking for initial discovery.
    public State<@Nullable Snapshot> snapshotState() {
        return snapshot.view();
    }

    /// Returns whether at least one discovery result is available.
    public boolean isInitialized() {
        return snapshot.get() != null;
    }

    /// Waits interruptibly for initial discovery, then returns the latest committed snapshot.
    public Snapshot awaitSnapshot() throws InterruptedException {
        @Nullable Snapshot current = snapshot.get();
        if (current == null) {
            initialized.await();
            current = snapshot.get();
        }
        return Objects.requireNonNull(current);
    }

    /// Replaces the discovery result, releasing initial waiters even if an observer fails after publication.
    public void replace(Collection<JavaRuntime> runtimes) {
        Snapshot current = Snapshot.of(runtimes);
        try {
            snapshot.set(current);
        } finally {
            initialized.countDown();
        }
    }

    /// Adds a runtime unless its executable is already registered; concurrent membership edits are retained.
    public void add(JavaRuntime runtime) throws InterruptedException {
        awaitSnapshot();
        snapshot.update(previous -> {
            Snapshot current = Objects.requireNonNull(previous);
            if (current.byPath().containsKey(runtime.getBinary()))
                return current;
            Map<Path, JavaRuntime> updated = new HashMap<>(current.byPath());
            updated.put(runtime.getBinary(), runtime);
            return Snapshot.of(updated.values());
        });
    }

    /// Removes one executable if present, without exposing a mutable map or losing concurrent edits.
    public void remove(Path executable) throws InterruptedException {
        awaitSnapshot();
        snapshot.update(previous -> {
            Snapshot current = Objects.requireNonNull(previous);
            if (!current.byPath().containsKey(executable))
                return current;
            Map<Path, JavaRuntime> updated = new HashMap<>(current.byPath());
            updated.remove(executable);
            return Snapshot.of(updated.values());
        });
    }

    /// A committed executable index and ordering; identity distinguishes refreshed metadata at the same paths.
    @NotNullByDefault
    public static final class Snapshot {
        /// Immutable lookup index corresponding exactly to the sorted runtime list.
        private final @Unmodifiable Map<Path, JavaRuntime> byPath;
        /// Precomputed natural runtime ordering, shared by all readers of this snapshot.
        private final @Unmodifiable List<JavaRuntime> sorted;

        /// Builds an owned index and ordering, keeping the final runtime for duplicate executable paths.
        private Snapshot(Collection<JavaRuntime> runtimes) {
            Map<Path, JavaRuntime> index = new HashMap<>();
            for (JavaRuntime runtime : runtimes)
                index.put(runtime.getBinary(), runtime);
            byPath = Map.copyOf(index);
            sorted = index.values().stream().sorted().toList();
        }

        /// Returns the immutable executable index.
        public @Unmodifiable Map<Path, JavaRuntime> byPath() {
            return byPath;
        }

        /// Returns the immutable natural ordering without sorting again.
        public @Unmodifiable List<JavaRuntime> sorted() {
            return sorted;
        }

        /// Creates a complete, consistent snapshot from a discovery or membership command.
        private static Snapshot of(Collection<JavaRuntime> runtimes) {
            return new Snapshot(runtimes);
        }
    }
}
