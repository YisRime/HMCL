// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;

/// A derived read-only view; each subscriber owns its corresponding upstream subscription.
@NotNullByDefault
final class MappedState<T extends @Nullable Object, R extends @Nullable Object> implements State<R> {
    /// State from which values and changes are read.
    private final State<T> source;
    /// Pure conversion used for reads and notifications.
    private final Function<? super T, ? extends R> mapper;

    /// Captures a source and a pure conversion without registering a listener.
    MappedState(State<T> source, Function<? super T, ? extends R> mapper) {
        this.source = Objects.requireNonNull(source);
        this.mapper = Objects.requireNonNull(mapper);
    }

    /// Computes the mapped current value.
    @Override
    public R get() {
        return mapper.apply(source.get());
    }

    /// Reports changes only when the mapped old and new values differ.
    @Override
    public Subscription subscribe(BiConsumer<? super R, ? super R> listener) {
        Objects.requireNonNull(listener);
        return source.subscribe((previous, current) -> {
            R oldValue = mapper.apply(previous);
            R newValue = mapper.apply(current);
            if (!Objects.equals(oldValue, newValue))
                listener.accept(oldValue, newValue);
        });
    }
}
