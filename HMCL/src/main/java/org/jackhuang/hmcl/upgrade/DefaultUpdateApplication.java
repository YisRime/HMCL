// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.upgrade;

import org.jackhuang.hmcl.application.UpdateApplication;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/// Composes update-check and update-install services behind the application contract.
@NotNullByDefault
public final class DefaultUpdateApplication implements UpdateApplication {
    /// Stateful checker for this application instance.
    private final UpdateChecker checker;
    /// Update download, startup, and process-handoff use cases.
    private final UpdateHandler handler;

    /// Creates the application service with the launcher update implementations.
    public DefaultUpdateApplication(UpdateApplication.SaveBarrier saveBarrier) {
        checker = new UpdateChecker();
        handler = new UpdateHandler(saveBarrier);
    }

    /// Returns framework-independent update snapshots.
    @Override
    public State<UpdateStatus> statusState() {
        return checker.statusState();
    }

    /// Requests a check for the selected release channel.
    @Override
    public void requestCheckUpdate(UpdateChannel channel, boolean preview) {
        checker.requestCheckUpdate(channel, preview);
    }

    /// Processes update startup arguments without presenting UI.
    @Override
    public StartupResult processStartupArguments(String[] args, boolean nestedApplication) {
        return handler.processArguments(args, nestedApplication);
    }

    /// Downloads, verifies, and launches the installer handoff for the selected update.
    @Override
    public Task<@Nullable Void> createUpdateTask(RemoteVersion version, Path downloaded) {
        return handler.createUpdateTask(version, downloaded);
    }
}
