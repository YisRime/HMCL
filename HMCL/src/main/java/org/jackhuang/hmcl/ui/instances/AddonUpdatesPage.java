// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.instances;

import com.jfoenix.controls.JFXButton;
import com.jfoenix.controls.JFXCheckBox;
import com.jfoenix.controls.JFXDialogLayout;
import com.jfoenix.controls.JFXListView;

import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.jackhuang.hmcl.addon.update.AddonUpdate;
import org.jackhuang.hmcl.addon.RemoteAddon;
import org.jackhuang.hmcl.addon.mod.ModLoaderType;
import org.jackhuang.hmcl.ui.image.ImageLoaders;
import org.jackhuang.hmcl.application.AddonApplication;
import org.jackhuang.hmcl.application.DownloadApplication;
import org.jackhuang.hmcl.setting.GameInstanceIconType;
import org.jackhuang.hmcl.addon.update.AddonUpdates;
import org.jackhuang.hmcl.download.DownloadSource;

import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.ScrollUtils;
import org.jackhuang.hmcl.ui.construct.*;
import org.jackhuang.hmcl.ui.decorator.DecoratorPage;
import org.jackhuang.hmcl.util.Lazy;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.ui.construct.TaskCancellationAction;
import org.jackhuang.hmcl.ui.binding.ItemPropertyAsyncCache;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import org.jackhuang.hmcl.ui.binding.FXSubscription;

import java.nio.file.Path;
import java.util.*;

import static org.jackhuang.hmcl.ui.FXUtils.onEscPressed;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

public class AddonUpdatesPage extends BorderPane implements DecoratorPage {
    private final ReadOnlyObjectWrapper<State> state = new ReadOnlyObjectWrapper<>(DecoratorPage.State.fromTitle(i18n("addon.check_update")));

    private final DownloadSource downloadProvider;
    private final Path localAddonDirectory;
    private final ObservableList<AddonUpdateObject> objects;

    private final JFXListView<AddonUpdateObject> listView;

    public AddonUpdatesPage(DownloadSource downloadProvider, Path localAddonDirectory, AddonUpdates updates) {
        this.downloadProvider = downloadProvider;
        this.localAddonDirectory = localAddonDirectory;

        getStyleClass().add("gray-background");

        var common = new Lazy<>(() -> updates.commonUpdates().stream().map(AddonUpdateObject::new).toList());
        var release = new Lazy<>(() -> updates.releaseUpdates().stream().map(AddonUpdateObject::new).toList());

        objects = FXCollections.observableArrayList();

        {
            StackPane centerWrapper = new StackPane();
            centerWrapper.setStyle("-fx-padding: 10;");

            ComponentList centrePane = new ComponentList();
            centrePane.getStyleClass().add("no-padding");

            StackPane placeholderContainer = new StackPane();
            placeholderContainer.getStyleClass().add("notice-pane");
            Label placeholderLabel = new Label(i18n("addon.check_update.only_preview"));
            placeholderContainer.getChildren().add(placeholderLabel);

            listView = new JFXListView<>();
            listView.setItems(objects);
            listView.getStyleClass().add("jfx-list-view-float");
            listView.getStyleClass().add("no-horizontal-scrollbar");
            listView.setPlaceholder(placeholderContainer);

            setMargin(listView, new Insets(0, 10, 0, 10));
            VBox.setVgrow(listView, Priority.ALWAYS);

            listView.setCellFactory(AddonUpdateListCell::new);

            ComponentList.setVgrow(listView, Priority.ALWAYS);

            centrePane.getContent().setAll(listView);

            centerWrapper.getChildren().setAll(centrePane);

            setCenter(centerWrapper);
        }

        {
            HBox actions = new HBox(8);
            actions.setPadding(new Insets(8));
            actions.setAlignment(Pos.CENTER_RIGHT);

            JFXCheckBox allEnabledBox = new JFXCheckBox();
            allEnabledBox.setText(i18n("button.select_all"));
            FXUtils.bindAllEnabled(allEnabledBox.selectedProperty(), objects.stream().map(o -> o.enabled).toArray(BooleanProperty[]::new));

            JFXCheckBox showPreviewCheck = new JFXCheckBox(i18n("addon.check_update.preview"));
            {
                List<FXSubscription> subscriptions = new ArrayList<>();
                FXUtils.onChangeAndOperate(showPreviewCheck.selectedProperty(), preview -> {
                    if (preview) objects.setAll(common.get());
                    else objects.setAll(release.get());
                    subscriptions.forEach(FXSubscription::unsubscribe);
                    subscriptions.clear();
                    subscriptions.addAll(FXUtils.bindAllEnabled(allEnabledBox.selectedProperty(), objects.stream().map(AddonUpdateObject::enabledProperty).toArray(BooleanProperty[]::new)));
                });
            }

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            JFXButton exportListButton = FXUtils.newRaisedButton(i18n("button.export"));
            exportListButton.setOnAction(e -> exportList());

            JFXButton nextButton = FXUtils.newRaisedButton(i18n("addon.check_update.confirm"));
            nextButton.setOnAction(e -> updateFiles());

            JFXButton cancelButton = FXUtils.newRaisedButton(i18n("button.cancel"));
            cancelButton.setOnAction(e -> fireEvent(new PageCloseEvent()));
            onEscPressed(this, cancelButton::fire);
            onEscPressed(listView, cancelButton::fire);

            actions.getChildren().setAll(allEnabledBox, showPreviewCheck, spacer, exportListButton, nextButton, cancelButton);

            setBottom(actions);
        }
    }

    private void updateFiles() {
        Task<AddonApplication.AddonUpdateResult> task = AddonApplication.updateAddons(
                downloadProvider,
                localAddonDirectory,
                objects.stream()
                        .filter(AddonUpdateObject::isEnabled)
                        .map(AddonUpdateObject::getData)
                        .toList()
        );
        Controllers.taskDialog(
                task.whenCompleteAsync(FXExecutors.executor(), (result, exception) -> {
                    fireEvent(new PageCloseEvent());
                    List<String> failedAddons = result != null ? result.failedAddonFileNames() : List.of();
                    if (!failedAddons.isEmpty()) {
                        Controllers.dialog(i18n("addon.check_update.failed_download") + "\n" +
                                        String.join("\n", failedAddons),
                                i18n("install.failed"),
                                MessageDialogPane.MessageType.ERROR);
                    }

                    if (exception == null) {
                        Controllers.dialog(i18n("install.success"));
                    }
                }),
                i18n("addon.check_update"),
                TaskCancellationAction.NORMAL);
    }

    private void exportList() {
        List<AddonApplication.UpdateListRow> rows = objects.stream()
                .map(item -> new AddonApplication.UpdateListRow(
                        item.getFileName(), item.getCurrentVersion(), item.getTargetVersion(), item.getSource()))
                .toList();

        Controllers.taskDialog(Task.supplyAsync(() -> AddonApplication.exportUpdateList(rows))
                .whenCompleteAsync(FXExecutors.executor(), (path, exception) -> {
                    if (exception == null) {
                        FXUtils.showFileInExplorer(path);
                        Controllers.dialog(path.toString(), i18n("message.success"));
                    } else {
                        Controllers.dialog("", i18n("message.error"), MessageDialogPane.MessageType.ERROR);
                    }
                }), i18n("button.export"), TaskCancellationAction.NORMAL);
    }

    @Override
    public ReadOnlyObjectWrapper<State> stateProperty() {
        return state;
    }

    private static final class AddonUpdateObject {
        final AddonUpdate data;
        final String targetVersionType;
        final String source;
        String changelog = null;

        final BooleanProperty enabled = new SimpleBooleanProperty();

        final ItemPropertyAsyncCache<Image, AddonUpdateObject> iconCache;

        public AddonUpdateObject(AddonUpdate data) {
            this.data = data;

            this.targetVersionType = switch (data.targetVersion().versionType()) {
                case Release -> i18n("addon.channel.release");
                case Beta -> i18n("addon.channel.beta");
                case Alpha -> i18n("addon.channel.alpha");
            };
            this.source = switch (data.currentVersion().source()) {
                case CURSEFORGE -> i18n("addon.curseforge");
                case MODRINTH -> i18n("addon.modrinth");
            };

            this.enabled.set(!AddonApplication.isUpdateDisabled(data));

            this.iconCache = new ItemPropertyAsyncCache.Soft<>(this, this::loadIcon, this::getDefaultIcon);
        }

        public AddonUpdate getData() {
            return data;
        }

        public boolean isEnabled() {
            return enabled.get();
        }

        public BooleanProperty enabledProperty() {
            return enabled;
        }

        public String getFileName() {
            return AddonApplication.getUpdateFileName(data);
        }

        public String getCurrentVersion() {
            return data.currentVersion().version();
        }

        public String getTargetVersion() {
            return data.targetVersion().version();
        }

        public String getTargetVersionType() {
            return targetVersionType;
        }

        public String getSource() {
            return source;
        }

        private @Nullable Image getDefaultIcon() {
            @Nullable ModLoaderType loaderType = AddonApplication.getUpdateModLoaderType(data);
            return loaderType != null ? InstanceIcons.bundled(GameInstanceIconType.getIconType(loaderType)) : null;
        }

        /// Loads the addon icon, falling back to the mod loader icon or null for other addons.
        private @Nullable Image loadIcon() {
            @Nullable Image image = AddonApplication.loadUpdateIcon(data, ImageLoaders.DEFAULT);
            return FXUtils.isValidIcon(image) ? image : this.getDefaultIcon();
        }
    }

    private static class AddonUpdateListCell extends ListCell<AddonUpdateObject> {
        private final StackPane pane = new StackPane();
        private final RipplerContainer ripplerContainer;

        private final JFXCheckBox enabledBox = new JFXCheckBox();
        private final ImageContainer imageContainer = new ImageContainer(40);
        private final TwoLineListItem content = new TwoLineListItem();
        private final JFXButton changelogButton = FXUtils.newToggleButton4(SVG.INFO);

        AddonUpdateListCell(ListView<AddonUpdatesPage.AddonUpdateObject> listView) {
            HBox hbox = new HBox(16);
            HBox.setHgrow(content, Priority.ALWAYS);
            hbox.setAlignment(Pos.CENTER);

            hbox.getChildren().setAll(enabledBox, imageContainer, content, changelogButton);

            pane.getStyleClass().add("md-list-cell");
            StackPane.setMargin(hbox, new Insets(10, 16, 10, 16));

            ripplerContainer = new RipplerContainer(hbox);
            pane.getChildren().setAll(ripplerContainer);

            enabledBox.setMouseTransparent(false);
            imageContainer.setMouseTransparent(true);

            FXUtils.installFastTooltip(changelogButton, i18n("addon.changelog"));
            changelogButton.setOnAction(event -> {
                AddonUpdateObject item = getItem();
                if (item != null) {
                    Controllers.dialog(new AddonChangelog(item));
                }
            });

            ripplerContainer.setOnAction(event -> {
                AddonUpdateObject item = getItem();
                if (item != null) {
                    item.enabled.set(!item.isEnabled());
                }
            });

            FXUtils.limitCellWidth(listView, this);
        }

        /// Updates addon version information and replaces tags together, reusing their labels.
        @Override
        public void updateItem(@Nullable AddonUpdateObject item, boolean empty) {
            @Nullable AddonUpdateObject oldItem = getItem();
            boolean oldEmpty = isEmpty();

            super.updateItem(item, empty);

            if (oldItem == item && oldEmpty == empty) {
                return;
            }

            ripplerContainer.resetFeedback();

            if (oldItem != null) {
                enabledBox.selectedProperty().unbindBidirectional(oldItem.enabledProperty());
            }

            if (empty || item == null) {
                setGraphic(null);
                return;
            }

            enabledBox.selectedProperty().bindBidirectional(item.enabledProperty());

            item.iconCache.attachValue(imageContainer.imageProperty(), new WeakReference<>(this.itemProperty()));

            var tags = new ArrayList<Tag>(3);
            @Nullable String modId = AddonApplication.getUpdateModId(item.data);
            if (modId != null)
                tags.add(new Tag(modId));
            tags.add(new Tag(item.getSource()));
            tags.add(new Tag(item.getTargetVersionType()));
            content.getTags().setAll(tags);

            content.setTitle(AddonApplication.getUpdateDisplayName(item.data));
            content.setSubtitle(item.getCurrentVersion() + " → " + item.getTargetVersion());

            setGraphic(pane);
        }
    }

    /// Displays the target add-on version's changelog in a scrollable dialog.
    private static final class AddonChangelog extends JFXDialogLayout {

        /// Creates a changelog dialog with a preferred height that follows the window height.
        public AddonChangelog(AddonUpdateObject object) {
            prefHeightProperty().bind(Controllers.getDecorator().contentHeightProperty().multiply(0.7));

            RemoteAddon.Version targetVersion = object.data.targetVersion();

            this.setHeading(new HBox(new Label(i18n("addon.changelog") + " - " + targetVersion.name())));

            VBox box = new VBox(8);
            box.setPadding(new Insets(8));

            SpinnerPane spinnerPane = new SpinnerPane();
            ScrollPane scrollPane = new ScrollPane();
            scrollPane.setFitToWidth(true);
            scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            FXUtils.setOverflowHidden(scrollPane, 8);

            loadChangelog(object, spinnerPane, scrollPane);
            spinnerPane.setOnFailedAction(e -> loadChangelog(object, spinnerPane, scrollPane));

            spinnerPane.setContent(scrollPane);
            box.getChildren().add(spinnerPane);
            VBox.setVgrow(spinnerPane, Priority.SOMETIMES);

            this.setBody(box);

            JFXHyperlink versionPageBtn = new JFXHyperlink(i18n("mods.url"));
            versionPageBtn.setDisable(true);
            loadVersionPageUrl(object, versionPageBtn);

            JFXButton closeButton = new JFXButton(i18n("button.ok"));
            closeButton.getStyleClass().add("dialog-accept");
            closeButton.setOnAction(e -> fireEvent(new DialogCloseEvent()));

            setActions(versionPageBtn, closeButton);

            onEscPressed(this, closeButton::fire);
        }

        private void loadChangelog(AddonUpdateObject object, SpinnerPane spinnerPane, ScrollPane scrollPane) {
            spinnerPane.setLoading(true);
            Task<String> task = object.changelog != null
                    ? Task.supplyAsync(() -> object.changelog)
                    : AddonApplication.loadChangelog(DownloadApplication.getDownloadSource(), object.data.targetVersion());
            task.whenCompleteAsync(FXExecutors.executor(), (result, exception) -> {
                if (exception == null) {
                    object.changelog = StringUtils.isNotBlank(result) ? result : i18n("addon.changelog.empty");
                    scrollPane.setContent(FXUtils.renderAddonChangelog(object.changelog, AddonApplication.getBaseUrl(object.data.targetVersion().source())));
                    ScrollUtils.installSmoothScrolling(scrollPane);
                    spinnerPane.setFailedReason(null);
                } else {
                    spinnerPane.setFailedReason(i18n("download.failed.refresh"));
                }
                spinnerPane.setLoading(false);
            }).start();
        }

        private void loadVersionPageUrl(AddonUpdateObject object, JFXHyperlink button) {
            AddonApplication.loadVersionPageUrl(object.data.targetVersion())
                    .whenCompleteAsync(FXExecutors.executor(), (result, exception) -> {
                if (exception == null && StringUtils.isNotBlank(result)) {
                    button.setExternalLink(result);
                    button.setDisable(false);
                } else {
                    LOG.warning("Failed to load addon version page url", exception);
                }
            }).start();
        }
    }
}
