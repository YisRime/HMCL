// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.UnaryOperator;

/// A thread-safe value whose committed changes are delivered in mutation order.
///
/// The first updating thread drains notifications outside the state lock. Reentrant and
/// concurrent updates join that queue; a concurrent setter may return before delivery.
/// Listeners must not wait for another notification. Listener failures do not prevent other
/// listeners or queued changes from running; the draining setter rethrows the first failure.
@NotNullByDefault
public final class MutableState<T extends @Nullable Object> implements WritableState<T> {
    /// Protects the value, registrations and notification queue; never held during callbacks.
    private final Object lock = new Object();
    /// The most recently committed value.
    private T value;
    /// Equivalence rule used to suppress redundant publications, evaluated under the state lock.
    private final BiPredicate<? super T, ? super T> equality;
    /// Registrations present when a change is committed.
    private final List<Registration<T>> listeners = new ArrayList<>();
    /// Committed notifications awaiting delivery.
    private final ArrayDeque<Change<T>> pending = new ArrayDeque<>();
    /// Whether an updating thread already owns notification delivery.
    private boolean dispatching;
    /// Read-only facade that does not expose this state's mutation methods.
    private final State<T> view = new View<>(this);

    /// Creates a value using object equality without emitting an initial notification.
    public MutableState(T initialValue) {
        this(initialValue, Objects::equals);
    }

    /// Creates a value with an explicit, side-effect-free equivalence rule, such as identity for live entities.
    public MutableState(T initialValue, BiPredicate<? super T, ? super T> equality) {
        value = initialValue;
        this.equality = Objects.requireNonNull(equality);
    }

    /// Reads the most recently committed value.
    @Override
    public T get() {
        synchronized (lock) {
            return value;
        }
    }

    /// Returns the stable read-only facade.
    public State<T> view() {
        return view;
    }

    /// Replaces the value and reports a change only when equality differs.
    @Override
    public void set(T newValue) {
        update(previous -> newValue);
    }

    /// Atomically transforms the value; the transformation must be quick and must not mutate this state.
    public void update(UnaryOperator<T> transformation) {
        Objects.requireNonNull(transformation);
        synchronized (lock) {
            T previous = value;
            T current = transformation.apply(previous);
            if (equality.test(previous, current))
                return;
            value = current;
            pending.addLast(new Change<>(previous, current, List.copyOf(listeners)));
            if (dispatching)
                return;
            dispatching = true;
        }
        drain();
    }

    /// Registers a listener for changes committed after registration.
    @Override
    public Subscription subscribe(BiConsumer<? super T, ? super T> listener) {
        Registration<T> registration = new Registration<>(Objects.requireNonNull(listener));
        synchronized (lock) {
            listeners.add(registration);
        }
        return () -> {
            synchronized (lock) {
                registration.active = false;
                listeners.remove(registration);
            }
        };
    }

    /// Delivers every queued change even when a listener fails or triggers another mutation.
    private void drain() {
        @Nullable Throwable failure = null;
        while (true) {
            Change<T> change;
            synchronized (lock) {
                if (pending.isEmpty()) {
                    dispatching = false;
                    break;
                }
                change = pending.removeFirst();
            }
            for (Registration<T> registration : change.listeners()) {
                if (!registration.active)
                    continue;
                try {
                    registration.listener.accept(change.previous(), change.current());
                } catch (RuntimeException | Error exception) {
                    if (failure == null)
                        failure = exception;
                    else if (failure != exception)
                        failure.addSuppressed(exception);
                }
            }
        }
        if (failure instanceof RuntimeException exception)
            throw exception;
        if (failure instanceof Error error)
            throw error;
    }

    /// A listener and its cancellation flag, visible to the draining thread.
    @NotNullByDefault
    private static final class Registration<T extends @Nullable Object> {
        /// Callback retained only while registered or while a queued change is being delivered.
        private final BiConsumer<? super T, ? super T> listener;
        /// Whether this listener is still subscribed.
        private volatile boolean active = true;

        /// Creates an active registration.
        private Registration(BiConsumer<? super T, ? super T> listener) {
            this.listener = listener;
        }
    }

    /// A committed change with the immutable listener snapshot for that mutation.
    @NotNullByDefault
    private record Change<T extends @Nullable Object>(T previous, T current,
                                                      @Unmodifiable List<Registration<T>> listeners) {
    }

    /// A read-only reference that preserves the source's ownership and threading contract.
    @NotNullByDefault
    private static final class View<T extends @Nullable Object> implements State<T> {
        /// State that owns storage and subscriptions.
        private final MutableState<T> source;

        /// Captures the owner without subscribing.
        private View(MutableState<T> source) {
            this.source = source;
        }

        /// Reads the current source value.
        @Override
        public T get() {
            return source.get();
        }

        /// Subscribes using the source's notification contract.
        @Override
        public Subscription subscribe(BiConsumer<? super T, ? super T> listener) {
            return source.subscribe(listener);
        }
    }
}
