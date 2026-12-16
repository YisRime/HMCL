// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.game.HMCLGameInstance;
import org.jackhuang.hmcl.game.LauncherHelper;
import org.jackhuang.hmcl.game.QuickPlayOption;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/// Application entry points for game launches; UI callers supply options and an interaction port.
@NotNullByDefault
public final class GameLaunchApplication {
    /// Prevents instantiation.
    private GameLaunchApplication() {
    }

    /// Starts a game launch with the supplied options on the interaction's UI thread.
    public static void launch(HMCLGameInstance gameInstance, Account account, Options options, LaunchInteraction interaction) {
        createHelper(gameInstance, account, options, interaction).launch();
    }

    /// Writes a launch script with the supplied options on the interaction's UI thread.
    public static void makeLaunchScript(HMCLGameInstance gameInstance, Account account, Path scriptFile,
                                        Options options, LaunchInteraction interaction) {
        createHelper(gameInstance, account, options, interaction).makeLaunchScript(scriptFile);
    }

    /// Returns the number of currently managed game processes.
    public static int countManagedProcesses() {
        return LauncherHelper.countMangedProcesses();
    }

    /// Creates the existing workflow without exposing its implementation to UI callers.
    private static LauncherHelper createHelper(HMCLGameInstance gameInstance, Account account,
                                                Options options, LaunchInteraction interaction) {
        LauncherHelper helper = new LauncherHelper(gameInstance, account, interaction);
        if (options.keepLauncherOpen)
            helper.setKeep();
        if (options.testMode)
            helper.setTestMode();
        if (options.disableOfflineSkin)
            helper.setDisableOfflineSkin();
        if (options.quickPlayOption != null)
            helper.setQuickPlayOption(options.quickPlayOption);
        return helper;
    }

    /// Per-request configuration, copied into the workflow when launch or script generation begins.
    @NotNullByDefault
    public static final class Options {
        /// Whether to keep the launcher visible after the game starts.
        private boolean keepLauncherOpen;
        /// Whether this launch shows logs and keeps the launcher visible.
        private boolean testMode;
        /// Whether offline accounts skip skin loading.
        private boolean disableOfflineSkin;
        /// Optional quick-play target.
        private @Nullable QuickPlayOption quickPlayOption;

        /// Creates options with the instance's configured launch behavior.
        public Options() {
        }

        /// Shows logs and keeps the launcher visible after the game starts.
        public void setTestMode() {
            testMode = true;
        }

        /// Keeps the launcher visible after the game starts.
        public void setKeep() {
            keepLauncherOpen = true;
        }

        /// Sets the quick-play target for this launch.
        public void setQuickPlayOption(QuickPlayOption quickPlayOption) {
            this.quickPlayOption = quickPlayOption;
        }

        /// Skips offline account skin loading for this launch.
        public void setDisableOfflineSkin() {
            disableOfflineSkin = true;
        }
    }
}
