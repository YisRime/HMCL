// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Anchors a weak UI listener or binding to the lifetime of another observable without performing work.
@NotNullByDefault
public final class RetainedInvalidationListener implements InvalidationListener {
    /// Strong reference retained as long as the owning observable retains this listener.
    @SuppressWarnings({"unused", "FieldCanBeLocal"})
    private final Object retained;

    /// Retains the supplied presentation listener or binding.
    public RetainedInvalidationListener(Object retained) {
        this.retained = retained;
    }

    /// Accepts invalidation without changing the retained object or the observable.
    @Override
    public void invalidated(@Nullable Observable observable) {
    }
}
