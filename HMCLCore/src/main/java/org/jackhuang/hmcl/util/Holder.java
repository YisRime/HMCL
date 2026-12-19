// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/// Mutable local reference container with value-based equality and no notification or UI behavior.
@NotNullByDefault
public final class Holder<T extends @Nullable Object> {
    /// Current reference, initially null when constructed without a value.
    public @Nullable T value;

    /// Creates an empty reference container.
    public Holder() {
    }

    /// Creates a container holding the supplied initial value.
    public Holder(T value) {
        this.value = value;
    }

    /// Returns the current contained value hash code.
    @Override
    public int hashCode() {
        return Objects.hashCode(value);
    }

    /// Compares the contained values of two reference containers.
    @Override
    public boolean equals(@Nullable Object obj) {
        return this == obj || obj instanceof Holder<?> other && Objects.equals(value, other.value);
    }

    /// Formats the current contained value for diagnostics.
    @Override
    public String toString() {
        return "Holder[" + value + "]";
    }
}
