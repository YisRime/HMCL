// SPDX-FileCopyrightText: Copyright (C) 2023 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui;

import org.jackhuang.hmcl.application.LogApplication;
import org.jackhuang.hmcl.application.ManagedGameInstance;

import com.jfoenix.controls.JFXButton;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Stage;
import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.game.*;
import org.jackhuang.hmcl.launch.ProcessListener;

import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.ui.theme.Themes;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.ui.construct.SpinnerPane;
import org.jackhuang.hmcl.ui.construct.TwoLineListItem;
import org.jackhuang.hmcl.util.Log4jLevel;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.logging.Logger;
import org.jackhuang.hmcl.util.platform.*;

import java.util.*;

import static org.jackhuang.hmcl.util.DataSizeUnit.MEGABYTES;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

public class GameCrashWindow extends Stage {
    private final ManagedGameInstance gameInstance;
    private final String memory;
    private final String total_memory;
    private final String java;
    private final TextFlow reasonTextFlow = new TextFlow(new Text(i18n("game.crash.reason.unknown")));
    private final BooleanProperty loading = new SimpleBooleanProperty();
    private final TextFlow feedbackTextFlow = new TextFlow();

    private final ManagedProcess managedProcess;
    private final ProcessListener.ExitType exitType;
    private final LaunchOptions launchOptions;
    private final View view;
    private final StackPane stackPane;

    private final List<Log> logs;

    public GameCrashWindow(ManagedProcess managedProcess, ProcessListener.ExitType exitType, ManagedGameInstance gameInstance, LaunchOptions launchOptions, List<Log> logs) {
        Themes.applyNativeDarkMode(this);

        this.managedProcess = managedProcess;
        this.exitType = exitType;
        this.gameInstance = gameInstance;
        this.launchOptions = launchOptions;
        this.logs = logs;

        memory = Optional.ofNullable(launchOptions.getMaxMemory()).map(i -> i + " " + i18n("settings.memory.unit.mib")).orElse("-");

        total_memory = MEGABYTES.formatBytes(SystemInfo.getTotalMemorySize());

        this.java = launchOptions.getJava().getArchitecture() == SystemInfo.SYSTEM_ARCH
                ? launchOptions.getJava().getVersion()
                : launchOptions.getJava().getVersion() + " (" + launchOptions.getJava().getArchitecture().getDisplayName() + ")";

        this.view = new View();

        this.stackPane = new StackPane(view);
        this.feedbackTextFlow.getChildren().addAll(FXUtils.parseSegment(i18n("game.crash.feedback"), Controllers::onHyperlinkAction));

        setScene(new Scene(stackPane, 800, 480));
        StyleSheets.init(getScene());
        setTitle(i18n("game.crash.title"));
        FXUtils.setIcon(this);

        FXUtils.addMacOSCloseWindowHandler(this, null);

        analyzeCrashReport();
    }

    private void analyzeCrashReport() {
        loading.set(true);
        LogApplication.analyzeGameCrash(gameInstance, logs).whenCompleteAsync((analysis, exception) -> {
            loading.set(false);

            if (exception != null) {
                LOG.warning("Failed to analyze crash report", exception);
                reasonTextFlow.getChildren().setAll(FXUtils.parseSegment(i18n("game.crash.reason.unknown"), Controllers::onHyperlinkAction));
            } else {
                List<LogApplication.CrashReason> reasons = analysis.reasons();
                Set<String> keywords = analysis.keywords();

                List<Node> segments = new ArrayList<>(FXUtils.parseSegment(i18n("game.crash.feedback"), Controllers::onHyperlinkAction));

                LOG.info("Number of reasons: " + reasons.size());
                if (reasons.size() > 1) {
                    segments.add(new Text("\n"));
                    segments.addAll(FXUtils.parseSegment(i18n("game.crash.reason.multiple"), Controllers::onHyperlinkAction));
                } else {
                    segments.add(new Text("\n\n"));
                }

                for (LogApplication.CrashReason reason : reasons) {
                    String message = i18n(reason.messageKey(), reason.arguments().toArray());
                    LOG.info("Crash cause: " + reason.ruleName() + ": " + message);
                    segments.addAll(FXUtils.parseSegment(message, Controllers::onHyperlinkAction));
                    segments.add(new Text("\n\n"));
                }
                if (reasons.isEmpty()) {
                    if (!keywords.isEmpty()) {
                        reasonTextFlow.getChildren().setAll(new Text(i18n("game.crash.reason.stacktrace", String.join(", ", keywords))));
                        LOG.info("Crash reason unknown, but some log keywords have been found: " + String.join(", ", keywords));
                    } else {
                        reasonTextFlow.getChildren().setAll(FXUtils.parseSegment(i18n("game.crash.reason.unknown"), Controllers::onHyperlinkAction));
                        LOG.info("Crash reason unknown");
                    }
                } else {
                    feedbackTextFlow.setVisible(false);
                    reasonTextFlow.getChildren().setAll(segments);
                }
            }
        });
    }

    private void showLogWindow() {
        LogWindow logWindow = new LogWindow(managedProcess);

        logWindow.logLine(new Log(Logger.filterForbiddenToken("Command: " + new CommandBuilder().addAll(managedProcess.getCommands())), Log4jLevel.INFO));
        if (managedProcess.getClasspath() != null)
            logWindow.logLine(new Log("ClassPath: " + managedProcess.getClasspath(), Log4jLevel.INFO));
        logWindow.logLines(logs);
        logWindow.show();
    }

    private final class View extends VBox {

        View() {
            this.getStyleClass().add("game-crash-window");

            HBox titlePane = new HBox();
            {
                Label title = new Label();
                HBox.setHgrow(title, Priority.ALWAYS);

                switch (exitType) {
                    case JVM_ERROR:
                        title.setText(i18n("launch.failed.cannot_create_jvm"));
                        break;
                    case APPLICATION_ERROR:
                        title.setText(i18n("launch.failed.exited_abnormally"));
                        break;
                    case SIGKILL:
                        title.setText(i18n("launch.failed.sigkill"));
                        break;
                }

                titlePane.setAlignment(Pos.CENTER);
                titlePane.getStyleClass().addAll("jfx-tool-bar-second", "depth-1", "padding-8");
                titlePane.getChildren().setAll(title);
            }

            HBox infoPane = new HBox(8);
            {
                infoPane.setPadding(new Insets(8));
                infoPane.setAlignment(Pos.CENTER_LEFT);

                TwoLineListItem launcher = new TwoLineListItem();
                launcher.getStyleClass().setAll("two-line-item-second-large");
                launcher.setTitle(i18n("launcher"));
                launcher.setSubtitle(Metadata.VERSION);

                TwoLineListItem instance = new TwoLineListItem();
                instance.getStyleClass().setAll("two-line-item-second-large");
                instance.setTitle(i18n("game.version"));
                instance.setSubtitle(GameCrashWindow.this.gameInstance.getId().toString());

                TwoLineListItem total_memory = new TwoLineListItem();
                total_memory.getStyleClass().setAll("two-line-item-second-large");
                total_memory.setTitle(i18n("settings.physical_memory"));
                total_memory.setSubtitle(GameCrashWindow.this.total_memory);

                TwoLineListItem memory = new TwoLineListItem();
                memory.getStyleClass().setAll("two-line-item-second-large");
                memory.setTitle(i18n("settings.memory"));
                memory.setSubtitle(GameCrashWindow.this.memory);

                TwoLineListItem java = new TwoLineListItem();
                java.getStyleClass().setAll("two-line-item-second-large");
                java.setTitle("Java");
                java.setSubtitle(GameCrashWindow.this.java);

                TwoLineListItem os = new TwoLineListItem();
                os.getStyleClass().setAll("two-line-item-second-large");
                os.setTitle(i18n("system.operating_system"));
                os.setSubtitle(SystemInfo.getOperatingSystemName());

                TwoLineListItem arch = new TwoLineListItem();
                arch.getStyleClass().setAll("two-line-item-second-large");
                arch.setTitle(i18n("system.architecture"));
                arch.setSubtitle(SystemInfo.SYSTEM_ARCH.getDisplayName());

                infoPane.getChildren().setAll(launcher, instance, total_memory, memory, java, os, arch);
            }

            HBox moddedPane = new HBox(8);
            {
                moddedPane.setPadding(new Insets(8));
                moddedPane.setAlignment(Pos.CENTER_LEFT);

                for (GameComponentAnalyzer.Mark mark : gameInstance.getAnalyzer()) {
                    if (mark.version() != null) {
                        TwoLineListItem item = new TwoLineListItem();
                        item.getStyleClass().setAll("two-line-item-second-large");
                        item.setTitle(i18n("install.installer." + mark.componentType().getPatchId()));
                        item.setSubtitle(mark.version());
                        moddedPane.getChildren().add(item);
                    }
                }
            }

            VBox gameDirPane = new VBox(8);
            {
                TwoLineListItem gameDir = new TwoLineListItem();
                gameDir.getStyleClass().setAll("two-line-item-second-large");
                gameDir.setTitle(i18n("game.directory"));
                gameDir.setSubtitle(launchOptions.getGameDir().toAbsolutePath().toString());
                FXUtils.installFastTooltip(gameDir, i18n("game.directory"));

                TwoLineListItem javaDir = new TwoLineListItem();
                javaDir.getStyleClass().setAll("two-line-item-second-large");
                javaDir.setTitle(i18n("settings.game.java_directory"));
                javaDir.setSubtitle(launchOptions.getJava().getBinary().toAbsolutePath().toString());
                FXUtils.installFastTooltip(javaDir, i18n("settings.game.java_directory"));

                Label reasonTitle = new Label(i18n("game.crash.reason"));
                reasonTitle.getStyleClass().add("two-line-item-second-large-title");

                ScrollPane reasonPane = new ScrollPane(reasonTextFlow);
                reasonTextFlow.getStyleClass().add("crash-reason-text-flow");
                reasonPane.setFitToWidth(true);
                reasonPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
                reasonPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

                feedbackTextFlow.getStyleClass().add("crash-reason-text-flow");

                gameDirPane.setPadding(new Insets(8));
                VBox.setVgrow(gameDirPane, Priority.ALWAYS);
                FXUtils.onChangeAndOperate(feedbackTextFlow.visibleProperty(), visible -> {
                    if (visible) {
                        gameDirPane.getChildren().setAll(gameDir, javaDir, new VBox(reasonTitle, reasonPane, feedbackTextFlow));
                    } else {
                        gameDirPane.getChildren().setAll(gameDir, javaDir, new VBox(reasonTitle, reasonPane));
                    }
                });
            }

            HBox toolBar = new HBox();
            VBox.setMargin(toolBar, new Insets(0, 0, 4, 0));
            {
                SpinnerPane exportButtonPane = new SpinnerPane();
                exportButtonPane.getStyleClass().add("small-spinner-pane");

                JFXButton exportButton = FXUtils.newRaisedButton(i18n("logwindow.export_game_crash_logs"));
                exportButtonPane.setContent(exportButton);
                exportButton.setOnAction(e -> {
                    exportButtonPane.showSpinner();
                    LogApplication.exportGameCrashInfo(managedProcess, gameInstance, launchOptions, logs).whenCompleteAsync((result, exception) -> {
                        exportButtonPane.hideSpinner();

                        if (exception == null) {
                            FXUtils.showFileInExplorer(result);
                            var dialog = new MessageDialogPane.Builder(
                                    i18n("settings.launcher.launcher_log.export.success", result),
                                    i18n("message.success"),
                                    MessageDialogPane.MessageType.SUCCESS
                            ).ok(null).build();
                            DialogUtils.show(stackPane, dialog);
                        } else {
                            LOG.warning("Failed to export game crash info", exception);
                            var dialog = new MessageDialogPane.Builder(
                                    i18n("settings.launcher.launcher_log.export.failed") + "\n" + StringUtils.getStackTrace(exception),
                                    i18n("message.error"),
                                    MessageDialogPane.MessageType.ERROR
                            ).ok(null).build();
                            DialogUtils.show(stackPane, dialog);
                        }
                    }, FXExecutors.executor());
                });

                JFXButton logButton = FXUtils.newRaisedButton(i18n("logwindow.title"));
                logButton.setOnAction(e -> showLogWindow());

                JFXButton helpButton = FXUtils.newRaisedButton(i18n("help"));
                helpButton.setOnAction(e -> FXUtils.openLink(Metadata.CONTACT_URL));
                FXUtils.installFastTooltip(helpButton, i18n("logwindow.help"));

                toolBar.setPadding(new Insets(8));
                toolBar.setSpacing(8);
                toolBar.getStyleClass().add("jfx-tool-bar");
                toolBar.getChildren().setAll(exportButtonPane, logButton, helpButton);
            }

            getChildren().setAll(titlePane, infoPane, moddedPane, gameDirPane, toolBar);
        }

    }
}
