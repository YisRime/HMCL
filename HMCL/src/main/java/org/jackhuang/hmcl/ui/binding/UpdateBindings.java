// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import org.jackhuang.hmcl.application.UpdateApplication;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.upgrade.UpdatePromptController;
import org.jackhuang.hmcl.upgrade.RemoteVersion;
import org.jackhuang.hmcl.upgrade.UpdateChannel;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Adapts neutral update-check status to JavaFX read-only properties.
///
/// The adapter owns the JavaFX status projections and dispatches source changes through
/// [FXStateBinding]. The update implementation is supplied explicitly by launcher composition.
@NotNullByDefault
public final class UpdateBindings {
    /// Lazily created launcher-lifetime adapter.
    private static @Nullable UpdateBindings current;

    private final UpdateApplication application;
    /// Neutral status projection retained by this adapter.
    private final FXStateBinding<UpdateApplication.UpdateStatus> status;
    /// Latest remote version projection.
    private final ReadOnlyObjectWrapper<@Nullable RemoteVersion> latestVersion = new ReadOnlyObjectWrapper<>();
    /// Whether the latest version should be offered.
    private final ReadOnlyBooleanWrapper outdated = new ReadOnlyBooleanWrapper();
    /// Whether a network check is currently running.
    private final ReadOnlyBooleanWrapper checking = new ReadOnlyBooleanWrapper();
    /// Last check error, if any.
    private final ReadOnlyObjectWrapper<@Nullable Throwable> error = new ReadOnlyObjectWrapper<>();

    /// Returns the FX-thread adapter for the composed update application.
    public static void initialize(UpdateApplication application) {
        FXUtils.checkFxUserThread();
        if (current != null && current.application == application) {
            return;
        }
        if (current != null) {
            current.close();
        }
        current = new UpdateBindings(application);
    }

    /// Returns the initialized FX-thread adapter.
    private static UpdateBindings current() {
        FXUtils.checkFxUserThread();
        return java.util.Objects.requireNonNull(current, "Update bindings are not initialized");
    }

    /// Creates the status bridge and initializes all JavaFX projections from one snapshot.
    private UpdateBindings(UpdateApplication application) {
        this.application = application;
        status = new FXStateBinding<>(application.statusState());
        status.addListener(observable -> refresh());
        refresh();
    }

    /// Copies the latest neutral snapshot into the JavaFX projections.
    private void refresh() {
        UpdateApplication.UpdateStatus value = status.get();
        latestVersion.set(value.latestVersion());
        outdated.set(value.outdated());
        checking.set(value.checking());
        error.set(value.error());
    }

    /// Disposes the FX bridge when launcher composition replaces the application service.
    private void close() {
        status.dispose();
    }

    /// Returns the latest-version property for controls and bindings.
    public static ReadOnlyObjectProperty<@Nullable RemoteVersion> latestVersionProperty() {
        return current().latestVersion.getReadOnlyProperty();
    }

    /// Returns whether an update is available.
    public static ReadOnlyBooleanProperty outdatedProperty() {
        return current().outdated.getReadOnlyProperty();
    }

    /// Returns whether an update check is in progress.
    public static ReadOnlyBooleanProperty checkingUpdateProperty() {
        return current().checking.getReadOnlyProperty();
    }

    /// Returns the last update-check error, if any.
    public static ReadOnlyObjectProperty<@Nullable Throwable> errorProperty() {
        return current().error.getReadOnlyProperty();
    }

    /// Returns the latest fetched version, or null when no version is available.
    public static @Nullable RemoteVersion getLatestVersion() {
        FXUtils.checkFxUserThread();
        return current == null ? null : current.latestVersion.get();
    }

    /// Returns whether the latest fetched version should be offered.
    public static boolean isOutdated() {
        FXUtils.checkFxUserThread();
        return current != null && current.outdated.get();
    }

    /// Returns whether an update request is currently running.
    public static boolean isCheckingUpdate() {
        FXUtils.checkFxUserThread();
        return current != null && current.checking.get();
    }

    /// Requests a neutral update check from a UI control.
    public static void requestCheckUpdate(UpdateChannel channel, boolean preview) {
        FXUtils.checkFxUserThread();
        current().application.requestCheckUpdate(channel, preview);
    }

    /// Starts the confirmation flow for a selected update using the composed application.
    public static void updateFrom(RemoteVersion version) {
        FXUtils.checkFxUserThread();
        UpdatePromptController.updateFrom(version, current().application);
    }
}
