// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.AuthInfo;
import org.jackhuang.hmcl.game.HMCLGameInstance;
import org.jackhuang.hmcl.game.LaunchOptions;
import org.jackhuang.hmcl.game.Log;
import org.jackhuang.hmcl.launch.ProcessListener.ExitType;
import org.jackhuang.hmcl.setting.LauncherVisibility;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.task.TaskExecutor;
import org.jackhuang.hmcl.util.CircularArrayList;
import org.jackhuang.hmcl.util.platform.ManagedProcess;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/// UI interactions required by the game launch workflow.
///
/// Implementations own dialogs, progress views, and process windows; the launch workflow depends
/// only on this interface and application data types.
@NotNullByDefault
public interface LaunchInteraction {
    /// Categories of messages the launch workflow may present.
    @NotNullByDefault
    enum MessageType {
        /// An informational message.
        INFO,
        /// An informational question.
        QUESTION,
        /// A warning message.
        WARNING,
        /// An error message.
        ERROR
    }

    /// A handle for the launch task's progress dialog.
    @NotNullByDefault
    interface Progress {
        /// Sets the task executor displayed in this progress view.
        void setExecutor(@Nullable TaskExecutor executor, boolean autoClose);

        /// Starts displaying the current task executor.
        CompletableFuture<Boolean> startExecutor();

        /// Returns whether this view can host another task as a child.
        boolean canStartChild();

        /// Replaces the action taken when the progress view is cancelled.
        void setCancel(@Nullable Runnable action);

        /// Closes the progress view.
        void close();
    }

    /// A handle for the game process log window.
    @NotNullByDefault
    interface LogWindow {
        /// Shows the log window.
        void show();

        /// Appends one log line.
        void logLine(Log log);

        /// Appends a batch of log lines.
        void logLines(List<Log> logs);
    }

    /// Completion handle for the execution-policy prompt.
    @NotNullByDefault
    interface PromptCompletion {
        /// Resolves the prompt successfully.
        void resolve();

        /// Rejects the prompt with a user-visible reason.
        void reject(String reason);
    }

    /// Returns the executor that dispatches task continuations to the UI thread.
    Executor uiExecutor();

    /// Runs an action on the UI thread, executing it immediately when already there.
    void runInUi(Runnable action);

    /// Queues an action for later execution on the UI thread.
    void runLater(Runnable action);

    /// Verifies that the current call is made from the UI thread.
    void checkUiThread();

    /// Creates a progress view for a launch operation.
    Progress createProgress(String title);

    /// Displays the supplied launch progress view.
    void showProgress(Progress progress);

    /// Displays a task as a child of the launch progress view.
    void showTask(Task<?> task, String title, Progress parent, Runnable onCancel);

    /// Returns whether the application has started shutting down.
    boolean isApplicationStopped();

    /// Shows a message and invokes the optional action when it is dismissed.
    void showMessage(String message, @Nullable String title, MessageType type, @Nullable Runnable dismissed);

    /// Shows a confirmation and invokes exactly one of the supplied actions.
    void confirm(String message, String title, MessageType type, Runnable accepted, Runnable declined);

    /// Displays the execution-policy prompt and passes its completion handle to the submit action.
    void promptExecutionPolicy(String title, String hint, Consumer<PromptCompletion> submit);

    /// Opens the account login UI after an account credential has expired.
    AuthInfo promptLogin(Account account) throws Exception;

    /// Displays the authentication failure UI with the supplied recovery actions.
    void promptAuthenticationFailure(Runnable loginOffline, Runnable retry, Runnable cancel);

    /// Creates the game log window for the supplied process and current log buffer.
    LogWindow createLogWindow(ManagedProcess process, CircularArrayList<Log> logs);

    /// Stops the launcher after a successful launch configured to close it immediately.
    void stopApplication();

    /// Performs UI work when a launched game is ready to continue startup.
    void onGameProcessReady(LauncherVisibility visibility, CountDownLatch launchingLatch);

    /// Applies launcher visibility behavior after the game exits.
    void onGameExit(LauncherVisibility visibility);

    /// Shows the crash details for an abnormally terminated game process.
    void showGameCrash(ManagedProcess process, ExitType exitType, HMCLGameInstance gameInstance, LaunchOptions launchOptions, CircularArrayList<Log> logs);
}
