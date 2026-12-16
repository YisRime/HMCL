// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.game.GameInstanceID;
import org.jackhuang.hmcl.game.HMCLGameRepository;
import org.jackhuang.hmcl.game.ModpackHelper;
import org.jackhuang.hmcl.game.ManuallyCreatedModpackException;
import org.jackhuang.hmcl.modpack.MismatchedModpackTypeException;
import org.jackhuang.hmcl.modpack.Modpack;
import org.jackhuang.hmcl.modpack.ModpackConfiguration;
import org.jackhuang.hmcl.modpack.server.ServerModpackManifest;
import org.jackhuang.hmcl.modpack.UnsupportedModpackException;
import org.jackhuang.hmcl.task.Task;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;

/// Stable application entry points for modpack operations used by the UI.
@NotNullByDefault
public final class ModpackApplication {
    /// Prevents instantiation.
    private ModpackApplication() {
    }

    /// Checks whether an external game directory already uses the supplied name.
    public static boolean isExternalGameNameConflicts(String name) {
        return ModpackHelper.isExternalGameNameConflicts(name);
    }

    /// Checks whether the file extension identifies a supported modpack archive.
    public static boolean isFileModpackByExtension(Path file) {
        return ModpackHelper.isFileModpackByExtension(file);
    }

    /// Reads a modpack manifest from an archive.
    public static Modpack readModpackManifest(Path file) throws UnsupportedModpackException, ManuallyCreatedModpackException {
        return ModpackHelper.readModpackManifest(file);
    }

    /// Reads the saved configuration for an installed modpack.
    public static ModpackConfiguration<?> readModpackConfiguration(Path file) throws IOException {
        return ModpackHelper.readModpackConfiguration(file);
    }

    /// Creates the install task for a server-hosted modpack.
    public static Task<?> getInstallTask(HMCLGameRepository repository, ServerModpackManifest manifest, GameInstanceID instanceId, Modpack modpack) {
        return ModpackHelper.getInstallTask(repository, manifest, instanceId, modpack);
    }

    /// Creates a task for installing a manually assembled modpack archive.
    public static Task<?> getInstallManuallyCreatedModpackTask(Path zipFile, String name) {
        return ModpackHelper.getInstallManuallyCreatedModpackTask(zipFile, name);
    }

    /// Creates the install task for a local modpack archive with an optional icon URL.
    public static Task<?> getInstallTask(HMCLGameRepository repository, Path zipFile, GameInstanceID instanceId, Modpack modpack, @Nullable String iconUrl) {
        return ModpackHelper.getInstallTask(repository, zipFile, instanceId, modpack, iconUrl);
    }

    /// Creates the install task for a local modpack archive while excluding selected optional files.
    public static Task<?> getInstallTask(
            HMCLGameRepository repository,
            Path zipFile,
            GameInstanceID instanceId,
            Modpack modpack,
            @Nullable String iconUrl,
            @Nullable Set<String> excludedFiles) {
        return ModpackHelper.getInstallTask(repository, zipFile, instanceId, modpack, iconUrl, excludedFiles);
    }

    /// Creates the update task for a server-hosted modpack.
    public static Task<Void> getUpdateTask(
            HMCLGameRepository repository,
            ServerModpackManifest manifest,
            GameInstanceID instanceId,
            ModpackConfiguration<?> configuration) throws UnsupportedModpackException {
        return ModpackHelper.getUpdateTask(repository, manifest, instanceId, configuration);
    }

    /// Creates an update task for a local archive while excluding selected optional files.
    public static Task<?> getUpdateTask(
            HMCLGameRepository repository,
            Path zipFile,
            GameInstanceID instanceId,
            ModpackConfiguration<?> configuration,
            @Nullable Set<String> excludedFiles)
            throws UnsupportedModpackException, ManuallyCreatedModpackException, MismatchedModpackTypeException {
        return ModpackHelper.getUpdateTask(repository, zipFile, instanceId, configuration, excludedFiles);
    }
}
