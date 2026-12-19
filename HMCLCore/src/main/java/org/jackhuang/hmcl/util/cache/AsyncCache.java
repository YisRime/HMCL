// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.cache;

import org.jackhuang.hmcl.util.function.ExceptionalFunction;
import org.jackhuang.hmcl.util.state.ChangeSupport;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// A keyed, observable cache with one pending query per key and caller-owned state subscriptions.
///
/// Cache reads retain stale values during refresh and after failures. Notifications run on the publisher's
/// thread; consumers choose their own dispatch policy. Merely creating a state view performs no work.
@NotNullByDefault
public final class AsyncCache<K, V, E extends Exception> {
    /// Protects the entry contents and pending-query ownership, never listener execution or source calls.
    private final ReentrantLock lock = new ReentrantLock();
    /// Loads one value and may throw the caller's checked exception type.
    private final ExceptionalFunction<K, V, E> source;
    /// Receives background or blocking-cache query failures.
    private final BiConsumer<K, Throwable> exceptionHandler;
    /// Value exposed before the first successful load.
    private final V fallbackValue;
    /// Executor used by nonblocking state reads.
    private final Executor executor;
    /// Per-key data and change notifications.
    private final Map<K, Entry<V>> entries = new HashMap<>();

    /// Creates a cache without starting any source requests.
    public AsyncCache(ExceptionalFunction<K, V, E> source, BiConsumer<K, Throwable> exceptionHandler,
                      V fallbackValue, Executor executor) {
        this.source = Objects.requireNonNull(source);
        this.exceptionHandler = Objects.requireNonNull(exceptionHandler);
        this.fallbackValue = Objects.requireNonNull(fallbackValue);
        this.executor = Objects.requireNonNull(executor);
    }

    /// Returns a cached value, including a stale one, without querying the source.
    public Optional<V> getImmediately(K key) {
        lock.lock();
        try {
            @Nullable Entry<V> entry = entries.get(key);
            return entry == null ? Optional.empty() : Optional.ofNullable(entry.value);
        } finally {
            lock.unlock();
        }
    }

    /// Replaces a value and prevents an older pending query from overwriting this explicit update.
    public void put(K key, V value) {
        Entry<V> entry = entry(key);
        lock.lock();
        try {
            entry.value = Objects.requireNonNull(value);
            entry.stale = false;
            entry.pending = null;
        } finally {
            lock.unlock();
        }
        publish(entry);
    }

    /// Returns fresh cached data or blocks for one shared query, retaining stale data after a failure.
    public V get(K key) {
        Entry<V> entry = entry(key);
        @Nullable V cached;
        lock.lock();
        try {
            cached = entry.value;
            if (cached != null && !entry.stale)
                return cached;
        } finally {
            lock.unlock();
        }
        try {
            return query(key, entry, Runnable::run).join();
        } catch (CompletionException | CancellationException ignored) {
            return cached == null ? fallbackValue : cached;
        }
    }

    /// Queries synchronously without suppressing the source's checked exception and stores the result.
    public V getDirectly(K key) throws E {
        V result = Objects.requireNonNull(source.apply(key));
        put(key, result);
        return result;
    }

    /// Returns a state whose reads start asynchronous refreshes when cached data is absent or stale.
    public State<V> state(K key) {
        return state(key, false);
    }

    /// Returns a state; quiet reads and quiet subscribers never start source queries.
    public State<V> state(K key, boolean quiet) {
        return new CacheState(key, entry(key), quiet);
    }

    /// Marks data stale and allows active nonquiet subscribers to request a single shared refresh.
    public void invalidate(K key) {
        Entry<V> entry = entry(key);
        lock.lock();
        try {
            entry.stale = true;
        } finally {
            lock.unlock();
        }
        publish(entry);
    }

    /// Finds or creates per-key storage under the cache lock.
    private Entry<V> entry(K key) {
        lock.lock();
        try {
            return entries.computeIfAbsent(Objects.requireNonNull(key), ignored -> new Entry<>());
        } finally {
            lock.unlock();
        }
    }

    /// Reads an entry without blocking for the source and optionally requests a refresh.
    private V read(K key, Entry<V> entry, boolean quiet) {
        @Nullable V value;
        boolean refresh;
        lock.lock();
        try {
            value = entry.value;
            refresh = value == null || entry.stale;
        } finally {
            lock.unlock();
        }
        if (!quiet && refresh) {
            query(key, entry, executor);
            // An inline executor may already have committed the refreshed value.
            return read(key, entry, true);
        }
        return value == null ? fallbackValue : value;
    }

    /// Installs pending ownership before scheduling, so concurrent and reentrant readers share the request.
    private CompletableFuture<V> query(K key, Entry<V> entry, Executor queryExecutor) {
        CompletableFuture<V> future;
        lock.lock();
        try {
            if (entry.pending != null)
                return entry.pending;
            // A concurrent put or completed request may have satisfied the read before this lock was acquired.
            if (entry.value != null && !entry.stale)
                return CompletableFuture.completedFuture(entry.value);
            future = new CompletableFuture<>();
            entry.pending = future;
        } finally {
            lock.unlock();
        }
        try {
            queryExecutor.execute(() -> {
                V result;
                try {
                    result = Objects.requireNonNull(source.apply(key));
                } catch (Throwable failure) {
                    fail(key, entry, future, failure);
                    return;
                }
                boolean accepted;
                lock.lock();
                try {
                    accepted = entry.pending == future;
                    if (accepted) {
                        entry.value = result;
                        entry.stale = false;
                        entry.pending = null;
                    }
                } finally {
                    lock.unlock();
                }
                future.complete(result);
                if (accepted)
                    publish(entry);
            });
        } catch (RuntimeException | Error failure) {
            fail(key, entry, future, failure);
        }
        return future;
    }

    /// Releases failed request ownership and always completes waiting readers before reporting the error.
    private void fail(K key, Entry<V> entry, CompletableFuture<V> future, Throwable failure) {
        lock.lock();
        try {
            if (entry.pending == future)
                entry.pending = null;
        } finally {
            lock.unlock();
        }
        future.completeExceptionally(failure);
        try {
            exceptionHandler.accept(key, failure);
        } catch (RuntimeException | Error reportingFailure) {
            LOG.warning("Cache error handler failed", reportingFailure);
        }
        // Failed loads do not invalidate observers again, avoiding an automatic retry loop.
    }

    /// Delivers committed cache changes without letting an observer invalidate a successful source result.
    private void publish(Entry<V> entry) {
        try {
            entry.changes.invalidate();
        } catch (RuntimeException | Error failure) {
            LOG.warning("Cache listener failed after publication", failure);
        }
    }

    /// Mutable per-key contents, accessed only under the owning cache's lock.
    @NotNullByDefault
    private static final class Entry<V> {
        /// Last successful value, or null before a load succeeds.
        private @Nullable V value;
        /// Whether the value should be refreshed on a nonquiet read.
        private boolean stale = true;
        /// Current request, or null when no source query owns this entry.
        private @Nullable CompletableFuture<V> pending;
        /// Committed cache-value or invalidation signals.
        private final ChangeSupport changes = new ChangeSupport();
    }

    /// Key-specific state view that owns upstream registrations only for the lifetime of subscribers.
    @NotNullByDefault
    private final class CacheState implements State<V> {
        /// Key passed to source requests.
        private final K key;
        /// Data and change source for this key.
        private final Entry<V> entry;
        /// Whether reads must refrain from starting network or filesystem work.
        private final boolean quiet;

        /// Captures a key without retaining any observers or starting a request.
        private CacheState(K key, Entry<V> entry, boolean quiet) {
            this.key = key;
            this.entry = entry;
            this.quiet = quiet;
        }

        /// Returns current data immediately and schedules at most one necessary refresh.
        @Override
        public V get() {
            return read(key, entry, quiet);
        }

        /// Suppresses equal values and releases both upstream and downstream registrations on close.
        @Override
        public Subscription subscribe(BiConsumer<? super V, ? super V> listener) {
            AtomicBoolean closed = new AtomicBoolean();
            MutableState<V> current = new MutableState<>(read(key, entry, true));
            Subscription downstream = current.subscribe(listener);
            Runnable refresh = () -> {
                if (closed.get())
                    return;
                // Read under the derived state lock, but schedule work afterwards: an inline source may publish reentrantly.
                current.update(ignored -> read(key, entry, true));
                if (!quiet && !closed.get())
                    read(key, entry, false);
            };
            Subscription upstream = entry.changes.onChange(refresh);
            try {
                refresh.run();
            } catch (RuntimeException | Error failure) {
                closed.set(true);
                upstream.close();
                downstream.close();
                throw failure;
            }
            return () -> {
                closed.set(true);
                downstream.close();
                upstream.close();
            };
        }
    }
}
