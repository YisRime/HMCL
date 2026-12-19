// SPDX-FileCopyrightText: Copyright (C) 2025 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.instances;

import com.jfoenix.controls.JFXButton;
import javafx.beans.property.BooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Skin;
import javafx.scene.control.SkinBase;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import org.jackhuang.hmcl.application.WorldApplication;
import org.jackhuang.hmcl.game.World;
import org.jackhuang.hmcl.game.WorldLockedException;

import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.*;
import org.jackhuang.hmcl.ui.construct.ImageContainer;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.ui.construct.TwoLineListItem;
import org.jackhuang.hmcl.util.Pair;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.ui.construct.TaskCancellationAction;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;

import static org.jackhuang.hmcl.util.StringUtils.parseColorEscapes;
import static org.jackhuang.hmcl.util.i18n.I18n.formatDateTime;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/**
 * @author Glavo
 */
public final class WorldBackupsPage extends ListPaneBase<WorldBackupsPage.BackupInfo> implements WorldManagePage.WorldRefreshable {
    private final World world;
    private final Path backupsDir;
    private final BooleanProperty readOnly;

    public WorldBackupsPage(WorldManagePage worldManagePage) {
        this.world = worldManagePage.getWorld();
        this.backupsDir = worldManagePage.getBackupsDir();
        this.readOnly = worldManagePage.readOnlyProperty();
        refresh();

        StackPane placeholderContainer = new StackPane();
        placeholderContainer.getStyleClass().add("notice-pane");
        var listView = getListView();
        listView.setPadding(Insets.EMPTY);
        Label placeholderLabel = new Label(i18n("world.backup.empty"));
        placeholderContainer.getChildren().add(placeholderLabel);
        listView.setPlaceholder(placeholderContainer);

        JFXButton createBackup = createToolbarButton(i18n("world.backup.create.new_one"), SVG.ARCHIVE, this::createBackup);
        createBackup.disableProperty().bind(readOnly);

        setToolbarButtons(Arrays.asList(
                createToolbarButton(i18n("button.refresh"), SVG.REFRESH, this::refresh),
                createBackup
        ));
    }

    @Override
    protected ItemCell<BackupInfo> createItemCell(ListView<BackupInfo> listView) {
        return ItemCell.forNode(listView);
    }

    public void refresh() {
        setLoading(true);
        Task.supplyAsync(() -> WorldApplication.listBackups(world, backupsDir).stream()
                .map(backup -> new BackupInfo(backup.file(), backup.world(), backup.time(), backup.count()))
                .toList()).whenCompleteAsync(FXExecutors.executor(), (result, exception) -> {
            this.setLoading(false);
            if (exception == null) {
                getItems().setAll(result);
            } else {
                LOG.warning("Failed to load backups", exception);
            }
        }).start();
    }

    void createBackup() {
        Controllers.taskDialog(WorldApplication.createBackupTask(world, backupsDir, false).setName(i18n("world.backup.processing")).thenApplyAsync(backup ->
                Pair.pair(backup.file(), new BackupInfo(backup.file(), backup.world(), backup.time(), backup.count()))
        ).whenCompleteAsync(FXExecutors.executor(), (result, exception) -> {
            if (exception == null) {
                WorldBackupsPage.this.getItems().add(result.getValue());
                WorldBackupsPage.this.getItems().sort(Comparator.naturalOrder());
                Controllers.dialog(i18n("world.backup.create.success", result.getKey()), null, MessageDialogPane.MessageType.INFO);
            } else if (exception instanceof WorldLockedException) {
                Controllers.dialog(i18n("world.locked.failed"), null, MessageDialogPane.MessageType.WARNING);
            } else {
                LOG.warning("Failed to create backup", exception);
                Controllers.dialog(i18n("world.backup.create.failed", StringUtils.getStackTrace(exception)), null, MessageDialogPane.MessageType.WARNING);
            }
        }), i18n("world.backup"), TaskCancellationAction.NO_CANCEL);
    }

    public final class BackupInfo extends Control implements Comparable<BackupInfo> {
        private final Path file;
        private final World backupWorld;
        private final LocalDateTime backupTime;
        private final int count;

        public BackupInfo(Path file, World backupWorld, LocalDateTime backupTime, int count) {
            this.file = file;
            this.backupWorld = backupWorld;
            this.backupTime = backupTime;
            this.count = count;
        }

        public World getBackupWorld() {
            return backupWorld;
        }

        public LocalDateTime getBackupTime() {
            return backupTime;
        }

        @Override
        protected Skin<?> createDefaultSkin() {
            return new BackupInfoSkin(this);
        }

        void onReveal() {
            FXUtils.showFileInExplorer(file);
        }

        void onDelete() {
            WorldBackupsPage.this.getItems().remove(this);
            Task.runAsync(() -> WorldApplication.deleteBackup(file)).start();
        }

        @Override
        public int compareTo(@NotNull WorldBackupsPage.BackupInfo that) {
            int c = this.backupTime.compareTo(that.backupTime);
            return c != 0 ? c : Integer.compare(this.count, that.count);
        }
    }

    private static final class BackupInfoSkin extends SkinBase<BackupInfo> {

        /// Displays backup details and attaches asynchronous world icon decoding.
        BackupInfoSkin(BackupInfo skinnable) {
            super(skinnable);

            World world = skinnable.getBackupWorld();

            skinnable.setPickOnBounds(false);
            BorderPane root = new BorderPane();
            root.setPickOnBounds(false);
            root.setPadding(new Insets(8));

            {
                StackPane left = new StackPane();
                root.setLeft(left);
                left.setPadding(new Insets(0, 8, 0, 0));

                var imageView = new ImageContainer(32);
                left.getChildren().add(imageView);
                WorldIcons.attach(world, imageView.imageProperty());
            }

            {
                TwoLineListItem item = new TwoLineListItem();
                root.setCenter(item);

                if (skinnable.getBackupWorld().getWorldName() != null)
                    item.setTitle(parseColorEscapes(skinnable.getBackupWorld().getWorldName()));
                item.setSubtitle(formatDateTime(skinnable.getBackupTime()) + (skinnable.count == 0 ? "" : " (" + skinnable.count + ")"));

                if (world.getGameVersion() != null)
                    item.addTag(I18n.getDisplayVersion(world.getGameVersion()));
            }

            {
                HBox right = new HBox(8);
                root.setRight(right);
                right.setAlignment(Pos.CENTER_RIGHT);

                JFXButton btnReveal = FXUtils.newToggleButton4(SVG.FOLDER_OPEN);
                right.getChildren().add(btnReveal);
                FXUtils.installFastTooltip(btnReveal, i18n("reveal.in_file_manager"));
                btnReveal.setOnAction(event -> skinnable.onReveal());

                JFXButton btnDelete = FXUtils.newToggleButton4(SVG.DELETE_FOREVER);
                right.getChildren().add(btnDelete);
                FXUtils.installFastTooltip(btnDelete, i18n("world.backup.delete"));
                btnDelete.setOnAction(event -> Controllers.confirm(i18n("button.remove.confirm"), i18n("button.remove"), skinnable::onDelete, null));
            }

            getChildren().setAll(root);
        }
    }
}
