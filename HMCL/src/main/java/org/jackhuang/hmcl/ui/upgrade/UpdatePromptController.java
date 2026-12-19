// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.upgrade;

import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.application.UpdateApplication;
import org.jackhuang.hmcl.application.UpdateApplication.StartupResult;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.UpgradeDialog;
import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane.MessageType;
import org.jackhuang.hmcl.upgrade.RemoteVersion;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.SwingUtils;
import org.jackhuang.hmcl.ui.construct.TaskCancellationAction;
import org.jackhuang.hmcl.util.platform.OSVersion;
import org.jackhuang.hmcl.util.platform.OperatingSystem;
import org.jackhuang.hmcl.util.platform.SystemInfo;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CancellationException;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Owns JavaFX confirmation, progress, and failure UI for applying launcher updates.
@NotNullByDefault
public final class UpdatePromptController {
    /// Prevents instantiation.
    private UpdatePromptController() {
    }

    /// Processes startup update actions and presents any required startup dialog.
    /// Returns true when startup must stop after applying or reporting the action.
    public static boolean processArguments(String[] args, boolean nestedApplication, UpdateApplication application) {
        StartupResult result = application.processStartupArguments(args, nestedApplication);
        return switch (result.action()) {
            case CONTINUE -> false;
            case EXIT -> true;
            case MANUAL_REBOOT_REQUIRED -> {
                SwingUtils.showInfoDialog(i18n("fatal.migration_requires_manual_reboot"));
                yield true;
            }
            case UNSUPPORTED_PLATFORM -> {
                SwingUtils.showErrorDialog(i18n("fatal.apply_update_need_win7", Metadata.PUBLISH_URL));
                yield true;
            }
            case MIGRATION_FAILED -> {
                Throwable failure = Objects.requireNonNull(result.failure());
                SwingUtils.showErrorDialog(i18n("fatal.apply_update_failure", Metadata.MANUAL_UPDATE_URL)
                        + "\n" + StringUtils.getStackTrace(failure));
                yield true;
            }
            case APPLY_FAILED -> {
                Throwable failure = Objects.requireNonNull(result.failure());
                SwingUtils.showErrorDialog(i18n("fatal.apply_update_failure", Metadata.MANUAL_UPDATE_URL)
                        + "\n" + StringUtils.getStackTrace(failure));
                yield true;
            }
        };
    }

    /// Prompts the user before allocating a file and starting the update download.
    public static void updateFrom(RemoteVersion version, UpdateApplication application) {
        FXUtils.checkFxUserThread();
        if (SystemInfo.CURRENT_OS == OperatingSystem.WINDOWS && !SystemInfo.SYSTEM_VERSION.isAtLeast(OSVersion.WINDOWS_7)) {
            Controllers.dialog(i18n("fatal.apply_update_need_win7", Metadata.PUBLISH_URL), i18n("message.error"), MessageType.ERROR);
            return;
        }

        Controllers.dialog(new UpgradeDialog(version, () -> startUpdate(version, application)));
    }

    /// Starts the update task after user confirmation and routes its completion to JavaFX.
    private static void startUpdate(RemoteVersion version, UpdateApplication application) {
        Path downloaded;
        try {
            downloaded = UpdateApplication.createTempUpdateFile();
        } catch (IOException e) {
            LOG.warning("Failed to create temp file", e);
            return;
        }

        Task<@Nullable Void> task = application.createUpdateTask(version, downloaded)
                .whenCompleteAsync(FXExecutors.executor(), (@Nullable Void ignored, @Nullable Throwable exception) -> {
                    if (exception == null) {
                        Controllers.exit(0);
                    } else if (!(exception instanceof CancellationException)) {
                        LOG.warning("Failed to update to " + version, exception);
                        Controllers.dialog(StringUtils.getStackTrace(exception), i18n("update.failed"), MessageType.ERROR);
                    }
                });
        Controllers.taskDialog(task, i18n("message.downloading"), TaskCancellationAction.NORMAL);
    }
}
