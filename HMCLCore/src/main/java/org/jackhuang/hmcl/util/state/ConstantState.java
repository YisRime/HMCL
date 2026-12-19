// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.BiConsumer;

/// A fixed value that never retains observers or emits change notifications.
@NotNullByDefault
final class ConstantState<T extends @Nullable Object> implements State<T> {
    /// Value returned by every read.
    private final T value;

    /// Captures an immutable reference without registering upstream work.
    ConstantState(T value) {
        this.value = value;
    }

    /// Returns the captured value.
    @Override
    public T get() {
        return value;
    }

    /// Validates the listener and returns an idempotent handle without retaining it.
    @Override
    public Subscription subscribe(BiConsumer<? super T, ? super T> listener) {
        Objects.requireNonNull(listener);
        return () -> { };
    }
}
