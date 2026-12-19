// SPDX-FileCopyrightText: Copyright (C) 2024 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.main;

import com.jfoenix.controls.JFXButton;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.stage.FileChooser;
import org.jackhuang.hmcl.java.JavaInfo;
import org.jackhuang.hmcl.application.JavaApplication;
import org.jackhuang.hmcl.java.JavaRuntime;
import org.jackhuang.hmcl.application.SettingsApplication;

import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.*;
import org.jackhuang.hmcl.ui.binding.FXStateBinding;
import org.jackhuang.hmcl.ui.binding.JavaRuntimeBindings;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.ui.construct.Tag;
import org.jackhuang.hmcl.ui.construct.TwoLineListItem;
import org.jackhuang.hmcl.ui.wizard.SinglePageWizardProvider;
import org.jackhuang.hmcl.ui.FXThread;
import org.jackhuang.hmcl.ui.construct.TaskCancellationAction;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.platform.*;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/**
 * @author Glavo
 */
public final class JavaManagementPage extends ListPaneBase<JavaRuntime> {

    /// Strong owner of the weak JavaFX listener observing runtime snapshot replacements.
    @SuppressWarnings("FieldCanBeLocal")
    private final ChangeListener<JavaApplication.@Nullable Snapshot> listener;

    private final Runnable onInstallJava;

    /// UI-thread view of whether any disabled executable can be managed.
    private final FXStateBinding<Boolean> disabledJavaEmpty =
            new FXStateBinding<>(SettingsApplication.userSettings().disabledJavaState().map(Set::isEmpty));

    public JavaManagementPage() {
        var listView = getListView();
        listView.setPadding(Insets.EMPTY);
        this.listener = FXUtils.onWeakChangeAndOperate(JavaRuntimeBindings.snapshotProperty(),
                snapshot -> loadJava(snapshot == null ? null : snapshot.sorted()));

        if (SystemInfo.SYSTEM_PLATFORM.equals(NativePlatform.LINUX_LOONGARCH64_OW)) {
            onInstallJava = () -> FXUtils.openLink("https://www.loongnix.cn/zh/api/java/");
        } else {
            onInstallJava = JavaDownloadDialog.showDialogAction();
        }

        FXUtils.applyDragListener(this, it -> {
            String name = FileUtils.getName(it);
            return Files.isDirectory(it) || name.endsWith(".zip") || name.endsWith(".tar.gz") || name.equals(SystemInfo.CURRENT_OS.getJavaExecutable());
        }, files -> {
            for (Path file : files) {
                if (Files.isDirectory(file)) {
                    onAddJavaHome(file);
                } else {
                    String fileName = FileUtils.getName(file);

                    if (fileName.equals(SystemInfo.CURRENT_OS.getJavaExecutable())) {
                        onAddJavaBinary(file);
                    } else if (fileName.endsWith(".zip") || fileName.endsWith(".tar.gz")) {
                        onInstallArchive(file);
                    } else {
                        throw new AssertionError("Unreachable code");
                    }
                }
            }
        });

        ArrayList<Node> res = new ArrayList<>(4);

        JFXButton refreshButton = createToolbarButton(i18n("button.refresh"), SVG.REFRESH, () -> {
            if (isLoading()) return;

            setLoading(true);
            JavaApplication.getRefreshTask().whenCompleteAsync(FXExecutors.executor(), (ignored, failure) -> setLoading(false)).start();
        });
        refreshButton.disableProperty().bind(loadingProperty());
        res.add(refreshButton);

        if (onInstallJava != null) {
            res.add(createToolbarButton(i18n("java.download"), SVG.DOWNLOAD, onInstallJava));
        }
        JFXButton addJava = createToolbarButton(i18n("java.add"), SVG.ADD, this::onAddJava);
        addJava.setDisable(SettingsApplication.isUserSettingsReadOnly());
        res.add(addJava);

        JFXButton disableJava = createToolbarButton(i18n("java.disabled.management"), SVG.FORMAT_LIST_BULLETED, this::onShowRestoreJavaPage);
        if (SettingsApplication.isUserSettingsReadOnly()) {
            disableJava.setDisable(true);
        } else {
            disableJava.disableProperty().bind(disabledJavaEmpty);
        }
        res.add(disableJava);

        setToolbarButtons(res);
    }

    @Override
    protected ItemCell<JavaRuntime> createItemCell(ListView<JavaRuntime> listView) {
        return new JavaRuntimeCell(listView);
    }

    void onAddJava() {
        FileChooser chooser = new FileChooser();
        if (SystemInfo.CURRENT_OS == OperatingSystem.WINDOWS)
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Java", "java.exe"));
        chooser.setTitle(i18n("settings.game.java_directory.choose"));
        Path file = Controllers.showOpenDialog(chooser);
        if (file != null) {
            JavaApplication.getAddJavaTask(file).whenCompleteAsync(FXExecutors.executor(), (ignored, exception) -> {
                if (exception != null) {
                    LOG.warning("Failed to add java", exception);
                    Controllers.dialog(i18n("java.add.failed"), i18n("message.error"), MessageDialogPane.MessageType.ERROR);
                }
            }).start();
        }
    }

    void onShowRestoreJavaPage() {
        if (SettingsApplication.isUserSettingsReadOnly()) {
            return;
        }
        Controllers.navigateForward(new JavaRestorePage());
    }

    private void onAddJavaBinary(Path file) {
        JavaApplication.getAddJavaTask(file).whenCompleteAsync(FXExecutors.executor(), (ignored, exception) -> {
            if (exception != null) {
                LOG.warning("Failed to add java", exception);
                Controllers.dialog(i18n("java.add.failed"), i18n("message.error"), MessageDialogPane.MessageType.ERROR);
            }
        }).start();
    }

    private void onAddJavaHome(Path file) {
        JavaApplication.getAddJavaHomeTask(file).whenCompleteAsync(FXExecutors.executor(), (ignored, exception) -> {
            if (exception != null) {
                LOG.warning("Failed to add java", exception);
                Controllers.dialog(i18n("java.add.failed"), i18n("message.error"), MessageDialogPane.MessageType.ERROR);
            }
        }).start();
    }

    private void onInstallArchive(Path file) {
        Task.supplyAsync(() -> JavaApplication.inspectJavaArchive(file))
                .whenCompleteAsync(FXExecutors.executor(), (result, exception) -> {
            if (exception == null) {
                Controllers.getDecorator().startWizard(new SinglePageWizardProvider(controller ->
                        new JavaInstallPage(controller::onFinish, result.info(), null, null, result.rootName(), file)));
            } else {
                if (exception instanceof UnsupportedPlatformException) {
                    Controllers.dialog(i18n("java.install.failed.unsupported_platform"), null, MessageDialogPane.MessageType.WARNING);
                } else {
                    Controllers.dialog(i18n("java.install.failed.invalid"), null, MessageDialogPane.MessageType.WARNING);
                }
            }
        }).start();
    }

    /// Replaces displayed runtimes on FX, including refreshed metadata for an unchanged executable path.
    @FXThread
    private void loadJava(@Nullable Collection<JavaRuntime> javaRuntimes) {
        if (javaRuntimes == null) {
            this.setLoading(true);
            return;
        }

        // JavaRuntime equality is path-based. setAll can therefore retain a stale item when the
        // Java installation at an existing path has been upgraded.
        this.getItems().clear();
        this.getItems().addAll(javaRuntimes);

        if (javaRuntimes.isEmpty()) {
            this.setFailedReason(i18n("java.empty"));
        } else {
            this.setFailedReason(null);
        }

        this.setLoading(false);
    }

    private static final class JavaRuntimeCell extends ItemCell<JavaRuntime> {
        private final Label label = new Label();
        private final TwoLineListItem content;

        private SVG removeIcon;
        private final JFXButton removeButton;
        private final StackPane removeIconPane;
        private final Tooltip removeTooltip = new Tooltip();

        /// Creates a Java runtime cell with interactive tags and independent removal controls.
        JavaRuntimeCell(ListView<JavaRuntime> listView) {
            super(listView);
            label.setAlignment(Pos.CENTER);
            label.setMouseTransparent(true);
            FXUtils.setLimitWidth(label, 32);
            FXUtils.setLimitHeight(label, 32);

            label.setStyle("-fx-background-color: -monet-secondary-container; -fx-background-radius: 2; -fx-padding: 2; -fx-font-weight: normal; -fx-font-size: 16px;");

            this.content = new TwoLineListItem();
            content.setLeading(label);
            TwoLineListItem.setMargin(label, new Insets(0, 8, 0, 0));

            HBox right = new HBox();
            right.setAlignment(Pos.CENTER_RIGHT);
            {
                JFXButton revealButton = FXUtils.newToggleButton4(SVG.FOLDER_OPEN);
                revealButton.setOnAction(e -> {
                    @Nullable JavaRuntime java = getItem();
                    if (java != null)
                        onReveal(java);
                });
                FXUtils.installFastTooltip(revealButton, i18n("reveal.in_file_manager"));

                removeButton = new JFXButton();
                removeButton.getStyleClass().add("toggle-icon4");
                removeButton.setOnAction(e -> {
                    @Nullable JavaRuntime java = getItem();
                    if (java != null)
                        onRemove(java);
                });
                FXUtils.installFastTooltip(removeButton, removeTooltip);

                this.removeIconPane = new StackPane();
                removeIconPane.setAlignment(Pos.CENTER);
                FXUtils.setLimitWidth(removeIconPane, 24);
                FXUtils.setLimitHeight(removeIconPane, 24);
                removeButton.setGraphic(removeIconPane);

                right.getChildren().setAll(revealButton, removeButton);
            }
            right.setPickOnBounds(false);
            content.setTrailing(right);
            content.setPadding(new Insets(8));

            content.setPickOnBounds(false);

            setContent(content);
            getFeedbackContainer().setPressFeedbackEnabled(false);
        }

        /// Updates the version, architecture tag and removal action for the current runtime.
        @Override
        protected void updateListItem(@Nullable JavaRuntime item) {
            if (item != null) {
                int parsedVersion = item.getParsedVersion();
                label.setText(parsedVersion >= 0 ? String.valueOf(parsedVersion) : "?");

                @Nullable String vendor = JavaInfo.normalizeVendor(item.getVendor());

                content.setTitle((vendor != null ? vendor : i18n("message.unknown")) + " " + (item.isJDK() ? "JDK" : "JRE") + " " + item.getVersion());
                content.setSubtitle(item.getBinary().toString());

                content.getTags().setAll(new Tag(item.getArchitecture().getDisplayName()));

                SVG newRemoveIcon = item.isManaged() ? SVG.DELETE_FOREVER : SVG.DELETE;
                if (removeIcon != newRemoveIcon) {
                    removeIcon = newRemoveIcon;
                    removeIconPane.getChildren().setAll(removeIcon.createIcon(24));
                    removeTooltip.setText(item.isManaged() ? i18n("java.uninstall") : i18n("java.disable"));
                }
                removeButton.setDisable(!item.isManaged() && SettingsApplication.isUserSettingsReadOnly());
            }
        }

        private void onReveal(JavaRuntime java) {
            Path target;
            Path parent = java.getBinary().getParent();
            if (parent != null
                    && parent.getParent() != null
                    && parent.getFileName() != null
                    && parent.getFileName().toString().equals("bin")
                    && Files.exists(parent.getParent().resolve("release"))) {
                target = parent.getParent();
            } else {
                target = java.getBinary();
            }

            FXUtils.showFileInExplorer(target);
        }

        private void onRemove(JavaRuntime java) {
            if (java.isManaged()) {
                Controllers.confirm(
                        i18n("java.uninstall.confirm"),
                        i18n("message.warning"),
                        () -> Controllers.taskDialog(JavaApplication.getUninstallJavaTask(java), i18n("java.uninstall"), TaskCancellationAction.NORMAL),
                        null
                );
            } else {
                if (SettingsApplication.isUserSettingsReadOnly()) {
                    return;
                }
                Controllers.confirm(
                        i18n("java.disable.confirm"),
                        i18n("message.warning"),
                        () -> {
                            String path = java.getBinary().toString();
                            SettingsApplication.userSettings().removeUserJava(path);
                            SettingsApplication.userSettings().addDisabledJava(path);
                            try {
                                JavaApplication.removeJava(java);
                            } catch (InterruptedException ignored) {
                            }
                        },
                        null
                );
            }
        }
    }
}
