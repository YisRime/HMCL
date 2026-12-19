// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// A state value with an explicit mutation command; notifications follow the implementing state's contract.
@NotNullByDefault
public interface WritableState<T extends @Nullable Object> extends State<T> {
    /// Commits a value and publishes the change to subscribers.
    void set(T value);

    /// Returns the current value using the setting-value naming convention.
    default T getValue() {
        return get();
    }

    /// Commits a value using the setting-value naming convention.
    default void setValue(T value) {
        set(value);
    }
}
