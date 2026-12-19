// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.addon.mod.ModManager;
import org.jackhuang.hmcl.addon.resourcepack.ResourcePackManager;
import org.jackhuang.hmcl.game.GameInstance;
import org.jackhuang.hmcl.game.GameInstanceIcon;
import org.jackhuang.hmcl.game.GameRepositoryLayout;
import org.jackhuang.hmcl.game.LaunchOptions;
import org.jackhuang.hmcl.java.JavaRuntime;
import org.jackhuang.hmcl.modpack.ModpackConfiguration;
import org.jackhuang.hmcl.setting.GameSettings;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/// Application contract for an HMCL-managed game instance used by presentation code.
///
/// The contract exposes framework-independent instance data, settings, icon sources and
/// maintenance operations. Implementations own persistence, migration and snapshot binding.
@NotNullByDefault
public interface ManagedGameInstance extends GameInstance {
    /// Returns the owning repository through the application contract.
    @Override
    ManagedGameRepository getRepository();

    /// Returns the repository layout for this instance.
    @Override
    GameRepositoryLayout getLayout();

    /// Returns whether this instance contains an HMCL modpack configuration.
    boolean isModpack();

    /// Reads the HMCL modpack configuration, or returns `null` when absent.
    @Nullable ModpackConfiguration<?> readModpackConfiguration() throws IOException;

    /// Returns the loaded instance-local settings, or `null` when none exist.
    @Nullable GameSettings.Instance getSettings();

    /// Returns the instance-local settings, creating them when absent and writable.
    @Nullable GameSettings.Instance getSettingsOrCreate();

    /// Resolves effective settings against the selected parent preset.
    GameSettings.Effective getEffectiveSettings();

    /// Creates empty instance-local settings when absent and writable.
    @Nullable GameSettings.Instance createSettings();

    /// Returns whether the instance settings cannot be written safely.
    boolean isSettingsReadOnly();

    /// Enables instance-local running-directory isolation when settings are writable.
    void enableIsolation();

    /// Backs up and replaces an unwritable settings file when this instance still owns its settings.
    void forceOverwriteSettings();

    /// Schedules an asynchronous settings save.
    void saveSettings();

    /// Saves settings synchronously.
    void saveSettingsSync() throws IOException;

    /// Installs the supplied settings object into this instance.
    GameSettings.Instance initSettings(GameSettings.Instance setting, boolean allowSave);

    /// Returns a detached copy of the instance settings.
    GameSettings.Instance copySettings();

    /// Returns the custom icon file, or `null` when no custom icon exists.
    @Nullable Path getIconFile();

    /// Replaces the custom icon file.
    void setIconFile(Path iconFile) throws IOException;

    /// Deletes all custom icon files.
    void deleteIconFile();

    /// Returns the framework-independent icon source state.
    State<GameInstanceIcon> iconState();

    /// Returns the current icon source.
    GameInstanceIcon getIconSource();

    /// Marks the most recent launch as abnormal.
    void markLaunchedAbnormally();

    /// Removes the abnormal-launch marker and returns whether one existed.
    boolean unmarkLaunchedAbnormally();

    /// Creates launch options for this instance.
    LaunchOptions.Builder getLaunchOptions(
            JavaRuntime javaRuntime,
            Path javaExecutable,
            Path gameDir,
            List<String> javaAgents,
            List<String> javaArguments,
            boolean makeLaunchScript);

    /// Returns the mod manager for this instance snapshot member.
    ModManager getModManager();

    /// Returns the resource-pack manager for this instance snapshot member.
    ResourcePackManager getResourcePackManager();
}
