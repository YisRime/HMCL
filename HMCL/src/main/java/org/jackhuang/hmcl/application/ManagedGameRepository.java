// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.download.DefaultDependencyManager;
import org.jackhuang.hmcl.download.DownloadProvider;
import org.jackhuang.hmcl.game.GameInstanceID;
import org.jackhuang.hmcl.game.GameRepository;
import org.jackhuang.hmcl.game.GameRepositoryLayout;
import org.jackhuang.hmcl.game.GameRepositorySnapshot;
import org.jackhuang.hmcl.game.NoSuchGameInstanceException;
import org.jackhuang.hmcl.setting.GameDirectory;
import org.jackhuang.hmcl.setting.GameSettings;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.stream.Stream;

/// Application contract for a repository of HMCL-managed game instances.
///
/// Implementations publish immutable snapshots and own selection, settings and maintenance
/// operations. Presentation code reads snapshots and state through this contract.
@NotNullByDefault
public interface ManagedGameRepository extends GameRepository {
    /// Returns the layout used by this repository.
    @Override
    GameRepositoryLayout getLayout();

    /// Returns the current immutable snapshot.
    @Override
    ManagedGameRepositorySnapshot getSnapshot();

    /// Returns framework-independent state for immutable snapshots.
    State<? extends GameRepositorySnapshot> snapshotState();

    /// Returns whether the initial repository load has completed.
    boolean isLoaded();

    /// Returns the indexed instance for the given id.
    @Override
    ManagedGameInstance getInstance(GameInstanceID id) throws NoSuchGameInstanceException;

    /// Returns the indexed instance for the given id, or `null` when absent.
    @Nullable ManagedGameInstance findInstance(GameInstanceID id);

    /// Returns the persistent game directory.
    GameDirectory getGameDirectory();

    /// Returns the selected instance state.
    State<@Nullable ManagedGameInstance> selectedInstanceState();

    /// Returns the currently selected instance, or `null` when none is selected.
    @Nullable ManagedGameInstance getSelectedInstance();

    /// Persists the selected instance.
    void setSelectedInstance(@Nullable ManagedGameInstance instance);

    /// Restores a valid selected instance after instances are loaded.
    void refreshSelectedInstance();

    /// Returns a dependency manager using the currently selected download provider.
    DefaultDependencyManager getDependency();

    /// Returns a dependency manager using the given download provider.
    DefaultDependencyManager getDependency(DownloadProvider downloadProvider);

    /// Returns the instances shown in the game list.
    Stream<? extends ManagedGameInstance> getDisplayInstances();

    /// Changes the repository base directory.
    void changeDirectory(Path newDirectory);

    /// Removes the files owned by an instance.
    void clean(GameInstanceID instanceId) throws IOException;

    /// Removes an instance's directory from disk and returns whether removal succeeded.
    boolean removeInstanceFromDisk(GameInstanceID instanceId);

    /// Returns the HMCL modpack configuration file for an instance id.
    Path getModpackConfigurationFile(GameInstanceID instanceId);

    /// Duplicates an instance.
    void duplicateInstance(GameInstanceID srcId, GameInstanceID dstId, boolean copySaves) throws IOException;

    /// Returns instance-local settings for the given id, creating them when possible.
    @Nullable GameSettings.Instance getInstanceGameSettingsOrCreate(GameInstanceID instanceId);

    /// Returns instance-local settings for the given id.
    @Nullable GameSettings.Instance getInstanceGameSettings(GameInstanceID instanceId);

    /// Returns the explicit parent preset, falling back to the default preset.
    GameSettings.Preset getParentGameSettings(@Nullable GameSettings.Instance instance);

    /// Resolves effective settings for the given id.
    GameSettings.Effective getEffectiveGameSettings(GameInstanceID instanceId);

    /// Returns whether a new instance should use an isolated running directory.
    boolean shouldIsolateNewInstance(boolean modded);

    /// Returns whether the string conflicts with an existing instance id.
    boolean instanceIdConflicts(String instanceId);

    /// Returns whether the id conflicts with an existing instance.
    boolean instanceIdConflicts(GameInstanceID id);
}
