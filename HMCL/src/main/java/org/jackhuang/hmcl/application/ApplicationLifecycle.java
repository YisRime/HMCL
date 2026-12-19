// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jetbrains.annotations.NotNullByDefault;

/// Process lifecycle commands supplied by the startup assembly to presentation adapters.
@NotNullByDefault
public interface ApplicationLifecycle {
    /// Closes the main window and shuts down the JavaFX platform.
    void stopApplication();

    /// Closes the main window without stopping the JavaFX platform.
    void stopWithoutPlatform();

    /// Flushes pending state and exits the process with the supplied status.
    ///
    /// @param exitCode the process exit status
    void exit(int exitCode);
}
