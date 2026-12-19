// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.main;

import com.jfoenix.controls.JFXButton;
import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.StringProperty;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.jackhuang.hmcl.application.LogApplication;
import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.application.UpdateApplication;
import org.jackhuang.hmcl.ui.binding.UpdateBindings;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.ScrollUtils;
import org.jackhuang.hmcl.ui.construct.*;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane.MessageType;
import org.jackhuang.hmcl.upgrade.*;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jackhuang.hmcl.util.i18n.SupportedLocale;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

import static org.jackhuang.hmcl.ui.binding.LauncherSettingsBindings.settings;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

public final class SettingsPage extends ScrollPane {
    @SuppressWarnings("FieldCanBeLocal")
    private final InvalidationListener updateListener;

    public SettingsPage() {
        this.setFitToWidth(true);

        VBox rootPane = new VBox(10);
        rootPane.setPadding(new Insets(10));
        this.setContent(rootPane);
        ScrollUtils.installSmoothScrolling(this);

        {
            ComponentList updatePaneList = new ComponentList();
            {
                ObjectProperty<UpdateChannel> updateChannel;
                {

                    JFXButton updateButton = FXUtils.newToggleButton4(SVG.UPDATE, 20);
                    updateButton.setOnAction(e -> onUpdate());
                    updateButton.setPadding(Insets.EMPTY);
                    FXUtils.installFastTooltip(updateButton, i18n("update.tooltip"));

                    var updatePane = new UpdateChannelButton(updateButton);
                    updateChannel = updatePane.valueProperty();
                    updatePane.setTitle(i18n("update"));
                    updatePane.setValue(UpdateApplication.getChannel());

                    updatePane.setNullSafeConverter(channel -> i18n("update.channel." + channel.channelName));
                    updatePane.setItems(List.of(UpdateChannel.STABLE, UpdateChannel.DEVELOPMENT));
                    updatePane.setDescriptionConverter(channel -> i18n("update.note." + channel.channelName));

                    final StringProperty lblUpdateSubProperty = updatePane.subtitleProperty();

                    {
                        updateListener = any -> {
                            boolean outdated = UpdateBindings.isOutdated();

                            updateButton.setVisible(outdated);
                            updateButton.setManaged(outdated);
                            updatePane.pseudoClassStateChanged(PseudoClass.getPseudoClass("active"), outdated);

                            if (UpdateBindings.isCheckingUpdate()) {
                                lblUpdateSubProperty.set(i18n("update.checking"));
                            } else if (outdated) {
                                lblUpdateSubProperty.set(i18n("update.newest_version", Objects.requireNonNull(UpdateBindings.getLatestVersion()).version()));
                            } else if (UpdateBindings.errorProperty().get() != null) {
                                Throwable t = UpdateBindings.errorProperty().get();
                                if (t instanceof SelfVerificationException) {
                                    lblUpdateSubProperty.set(i18n("update.unverified"));
                                } else {
                                    String msg = t.getClass().getSimpleName() + ": " + t.getLocalizedMessage();
                                    lblUpdateSubProperty.set(i18n("update.check_failed", msg));
                                }
                            } else {
                                lblUpdateSubProperty.set(i18n("update.latest"));
                            }
                        };
                        UpdateBindings.latestVersionProperty().addListener(new WeakInvalidationListener(updateListener));
                        UpdateBindings.outdatedProperty().addListener(new WeakInvalidationListener(updateListener));
                        UpdateBindings.checkingUpdateProperty().addListener(new WeakInvalidationListener(updateListener));
                        UpdateBindings.errorProperty().addListener(new WeakInvalidationListener(updateListener));
                        updateListener.invalidated(null);
                    }

                    updatePaneList.getContent().add(updatePane);
                }

                {
                    LineSwitch previewPane = new LineSwitch();
                    previewPane.setTitle(i18n("update.preview"));
                    previewPane.setSubtitle(i18n("update.preview.subtitle"));
                    previewPane.selectedProperty().bindBidirectional(settings().acceptPreviewUpdateProperty());

                    InvalidationListener checkUpdateListener = e -> {
                        UpdateBindings.requestCheckUpdate(updateChannel.get(), previewPane.isSelected());
                    };
                    updateChannel.addListener(checkUpdateListener);
                    previewPane.selectedProperty().addListener(checkUpdateListener);

                    updatePaneList.getContent().add(previewPane);
                }

                {
                    LineSwitch disableAutoShowUpdateDialogPane = new LineSwitch();
                    disableAutoShowUpdateDialogPane.setTitle(i18n("update.disable_auto_show_update_dialog"));
                    disableAutoShowUpdateDialogPane.setSubtitle(i18n("update.disable_auto_show_update_dialog.subtitle"));
                    disableAutoShowUpdateDialogPane.selectedProperty().bindBidirectional(settings().disableAutoShowUpdateDialogProperty());
                    updatePaneList.getContent().add(disableAutoShowUpdateDialogPane);
                }

                rootPane.getChildren().addAll(ComponentList.createComponentListTitle(i18n("update")), updatePaneList);
            }

            {
                ComponentList languagePaneList = new ComponentList();

                {
                    var chooseLanguagePane = new LineSelectButton<SupportedLocale>();
                    chooseLanguagePane.setTitle(i18n("settings.launcher.language"));
                    chooseLanguagePane.setSubtitle(i18n("settings.take_effect_after_restart"));

                    SupportedLocale currentLocale = I18n.getLocale();
                    chooseLanguagePane.setNullSafeConverter(locale -> {
                        if (locale.isDefault())
                            return locale.getDisplayName(currentLocale);
                        else if (locale.isSameLanguage(currentLocale))
                            return locale.getDisplayName(locale);
                        else
                            return locale.getDisplayName(currentLocale) + " - " + locale.getDisplayName(locale);
                    });
                    chooseLanguagePane.setItems(SupportedLocale.getSupportedLocales());
                    chooseLanguagePane.valueProperty().bindBidirectional(settings().languageProperty());

                    languagePaneList.getContent().add(chooseLanguagePane);

                }

                rootPane.getChildren().addAll(ComponentList.createComponentListTitle(i18n("settings.launcher.language")), languagePaneList);
            }

            {
                ComponentList miscPaneList = new ComponentList();

                {
                    LineSwitch disableAprilFools = new LineSwitch();
                    disableAprilFools.setTitle(i18n("settings.launcher.disable_april_fools"));
                    disableAprilFools.setSubtitle(i18n("settings.take_effect_after_restart"));
                    disableAprilFools.selectedProperty().bindBidirectional(settings().disableAprilFoolsProperty());
                    miscPaneList.getContent().add(disableAprilFools);
                }

                {
                    BorderPane debugPane = new BorderPane();

                    Label left = new Label(i18n("settings.launcher.debug"));
                    BorderPane.setAlignment(left, Pos.CENTER_LEFT);
                    debugPane.setLeft(left);

                    JFXButton openLogFolderButton = new JFXButton(i18n("settings.launcher.launcher_log.reveal"));
                    openLogFolderButton.setOnAction(e -> openLogFolder());
                    openLogFolderButton.getStyleClass().add("jfx-button-border");
                    if (LOG.getLogFile() == null)
                        openLogFolderButton.setDisable(true);

                    SpinnerPane exportLogPane = new SpinnerPane();

                    JFXButton logButton = FXUtils.newBorderButton(i18n("settings.launcher.launcher_log.export"));
                    exportLogPane.setContent(logButton);
                    logButton.setOnAction(e -> {
                        exportLogPane.showSpinner();
                        LogApplication.exportLogs().whenCompleteAsync((result, exception) -> {
                            exportLogPane.hideSpinner();
                            if (exception == null) {
                                Controllers.dialog(i18n("settings.launcher.launcher_log.export.success", result));
                                FXUtils.showFileInExplorer(result);
                            } else {
                                LOG.warning("Failed to export logs", exception);
                                Controllers.dialog(
                                        i18n("settings.launcher.launcher_log.export.failed") + "\n" + StringUtils.getStackTrace(exception),
                                        null,
                                        MessageType.ERROR
                                );
                            }
                        }, FXExecutors.executor());
                    });

                    HBox buttonBox = new HBox();
                    buttonBox.setSpacing(10);
                    buttonBox.getChildren().addAll(openLogFolderButton, exportLogPane);
                    BorderPane.setAlignment(buttonBox, Pos.CENTER_RIGHT);
                    debugPane.setRight(buttonBox);

                    miscPaneList.getContent().add(debugPane);
                }

                rootPane.getChildren().addAll(ComponentList.createComponentListTitle(i18n("settings.launcher.misc")), miscPaneList);
            }
        }
    }

    private void openLogFolder() {
        FXUtils.openFolder(LOG.getLogFile().getParent());
    }

    private void onUpdate() {
        @Nullable RemoteVersion target = UpdateBindings.getLatestVersion();
        if (target == null) {
            return;
        }
        UpdateBindings.updateFrom(target);
    }

    /// Combines an independent update action with the channel selector's existing trailing content.
    @NotNullByDefault
    private static final class UpdateChannelButton extends LineSelectButton<UpdateChannel> {
        /// Creates a channel selector with the supplied action before its value and dropdown icon.
        private UpdateChannelButton(Node updateButton) {
            getStyleClass().add("update-pane");
            Node selection = Objects.requireNonNull(container.getTrailing());
            setTrailing(null);
            setMargin(selection, null);
            HBox trailing = new HBox(SPACING, updateButton, selection);
            trailing.setAlignment(Pos.CENTER_LEFT);
            trailing.setPickOnBounds(false);
            setTrailing(trailing);
        }
    }
}
