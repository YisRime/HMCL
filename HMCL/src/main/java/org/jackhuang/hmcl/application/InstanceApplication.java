// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.download.DefaultDependencyManager;
import org.jackhuang.hmcl.download.game.GameAssetDownloadTask;
import org.jackhuang.hmcl.download.game.GameDownloadTask;
import org.jackhuang.hmcl.download.game.GameLibrariesTask;
import org.jackhuang.hmcl.game.GameComponentType;
import org.jackhuang.hmcl.game.GameInstanceID;
import org.jackhuang.hmcl.game.GameInstanceManifest;
import org.jackhuang.hmcl.game.GameRepositoryDraft;
import org.jackhuang.hmcl.game.HMCLGameRepository;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.util.platform.NativePlatform;
import org.jackhuang.hmcl.util.platform.hardware.PhysicalMemoryStatus;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Application commands for game-instance lifecycle and maintenance operations.
///
/// UI callers provide prompts and progress presentation; filesystem changes, repository
/// publication and selection updates remain in this framework-neutral boundary.
@NotNullByDefault
public final class InstanceApplication {
    /// Prevents instantiation of this command namespace.
    private InstanceApplication() {
    }

    /// Discovered component entry not covered by the conventional installer list.
    ///
    /// @param componentType the component type
    /// @param version the detected version
    public record ComponentMark(GameComponentType componentType, String version) {
    }

    /// Returns additional component marks detected for an instance.
    public static @Unmodifiable List<ComponentMark> getComponentMarks(ManagedGameInstance instance) {
        List<ComponentMark> marks = new ArrayList<>();
        for (var mark : instance.getAnalyzer()) {
            marks.add(new ComponentMark(mark.componentType(), mark.version()));
        }
        return List.copyOf(marks);
    }

    /// Returns whether the instance has no untracked files for a component type.
    public static boolean isComponentClear(ManagedGameInstance instance, GameComponentType componentType) {
        return instance.getAnalyzer().isClear(componentType);
    }

    /// Creates a task that removes a component from an instance.
    public static Task<?> removeComponent(ManagedGameInstance instance, GameComponentType componentType) {
        ManagedGameRepository repository = instance.getRepository();
        DefaultDependencyManager dependency = repository.getDependency();
        return dependency.updateInstanceAsync(instance.getId(), published ->
                dependency.removeComponentAsync(published, componentType));
    }

    /// Creates a task that installs a local component installer into an instance.
    public static Task<?> installComponentLocal(ManagedGameInstance instance, Path file) {
        ManagedGameRepository repository = instance.getRepository();
        DefaultDependencyManager dependency = repository.getDependency();
        return dependency.updateInstanceAsync(instance.getId(), published ->
                dependency.installComponentLocalAsync(published, file));
    }

    /// Returns whether a string is a valid instance id.
    ///
    /// @param id the candidate instance id
    /// @return whether the id is valid
    public static boolean isValidInstanceId(String id) {
        return HMCLGameRepository.isValidInstanceId(id);
    }

    /// Returns whether an instance id conflicts with an existing instance in the repository.
    ///
    /// @param repository the target repository
    /// @param id the candidate instance id
    /// @return whether the id conflicts with an existing instance
    public static boolean instanceIdConflicts(ManagedGameRepository repository, String id) {
        return repository.instanceIdConflicts(id);
    }

    /// Returns the automatically allocated memory for the given memory status and platform.
    ///
    /// @param memoryStatus the physical memory status
    /// @param platform the target platform
    /// @return the allocated memory in bytes, or `-1` when no allocation is possible
    public static long getAutoAllocatedMemory(PhysicalMemoryStatus memoryStatus, NativePlatform platform) {
        return HMCLGameRepository.getAutoAllocatedMemory(memoryStatus, platform);
    }

    /// Creates a task that removes an instance from the repository and disk.
    ///
    /// @param gameInstance the instance to remove
    /// @return a task reporting whether removal succeeded
    public static Task<Boolean> deleteInstance(ManagedGameInstance gameInstance) {
        ManagedGameRepository repository = gameInstance.getRepository();
        GameInstanceID instanceId = gameInstance.getId();
        return Task.supplyAsync(Schedulers.io(), () -> repository.removeInstanceFromDisk(instanceId));
    }

    /// Renames an instance and schedules a repository refresh that selects the renamed entry.
    ///
    /// @param gameInstance the instance to rename
    /// @param newInstanceId the destination id
    /// @return whether the synchronous rename succeeded
    public static boolean renameInstance(ManagedGameInstance gameInstance, GameInstanceID newInstanceId) {
        ManagedGameRepository repository = gameInstance.getRepository();
        GameInstanceID oldInstanceId = gameInstance.getId();
        if (!repository.renameInstance(oldInstanceId, newInstanceId)) {
            return false;
        }
        repository.refreshAsync().thenRunAsync(Schedulers.io(), () -> {
            if (repository.hasInstance(newInstanceId)) {
                repository.setSelectedInstance(repository.getInstance(newInstanceId));
            }
        }).start();
        return true;
    }

    /// Creates a task that duplicates an instance and refreshes the repository.
    ///
    /// If copying fails before the destination was registered, the incomplete destination is removed
    /// to preserve the previous cleanup behavior.
    ///
    /// @param gameInstance the source instance
    /// @param newInstanceId the destination id
    /// @param copySaves whether saved worlds should be copied
    /// @return a task reporting success
    public static Task<Boolean> duplicateInstance(ManagedGameInstance gameInstance, GameInstanceID newInstanceId, boolean copySaves) {
        ManagedGameRepository repository = gameInstance.getRepository();
        GameInstanceID instanceId = gameInstance.getId();
        return Task.supplyAsync(Schedulers.io(), () -> {
            try {
                repository.duplicateInstance(instanceId, newInstanceId, copySaves);
                return true;
            } catch (Throwable failure) {
                if (!repository.instanceIdConflicts(newInstanceId)) {
                    repository.removeInstanceFromDisk(newInstanceId);
                }
                throw failure;
            }
        }).thenComposeAsync(Schedulers.io(), ignored -> repository.refreshAsync().thenSupply(() -> true));
    }

    /// Creates a task that forces an asset-index check for the supplied instance.
    ///
    /// @param gameInstance the instance whose assets should be checked
    /// @return the asset download task
    public static Task<?> updateGameAssets(ManagedGameInstance gameInstance) {
        return new GameAssetDownloadTask(
                gameInstance.getRepository().getDependency(),
                gameInstance.getResolvedManifest(),
                GameAssetDownloadTask.DOWNLOAD_INDEX_FORCIBLY,
                true);
    }

    /// Creates a task that deletes the repository's shared libraries directory.
    ///
    /// @param repository the repository whose libraries are removed
    /// @return a task that completes when deletion has been attempted
    public static Task<@Nullable Void> clearLibraries(ManagedGameRepository repository) {
        Path libraries = repository.getBaseDirectory().resolve("libraries");
        return Task.runAsync(Schedulers.io(), () -> FileUtils.deleteDirectoryQuietly(libraries));
    }

    /// Creates a task that deletes shared assets and the instance's resource directory.
    ///
    /// @param repository the repository whose shared assets are removed
    /// @param gameInstance the instance whose resources are removed, or null
    /// @return a task that completes when deletion has been attempted
    public static Task<@Nullable Void> clearAssets(ManagedGameRepository repository, @Nullable ManagedGameInstance gameInstance) {
        Path assetsDir = repository.getBaseDirectory().resolve("assets");
        Path resourcesDir = gameInstance != null ? gameInstance.getRunDirectory().resolve("resources") : null;
        return Task.runAsync(Schedulers.io(), () -> {
            FileUtils.deleteDirectoryQuietly(assetsDir);
            if (resourcesDir != null) {
                FileUtils.deleteDirectoryQuietly(resourcesDir);
            }
        });
    }

    /// Removes logs and crash reports for the instance and repository.
    ///
    /// @param gameInstance the instance to clean
    public static void cleanInstance(ManagedGameInstance gameInstance) {
        ManagedGameRepository repository = gameInstance.getRepository();
        GameInstanceID instanceId = gameInstance.getId();
        try {
            repository.clean(instanceId);
        } catch (IOException e) {
            LOG.warning("Unable to clean game directory", e);
        }
    }

    /// Reads and validates a game manifest before installing it from JSON.
    ///
    /// @param file the manifest file
    /// @return the parsed manifest
    /// @throws IOException if the file cannot be read
    /// @throws IllegalArgumentException if the manifest is missing or inherits another manifest
    public static GameInstanceManifest readInstallManifest(Path file) throws IOException {
        GameInstanceManifest manifest = JsonUtils.fromJsonFile(file, GameInstanceManifest.class);
        if (manifest == null) {
            throw new IllegalArgumentException("Missing game manifest");
        }
        if (manifest.inheritsFrom() != null) {
            throw new IllegalArgumentException("Game manifest inherits from another manifest");
        }
        return manifest;
    }

    /// Creates a task that installs a standalone game manifest from JSON.
    ///
    /// The task uses one repository draft, downloads the game, assets and libraries, commits the
    /// manifest and selects the installed instance. On failure it aborts any open draft.
    ///
    /// @param repository the target repository
    /// @param manifest the validated manifest
    /// @param instanceId the destination instance id
    /// @return a task reporting whether installation succeeded
    public static Task<Boolean> installFromJson(ManagedGameRepository repository, GameInstanceManifest manifest, GameInstanceID instanceId) {
        DefaultDependencyManager dependencyManager = repository.getDependency();
        GameInstanceManifest newManifest = manifest.withId(instanceId).withJar(instanceId);
        GameDownloadTask gameDownloadTask = new GameDownloadTask(dependencyManager, newManifest);
        AtomicReference<@Nullable GameRepositoryDraft> activeDraft = new AtomicReference<>();

        return Task.supplyAsync(Schedulers.io(), () -> {
                    GameRepositoryDraft draft = repository.openDraft();
                    activeDraft.set(draft);
                    return draft;
                })
                .thenComposeAsync(Schedulers.io(), draft -> Task.allOf(
                        gameDownloadTask,
                        Task.allOf(
                                new GameAssetDownloadTask(
                                        dependencyManager,
                                        newManifest,
                                        GameAssetDownloadTask.DOWNLOAD_INDEX_FORCIBLY,
                                        true),
                                new GameLibrariesTask(dependencyManager, newManifest, true))
                                .handle((ignored, failure) -> null)))
                .thenAcceptAsync(Schedulers.io(), ignored -> {
                    GameRepositoryDraft draft = activeDraft.get();
                    if (draft == null) {
                        throw new IllegalStateException("Game repository draft is unavailable");
                    }
                    draft.put(newManifest);
                    draft.putPrimaryJar(instanceId, gameDownloadTask.getResult());
                    draft.commit();
                })
                .whenCompleteAsync((ignored, exception) -> {
                    GameRepositoryDraft draft = activeDraft.getAndSet(null);
                    if (draft != null && draft.isOpen()) {
                        draft.abort();
                    }
                })
                .whenCompleteAsync(Schedulers.io(), (ignored, exception) -> {
                    if (exception == null) {
                        repository.setSelectedInstance(repository.getInstance(instanceId));
                    }
                })
                .thenSupply(() -> true);
    }

}
