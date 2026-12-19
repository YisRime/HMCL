// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.beans.property.SimpleObjectProperty;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.util.state.WritableState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// A UI-owned writable property that dispatches business changes to FX and sends edits through a state command.
/// Create, bind, edit and dispose on FX. The business source retains no strong reference to this property.
@NotNullByDefault
public final class FXStateProperty<T extends @Nullable Object> extends SimpleObjectProperty<T> implements AutoCloseable {
    /// Read-only binding that owns source subscription and background-delivery coalescing.
    private final FXStateBinding<T> binding;
    /// Prevents a business-to-UI update from issuing the same command again.
    private boolean refreshing;
    /// Whether subsequent UI edits should stop reaching the business source.
    private boolean closed;

    /// Creates a writable presentation property from an explicit framework-independent mutation contract.
    public FXStateProperty(WritableState<T> source) {
        super(source.get());
        FXUtils.checkFxUserThread();
        binding = new FXStateBinding<>(source);
        binding.addListener(observable -> {
            refreshing = true;
            try {
                set(binding.get());
            } finally {
                refreshing = false;
            }
        });
        addListener((observable, previous, current) -> {
            if (!refreshing && !closed)
                source.set(current);
        });
        // Reconciliation updates presentation only; it must never write an older read back into the source.
        refreshing = true;
        try {
            set(binding.get());
        } finally {
            refreshing = false;
        }
    }

    /// Stops both source delivery and outgoing edits while retaining the last UI value.
    @Override
    public void close() {
        FXUtils.checkFxUserThread();
        closed = true;
        binding.dispose();
    }
}
