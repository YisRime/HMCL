// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.Property;
import javafx.collections.ObservableList;
import javafx.scene.control.ComboBox;
import javafx.scene.control.SelectionModel;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleGroup;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.jackhuang.hmcl.util.Pair.pair;

/// Provides cached UI properties for combo-box and toggle selections, including pending toggle values.
@NotNullByDefault
public final class ExtendedProperties {

    /// Namespace used for cached presentation properties.
    private static final String PROP_PREFIX = ExtendedProperties.class.getName();

    // ==== ComboBox ====
    /// Returns a cached read/write property following the combo box selection model.
    @SuppressWarnings("unchecked")
    public static <T extends @Nullable Object> ObjectProperty<T> selectedItemPropertyFor(ComboBox<T> comboBox) {
        return (ObjectProperty<T>) comboBox.getProperties().computeIfAbsent(
                PROP_PREFIX + ".comboxBox.selectedItem",
                any -> createPropertyForSelectionModel(comboBox, comboBox.selectionModelProperty()));
    }

    /// Follows replacement selection models and forwards selection edits to the current model.
    private static <T extends @Nullable Object> ObjectProperty<T> createPropertyForSelectionModel(Object bean, Property<? extends SelectionModel<T>> modelProperty) {
        return new ReadWriteComposedProperty<>(bean, "extra.selectedItem",
                BindingMapping.of(modelProperty)
                        .flatMap(SelectionModel::selectedItemProperty),
                obj -> modelProperty.getValue().select(obj));
    }
    // ====

    // ==== Toggle ====
    /// Returns a cached read/write property for the selected toggle.
    @SuppressWarnings("unchecked")
    public static ObjectProperty<@Nullable Toggle> selectedTogglePropertyFor(ToggleGroup toggleGroup) {
        return (ObjectProperty<@Nullable Toggle>) toggleGroup.getProperties().computeIfAbsent(
                PROP_PREFIX + ".toggleGroup.selectedToggle",
                any -> createPropertyForToggleGroup(toggleGroup));
    }

    /// Routes selected-toggle edits through the group selection command.
    private static ObjectProperty<@Nullable Toggle> createPropertyForToggleGroup(ToggleGroup toggleGroup) {
        return new ReadWriteComposedProperty<>(toggleGroup, "extra.selectedToggle",
                toggleGroup.selectedToggleProperty(),
                toggleGroup::selectToggle);
    }

    /// Creates a group following list membership and maps selected toggle user data.
    public static <T extends @Nullable Object> ObjectProperty<T> createSelectedItemPropertyFor(ObservableList<? extends Toggle> items, Class<T> userdataType) {
        return selectedItemPropertyFor(new AutomatedToggleGroup(items), userdataType);
    }

    /// Returns a cached typed user-data selection property for the group.
    @SuppressWarnings("unchecked")
    public static <T extends @Nullable Object> ObjectProperty<T> selectedItemPropertyFor(ToggleGroup toggleGroup, Class<T> userdataType) {
        return (ObjectProperty<T>) toggleGroup.getProperties().computeIfAbsent(
                pair(PROP_PREFIX + ".toggleGroup.selectedItem", userdataType),
                any -> createMappedPropertyForToggleGroup(
                        toggleGroup,
                        toggle -> toggle == null ? null : userdataType.cast(toggle.getUserData())));
    }

    /// Retains unavailable user-data selections until a matching toggle is added.
    private static <T extends @Nullable Object> ObjectProperty<T> createMappedPropertyForToggleGroup(ToggleGroup toggleGroup, Function<@Nullable Toggle, T> mapper) {
        ObjectProperty<@Nullable Toggle> selectedToggle = selectedTogglePropertyFor(toggleGroup);
        AtomicReference<@Nullable Optional<T>> pendingItemHolder = new AtomicReference<>();

        Consumer<T> itemSelector = newItem -> {
            Optional<Toggle> toggleToSelect = toggleGroup.getToggles().stream()
                    .filter(toggle -> Objects.equals(newItem, mapper.apply(toggle)))
                    .findFirst();
            if (toggleToSelect.isPresent()) {
                pendingItemHolder.set(null);
                selectedToggle.set(toggleToSelect.get());
            } else {
                // We are asked to select an nonexistent item.
                // However, this item may become available in the future.
                // So here we store it, and once the associated toggle becomes available, we will update the selection.
                pendingItemHolder.set(Optional.ofNullable(newItem));
                selectedToggle.set(null);
            }
        };

        ReadWriteComposedProperty<T> property = new ReadWriteComposedProperty<>(toggleGroup, "extra.selectedItem",
                BindingMapping.of(selectedTogglePropertyFor(toggleGroup))
                        .map(mapper),
                itemSelector);

        InvalidationListener onTogglesChanged = any -> {
            @Nullable Optional<T> pendingItem = pendingItemHolder.get();
            if (pendingItem != null) {
                itemSelector.accept(pendingItem.orElse(null));
            }
        };
        toggleGroup.getToggles().addListener(new WeakInvalidationListener(onTogglesChanged));
        property.addListener(new RetainedInvalidationListener(onTogglesChanged));

        return property;
    }
    // ====

    /// Prevents construction of this presentation utility.
    private ExtendedProperties() {
    }
}
