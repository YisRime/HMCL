// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui;

import com.jfoenix.controls.JFXButton;
import javafx.application.Platform;
import javafx.stage.Stage;
import org.jackhuang.hmcl.application.LaunchInteraction;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.AuthInfo;
import org.jackhuang.hmcl.auth.AuthenticationException;
import org.jackhuang.hmcl.application.ManagedGameInstance;
import org.jackhuang.hmcl.game.LaunchOptions;
import org.jackhuang.hmcl.game.Log;
import org.jackhuang.hmcl.launch.ProcessListener.ExitType;
import org.jackhuang.hmcl.setting.LauncherVisibility;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.construct.DialogCloseEvent;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.ui.construct.PromptDialogPane;
import org.jackhuang.hmcl.ui.construct.TaskDialogPane;
import org.jackhuang.hmcl.util.CircularArrayList;
import org.jackhuang.hmcl.ui.construct.TaskCancellationAction;
import org.jackhuang.hmcl.util.platform.ManagedProcess;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// Connects the launch workflow's interaction port to the existing JavaFX controls and windows.
@NotNullByDefault
public final class JavaFXLaunchInteraction implements LaunchInteraction {
    /// Creates a stateless adapter; progress and log handles belong to individual launches.
    public JavaFXLaunchInteraction() {
    }

    /// Preserves asynchronous dispatch for task continuations.
    @Override
    public Executor uiExecutor() {
        return FXExecutors.executor();
    }

    /// Preserves immediate execution when the caller is already on the JavaFX thread.
    @Override
    public void runInUi(Runnable action) {
        FXUtils.runInFX(action);
    }

    /// Queues window and log updates on the JavaFX thread.
    @Override
    public void runLater(Runnable action) {
        Platform.runLater(action);
    }

    /// Requires launch entry points to run on the JavaFX thread.
    @Override
    public void checkUiThread() {
        FXUtils.checkFxUserThread();
    }

    /// Creates a progress dialog that retains the existing task queue behavior.
    @Override
    public Progress createProgress(String title) {
        JavaFXProgress pane = new JavaFXProgress();
        pane.setTitle(title);
        return pane;
    }

    /// Displays a progress handle created by this adapter.
    @Override
    public void showProgress(Progress progress) {
        Controllers.dialog((JavaFXProgress) progress);
    }

    /// Submits a required child task using its parent's execution slot.
    @Override
    public void showTask(Task<?> task, String title, Progress parent, Runnable onCancel) {
        Controllers.taskDialog(task, title, ignored -> onCancel.run(), (JavaFXProgress) parent);
    }

    /// Reports whether the JavaFX application has stopped.
    @Override
    public boolean isApplicationStopped() {
        return Controllers.isStopped();
    }

    /// Displays a message with the existing dialog dismissal behavior.
    @Override
    public void showMessage(String message, @Nullable String title, MessageType type, @Nullable Runnable dismissed) {
        Controllers.dialog(message, title, MessageDialogPane.MessageType.valueOf(type.name()), dismissed);
    }

    /// Displays the existing Yes/No dialog, including its Escape action.
    @Override
    public void confirm(String message, String title, MessageType type, Runnable accepted, Runnable declined) {
        Controllers.confirm(message, title, MessageDialogPane.MessageType.valueOf(type.name()), accepted, declined);
    }

    /// Displays the execution-policy prompt while leaving the policy operation in the workflow.
    @Override
    public void promptExecutionPolicy(String title, String hint, Consumer<PromptCompletion> submit) {
        Controllers.prompt(new PromptDialogPane.Builder(title, (result, handler) -> submit.accept(new PromptCompletion() {
            /// Closes the prompt after a successful policy change.
            @Override
            public void resolve() {
                handler.resolve();
            }

            /// Leaves the prompt open and shows a failed policy change.
            @Override
            public void reject(String reason) {
                handler.reject(reason);
            }
        })).addQuestion(new PromptDialogPane.Builder.HintQuestion(hint)));
    }

    /// Reuses the existing account-specific login dialog on credential expiry.
    @Override
    public AuthInfo promptLogin(Account account) throws AuthenticationException, InterruptedException {
        return DialogController.logIn(account);
    }

    /// Offers offline login, retry, and cancellation without performing account operations itself.
    @Override
    public void promptAuthenticationFailure(Runnable loginOffline, Runnable retry, Runnable cancel) {
        JFXButton offlineButton = new JFXButton(i18n("account.login.skip"));
        offlineButton.setOnAction(event -> loginOffline.run());
        JFXButton retryButton = new JFXButton(i18n("account.login.retry"));
        retryButton.setOnAction(event -> retry.run());
        Controllers.dialog(new MessageDialogPane.Builder(i18n("account.failed.server_disconnected"),
                i18n("account.failed"), MessageDialogPane.MessageType.ERROR)
                .addAction(offlineButton)
                .addAction(retryButton)
                .addCancel(cancel)
                .build());
    }

    /// Wraps the existing log window with a display buffer separate from the workflow's retained logs.
    @Override
    public LaunchInteraction.LogWindow createLogWindow(ManagedProcess process, CircularArrayList<Log> logs) {
        CircularArrayList<Log> displayLogs = new CircularArrayList<>(Math.max(1, logs.size()));
        displayLogs.addAll(logs);
        org.jackhuang.hmcl.ui.LogWindow window = new org.jackhuang.hmcl.ui.LogWindow(process, displayLogs);
        return new LaunchInteraction.LogWindow() {
            /// Shows the JavaFX window.
            @Override
            public void show() {
                window.show();
            }

            /// Appends one line using the existing filtering and trimming behavior.
            @Override
            public void logLine(Log log) {
                window.logLine(log);
            }

            /// Appends a batch using the existing filtering and trimming behavior.
            @Override
            public void logLines(List<Log> lines) {
                window.logLines(lines);
            }
        };
    }

    /// Stops the launcher when the instance is configured to close it after launch.
    @Override
    public void stopApplication() {
        Controllers.stopApplication();
    }

    /// Preserves the window visibility and startup latch ordering for each launcher setting.
    @Override
    public void onGameProcessReady(LauncherVisibility visibility, CountDownLatch launchingLatch) {
        switch (visibility) {
            case HIDE_AND_REOPEN -> Platform.runLater(() -> {
                @Nullable Stage stage = Controllers.getStage();
                if (stage != null) {
                    stage.setIconified(false);
                    stage.hide();
                    launchingLatch.countDown();
                }
            });
            case CLOSE -> {
                // Closing launches have no process listener.
            }
            case KEEP -> Platform.runLater(launchingLatch::countDown);
            case HIDE -> {
                launchingLatch.countDown();
                Platform.runLater(() -> {
                    @Nullable Stage stage = Controllers.getStage();
                    if (stage != null) {
                        stage.close();
                        Controllers.shutdown();
                        Schedulers.shutdown();
                        System.gc();
                    }
                });
            }
        }
    }

    /// Restores or stops the launcher after game exit according to the existing setting.
    @Override
    public void onGameExit(LauncherVisibility visibility) {
        switch (visibility) {
            case HIDE_AND_REOPEN -> Platform.runLater(() -> Optional.ofNullable(Controllers.getStage()).ifPresent(stage -> {
                stage.setIconified(false);
                stage.show();
            }));
            case KEEP -> {
                // The launcher remains visible.
            }
            case CLOSE -> throw new Error("Never get to here");
            case HIDE -> Platform.runLater(() -> {
                Platform.setImplicitExit(true);
                Controllers.stopWithoutPlatform();
            });
        }
    }

    /// Displays the existing crash window with the launch's logs and diagnostic context.
    @Override
    public void showGameCrash(ManagedProcess process, ExitType exitType, ManagedGameInstance gameInstance,
                              LaunchOptions launchOptions, CircularArrayList<Log> logs) {
        new GameCrashWindow(process, exitType, gameInstance, launchOptions, logs).show();
    }

    /// Adapts the existing progress dialog without changing its task submission behavior.
    @NotNullByDefault
    private static final class JavaFXProgress extends TaskDialogPane implements Progress {
        /// Creates a cancellable launch progress dialog.
        private JavaFXProgress() {
            super(TaskCancellationAction.NORMAL);
        }

        /// Wraps a workflow action in the existing cancellation callback.
        @Override
        public void setCancel(@Nullable Runnable action) {
            super.setCancel(action == null ? null : ignored -> action.run());
        }

        /// Closes the dialog through the existing event mechanism.
        @Override
        public void close() {
            fireEvent(new DialogCloseEvent());
        }
    }
}
