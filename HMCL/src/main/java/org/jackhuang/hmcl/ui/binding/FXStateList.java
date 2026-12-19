// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.collections.ObservableListBase;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;

/// A read-only JavaFX list backed by immutable business snapshots.
///
/// Use this list on the FX thread. Background publications are coalesced by the owned binding.
/// Replacing a snapshot emits one list replacement; consumers may keep their own mapping and
/// filtering views. Close the list to detach it explicitly; an unused list is not retained by
/// its business source.
@NotNullByDefault
public final class FXStateList<E> extends ObservableListBase<E> implements AutoCloseable {
    /// Binding that owns the source subscription and marshals changes to FX.
    private final FXStateBinding<@Unmodifiable List<E>> binding;
    /// Snapshot currently presented to JavaFX consumers.
    private @Unmodifiable List<E> items;

    /// Captures the current snapshot and subscribes to subsequent replacements.
    public FXStateList(State<@Unmodifiable List<E>> source) {
        binding = new FXStateBinding<>(source);
        items = List.copyOf(binding.get());
        binding.addListener(observable -> replace(binding.get()));
    }

    /// Publishes a single replacement after committing the new immutable list.
    private void replace(@Unmodifiable List<E> current) {
        @Unmodifiable List<E> previous = items;
        items = List.copyOf(current);
        beginChange();
        try {
            nextReplace(0, items.size(), previous);
        } finally {
            endChange();
        }
    }

    /// Returns an element from the displayed snapshot.
    @Override
    public E get(int index) {
        return items.get(index);
    }

    /// Returns the number of elements in the displayed snapshot.
    @Override
    public int size() {
        return items.size();
    }

    /// Detaches from business updates while keeping the last displayed snapshot readable.
    @Override
    public void close() {
        binding.dispose();
    }
}
