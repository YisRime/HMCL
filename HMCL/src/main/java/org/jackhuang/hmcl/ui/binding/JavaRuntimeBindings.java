// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.beans.value.ObservableValue;
import org.jackhuang.hmcl.application.JavaApplication;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Shares the FX view of discovered runtimes while keeping runtime discovery and membership outside JavaFX.
@NotNullByDefault
public final class JavaRuntimeBindings {
    /// Launcher-lifetime presentation of runtime snapshots, preserving refreshed runtime identities.
    private static final FXStateBinding<JavaApplication.@Nullable Snapshot> snapshot =
            new FXStateBinding<>(JavaApplication.allJavaState());

    /// Prevents construction of the shared presentation adapter.
    private JavaRuntimeBindings() {
    }

    /// Returns the FX observable used by runtime choices and Java management pages.
    public static ObservableValue<JavaApplication.@Nullable Snapshot> snapshotProperty() {
        return snapshot;
    }
}
