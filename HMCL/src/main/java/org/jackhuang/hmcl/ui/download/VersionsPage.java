// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.download;

import com.jfoenix.controls.*;
import javafx.beans.InvalidationListener;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;
import org.jackhuang.hmcl.application.DownloadApplication;
import org.jackhuang.hmcl.application.DownloadApplication.DownloadVersion;
import org.jackhuang.hmcl.download.DownloadSource;
import org.jackhuang.hmcl.game.GameComponentType;
import org.jackhuang.hmcl.setting.GameInstanceIconType;
import org.jackhuang.hmcl.ui.instances.InstanceIcons;

import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.animation.ContainerAnimations;
import org.jackhuang.hmcl.ui.animation.TransitionPane;
import org.jackhuang.hmcl.ui.construct.*;
import org.jackhuang.hmcl.ui.wizard.Navigation;
import org.jackhuang.hmcl.ui.wizard.Refreshable;
import org.jackhuang.hmcl.ui.wizard.WizardPage;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.jackhuang.hmcl.ui.FXUtils.*;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

public final class VersionsPage extends Control implements WizardPage, Refreshable {
    private final @Nullable GameVersionNumber gameVersion;
    private final GameComponentType componentType;
    private final String title;
    private final Navigation navigation;
    private final DownloadSource downloadProvider;
    private final Runnable callback;

    private final ObservableList<DownloadVersion> versions = FXCollections.observableArrayList();
    private final ObjectProperty<Status> status = new SimpleObjectProperty<>(Status.LOADING);

    public VersionsPage(Navigation navigation,
                        String title, GameVersionNumber gameVersion,
                        DownloadSource downloadProvider,
                        GameComponentType componentType,
                        Runnable callback) {
        this.title = title;
        this.gameVersion = componentType == GameComponentType.GAME ? null : gameVersion;
        this.componentType = componentType;
        this.navigation = navigation;
        this.downloadProvider = downloadProvider;
        this.callback = callback;

        load(false);
    }

    @Override
    protected Skin<?> createDefaultSkin() {
        return new VersionsPageSkin(this);
    }

    @Override
    public void refresh() {
        load(true);
    }

    private void load(boolean refresh) {
        status.set(Status.LOADING);
        Task<?> task = DownloadApplication.getVersionsAsync(downloadProvider, componentType, gameVersion, refresh)
                .whenCompleteAsync(FXExecutors.executor(), (items, exception) -> {
                    if (exception == null) {
                        versions.setAll(items);
                        status.set(Status.SUCCESS);
                    } else {
                        LOG.warning("Failed to fetch versions list", exception);
                        status.set(Status.FAILED);
                    }
                });
        task.start();
    }

    @Override
    public String getTitle() {
        return title;
    }

    private void onRefresh() {
        refresh();
    }

    private void onBack() {
        navigation.onPrev(true);
    }

    private enum Status {
        LOADING,
        FAILED,
        SUCCESS,
    }

    private enum VersionTypeFilter {
        ALL,
        RELEASE,
        SNAPSHOTS,
        APRIL_FOOLS,
        OLD
    }

    private static class RemoteVersionListCell extends ListCell<DownloadVersion> {
        private final VersionsPage control;

        private final TwoLineListItem twoLineListItem = new TwoLineListItem();
        private final ImageView imageView = new ImageView();
        private final RipplerContainer ripplerContainer;

        /// Creates a version row constrained to its list viewport; null creates a sizing-only row.
        RemoteVersionListCell(VersionsPage control, @Nullable ListView<DownloadVersion> listView) {
            this.control = control;

            if (listView != null)
                FXUtils.limitCellWidth(listView, this);

            imageView.setMouseTransparent(true);

            TwoLineListItem.setMargin(imageView, new Insets(0, 16, 0, 0));
            twoLineListItem.setLeading(imageView);

            HBox actions = new HBox(8);
            actions.setAlignment(Pos.CENTER);
            actions.setPickOnBounds(false);
            {
                if (control.componentType == GameComponentType.GAME) {
                    JFXButton wikiButton = newToggleButton4(SVG.GLOBE_BOOK);
                    wikiButton.setOnAction(event -> onOpenWiki());
                    FXUtils.installFastTooltip(wikiButton, i18n("wiki.tooltip"));
                    actions.getChildren().add(wikiButton);
                }

                JFXButton actionButton = newToggleButton4(SVG.ARROW_FORWARD);
                actionButton.setOnAction(e -> onAction());
                actions.getChildren().add(actionButton);
            }

            TwoLineListItem.setMargin(actions, new Insets(0, 0, 0, 16));
            twoLineListItem.setTrailing(actions);
            twoLineListItem.getStyleClass().add("md-list-cell");
            twoLineListItem.setPadding(new Insets(10, 16, 10, 16));
            ripplerContainer = new RipplerContainer(twoLineListItem);

            ripplerContainer.setOnAction(event -> this.onAction());
        }

        private void onAction() {
            DownloadVersion item = getItem();
            if (item == null)
                return;

            control.navigation.getSettings().put(control.componentType.getPatchId(), item);
            control.callback.run();
        }

        private void onOpenWiki() {
            DownloadVersion item = getItem();
            if (item == null)
                return;

            @Nullable String wikiUrl = DownloadApplication.getWikiUrl(item);
            if (wikiUrl != null)
                FXUtils.openLink(wikiUrl);
        }

        /// Updates the shared row for a remote version or clears the graphic for an empty cell.
        @Override
        public void updateItem(@Nullable DownloadVersion remoteVersion, boolean empty) {
            @Nullable DownloadVersion oldRemoteVersion = getItem();
            boolean oldEmpty = isEmpty();

            super.updateItem(remoteVersion, empty);

            if (oldRemoteVersion == remoteVersion && oldEmpty == empty) return;

            ripplerContainer.resetFeedback();

            if (empty || remoteVersion == null) {
                setGraphic(null);
                return;
            }
            setGraphic(ripplerContainer);

            twoLineListItem.setTitle(DownloadApplication.getDisplayVersion(remoteVersion));
            if (remoteVersion.releaseDate() != null) {
                twoLineListItem.setSubtitle(I18n.formatDateTime(remoteVersion.releaseDate()));
            } else {
                twoLineListItem.setSubtitle(null);
            }

            var tags = new ArrayList<Tag>(2);

            if (remoteVersion.isGame()) {
                DownloadApplication.Type versionType = remoteVersion.versionType();
                GameVersionNumber gameVersion = remoteVersion.gameVersion();

                switch (versionType) {
                    case RELEASE -> {
                        tags.add(new Tag(i18n("instance.game.release")));
                        imageView.setImage(InstanceIcons.bundled(GameInstanceIconType.GRASS));
                    }
                    case SNAPSHOT, PENDING, UNOBFUSCATED -> {
                        if (remoteVersion.isAprilFools()) {
                            tags.add(new Tag(i18n("instance.game.april_fools")));
                            imageView.setImage(InstanceIcons.bundled(GameInstanceIconType.APRIL_FOOLS));
                        } else {
                            tags.add(new Tag(i18n("instance.game.snapshot")));
                            imageView.setImage(InstanceIcons.bundled(GameInstanceIconType.COMMAND));
                        }
                    }
                    default -> {
                        tags.add(new Tag(i18n("instance.game.old")));
                        imageView.setImage(InstanceIcons.bundled(GameInstanceIconType.CRAFT_TABLE));
                    }
                }

                switch (DownloadApplication.checkSupportedStatus(gameVersion)) {
                    case UNTESTED -> tags.add(Tag.warning(i18n("instance.game.support_status.untested")));
                    case UNSUPPORTED -> tags.add(Tag.warning(i18n("instance.game.support_status.unsupported")));
                }
            } else {
                GameInstanceIconType iconType = switch (remoteVersion.kind()) {
                    case LITELOADER -> GameInstanceIconType.CHICKEN;
                    case OPTIFINE -> GameInstanceIconType.OPTIFINE;
                    case FORGE -> GameInstanceIconType.FORGE;
                    case CLEANROOM -> GameInstanceIconType.CLEANROOM;
                    case NEOFORGE -> GameInstanceIconType.NEO_FORGE;
                    case LEGACY_FABRIC -> GameInstanceIconType.LEGACY_FABRIC;
                    case FABRIC -> GameInstanceIconType.FABRIC;
                    case QUILT -> GameInstanceIconType.QUILT;
                    default -> GameInstanceIconType.COMMAND;
                };

                imageView.setImage(InstanceIcons.bundled(iconType));
                String displayGameVersion = I18n.getDisplayVersion(remoteVersion.gameVersion());

                if (twoLineListItem.getSubtitle() == null)
                    twoLineListItem.setSubtitle(displayGameVersion);
                else
                    tags.add(new Tag(displayGameVersion));
            }
            twoLineListItem.getTags().setAll(tags);
        }
    }

    private static final class VersionsPageSkin extends SkinBase<VersionsPage> {
        private final JFXListView<DownloadVersion> list;

        private final TransitionPane transitionPane;
        private final JFXSpinner spinner;

        private final JFXTextField nameField;
        private final JFXComboBox<VersionTypeFilter> categoryField = new JFXComboBox<>();

        /// Creates the searchable version list with viewport-constrained cells and loading states.
        VersionsPageSkin(VersionsPage control) {
            super(control);

            BorderPane root = new BorderPane();

            GridPane searchPane = new GridPane();
            root.setTop(searchPane);
            searchPane.getStyleClass().addAll("card");
            BorderPane.setMargin(searchPane, new Insets(10, 10, 0, 10));

            ColumnConstraints nameColumn = new ColumnConstraints();
            nameColumn.setMinWidth(USE_PREF_SIZE);
            ColumnConstraints column1 = new ColumnConstraints();
            column1.setHgrow(Priority.ALWAYS);
            ColumnConstraints column2 = new ColumnConstraints();
            column2.setMaxWidth(150);
            ColumnConstraints column3 = new ColumnConstraints();

            if (DownloadApplication.hasType(control.downloadProvider, control.componentType))
                searchPane.getColumnConstraints().setAll(nameColumn, column1, nameColumn, column2, column3);
            else
                searchPane.getColumnConstraints().setAll(nameColumn, column1, column3);

            searchPane.setHgap(16);
            searchPane.setVgap(10);

            {
                int rowIndex = 0;

                {
                    nameField = new JFXTextField();
                    nameField.setPromptText(i18n("instance.search.prompt"));
                    nameField.textProperty().addListener(o -> updateList());

                    if (control.componentType == GameComponentType.GAME) {
                        categoryField.getItems().setAll(
                                VersionTypeFilter.ALL,
                                VersionTypeFilter.RELEASE,
                                VersionTypeFilter.SNAPSHOTS,
                                VersionTypeFilter.APRIL_FOOLS,
                                VersionTypeFilter.OLD
                        );
                        categoryField.getSelectionModel().select(VersionTypeFilter.RELEASE);
                    } else {
                        categoryField.getItems().setAll(
                                VersionTypeFilter.ALL,
                                VersionTypeFilter.RELEASE,
                                VersionTypeFilter.SNAPSHOTS
                        );
                        categoryField.getSelectionModel().select(VersionTypeFilter.ALL);
                    }
                    categoryField.setConverter(stringConverter(type -> i18n("instance.game." + type.name().toLowerCase(Locale.ROOT))));
                    categoryField.getSelectionModel().selectedItemProperty().addListener(o -> updateList());

                    JFXButton refreshButton = FXUtils.newRaisedButton(i18n("button.refresh"));
                    refreshButton.setOnAction(event -> control.onRefresh());

                    if (DownloadApplication.hasType(control.downloadProvider, control.componentType)) {
                        searchPane.addRow(rowIndex++,
                                new Label(i18n("instance.search")), nameField,
                                new Label(i18n("instance.game.type")), categoryField,
                                refreshButton
                        );
                    } else {
                        searchPane.addRow(rowIndex++,
                                new Label(i18n("instance.search")), nameField,
                                refreshButton
                        );
                    }
                }
            }

            {
                SpinnerPane spinnerPane = new SpinnerPane();
                root.setCenter(spinnerPane);

                transitionPane = new TransitionPane();
                spinner = new JFXSpinner();
                TransitionPane.setCacheAllowed(spinner, false);

                StackPane centerWrapper = new StackPane();
                centerWrapper.setStyle("-fx-padding: 10;");
                {
                    ComponentList centrePane = new ComponentList();
                    centrePane.getStyleClass().add("no-padding");
                    {
                        list = new JFXListView<>();
                        list.getStyleClass().add("jfx-list-view-float");
                        list.getStyleClass().add("no-horizontal-scrollbar");

                        RemoteVersionListCell dummyCell = new RemoteVersionListCell(control, null);
                        dummyCell.twoLineListItem.setTitle("Dummy");
                        dummyCell.twoLineListItem.setSubtitle("Dummy");
                        dummyCell.imageView.setImage(InstanceIcons.bundled(GameInstanceIconType.GRASS));
                        // Prepare the unattached row root; its content already belongs to the rippler.
                        prepareNode(dummyCell.ripplerContainer);
                        list.setFixedCellSize(dummyCell.ripplerContainer.prefHeight(-1));

                        VBox.setVgrow(list, Priority.ALWAYS);

                        control.versions.addListener((InvalidationListener) o -> updateList());
                        if (!control.versions.isEmpty())
                            updateList();

                        list.setCellFactory(listView -> new RemoteVersionListCell(control, listView));

                        ComponentList.setVgrow(list, Priority.ALWAYS);

                        // ListViewBehavior would consume ESC pressed event, preventing us from handling it, so we ignore it here
                        ignoreEvent(list, KeyEvent.KEY_PRESSED, e -> e.getCode() == KeyCode.ESCAPE);

                        centrePane.getContent().setAll(list);
                    }

                    centerWrapper.getChildren().setAll(centrePane);
                }

                StackPane failedPane = new StackPane();
                failedPane.getStyleClass().add("notice-pane");
                {
                    Label label = new Label(i18n("download.failed.refresh"));
                    FXUtils.onClicked(label, control::onRefresh);

                    failedPane.getChildren().setAll(label);
                }

                StackPane emptyPane = new StackPane();
                emptyPane.getStyleClass().add("notice-pane");
                {
                    Label label = new Label(i18n("download.failed.empty"));
                    FXUtils.onClicked(label, control::onBack);

                    emptyPane.getChildren().setAll(label);
                }

                FXUtils.onChangeAndOperate(control.status, status -> {
                    TransitionPane.setCacheAllowed(control, status != Status.LOADING);
                    if (status == Status.LOADING) {
                        transitionPane.setContent(spinner, ContainerAnimations.FADE);
                    } else if (status == Status.SUCCESS)
                        if (control.versions.isEmpty()) {
                            transitionPane.setContent(emptyPane, ContainerAnimations.FADE);
                        } else {
                            transitionPane.setContent(centerWrapper, ContainerAnimations.FADE);
                        }
                    else // if (status == Status.FAILED)
                        transitionPane.setContent(failedPane, ContainerAnimations.FADE);
                });

                root.setCenter(transitionPane);
            }

            this.getChildren().setAll(root);
        }

        private void updateList() {
            Stream<DownloadVersion> versions = getSkinnable().versions.stream();

            VersionTypeFilter filter = categoryField.getSelectionModel().getSelectedItem();
            if (filter != null)
                versions = versions.filter(it -> {
                    DownloadApplication.Type versionType = it.versionType();
                    return switch (filter) {
                        case RELEASE -> versionType == DownloadApplication.Type.RELEASE;
                        case SNAPSHOTS -> versionType == DownloadApplication.Type.SNAPSHOT
                                || versionType == DownloadApplication.Type.PENDING
                                || versionType == DownloadApplication.Type.UNOBFUSCATED;
                        case APRIL_FOOLS -> it.isAprilFools();
                        case OLD -> versionType == DownloadApplication.Type.OLD;
                        // case ALL,
                        default -> true;
                    };
                });

            String nameQuery = nameField.getText();
            if (!StringUtils.isBlank(nameQuery)) {
                if (nameQuery.startsWith("regex:")) {
                    try {
                        Pattern pattern = Pattern.compile(nameQuery.substring("regex:".length()));
                        versions = versions.filter(it -> pattern.matcher(it.selfVersion()).find());
                    } catch (Throwable e) {
                        LOG.warning("Illegal regular expression: " + nameQuery, e);
                    }
                } else {
                    String lowerQueryString = nameQuery.toLowerCase(Locale.ROOT);
                    versions = versions.filter(it -> it.selfVersion().toLowerCase(Locale.ROOT).contains(lowerQueryString));
                }
            }

            //noinspection DataFlowIssue
            list.getItems().setAll(versions.toList());
            list.scrollTo(0);
        }
    }
}
