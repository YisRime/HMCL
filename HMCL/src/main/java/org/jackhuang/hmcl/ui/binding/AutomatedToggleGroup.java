// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleGroup;
import org.jetbrains.annotations.NotNullByDefault;

/// Keeps toggle-group membership synchronized with a presentation list until disconnected.
@NotNullByDefault
public final class AutomatedToggleGroup extends ToggleGroup {
    /// Source membership retained while this group is connected.
    private final ObservableList<? extends Toggle> toggles;
    /// Applies removed and added toggles in source change order.
    private final ListChangeListener<Toggle> listListener;

    /// Installs initial members and observes subsequent list changes.
    public AutomatedToggleGroup(ObservableList<? extends Toggle> toggles) {
        this.toggles = toggles;
        listListener = change -> {
            while (change.next()) {
                change.getRemoved().forEach(it -> it.setToggleGroup(null));
                change.getAddedSubList().forEach(it -> it.setToggleGroup(this));
            }
        };
        toggles.addListener(listListener);
        toggles.forEach(it -> it.setToggleGroup(this));
    }

    /// Stops observing membership and clears the current toggles' group references.
    public void disconnect() {
        toggles.removeListener(listListener);
        toggles.forEach(it -> it.setToggleGroup(null));
    }
}
