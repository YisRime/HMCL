// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import org.jackhuang.hmcl.application.GameDirectoryManager;
import javafx.beans.value.ObservableValue;
import javafx.collections.ObservableList;
import org.jackhuang.hmcl.application.ManagedGameInstance;
import org.jackhuang.hmcl.application.ManagedGameRepository;
import org.jackhuang.hmcl.application.ManagedGameRepositorySnapshot;
import org.jackhuang.hmcl.setting.GameDirectory;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

import java.util.function.Consumer;

/// Launcher-lifetime JavaFX views of directory selection; initialize and use on the FX thread.
/// Business publishers never wait for these views, and background changes coalesce to current values.
@NotNullByDefault
public final class GameDirectoryBindings {
    /// UI projection of the selected directory.
    private static final FXStateBinding<@Nullable GameDirectory> selectedDirectory =
            new FXStateBinding<>(GameDirectoryManager.selectedGameDirectoryState());
    /// UI projection of the selected instance.
    private static final FXStateBinding<@Nullable ManagedGameInstance> selectedInstance =
            new FXStateBinding<>(GameDirectoryManager.selectedInstanceState());
    /// UI projection that detaches the previous repository after a directory switch.
    private static final FXStateBinding<@Nullable ManagedGameRepositorySnapshot> snapshot =
            new FXStateBinding<>(GameDirectoryManager.selectedSnapshotState());
    /// Read-only observable directory list owned by the presentation layer.
    private static final FXStateList<GameDirectory> directories =
            new FXStateList<>(GameDirectoryManager.gameDirectoriesState());

    /// Prevents construction of the shared presentation views.
    private GameDirectoryBindings() {
    }

    /// Returns the FX-thread projection of directory selection.
    public static ObservableValue<@Nullable GameDirectory> selectedGameDirectoryProperty() {
        return selectedDirectory;
    }

    /// Returns the FX-thread projection of the selected instance.
    public static ObservableValue<@Nullable ManagedGameInstance> selectedInstanceProperty() {
        return selectedInstance;
    }

    /// Returns the FX-thread projection of the selected repository snapshot.
    public static ObservableValue<@Nullable ManagedGameRepositorySnapshot> snapshotProperty() {
        return snapshot;
    }

    /// Returns read-only directory entries for JavaFX list bindings.
    public static @UnmodifiableView ObservableList<GameDirectory> getGameDirectories() {
        return directories;
    }

    /// Registers launcher-lifetime page refreshes, including the current loaded repository.
    public static void registerVersionsListener(Consumer<ManagedGameRepository> listener) {
        snapshot.addListener((observable, previous, current) -> notifyLoaded(listener));
        notifyLoaded(listener);
    }

    /// Calls a page only for the current loaded repository, after state was dispatched to FX.
    private static void notifyLoaded(Consumer<ManagedGameRepository> listener) {
        ManagedGameRepository repository = GameDirectoryManager.getSelectedRepository();
        if (repository.isLoaded())
            listener.accept(repository);
    }
}
