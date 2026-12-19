// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.upgrade.IntegrityChecker;
import org.jackhuang.hmcl.upgrade.RemoteVersion;
import org.jackhuang.hmcl.upgrade.UpdateChannel;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/// Application contract for update status, startup handoff, and confirmed update installation.
@NotNullByDefault
public interface UpdateApplication {
    /// Returns whether this launcher build is verified as official.
    static boolean isOfficial() {
        return IntegrityChecker.isOfficial();
    }

    /// Returns whether the running launcher JAR passed self-verification.
    static boolean isSelfVerified() {
        return IntegrityChecker.isSelfVerified();
    }

    /// Returns the cached self-verification result, or null when it has not been evaluated.
    static @Nullable Boolean getSelfVerified() {
        return IntegrityChecker.getSelfVerified();
    }

    /// Returns the release channel matching this launcher build.
    static UpdateChannel getChannel() {
        return UpdateChannel.getChannel();
    }

    /// Returns the current framework-independent update status.
    State<UpdateStatus> statusState();

    /// Requests an update check for the selected channel and preview mode.
    void requestCheckUpdate(UpdateChannel channel, boolean preview);

    /// Processes update-specific startup arguments and returns the required launcher action.
    StartupResult processStartupArguments(String[] args, boolean nestedApplication);

    /// Downloads, verifies, and hands off the supplied update target on a background executor.
    Task<@Nullable Void> createUpdateTask(RemoteVersion version, Path downloaded);

    /// Allocates the temporary target file used while downloading an update.
    static Path createTempUpdateFile() throws IOException {
        return Files.createTempFile("hmcl-update-", ".jar");
    }

    /// Persistence barrier invoked before a verified update starts its replacement process.
    @FunctionalInterface
    @NotNullByDefault
    interface SaveBarrier {
        /// Flushes settings and queued writes before the updater handoff continues.
        void flushBeforeUpdate();
    }

    /// Immutable result of one update check, including progress and failure state.
    @NotNullByDefault
    record UpdateStatus(@Nullable RemoteVersion latestVersion,
                        boolean outdated,
                        boolean checking,
                        @Nullable Throwable error) {
        /// Requires update metadata when the status marks a version outdated.
        public UpdateStatus {
            if (outdated && latestVersion == null) {
                throw new IllegalArgumentException("An outdated status requires a latest version");
            }
        }
    }

    /// Startup actions that the launcher composition layer can present or execute.
    @NotNullByDefault
    enum StartupAction {
        /// Continue into normal launcher initialization.
        CONTINUE,
        /// Exit after a migration or update handoff was started.
        EXIT,
        /// Exit because the newly installed launcher must be restarted manually.
        MANUAL_REBOOT_REQUIRED,
        /// Exit because this operating system cannot run the update handoff.
        UNSUPPORTED_PLATFORM,
        /// Exit after an old nested launcher could not be migrated.
        MIGRATION_FAILED,
        /// Exit after the requested update could not be applied.
        APPLY_FAILED
    }

    /// An update check result and its optional failure cause.
    @NotNullByDefault
    record StartupResult(StartupAction action, @Nullable Throwable failure) {
        /// Validates that failure actions carry a cause and other actions do not.
        public StartupResult {
            if ((action == StartupAction.MIGRATION_FAILED || action == StartupAction.APPLY_FAILED) != (failure != null)) {
                throw new IllegalArgumentException("Failure actions require exactly one cause");
            }
        }
    }
}
