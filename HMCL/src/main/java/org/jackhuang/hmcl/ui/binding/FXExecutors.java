// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.application.Platform;
import org.jetbrains.annotations.NotNullByDefault;

import java.util.concurrent.Executor;

/// Provides the JavaFX dispatch executor to presentation code.
@NotNullByDefault
public final class FXExecutors {
    /// Executor that always queues work on the JavaFX application thread.
    private static final Executor EXECUTOR = Platform::runLater;

    /// Prevents instantiation.
    private FXExecutors() {
    }

    /// Returns the shared executor that dispatches work to the JavaFX application thread.
    public static Executor executor() {
        return EXECUTOR;
    }
}
