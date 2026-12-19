// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.cache;

import org.jackhuang.hmcl.util.function.ExceptionalFunction;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;

import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

/// An asynchronous cache whose successful result may explicitly represent an absent value.
@NotNullByDefault
public final class AsyncOptionalCache<K, V, E extends Exception> {
    /// Stores presence and absence separately from pending or failed loads.
    private final AsyncCache<K, Optional<V>, E> backed;

    /// Creates a cache with an empty fallback and caller-selected query execution and error reporting.
    public AsyncOptionalCache(ExceptionalFunction<K, Optional<V>, E> source,
                              BiConsumer<K, Throwable> exceptionHandler, Executor executor) {
        backed = new AsyncCache<>(source, exceptionHandler, Optional.empty(), executor);
    }

    /// Returns a previously loaded present value without querying the source.
    public Optional<V> getImmediately(K key) {
        return backed.getImmediately(key).flatMap(value -> value);
    }

    /// Stores a present value and supersedes an older request for the same key.
    public void put(K key, V value) {
        backed.put(key, Optional.of(value));
    }

    /// Returns a cached value or waits for a shared query, retaining previous data after failure.
    public Optional<V> get(K key) {
        return backed.get(key);
    }

    /// Queries synchronously and propagates the source's checked exception.
    public Optional<V> getDirectly(K key) throws E {
        return backed.getDirectly(key);
    }

    /// Returns a state that may start an asynchronous refresh when read.
    public State<Optional<V>> state(K key) {
        return backed.state(key);
    }

    /// Returns a state whose reads do not query when quiet is true.
    public State<Optional<V>> state(K key, boolean quiet) {
        return backed.state(key, quiet);
    }

    /// Retains the previous result but requests refresh on a subsequent nonquiet read or active subscription.
    public void invalidate(K key) {
        backed.invalidate(key);
    }
}
