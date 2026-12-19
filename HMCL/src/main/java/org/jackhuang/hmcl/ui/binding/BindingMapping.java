// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.application.Platform;
import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.ObjectBinding;
import javafx.beans.value.ObservableValue;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Supplier;

import static java.util.Objects.requireNonNull;
import static org.jackhuang.hmcl.util.Lang.handleUncaughtException;

/// Builds presentation-only derived bindings, including asynchronous work with FX invalidation.
@NotNullByDefault
public abstract class BindingMapping<T extends @Nullable Object, U extends @Nullable Object> extends ObjectBinding<U> {
    /// Reuses an existing mapping or observes the supplied UI value.
    public static <T extends @Nullable Object> BindingMapping<?, T> of(ObservableValue<T> property) {
        if (property instanceof BindingMapping<?, ?> mapping) {
            @SuppressWarnings("unchecked")
            BindingMapping<?, T> result = (BindingMapping<?, T>) mapping;
            return result;
        }
        return new SimpleBinding<>(property);
    }

    /// Recomputes a value whenever the supplied UI observable invalidates.
    public static <S extends Observable, T extends @Nullable Object> BindingMapping<?, T> of(S watched, Function<S, T> mapper) {
        return of(Bindings.createObjectBinding(() -> mapper.apply(watched), watched));
    }

    /// Preceding value retained for the lifetime of this derived binding.
    protected final ObservableValue<? extends T> predecessor;

    /// Binds invalidation to a non-null presentation value source.
    public BindingMapping(ObservableValue<? extends T> predecessor) {
        this.predecessor = requireNonNull(predecessor);
        bind(predecessor);
    }

    /// Applies a synchronous transformation when the derived value is read.
    public <V extends @Nullable Object> BindingMapping<?, V> map(Function<? super U, ? extends V> mapper) {
        return new MappedBinding<>(this, mapper);
    }

    /// Follows the observable returned by the mapper, rejecting a null observable when read.
    public <V extends @Nullable Object> BindingMapping<?, V> flatMap(Function<? super U, ? extends @Nullable ObservableValue<? extends V>> mapper) {
        return flatMap(mapper, null);
    }

    /// Follows a selected observable, optionally substituting a value when the selection is null.
    public <V extends @Nullable Object> BindingMapping<?, V> flatMap(
            Function<? super U, ? extends @Nullable ObservableValue<? extends V>> mapper,
            @Nullable Supplier<? extends V> nullAlternative) {
        return new FlatMappedBinding<>(map(mapper), nullAlternative);
    }

    /// Retains the initial or last computed value while a replacement is computed asynchronously.
    public <V extends @Nullable Object> BindingMapping<?, V> asyncMap(Function<U, CompletableFuture<V>> mapper, V initial) {
        return new AsyncMappedBinding<>(this, mapper, initial);
    }

    /// Directly exposes an observed value before any transformations are attached.
    @NotNullByDefault
    private static final class SimpleBinding<T extends @Nullable Object> extends BindingMapping<T, T> {
        /// Observes a value without changing its contents.
        private SimpleBinding(ObservableValue<T> predecessor) {
            super(predecessor);
        }

        /// Reads the current source value.
        @Override
        protected T computeValue() {
            return predecessor.getValue();
        }

        /// Avoids an extra binding level for the first synchronous transformation.
        @Override
        public <V extends @Nullable Object> BindingMapping<?, V> map(Function<? super T, ? extends V> mapper) {
            return new MappedBinding<>(predecessor, mapper);
        }

        /// Avoids an extra binding level for the first asynchronous transformation.
        @Override
        public <V extends @Nullable Object> BindingMapping<?, V> asyncMap(Function<T, CompletableFuture<V>> mapper, V initial) {
            return new AsyncMappedBinding<>(predecessor, mapper, initial);
        }
    }

    /// Computes one synchronous presentation projection.
    @NotNullByDefault
    private static final class MappedBinding<T extends @Nullable Object, U extends @Nullable Object> extends BindingMapping<T, U> {
        /// Transformation applied only when JavaFX requests the value.
        private final Function<? super T, ? extends U> mapper;

        /// Captures the source and transformation.
        private MappedBinding(ObservableValue<? extends T> predecessor, Function<? super T, ? extends U> mapper) {
            super(predecessor);
            this.mapper = mapper;
        }

        /// Computes the latest projection.
        @Override
        protected U computeValue() {
            return mapper.apply(predecessor.getValue());
        }
    }

    /// Switches the inner observable subscription as the outer selection changes.
    @NotNullByDefault
    private static final class FlatMappedBinding<T extends @Nullable ObservableValue<? extends U>, U extends @Nullable Object> extends BindingMapping<T, U> {
        /// Optional value supplier used for an absent inner observable.
        private final @Nullable Supplier<? extends U> nullAlternative;
        /// Last inner observable, unbound before the replacement is observed.
        private @Nullable T lastObservable;

        /// Observes inner selections with the existing null-selection policy.
        private FlatMappedBinding(ObservableValue<? extends T> predecessor, @Nullable Supplier<? extends U> nullAlternative) {
            super(predecessor);
            this.nullAlternative = nullAlternative;
        }

        /// Rebinds by observable identity before reading the selected value.
        @Override
        protected U computeValue() {
            T currentObservable = predecessor.getValue();
            if (currentObservable != lastObservable) {
                if (lastObservable != null)
                    unbind(lastObservable);
                if (currentObservable != null)
                    bind(currentObservable);
                lastObservable = currentObservable;
            }
            if (currentObservable == null) {
                if (nullAlternative == null)
                    throw new NullPointerException();
                return nullAlternative.get();
            }
            return currentObservable.getValue();
        }
    }

    /// Keeps the latest completed result and rejects completions for obsolete source values.
    @NotNullByDefault
    private static final class AsyncMappedBinding<T extends @Nullable Object, U extends @Nullable Object> extends BindingMapping<T, U> {
        /// Protects in-flight identity and the completed value across completion threads.
        private final ReentrantLock lock = new ReentrantLock();
        /// Whether at least one asynchronous computation has completed successfully.
        private boolean initialized;
        /// Input that produced the last successful result, absent before initialization.
        private @Nullable T prev;
        /// Initial fallback or last successful result.
        private U value;
        /// Creates one asynchronous result for an input value.
        private final Function<? super T, ? extends CompletableFuture<? extends U>> mapper;
        /// Input currently being computed, possibly null.
        private @Nullable T computingPrev;
        /// Distinguishes an absent request from a request whose input is null.
        private boolean computing;

        /// Captures the initial fallback and asynchronous projection.
        private AsyncMappedBinding(ObservableValue<? extends T> predecessor,
                                   Function<? super T, ? extends CompletableFuture<? extends U>> mapper, U initial) {
            super(predecessor);
            value = initial;
            this.mapper = mapper;
        }

        /// Starts a replacement computation outside the lock and posts successful invalidation to FX.
        private void tryUpdateValue(T currentPrev) {
            lock.lock();
            try {
                if ((initialized && Objects.equals(prev, currentPrev)) || isComputing(currentPrev))
                    return;
                computing = true;
                computingPrev = currentPrev;
            } finally {
                lock.unlock();
            }
            CompletableFuture<? extends U> task;
            try {
                task = requireNonNull(mapper.apply(currentPrev));
            } catch (Throwable failure) {
                valueUpdateFailed(currentPrev);
                throw failure;
            }
            task.handle((result, failure) -> {
                if (failure == null) {
                    valueUpdate(currentPrev, result);
                    Platform.runLater(this::invalidate);
                } else {
                    handleUncaughtException(failure);
                    valueUpdateFailed(currentPrev);
                }
                return null;
            });
        }

        /// Publishes a result only if its request still matches the current computation.
        private void valueUpdate(T currentPrev, U computed) {
            lock.lock();
            try {
                if (isComputing(currentPrev)) {
                    computing = false;
                    computingPrev = null;
                    prev = currentPrev;
                    value = computed;
                    initialized = true;
                }
            } finally {
                lock.unlock();
            }
        }

        /// Clears the matching failed request so a later invalidation can retry.
        private void valueUpdateFailed(T currentPrev) {
            lock.lock();
            try {
                if (isComputing(currentPrev)) {
                    computing = false;
                    computingPrev = null;
                }
            } finally {
                lock.unlock();
            }
        }

        /// Checks in-flight identity while the caller holds the request lock.
        private boolean isComputing(@Nullable T input) {
            return computing && Objects.equals(input, computingPrev);
        }

        /// Starts necessary work and returns the initial or last successful value immediately.
        @Override
        protected U computeValue() {
            tryUpdateValue(predecessor.getValue());
            return value;
        }
    }
}
