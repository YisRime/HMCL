// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.gson;

import com.google.gson.JsonElement;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiConsumer;

/// Stores a usable setting value while retaining unsupported JSON until a different value is assigned.
@NotNullByDefault
public final class RawPreservingState<T extends @Nullable Object> implements RawPreservingValue<T> {
    /// Ordered committed values; identity comparison matches the former object-property edit semantics.
    private final MutableState<T> value;
    /// Independent encoded value retained when decoding is unsupported.
    private volatile @Nullable JsonElement rawJson;

    /// Creates an untouched setting with the supplied fallback.
    public RawPreservingState(T initialValue) {
        value = new MutableState<>(initialValue, (previous, current) -> previous == current);
    }

    /// Returns the current usable value without discarding unsupported data.
    @Override
    public T get() {
        return value.get();
    }

    /// Clears retained JSON before publishing a different value identity to persistence subscribers.
    @Override
    public void set(T current) {
        value.update(previous -> {
            if (previous != current)
                rawJson = null;
            return current;
        });
    }

    /// Observes ordered changes on the publishing thread until the registration is closed.
    @Override
    public Subscription subscribe(BiConsumer<? super T, ? super T> listener) {
        return value.subscribe(listener);
    }

    /// Returns an independent copy of the retained encoded value.
    @Override
    public @Nullable JsonElement getRawJson() {
        @Nullable JsonElement current = rawJson;
        return current == null ? null : current.deepCopy();
    }

    /// Retains a copy without changing the usable value or emitting a value-change notification.
    @Override
    public void setRawJson(@Nullable JsonElement current) {
        rawJson = current == null ? null : current.deepCopy();
    }
}
