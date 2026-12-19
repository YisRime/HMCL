// SPDX-FileCopyrightText: Copyright (C) 2024 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.main;

import com.jfoenix.controls.JFXButton;
import javafx.beans.InvalidationListener;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import org.jackhuang.hmcl.application.JavaApplication;
import org.jackhuang.hmcl.application.SettingsApplication;

import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.ui.*;
import org.jackhuang.hmcl.ui.binding.FXStateBinding;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.ui.construct.PageCloseEvent;
import org.jackhuang.hmcl.ui.decorator.DecoratorPage;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Set;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Displays disabled Java paths and the actions for restoring or forgetting them.
///
/// @author Glavo
@NotNullByDefault
public final class JavaRestorePage extends ListPaneBase<JavaRestorePage.DisabledJavaItem> implements DecoratorPage {
    /// Title and navigation state of this page.
    private final ObjectProperty<State> state = new SimpleObjectProperty<>(State.fromTitle(i18n("java.disabled.management")));

    /// Page-owned delivery of immutable disabled-path snapshots on the FX thread.
    private final FXStateBinding<@Unmodifiable Set<String>> disabledJava;

    /// Keeps the list refresh callback alive while this page is reachable.
    @SuppressWarnings("FieldCanBeLocal")
    private final InvalidationListener listener;

    /// Displays the current disabled paths and subscribes without retaining the page in business state.
    public JavaRestorePage() {
        disabledJava = new FXStateBinding<>(SettingsApplication.disabledJavaState());
        getListView().setPadding(Insets.EMPTY);
        this.listener = o -> {
            @Unmodifiable Set<String> paths = disabledJava.get();
            ArrayList<DisabledJavaItem> result = new ArrayList<>(paths.size());
            for (JavaApplication.DisabledJavaEntry entry : JavaApplication.getDisabledJavaEntries()) {
                result.add(new DisabledJavaItem(entry));
            }
            getItems().setAll(result);

            if (result.isEmpty()) {
                disabledJava.dispose();
                fireEvent(new PageCloseEvent());
            }
        };
        disabledJava.addListener(listener);
        listener.invalidated(disabledJava);
    }

    /// Creates an unanimated cell for a disabled-path control.
    @Override
    protected ItemCell<DisabledJavaItem> createItemCell(ListView<DisabledJavaItem> listView) {
        ItemCell<DisabledJavaItem> cell = ItemCell.forNode(listView);
        cell.getFeedbackContainer().setPressFeedbackEnabled(false);
        return cell;
    }

    /// Returns the title and navigation state of this page.
    @Override
    public ReadOnlyObjectProperty<State> stateProperty() {
        return state;
    }

    /// A disabled executable path and the explicit settings commands used by its buttons.
    static final class DisabledJavaItem extends Control {
        /// Resolved disabled Java path and its filesystem presentation data.
        final JavaApplication.DisabledJavaEntry entry;

        /// Captures one resolved disabled Java entry.
        DisabledJavaItem(JavaApplication.DisabledJavaEntry entry) {
            this.entry = entry;
        }

        /// Builds the path label and actions for an existing or missing executable.
        @Override
        protected Skin<?> createDefaultSkin() {
            return new DisabledJavaItemSkin(this);
        }

        /// Reveals the Java installation directory when the executable still exists.
        void onReveal() {
            @Nullable Path target = entry.revealTarget();
            if (target != null) {
                FXUtils.showFileInExplorer(target);
            }
        }

        /// Removes the disabled marker and starts the existing asynchronous Java registration task.
        void onRestore() {
            if (entry.realPath() == null)
                return;
            JavaApplication.restoreDisabledJava(entry.path()).whenCompleteAsync(FXExecutors.executor(), (ignored, exception) -> {
                if (exception != null) {
                    LOG.warning("Failed to add java", exception);
                    Controllers.dialog(i18n("java.add.failed"), i18n("message.error"), MessageDialogPane.MessageType.ERROR);
                }
            }).start();
        }

        /// Forgets a missing executable without exposing a mutable settings collection.
        void onRemove() {
            JavaApplication.forgetDisabledJava(entry.path());
        }
    }

    /// Renders the path with reveal, restore or remove actions.
    private static final class DisabledJavaItemSkin extends SkinBase<DisabledJavaItem> {
        /// Creates the actions appropriate for the item's filesystem resolution.
        DisabledJavaItemSkin(DisabledJavaItem skinnable) {
            super(skinnable);

            skinnable.setPickOnBounds(false);
            BorderPane root = new BorderPane();

            Label label = new Label(skinnable.entry.path());
            label.setMouseTransparent(true);
            BorderPane.setAlignment(label, Pos.CENTER_LEFT);
            root.setCenter(label);

            HBox right = new HBox();
            right.setAlignment(Pos.CENTER_RIGHT);
            {
                JFXButton revealButton = FXUtils.newToggleButton4(SVG.FOLDER_OPEN);
                revealButton.setOnAction(e -> skinnable.onReveal());
                FXUtils.installFastTooltip(revealButton, i18n("reveal.in_file_manager"));

                if (skinnable.entry.realPath() == null) {
                    revealButton.setDisable(true);

                    JFXButton removeButton = FXUtils.newToggleButton4(SVG.DELETE_FOREVER);
                    removeButton.setOnAction(e -> skinnable.onRemove());
                    FXUtils.installFastTooltip(removeButton, i18n("java.disabled.management.remove"));

                    right.getChildren().setAll(revealButton, removeButton);
                } else {
                    JFXButton restoreButton = FXUtils.newToggleButton4(SVG.RESTORE);
                    restoreButton.setOnAction(e -> skinnable.onRestore());
                    FXUtils.installFastTooltip(restoreButton, i18n("java.disabled.management.restore"));

                    right.getChildren().setAll(revealButton, restoreButton);
                }
            }
            root.setRight(right);

            root.setPickOnBounds(false);
            root.setPadding(new Insets(8));

            this.getChildren().setAll(root);
        }
    }

}
