// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.game;

import com.jfoenix.controls.JFXButton;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import org.jackhuang.hmcl.setting.GameSettings;
import org.jackhuang.hmcl.application.SettingsApplication;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.WeakListenerHolder;
import org.jackhuang.hmcl.ui.binding.FXStateList;
import org.jackhuang.hmcl.ui.construct.ComponentSublist;
import org.jackhuang.hmcl.ui.construct.LineButton;
import org.jackhuang.hmcl.ui.construct.PromptDialogPane;
import org.jackhuang.hmcl.ui.construct.RadioChoiceList;
import org.jackhuang.hmcl.util.Holder;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// Displays and edits global game setting presets.
@NotNullByDefault
final class PresetManagementPane extends ComponentSublist {
    /// The currently edited game setting.
    private final ObservableValue<? extends @Nullable GameSettings> currentSetting;

    /// Selects a preset for editing in the owning page.
    private final Consumer<GameSettings.Preset> selectPreset;

    /// Keeps listeners weakly attached to global preset state.
    private final WeakListenerHolder holder;

    /// The rendered preset choices.
    private final RadioChoiceList<GameSettings.Preset> presetItem = new RadioChoiceList<>();

    /// UI-owned membership view used by list controls and count bindings.
    private final FXStateList<GameSettings.Preset> presets =
            new FXStateList<>(SettingsApplication.gameSettingsPresets().presetsState());

    /// Creates a preset management pane.
    PresetManagementPane(
            ObservableValue<? extends @Nullable GameSettings> currentSetting,
            Consumer<GameSettings.Preset> selectPreset,
            WeakListenerHolder holder) {
        this.currentSetting = Objects.requireNonNull(currentSetting);
        this.selectPreset = Objects.requireNonNull(selectPreset);
        this.holder = Objects.requireNonNull(holder);

        setTitle(i18n("settings.type.global.preset.manage_all"));

        LineButton createButton = new LineButton();
        createButton.setTitle(i18n("settings.type.global.preset.create"));
        createButton.setLeading(SVG.ADD, 20);
        createButton.setOnAction(event -> createPreset());
        getContent().setAll(presetItem, createButton);

        bindPresetChoices();
    }

    /// Returns the display name for a preset.
    static String getPresetDisplayName(GameSettings.Preset setting) {
        return SettingsApplication.getPresetDisplayName(setting);
    }

    /// Returns the preset currently selected by the owning page.
    private @Nullable GameSettings.Preset getCurrentPreset() {
        GameSettings setting = currentSetting.getValue();
        return setting instanceof GameSettings.Preset preset ? preset : null;
    }

    /// Binds the preset list to global presets and the owning page selection.
    private void bindPresetChoices() {
        final Holder<Boolean> updating = new Holder<>(false);
        Runnable rebuildItems = () -> {
            updating.value = true;
            try {
                List<RadioChoiceList.Choice<GameSettings.Preset>> choices = new ArrayList<>();
                for (GameSettings.Preset setting : SettingsApplication.getGameSettings()) {
                    choices.add(new PresetChoice(setting));
                }
                presetItem.setFallbackValue(SettingsApplication.getDefaultGameSettingsPresetOrCreate());
                presetItem.setChoices(choices);
                presetItem.setSelectedValue(getCurrentPreset());
                updateDescription();
            } finally {
                updating.value = false;
            }
        };
        // Membership changes rebuild choices; nested edits only refresh their labels.
        final Holder<@Unmodifiable List<GameSettings.Preset>> previous = new Holder<>(List.copyOf(presets));
        presets.addListener((javafx.beans.InvalidationListener) observable -> {
            previous.value = List.copyOf(presets);
            rebuildItems.run();
        });

        presetItem.selectedValueProperty().addListener((observable, oldValue, newValue) -> {
            if (!updating.value && newValue != null) {
                selectPreset.accept(newValue);
            }
        });

        currentSetting.addListener((observable, oldValue, newValue) -> {
            updating.value = true;
            try {
                presetItem.setSelectedValue(getCurrentPreset());
                updateDescription();
            } finally {
                updating.value = false;
            }
        });

        holder.listen(SettingsApplication.gameSettingsPresets(), observable -> {
            if (previous.value.equals(SettingsApplication.getGameSettings()))
                updateLabels();
        });
        rebuildItems.run();
    }

    /// Updates existing preset choices without rebuilding the rendered list.
    private void updateLabels() {
        for (RadioChoiceList.Choice<GameSettings.Preset> choice : presetItem.getChoices()) {
            choice.setTitle(getPresetDisplayName(choice.getValue()));
        }
        updateDescription();
    }

    /// Updates the selected preset name shown in the pane header.
    private void updateDescription() {
        GameSettings.Preset setting = getCurrentPreset();
        setDescription(setting != null ? getPresetDisplayName(setting) : "");
    }

    /// Creates a new preset and selects it for editing.
    private void createPreset() {
        int number = SettingsApplication.gameSettingsPresets().newPresetAutoNameNumber();
        PromptDialogPane.Builder.StringQuestion nameQuestion =
                new PromptDialogPane.Builder.StringQuestion("", "")
                        .setPromptText(i18n("settings.type.global.preset.auto_name", number));
        Controllers.prompt(new PromptDialogPane.Builder(i18n("settings.type.global.preset.create"), (questions, handler) -> {
            String name = (String) questions.get(0).getValue();
            try {
                GameSettings.Preset setting = SettingsApplication.createPreset(name);
                selectPreset.accept(setting);
                handler.resolve();
            } catch (IllegalArgumentException e) {
                handler.reject(e.getMessage());
            }
        }).addQuestion(nameQuestion));
    }

    /// Asks the user for a new preset name.
    private void renamePreset(GameSettings.Preset setting) {
        @Nullable String currentName = SettingsApplication.getPresetCustomName(setting);
        PromptDialogPane.Builder.StringQuestion nameQuestion =
                new PromptDialogPane.Builder.StringQuestion("", currentName != null ? currentName : "")
                        .setPromptText(getPresetDisplayName(setting));
        Controllers.prompt(new PromptDialogPane.Builder(i18n("settings.type.global.preset.rename"), (questions, handler) -> {
            String name = (String) questions.get(0).getValue();
            try {
                SettingsApplication.renamePreset(setting, name);
                handler.resolve();
            } catch (IllegalArgumentException e) {
                handler.reject(e.getMessage());
            }
        }).addQuestion(nameQuestion));
    }

    /// Asks the user to confirm removing the given preset.
    private void confirmRemovePreset(GameSettings.Preset setting) {
        if (!SettingsApplication.canRemovePreset()) {
            return;
        }

        Controllers.confirm(
                i18n("settings.type.global.preset.remove.confirm", getPresetDisplayName(setting)),
                i18n("settings.type.global.preset.remove"),
                () -> removePreset(setting),
                null);
    }

    /// Removes a preset and selects another preset for editing.
    private void removePreset(GameSettings.Preset setting) {
        boolean removedCurrentPreset = Objects.equals(getCurrentPreset(), setting);
        GameSettings.Preset next = SettingsApplication.removePreset(setting);
        if (removedCurrentPreset && next != null) {
            selectPreset.accept(next);
        }
    }

    /// Preset option with an inline remove button.
    private final class PresetChoice extends RadioChoiceList.Choice<GameSettings.Preset> {
        /// Creates a preset option.
        private PresetChoice(GameSettings.Preset setting) {
            super(getPresetDisplayName(setting), setting);
        }

        /// Creates the remove button shown on the right side of the option.
        @Override
        protected Node createRightNode() {
            JFXButton renameButton = FXUtils.newToggleButton4(SVG.EDIT, 14);
            renameButton.setOnAction(event -> {
                renamePreset(getValue());
                event.consume();
            });
            FXUtils.installFastTooltip(renameButton, i18n("settings.type.global.preset.rename"));

            JFXButton removeButton = FXUtils.newToggleButton4(SVG.DELETE_FOREVER, 14);
            removeButton.disableProperty().bind(Bindings.createBooleanBinding(
                    () -> !SettingsApplication.canRemovePreset(),
                    presets));
            removeButton.setOnAction(event -> {
                confirmRemovePreset(getValue());
                event.consume();
            });
            FXUtils.installFastTooltip(removeButton, i18n("settings.type.global.preset.remove"));

            HBox buttons = new HBox(8, renameButton, removeButton);
            buttons.setAlignment(Pos.CENTER_RIGHT);
            return buttons;
        }

        /// Keeps the remove button available on every preset option, not only the selected one.
        @Override
        protected boolean shouldDisableRightNodeWhenUnselected() {
            return false;
        }
    }
}
