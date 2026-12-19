// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Function;

/// Follows the latest selected state, with independent subscription ownership for each observer.
/// Changes that race a switch are reconciled against the current source rather than a stale event.
@NotNullByDefault
final class SwitchingState<T extends @Nullable Object, R extends @Nullable Object> implements State<R> {
    /// Selection source, retained without subscribing until a caller subscribes to this view.
    private final State<T> source;
    /// Chooses an inner state from the latest selection.
    private final Function<? super T, ? extends State<R>> mapper;

    /// Captures the selection and its pure state projection.
    SwitchingState(State<T> source, Function<? super T, ? extends State<R>> mapper) {
        this.source = Objects.requireNonNull(source);
        this.mapper = Objects.requireNonNull(mapper);
    }

    /// Resolves the currently selected state for each read.
    @Override
    public R get() {
        return mapper.apply(source.get()).get();
    }

    /// Creates a serialized observer that owns its selection and inner-state subscriptions.
    @Override
    public Subscription subscribe(BiConsumer<? super R, ? super R> listener) {
        Observer observer = new Observer(listener);
        try {
            observer.selection = source.subscribe((previous, current) -> observer.invalidate());
            observer.invalidate();
            return observer;
        } catch (RuntimeException | Error failure) {
            observer.close();
            throw failure;
        }
    }

    /// Serializes refreshes using the state notification queue without holding a lock during callbacks.
    @NotNullByDefault
    private final class Observer implements Subscription {
        /// Marker that prevents a concurrent refresh from installing a subscription after close.
        private final Subscription closedSubscription = () -> { };
        /// Refresh revision; reentrant changes join its notification queue.
        private final MutableState<Long> revisions = new MutableState<>(0L);
        /// Derived value delivered in revision order.
        private final MutableState<R> current = new MutableState<>(SwitchingState.this.get());
        /// Subscriber registration released before any upstream handle is closed.
        private final Subscription downstream;
        /// Revision driver, removed when the observer is closed.
        private final Subscription driver;
        /// Currently installed inner registration, or the closed marker after disposal.
        private final AtomicReference<@Nullable Subscription> inner = new AtomicReference<>();
        /// Whether further refreshes should be ignored.
        private final AtomicBoolean closed = new AtomicBoolean();
        /// Inner state last resolved by the serialized revision driver.
        private @Nullable State<R> observed;
        /// Selection registration installed during subscription setup.
        private @Nullable Subscription selection;

        /// Registers downstream delivery without subscribing to the selection yet.
        private Observer(BiConsumer<? super R, ? super R> listener) {
            downstream = current.subscribe(listener);
            driver = revisions.subscribe((previous, value) -> refresh());
        }

        /// Enqueues reconciliation on the calling thread, coalescing reads to the latest selection.
        private void invalidate() {
            if (!closed.get())
                revisions.update(value -> value + 1);
        }

        /// Switches the owned inner subscription and reads its latest value.
        private void refresh() {
            if (closed.get())
                return;
            State<R> next = Objects.requireNonNull(mapper.apply(source.get()));
            if (next != observed) {
                observed = next;
                @Nullable Subscription previous = inner.getAndSet(null);
                if (previous == closedSubscription) {
                    inner.set(closedSubscription);
                    return;
                }
                if (previous != null)
                    previous.close();
                Subscription replacement = next.subscribe((oldValue, newValue) -> invalidate());
                if (!inner.compareAndSet(null, replacement))
                    replacement.close();
            }
            if (!closed.get())
                current.set(next.get());
        }

        /// Suppresses queued delivery and detaches every source; repeated closes are harmless.
        @Override
        public void close() {
            if (!closed.compareAndSet(false, true))
                return;
            downstream.close();
            driver.close();
            if (selection != null)
                selection.close();
            @Nullable Subscription previous = inner.getAndSet(closedSubscription);
            if (previous != null && previous != closedSubscription)
                previous.close();
        }
    }
}
