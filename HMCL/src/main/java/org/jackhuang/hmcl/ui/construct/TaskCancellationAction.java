// SPDX-FileCopyrightText: Copyright (C) 2022 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.construct;

import org.jetbrains.annotations.NotNullByDefault;

import java.util.function.Consumer;

/// Configures how the owning task dialog reacts when the user activates cancellation.
@NotNullByDefault
@FunctionalInterface
public interface TaskCancellationAction extends Consumer<TaskDialogPane> {

    /// Cancellation action that cannot be activated.
    TaskCancellationAction NO_CANCEL = new TaskCancellationAction() {
        /// Reports that cancellation is disabled.
        @Override
        public boolean isEnabled() {
            return false;
        }

        /// Leaves the task unchanged when the disabled action is invoked.
        @Override
        public void accept(TaskDialogPane pane) {
        }
    };

    /// Leaves cancellation to the task dialog's normal cancellation behavior.
    TaskCancellationAction NORMAL = ignored -> {
    };

    /// Returns whether the action is available to the user.
    default boolean isEnabled() {
        return true;
    }

}
