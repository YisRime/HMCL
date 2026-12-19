// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.game;

import org.jackhuang.hmcl.application.SettingsApplication;

import com.jfoenix.controls.JFXButton;
import com.jfoenix.controls.JFXSlider;
import com.jfoenix.controls.JFXTextField;
import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.Property;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.control.Label;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import org.jackhuang.hmcl.setting.GameSettings;
import org.jackhuang.hmcl.setting.property.SettingProperty;
import org.jackhuang.hmcl.ui.MemoryStatusBar;
import org.jackhuang.hmcl.ui.WeakListenerHolder;
import org.jackhuang.hmcl.ui.construct.LineInheritableSwitch;
import org.jackhuang.hmcl.ui.construct.RadioChoiceList;
import org.jackhuang.hmcl.util.Holder;
import org.jackhuang.hmcl.util.platform.SystemInfo;
import org.jackhuang.hmcl.util.platform.hardware.PhysicalMemoryStatus;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnknownNullability;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.jackhuang.hmcl.util.DataSizeUnit.GIGABYTES;
import static org.jackhuang.hmcl.util.DataSizeUnit.MEGABYTES;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// Binds independently overridden game setting properties to setting page controls.
@NotNullByDefault
final class IndependentSettingBinder {
    private IndependentSettingBinder() {
    }

    /// Displays the effective setting as text and stores edits in the current setting.
    /// Editing an inherited value enables its instance override. The optional button
    /// switches between inheriting and copying the current effective value.
    ///
    /// A null setting value is displayed as empty text. The parser receives
    /// empty text when the editor is cleared.
    static <T extends @UnknownNullability Object> void bindText(
            ObjectProperty<? extends @Nullable GameSettings> currentSetting,
            Property<@Nullable String> textProperty,
            Function<GameSettings, ? extends SettingProperty<T>> propertyGetter,
            Function<String, T> parse,
            @Nullable JFXButton inheritButton,
            BiConsumer<JFXButton, Boolean> inheritanceButtonUpdater,
            WeakListenerHolder listenerHolder,
            Function<GameSettings.Instance, GameSettings.Preset> parentGetter,
            Observable parentSettingsInvalidation) {
        ObjectProperty<@Nullable SettingProperty<T>> activeProperty = new SimpleObjectProperty<>();
        ObjectProperty<@Nullable SettingProperty<T>> activeParentProperty = new SimpleObjectProperty<>();
        final Holder<Boolean> updating = new Holder<>(false);
        final Holder<InvalidationListener> refreshHolder = new Holder<>();

        InvalidationListener refresh = observable -> {
            @Nullable GameSettings setting = currentSetting.get();
            updateParentPropertyListener(
                    setting,
                    activeParentProperty,
                    propertyGetter,
                    parentGetter,
                    refreshHolder.value, listenerHolder);
            @Nullable SettingProperty<T> property = activeProperty.get();
            if (setting == null || property == null || updating.value) {
                return;
            }

            updating.value = true;
            try {
                boolean overridden = isOverridden(setting, property);
                textProperty.setValue(Objects.toString(getEffectiveValue(setting, propertyGetter, parentGetter), ""));
                if (inheritButton != null) {
                    inheritanceButtonUpdater.accept(inheritButton, !overridden);
                }
            } finally {
                updating.value = false;
            }
        };
        InvalidationListener weakRefresh = listenerHolder.weak(refresh);
        refreshHolder.value = weakRefresh;
        parentSettingsInvalidation.addListener(weakRefresh);

        textProperty.addListener((observable, oldValue, newValue) -> {
            @Nullable GameSettings setting = currentSetting.get();
            @Nullable SettingProperty<T> property = activeProperty.get();
            if (setting == null || property == null || updating.value) {
                return;
            }

            updating.value = true;
            try {
                property.setValue(parse.apply(Objects.toString(newValue, "")));
                setOverridden(setting, property, true);
                if (inheritButton != null) {
                    inheritanceButtonUpdater.accept(inheritButton, false);
                }
            } finally {
                updating.value = false;
            }
        });

        if (inheritButton != null) {
            inheritButton.addEventFilter(MouseEvent.MOUSE_CLICKED, event -> {
                @Nullable GameSettings setting = currentSetting.get();
                @Nullable SettingProperty<T> property = activeProperty.get();
                if (setting == null || property == null || updating.value) {
                    return;
                }

                updating.value = true;
                try {
                    if (isOverridden(setting, property)) {
                        setOverridden(setting, property, false);
                    } else {
                        property.setValue(getEffectiveValue(setting, propertyGetter, parentGetter));
                        setOverridden(setting, property, true);
                    }
                } finally {
                    updating.value = false;
                }
                refresh.invalidated(null);
                event.consume();
            });
        }

        bindActiveProperty(currentSetting, activeProperty, propertyGetter, refresh, weakRefresh, listenerHolder);
    }

    /// Binds the game memory radio options and manual memory slider.
    static void bindMemoryChoiceList(
            ObjectProperty<? extends @Nullable GameSettings> currentSetting,
            RadioChoiceList<Boolean> choiceList,
            JFXSlider maxMemorySlider,
            JFXTextField maxMemoryTextField,
            MemoryStatusBar memoryStatusBar,
            BorderPane memoryStatusLabels,
            @Nullable JFXButton autoMemoryButton,
            @Nullable JFXButton maxMemoryButton,
            BiConsumer<JFXButton, Boolean> inheritanceButtonUpdater,
            WeakListenerHolder listenerHolder,
            Function<GameSettings.Instance, GameSettings.Preset> parentGetter,
            Observable parentSettingsInvalidation) {
        ObjectProperty<@Nullable SettingProperty<Boolean>> activeAutoMemoryProperty = new SimpleObjectProperty<>();
        ObjectProperty<@Nullable SettingProperty<Integer>> activeMaxMemoryProperty = new SimpleObjectProperty<>();
        ObjectProperty<@Nullable SettingProperty<Boolean>> activeParentAutoMemoryProperty = new SimpleObjectProperty<>();
        ObjectProperty<@Nullable SettingProperty<Integer>> activeParentMaxMemoryProperty = new SimpleObjectProperty<>();
        Label physicalMemoryLabel = (Label) memoryStatusLabels.getLeft();
        Label allocatedMemoryLabel = (Label) memoryStatusLabels.getRight();
        final Holder<Boolean> updating = new Holder<>(false);
        final Holder<InvalidationListener> refreshHolder = new Holder<>();

        int totalMemoryMiB = Math.max(1, (int) MEGABYTES.convertFromBytes(SystemInfo.getTotalMemorySize()));
        maxMemorySlider.setValueFactory(slider -> Bindings.createStringBinding(
                () -> (int) (slider.getValue() * 100) + "%",
                slider.valueProperty()));

        InvalidationListener refresh = observable -> {
            GameSettings setting = currentSetting.get();
            updateParentPropertyListener(
                    setting,
                    activeParentAutoMemoryProperty,
                    GameSettings::autoMemoryProperty,
                    parentGetter,
                    refreshHolder.value, listenerHolder);
            updateParentPropertyListener(
                    setting,
                    activeParentMaxMemoryProperty,
                    GameSettings::maxMemoryProperty,
                    parentGetter,
                    refreshHolder.value, listenerHolder);
            SettingProperty<Boolean> autoMemoryProperty = activeAutoMemoryProperty.get();
            SettingProperty<Integer> maxMemoryProperty = activeMaxMemoryProperty.get();
            if (setting == null || autoMemoryProperty == null || maxMemoryProperty == null || updating.value) {
                return;
            }

            updating.value = true;
            try {
                boolean autoMemoryOverridden = isOverridden(setting, autoMemoryProperty);
                boolean maxMemoryOverridden = isOverridden(setting, maxMemoryProperty);
                Boolean autoMemory = getEffectiveValue(setting, GameSettings::autoMemoryProperty, parentGetter);
                @Nullable Integer maxMemory = getEffectiveValue(setting, GameSettings::maxMemoryProperty, parentGetter);

                choiceList.setSelectedValue(autoMemory);
                maxMemorySlider.setValue(maxMemoryToSliderValue(maxMemory, totalMemoryMiB));
                maxMemoryTextField.setText(maxMemoryToText(maxMemory));
                updateMemoryStatus(memoryStatusBar, physicalMemoryLabel, allocatedMemoryLabel, autoMemory, maxMemory);
                if (autoMemoryButton != null) {
                    inheritanceButtonUpdater.accept(autoMemoryButton, !autoMemoryOverridden);
                }
                if (maxMemoryButton != null) {
                    inheritanceButtonUpdater.accept(maxMemoryButton, !maxMemoryOverridden);
                }
            } finally {
                updating.value = false;
            }
        };
        InvalidationListener weakRefresh = listenerHolder.weak(refresh);
        refreshHolder.value = weakRefresh;
        parentSettingsInvalidation.addListener(weakRefresh);

        choiceList.selectedValueProperty().addListener((observable, oldValue, newValue) -> {
            GameSettings setting = currentSetting.get();
            SettingProperty<Boolean> property = activeAutoMemoryProperty.get();
            if (setting == null || property == null || updating.value) {
                return;
            }

            updating.value = true;
            try {
                setOverridden(setting, property, true);
                property.setValue(Boolean.TRUE.equals(newValue));
                if (autoMemoryButton != null) {
                    inheritanceButtonUpdater.accept(autoMemoryButton, false);
                }
                updateMemoryStatus(
                        memoryStatusBar,
                        physicalMemoryLabel,
                        allocatedMemoryLabel,
                        property.getValue(),
                        getEffectiveValue(setting, GameSettings::maxMemoryProperty, parentGetter));
            } finally {
                updating.value = false;
            }
        });

        maxMemorySlider.valueProperty().addListener((observable, oldValue, newValue) -> {
            GameSettings setting = currentSetting.get();
            SettingProperty<Integer> property = activeMaxMemoryProperty.get();
            if (setting == null || property == null || updating.value) {
                return;
            }

            updating.value = true;
            try {
                int maxMemory = sliderValueToMaxMemory(newValue.doubleValue(), totalMemoryMiB);
                setOverridden(setting, property, true);
                property.setValue(maxMemory);
                maxMemoryTextField.setText(Integer.toString(maxMemory));
                if (maxMemoryButton != null) {
                    inheritanceButtonUpdater.accept(maxMemoryButton, false);
                }
                updateMemoryStatus(
                        memoryStatusBar,
                        physicalMemoryLabel,
                        allocatedMemoryLabel,
                        getEffectiveValue(setting, GameSettings::autoMemoryProperty, parentGetter),
                        maxMemory);
            } finally {
                updating.value = false;
            }
        });

        maxMemoryTextField.textProperty().addListener((observable, oldValue, newValue) -> {
            GameSettings setting = currentSetting.get();
            SettingProperty<Integer> property = activeMaxMemoryProperty.get();
            Integer maxMemory = parseMemoryText(newValue);
            if (setting == null || property == null || maxMemory == null || updating.value) {
                return;
            }

            updating.value = true;
            try {
                setOverridden(setting, property, true);
                property.setValue(maxMemory);
                maxMemorySlider.setValue(maxMemoryToSliderValue(maxMemory, totalMemoryMiB));
                if (maxMemoryButton != null) {
                    inheritanceButtonUpdater.accept(maxMemoryButton, false);
                }
                updateMemoryStatus(
                        memoryStatusBar,
                        physicalMemoryLabel,
                        allocatedMemoryLabel,
                        getEffectiveValue(setting, GameSettings::autoMemoryProperty, parentGetter),
                        maxMemory);
            } finally {
                updating.value = false;
            }
        });

        if (autoMemoryButton != null) {
            autoMemoryButton.addEventFilter(MouseEvent.MOUSE_CLICKED, event -> {
                GameSettings setting = currentSetting.get();
                toggleOverride(
                        setting,
                        activeAutoMemoryProperty.get(),
                        () -> getEffectiveValue(setting, GameSettings::autoMemoryProperty, parentGetter),
                        refresh);
                event.consume();
            });
        }

        if (maxMemoryButton != null) {
            maxMemoryButton.addEventFilter(MouseEvent.MOUSE_CLICKED, event -> {
                GameSettings setting = currentSetting.get();
                toggleOverride(
                        setting,
                        activeMaxMemoryProperty.get(),
                        () -> getEffectiveValue(setting, GameSettings::maxMemoryProperty, parentGetter),
                        refresh);
                event.consume();
            });
        }

        currentSetting.addListener((observable, oldValue, newValue) -> {
            if (oldValue != null) {
                listenerHolder.unlisten(oldValue, weakRefresh);
            }

            SettingProperty<Boolean> oldAutoMemoryProperty = activeAutoMemoryProperty.get();
            if (oldAutoMemoryProperty != null) {
                listenerHolder.unlisten(oldAutoMemoryProperty, weakRefresh);
            }

            SettingProperty<Integer> oldMaxMemoryProperty = activeMaxMemoryProperty.get();
            if (oldMaxMemoryProperty != null) {
                listenerHolder.unlisten(oldMaxMemoryProperty, weakRefresh);
            }

            SettingProperty<Boolean> newAutoMemoryProperty = newValue != null ? newValue.autoMemoryProperty() : null;
            SettingProperty<Integer> newMaxMemoryProperty = newValue != null ? newValue.maxMemoryProperty() : null;
            activeAutoMemoryProperty.set(newAutoMemoryProperty);
            activeMaxMemoryProperty.set(newMaxMemoryProperty);
            if (newValue != null) {
                listenerHolder.listen(newValue, weakRefresh);
            }
            if (newAutoMemoryProperty != null) {
                listenerHolder.listen(newAutoMemoryProperty, weakRefresh);
            }
            if (newMaxMemoryProperty != null) {
                listenerHolder.listen(newMaxMemoryProperty, weakRefresh);
            }
            refresh.invalidated(null);
        });
        memoryStatusBar.memoryStatusProperty().addListener(observable -> {
            GameSettings setting = currentSetting.get();
            if (setting == null) {
                return;
            }

            updateMemoryStatus(
                    memoryStatusBar,
                    physicalMemoryLabel,
                    allocatedMemoryLabel,
                    getEffectiveValue(setting, GameSettings::autoMemoryProperty, parentGetter),
                    getEffectiveValue(setting, GameSettings::maxMemoryProperty, parentGetter));
        });

        GameSettings setting = currentSetting.get();
        if (setting != null) {
            SettingProperty<Boolean> autoMemoryProperty = setting.autoMemoryProperty();
            SettingProperty<Integer> maxMemoryProperty = setting.maxMemoryProperty();
            activeAutoMemoryProperty.set(autoMemoryProperty);
            activeMaxMemoryProperty.set(maxMemoryProperty);
            listenerHolder.listen(setting, weakRefresh);
            listenerHolder.listen(autoMemoryProperty, weakRefresh);
            listenerHolder.listen(maxMemoryProperty, weakRefresh);
            refresh.invalidated(null);
        }
    }

    /// Binds an independent boolean setting to a switch editor.
    static void bindSwitch(
            ObjectProperty<? extends @Nullable GameSettings> currentSetting,
            LineInheritableSwitch button,
            Function<GameSettings, SettingProperty<Boolean>> propertyGetter,
            WeakListenerHolder listenerHolder,
            Function<GameSettings.Instance, GameSettings.Preset> parentGetter,
            Observable parentSettingsInvalidation) {
        ObjectProperty<@Nullable SettingProperty<Boolean>> activeProperty = new SimpleObjectProperty<>();
        ObjectProperty<@Nullable SettingProperty<Boolean>> activeParentProperty = new SimpleObjectProperty<>();
        final Holder<Boolean> updating = new Holder<>(false);
        final Holder<InvalidationListener> refreshHolder = new Holder<>();

        InvalidationListener refresh = observable -> {
            GameSettings setting = currentSetting.get();
            updateParentPropertyListener(
                    setting,
                    activeParentProperty,
                    propertyGetter,
                    parentGetter,
                    refreshHolder.value, listenerHolder);
            SettingProperty<Boolean> property = activeProperty.get();
            if (setting == null || property == null || updating.value) {
                return;
            }

            updating.value = true;
            try {
                boolean overridden = isOverridden(setting, property);
                Boolean effectiveValue = getEffectiveValue(setting, propertyGetter, parentGetter);
                button.setRawValue(overridden
                        ? getDirectValue(property)
                        : Boolean.TRUE.equals(effectiveValue));
                button.setOverridden(overridden);
                button.setEffectiveValue(Boolean.TRUE.equals(effectiveValue));
            } finally {
                updating.value = false;
            }
        };
        InvalidationListener weakRefresh = listenerHolder.weak(refresh);
        refreshHolder.value = weakRefresh;
        parentSettingsInvalidation.addListener(weakRefresh);

        button.rawValueProperty().addListener((observable, oldValue, newValue) -> {
            GameSettings setting = currentSetting.get();
            SettingProperty<Boolean> property = activeProperty.get();
            if (setting == null || property == null || updating.value) {
                return;
            }

            updating.value = true;
            try {
                setOverridden(setting, property, true);
                property.setValue(newValue);
                button.setEffectiveValue(Boolean.TRUE.equals(
                        getEffectiveValue(setting, propertyGetter, parentGetter)));
            } finally {
                updating.value = false;
            }
        });

        button.overriddenProperty().addListener((observable, oldValue, newValue) -> {
            GameSettings setting = currentSetting.get();
            SettingProperty<Boolean> property = activeProperty.get();
            if (setting == null || property == null || updating.value) {
                return;
            }

            updating.value = true;
            try {
                setOverridden(setting, property, newValue);
                if (newValue) {
                    property.setValue(button.getRawValue());
                }
                button.setEffectiveValue(Boolean.TRUE.equals(
                        getEffectiveValue(setting, propertyGetter, parentGetter)));
            } finally {
                updating.value = false;
            }
        });

        bindActiveProperty(currentSetting, activeProperty, propertyGetter, refresh, weakRefresh, listenerHolder);
    }

    private static int sliderValueToMaxMemory(double value, int totalMemoryMiB) {
        return SettingsApplication.sliderValueToMaxMemory(value, totalMemoryMiB);
    }

    private static double maxMemoryToSliderValue(@Nullable Integer maxMemory, int totalMemoryMiB) {
        return SettingsApplication.maxMemoryToSliderValue(maxMemory, totalMemoryMiB);
    }

    private static String maxMemoryToText(@Nullable Integer maxMemory) {
        return SettingsApplication.maxMemoryToText(maxMemory);
    }

    private static @Nullable Integer parseMemoryText(String text) {
        return SettingsApplication.parseMemoryText(text);
    }

    private static void updateMemoryStatus(
            MemoryStatusBar memoryStatusBar,
            Label physicalMemoryLabel,
            Label allocatedMemoryLabel,
            @Nullable Boolean autoMemory,
            @Nullable Integer maxMemory) {
        PhysicalMemoryStatus memoryStatus = memoryStatusBar.getMemoryStatus();

        long memoryAllocated = SettingsApplication.getAllocatedMemory(autoMemory, maxMemory, memoryStatus);

        memoryStatusBar.memoryAllocatedProperty().set(memoryAllocated);

        physicalMemoryLabel.setText(i18n("settings.memory.used_per_total",
                GIGABYTES.convertFromBytes(memoryStatus.getUsed()),
                GIGABYTES.convertFromBytes(memoryStatus.total())));
        allocatedMemoryLabel.setText(
                memoryStatus.hasAvailable() && memoryAllocated > memoryStatus.available()
                        ? i18n("settings.memory.allocate.exceeded", GIGABYTES.convertFromBytes(memoryAllocated), GIGABYTES.convertFromBytes(memoryStatus.available()))
                        : i18n("settings.memory.allocate", GIGABYTES.convertFromBytes(memoryAllocated)));
    }

    private static <T> void toggleOverride(
            @Nullable GameSettings setting,
            @Nullable SettingProperty<T> property,
            Supplier<T> effectiveValueSupplier,
            InvalidationListener refresh) {
        if (setting == null || property == null) {
            return;
        }

        if (isOverridden(setting, property)) {
            setOverridden(setting, property, false);
        } else {
            property.setValue(effectiveValueSupplier.get());
            setOverridden(setting, property, true);
        }
        refresh.invalidated(null);
    }

    /// Moves the refresh listener to the newly selected setting and its property.
    private static <T extends @UnknownNullability Object> void bindActiveProperty(
            ObjectProperty<? extends @Nullable GameSettings> currentSetting,
            ObjectProperty<@Nullable SettingProperty<T>> activeProperty,
            Function<GameSettings, ? extends SettingProperty<T>> propertyGetter,
            InvalidationListener refresh,
            InvalidationListener weakRefresh,
            WeakListenerHolder listenerHolder) {
        currentSetting.addListener((observable, oldValue, newValue) -> {
            if (oldValue != null) {
                listenerHolder.unlisten(oldValue, weakRefresh);
            }

            @Nullable SettingProperty<T> oldProperty = activeProperty.get();
            if (oldProperty != null) {
                listenerHolder.unlisten(oldProperty, weakRefresh);
            }

            @Nullable SettingProperty<T> newProperty = newValue != null ? propertyGetter.apply(newValue) : null;
            activeProperty.set(newProperty);
            if (newValue != null) {
                listenerHolder.listen(newValue, weakRefresh);
            }
            if (newProperty != null) {
                listenerHolder.listen(newProperty, weakRefresh);
            }
            refresh.invalidated(null);
        });
        @Nullable GameSettings setting = currentSetting.get();
        if (setting != null) {
            SettingProperty<T> property = propertyGetter.apply(setting);
            activeProperty.set(property);
            listenerHolder.listen(setting, weakRefresh);
            listenerHolder.listen(property, weakRefresh);
            refresh.invalidated(null);
        }
    }

    private static <T> T getDirectValue(SettingProperty<T> property) {
        return SettingsApplication.getDirectValue(property);
    }

    private static boolean isOverridden(GameSettings setting, SettingProperty<?> property) {
        return SettingsApplication.isOverridden(setting, property);
    }

    private static void setOverridden(GameSettings setting, SettingProperty<?> property, boolean overridden) {
        SettingsApplication.setOverridden(setting, property, overridden);
    }

    private static <T extends @UnknownNullability Object> T getEffectiveValue(
            GameSettings setting,
            Function<GameSettings, ? extends SettingProperty<T>> propertyGetter,
            Function<GameSettings.Instance, GameSettings.Preset> parentGetter) {
        return SettingsApplication.getEffectiveValue(setting, propertyGetter, parentGetter);
    }

    /// Keeps a listener attached to the current instance's parent preset property.
    private static <T> void updateParentPropertyListener(
            @Nullable GameSettings setting,
            ObjectProperty<@Nullable SettingProperty<T>> activeParentProperty,
            Function<GameSettings, ? extends SettingProperty<T>> propertyGetter,
            Function<GameSettings.Instance, GameSettings.Preset> parentGetter,
            InvalidationListener listener,
            WeakListenerHolder listenerHolder) {
        SettingProperty<T> oldParentProperty = activeParentProperty.get();
        SettingProperty<T> newParentProperty = setting instanceof GameSettings.Instance instance
                ? propertyGetter.apply(parentGetter.apply(instance))
                : null;
        if (oldParentProperty == newParentProperty) {
            return;
        }

        if (oldParentProperty != null) {
            listenerHolder.unlisten(oldParentProperty, listener);
        }
        activeParentProperty.set(newParentProperty);
        if (newParentProperty != null) {
            listenerHolder.listen(newParentProperty, listener);
        }
    }
}
