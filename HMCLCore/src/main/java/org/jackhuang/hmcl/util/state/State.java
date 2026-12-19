// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;

/// A framework-independent current value with explicitly owned change subscriptions.
///
/// Subscribing does not emit the initial value. Notifications carry committed old/new values;
/// they do not select a UI thread. Subscribers that present data must dispatch to their UI.
@NotNullByDefault
public interface State<T extends @Nullable Object> extends ChangeSource {
    /// Returns an immutable value that never registers or emits change notifications.
    static <T extends @Nullable Object> State<T> constant(T value) {
        return new ConstantState<>(value);
    }

    /// Returns the current value, which may be newer than a notification being delivered.
    T get();

    /// Registers a listener until the returned handle is closed; see the implementation's threading contract.
    Subscription subscribe(BiConsumer<? super T, ? super T> listener);

    /// Registers for value changes without exposing a dispatcher or UI listener type.
    @Override
    default Subscription onChange(Runnable listener) {
        java.util.Objects.requireNonNull(listener);
        return subscribe((previous, current) -> listener.run());
    }

    /// Combines the latest values of two states; each subscriber owns both input registrations.
    default <U extends @Nullable Object, R extends @Nullable Object> State<R> combine(
            State<U> other, BiFunction<? super T, ? super U, ? extends R> mapper) {
        return new CombinedState<>(this, other, mapper);
    }

    /// Follows the state selected by the current value, releasing the previous inner subscription.
    default <R extends @Nullable Object> State<R> flatMap(Function<? super T, ? extends State<R>> mapper) {
        return new SwitchingState<>(this, mapper);
    }

    /// Returns a derived view that computes on reads and owns no permanent upstream registration.
    default <R extends @Nullable Object> State<R> map(Function<? super T, ? extends R> mapper) {
        return new MappedState<>(this, mapper);
    }
}
