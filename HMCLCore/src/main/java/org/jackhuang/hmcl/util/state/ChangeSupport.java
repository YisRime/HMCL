// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;

import java.util.Objects;

/// Serializes model-change notifications on the mutating thread without requiring a UI toolkit.
/// Reentrant notifications join the current delivery queue; callbacks run outside the state lock.
@NotNullByDefault
public final class ChangeSupport implements ChangeSource {
    /// Increasing revision used to distinguish successive invalidations.
    private final MutableState<Long> revision = new MutableState<>(0L);

    /// Creates an empty notification source with no observers.
    public ChangeSupport() {
    }

    /// Reports a committed mutation to all current subscribers.
    public void invalidate() {
        revision.update(previous -> previous + 1);
    }

    /// Returns a read-only revision state for adapters that need value-based invalidation.
    public State<Long> revisionState() {
        return revision.view();
    }

    /// Registers without an initial notification; closing suppresses queued and future notifications.
    @Override
    public Subscription onChange(Runnable listener) {
        Objects.requireNonNull(listener);
        return revision.subscribe((previous, current) -> listener.run());
    }
}
