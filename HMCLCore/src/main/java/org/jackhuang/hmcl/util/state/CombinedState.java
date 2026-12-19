// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/// Computes a value from two states; each subscriber owns both upstream registrations.
@NotNullByDefault
final class CombinedState<A extends @Nullable Object, B extends @Nullable Object, R extends @Nullable Object>
        implements State<R> {
    /// First input, read at the time of each query or change.
    private final State<A> first;
    /// Second input, read at the time of each query or change.
    private final State<B> second;
    /// Pure conversion of the two current input values.
    private final BiFunction<? super A, ? super B, ? extends R> mapper;

    /// Captures inputs without retaining an upstream subscription.
    CombinedState(State<A> first, State<B> second, BiFunction<? super A, ? super B, ? extends R> mapper) {
        this.first = Objects.requireNonNull(first);
        this.second = Objects.requireNonNull(second);
        this.mapper = Objects.requireNonNull(mapper);
    }

    /// Reads the latest input values; independently updated inputs are not a transaction.
    @Override
    public R get() {
        return mapper.apply(first.get(), second.get());
    }

    /// Owns a serialized derived state and releases both input subscriptions on close.
    @Override
    public Subscription subscribe(BiConsumer<? super R, ? super R> listener) {
        MutableState<R> current = new MutableState<>(get());
        Subscription downstream = current.subscribe(listener);
        Subscription firstSubscription = first.subscribe((previous, value) -> current.update(ignored -> get()));
        try {
            Subscription secondSubscription = second.subscribe((previous, value) -> current.update(ignored -> get()));
            try {
                // Reconcile mutations that occurred while either upstream subscription was being installed.
                current.update(ignored -> get());
            } catch (RuntimeException | Error failure) {
                secondSubscription.close();
                throw failure;
            }
            return () -> {
                downstream.close();
                firstSubscription.close();
                secondSubscription.close();
            };
        } catch (RuntimeException | Error failure) {
            downstream.close();
            firstSubscription.close();
            throw failure;
        }
    }
}
