// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.addon.RemoteAddon;
import org.jackhuang.hmcl.download.ComponentRemoteVersion;
import org.jackhuang.hmcl.download.cleanroom.CleanroomRemoteVersion;
import org.jackhuang.hmcl.download.fabric.FabricAPIRemoteVersion;
import org.jackhuang.hmcl.download.fabric.FabricRemoteVersion;
import org.jackhuang.hmcl.download.forge.ForgeRemoteVersion;
import org.jackhuang.hmcl.download.game.GameRemoteVersion;
import org.jackhuang.hmcl.download.legacyfabric.LegacyFabricAPIRemoteVersion;
import org.jackhuang.hmcl.download.legacyfabric.LegacyFabricRemoteVersion;
import org.jackhuang.hmcl.download.liteloader.LiteLoaderRemoteVersion;
import org.jackhuang.hmcl.download.neoforge.NeoForgeRemoteVersion;
import org.jackhuang.hmcl.download.optifine.OptiFineRemoteVersion;
import org.jackhuang.hmcl.download.quilt.QuiltAPIRemoteVersion;
import org.jackhuang.hmcl.download.quilt.QuiltRemoteVersion;
import org.jackhuang.hmcl.download.DefaultDependencyManager;
import org.jackhuang.hmcl.download.DefaultGameBuilder;
import org.jackhuang.hmcl.download.DownloadCandidates;
import org.jackhuang.hmcl.download.DownloadProvider;
import org.jackhuang.hmcl.download.DownloadSource;
import org.jackhuang.hmcl.download.InstallStage;
import org.jackhuang.hmcl.game.GameComponentType;
import org.jackhuang.hmcl.game.GameInstanceID;
import org.jackhuang.hmcl.game.GameInstanceManifest;
import org.jackhuang.hmcl.setting.DownloadProviders;
import org.jackhuang.hmcl.util.NativePatcher;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jackhuang.hmcl.util.platform.SystemInfo;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jackhuang.hmcl.task.FileDownloadTask;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.task.TaskStage;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Application entry point for downloads, installations and the active download provider.
@NotNullByDefault
public final class DownloadApplication {
    /// Prevents instantiation.
    private DownloadApplication() {
    }

    /// Returns the active download source as a framework-independent contract.
    public static DownloadSource getDownloadSource() {
        return DownloadProviders.getDownloadProvider();
    }

    /// Converts an application download source back to its provider implementation.
    static DownloadProvider requireProvider(DownloadSource source) {
        return (DownloadProvider) source;
    }

    /// Returns whether a download source supplies the given component type.
    public static boolean hasType(DownloadSource source, GameComponentType type) {
        return requireProvider(source).hasType(type);
    }

    /// Platform support classification for a game version, independent of the native patcher implementation.
    public enum SupportStatus {
        OFFICIAL_SUPPORTED,
        LAUNCHER_SUPPORTED,
        TRANSLATION_SUPPORTED,
        UNTESTED,
        UNSUPPORTED
    }

    /// Returns the current platform's support classification for a game version.
    public static SupportStatus checkSupportedStatus(GameVersionNumber gameVersion) {
        return switch (NativePatcher.checkSupportedStatus(gameVersion, SystemInfo.SYSTEM_PLATFORM, SystemInfo.SYSTEM_VERSION)) {
            case OFFICIAL_SUPPORTED -> SupportStatus.OFFICIAL_SUPPORTED;
            case LAUNCHER_SUPPORTED -> SupportStatus.LAUNCHER_SUPPORTED;
            case TRANSLATION_SUPPORTED -> SupportStatus.TRANSLATION_SUPPORTED;
            case UNTESTED -> SupportStatus.UNTESTED;
            case UNSUPPORTED -> SupportStatus.UNSUPPORTED;
        };
    }

    /// Queries available remote versions from a download source.
    ///
    /// The returned task materializes framework-independent version records so
    /// presentation code never depends on concrete downloader implementations.
    public static Task<List<DownloadVersion>> getVersionsAsync(
            DownloadSource source, GameComponentType type, @Nullable GameVersionNumber gameVersion, boolean refresh) {
        return requireProvider(source).getVersionsAsync(type, gameVersion, refresh)
                .thenApplyAsync(versions -> versions.stream().map(DownloadVersion::new).toList());
    }

    /// Returns the localized display name of a download version.
    public static String getDisplayVersion(DownloadVersion version) {
        return I18n.getDisplayVersion(version.implementation());
    }

    /// Returns the wiki URL for a game version, or `null` for non-game components.
    public static @Nullable String getWikiUrl(DownloadVersion version) {
        return version.implementation() instanceof GameRemoteVersion gameVersion
                ? I18n.getWikiLink(gameVersion)
                : null;
    }

    /// Returns whether the version is a game component.
    public static boolean isGameVersion(DownloadVersion version) {
        return version.implementation() instanceof GameRemoteVersion;
    }

    /// Framework-independent record of a downloadable game component version.
    public static final class DownloadVersion {
        /// The backing download implementation, kept inside the application boundary.
        private final ComponentRemoteVersion implementation;
        /// The component supplied by this version.
        private final GameComponentType componentType;
        /// The game version this component targets.
        private final GameVersionNumber gameVersion;
        /// The version identifier shown to users.
        private final String selfVersion;
        /// The full version identifier shown by some installers.
        private final String fullVersion;
        /// The release timestamp, or `null` when unknown.
        private final @Nullable Instant releaseDate;
        /// The release category exposed by the download source.
        private final Type versionType;
        /// The downloader family used for presentation classification.
        private final Kind kind;

        /// Creates a version record from a downloader implementation.
        private DownloadVersion(ComponentRemoteVersion implementation) {
            this.implementation = implementation;
            this.componentType = implementation.getComponentType();
            this.gameVersion = implementation.getGameVersion();
            this.selfVersion = implementation.getSelfVersion();
            this.fullVersion = implementation.getFullVersion();
            this.releaseDate = implementation.getReleaseDate();
            this.versionType = Type.valueOf(implementation.getVersionType().name());
            this.kind = classify(implementation);
        }

        /// Returns the backing implementation for application-internal commands.
        private ComponentRemoteVersion implementation() {
            return implementation;
        }

        /// Returns the component supplied by this version.
        public GameComponentType componentType() {
            return componentType;
        }

        /// Returns the game version this component targets.
        public GameVersionNumber gameVersion() {
            return gameVersion;
        }

        /// Returns the version identifier shown to users.
        public String selfVersion() {
            return selfVersion;
        }

        /// Returns the full version identifier.
        public String fullVersion() {
            return fullVersion;
        }

        /// Returns the release timestamp, or `null` when unknown.
        public @Nullable Instant releaseDate() {
            return releaseDate;
        }

        /// Returns the release category exposed by the download source.
        public Type versionType() {
            return versionType;
        }

        /// Returns the downloader family used for presentation classification.
        public Kind kind() {
            return kind;
        }

        /// Returns whether this version is a game component.
        public boolean isGame() {
            return kind == Kind.GAME;
        }

        /// Returns whether this version is an April Fools snapshot.
        public boolean isAprilFools() {
            return versionType == Type.SNAPSHOT && gameVersion.isAprilFools();
        }

        /// Classifies a concrete downloader version into a presentation-neutral family.
        private static Kind classify(ComponentRemoteVersion version) {
            if (version instanceof GameRemoteVersion) return Kind.GAME;
            if (version instanceof LiteLoaderRemoteVersion) return Kind.LITELOADER;
            if (version instanceof OptiFineRemoteVersion) return Kind.OPTIFINE;
            if (version instanceof ForgeRemoteVersion) return Kind.FORGE;
            if (version instanceof CleanroomRemoteVersion) return Kind.CLEANROOM;
            if (version instanceof NeoForgeRemoteVersion) return Kind.NEOFORGE;
            if (version instanceof LegacyFabricRemoteVersion || version instanceof LegacyFabricAPIRemoteVersion) return Kind.LEGACY_FABRIC;
            if (version instanceof FabricRemoteVersion || version instanceof FabricAPIRemoteVersion) return Kind.FABRIC;
            if (version instanceof QuiltRemoteVersion || version instanceof QuiltAPIRemoteVersion) return Kind.QUILT;
            return Kind.OTHER;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof DownloadVersion that
                    && componentType == that.componentType
                    && Objects.equals(selfVersion, that.selfVersion);
        }

        @Override
        public int hashCode() {
            return Objects.hash(componentType, selfVersion);
        }
    }

    /// Release categories exposed by download sources.
    public enum Type {
        /// No category was reported.
        UNCATEGORIZED,
        /// Stable release.
        RELEASE,
        /// Snapshot release.
        SNAPSHOT,
        /// Historical release.
        OLD,
        /// Pending release.
        PENDING,
        /// Unobfuscated release.
        UNOBFUSCATED
    }

    /// Presentation-neutral downloader families.
    public enum Kind {
        /// Game version.
        GAME,
        /// LiteLoader component.
        LITELOADER,
        /// OptiFine component.
        OPTIFINE,
        /// Forge component.
        FORGE,
        /// Cleanroom component.
        CLEANROOM,
        /// NeoForge component.
        NEOFORGE,
        /// Legacy Fabric component.
        LEGACY_FABRIC,
        /// Fabric component.
        FABRIC,
        /// Quilt component.
        QUILT,
        /// Other component family.
        OTHER
    }

    /// Creates a task that downloads an add-on version to the target path.
    public static Task<@Nullable Void> downloadAddonFile(DownloadSource downloadProvider, RemoteAddon.Version version, Path destination) {
        return downloadFile(downloadProvider.getDownloadCandidates(version.file().url()), version.name(), destination);
    }

    /// Prepared modpack download destination and URL candidates.
    ///
    /// @param candidates resolved download candidates
    /// @param file temporary archive destination
    public record ModpackDownload(DownloadCandidates candidates, Path file) {
    }

    /// Resolves download candidates and creates a temporary archive for a modpack version.
    public static ModpackDownload createModpackDownload(DownloadSource downloadProvider, RemoteAddon.Version version) throws IOException {
        return new ModpackDownload(
                downloadProvider.getDownloadCandidates(version.file().url()),
                Files.createTempFile("modpack", ".zip"));
    }

    /// Creates a task that downloads a file from the supplied candidates to the destination.
    public static Task<@Nullable Void> downloadFile(DownloadCandidates candidates, @Nullable String name, Path destination) {
        FileDownloadTask task = new FileDownloadTask(candidates, destination);
        task.setName(name);
        return task;
    }

    /// Creates a task that downloads a file from the supplied candidates with optional integrity checking.
    public static Task<@Nullable Void> downloadFile(DownloadCandidates candidates, @Nullable String name, Path destination, @Nullable IntegrityCheck integrityCheck) {
        FileDownloadTask.IntegrityCheck check = integrityCheck != null
                ? new FileDownloadTask.IntegrityCheck(integrityCheck.algorithm(), integrityCheck.checksum())
                : null;
        FileDownloadTask task = new FileDownloadTask(candidates, destination, check);
        task.setName(name);
        return task;
    }

    /// Creates a task that downloads a URL to the destination with optional integrity checking.
    public static Task<@Nullable Void> downloadUrlFile(String url, @Nullable String name, Path destination, FileDownloadTask.@Nullable IntegrityCheck integrityCheck) {
        FileDownloadTask task = new FileDownloadTask(url, destination, integrityCheck);
        task.setName(name);
        return task;
    }

    /// Creates a task that downloads a URL to the destination with optional integrity checking.
    public static Task<@Nullable Void> downloadUrlFile(String url, @Nullable String name, Path destination, @Nullable IntegrityCheck integrityCheck) {
        FileDownloadTask.IntegrityCheck check = integrityCheck != null
                ? new FileDownloadTask.IntegrityCheck(integrityCheck.algorithm(), integrityCheck.checksum())
                : null;
        return downloadUrlFile(url, name, destination, check);
    }

    /// Creates a task that downloads a URL to the destination.
    public static Task<@Nullable Void> downloadUrlFile(String url, Path destination) {
        return downloadUrlFile(url, null, destination, (FileDownloadTask.IntegrityCheck) null);
    }

    /// Framework-independent integrity check pair.
    ///
    /// @param algorithm checksum algorithm name
    /// @param checksum expected checksum
    public record IntegrityCheck(String algorithm, String checksum) {
    }

    /// Creates a task that installs the newest release supported by the current platform.
    ///
    /// The installed instance is returned after completion; the caller decides whether to launch it.
    public static Task<ManagedGameInstance> installLatestSupportedGame(ManagedGameRepository repository, DownloadSource downloadProvider) {
        return downloadProvider.getVersionsAsync(GameComponentType.GAME, null, false)
                .thenApplyAsync(versions -> versions.stream()
                        .filter(it -> it.getVersionType() == ComponentRemoteVersion.Type.RELEASE)
                        .filter(it -> NativePatcher.checkSupportedStatus(it.getGameVersion(), SystemInfo.SYSTEM_PLATFORM, SystemInfo.SYSTEM_VERSION) != NativePatcher.SupportStatus.UNSUPPORTED)
                        .sorted()
                        .findFirst()
                        .orElseThrow(() -> new IOException("No versions found")))
                .thenComposeAsync(version -> {
                    String gameVersion = version.getGameVersion().toString();
                    GameInstanceID instanceId = new GameInstanceID(gameVersion);
                    return installGame(repository, instanceId, gameVersion, List.of(), false).task()
                            .thenApplyAsync(ignored -> repository.getInstance(instanceId));
                });
    }

    /// Selection action that removes a component during an instance update.
    ///
    /// @param componentType the component type to remove
    public record RemoveComponentAction(GameComponentType componentType) {
    }

    /// Creates a task that updates an instance using wizard selections.
    public static Task<?> updateInstance(ManagedGameInstance instance, DownloadSource downloadProvider, Map<String, Object> selections) {
        DefaultDependencyManager dependencyManager = instance.getRepository().getDependency(requireProvider(downloadProvider));
        ArrayList<TaskStage.Hint> hints = new ArrayList<>();
        for (Object value : selections.values()) {
            if (value instanceof DownloadVersion version) {
                ComponentRemoteVersion remoteVersion = version.implementation();
                hints.add(new TaskStage.Hint(InstallStage.LIBRARIES));
                hints.add(new TaskStage.Hint(new InstallStage.Component(remoteVersion.getComponentType(), remoteVersion.getSelfVersion())));
                if (remoteVersion.getComponentType() == GameComponentType.GAME) {
                    hints.add(new TaskStage.Hint(InstallStage.ASSETS));
                }
            }
        }
        return dependencyManager.updateInstanceAsync(instance.getId(), publishedInstance -> {
            Task<GameInstanceManifest> update = Task.supplyAsync(publishedInstance::getManifest);
            for (Object value : selections.values()) {
                if (value instanceof DownloadVersion version) {
                    ComponentRemoteVersion remoteVersion = version.implementation();
                    update = update.thenComposeAsync(manifest ->
                            dependencyManager.installComponentRemoteAsync(publishedInstance, manifest, remoteVersion));
                } else if (value instanceof RemoveComponentAction removeComponentAction) {
                    update = update.thenApplyAsync(manifest -> manifest.removeComponent(removeComponentAction.componentType()));
                }
            }
            return update;
        }).withStageHints(hints);
    }

    /// Returns whether a failure is an unsupported library installer error.
    public static boolean isUnsupportedLibraryInstaller(Throwable failure) {
        return failure instanceof DefaultDependencyManager.UnsupportedLibraryInstallerException;
    }

    /// Returns whether a failure is a malformed asset-index error.
    public static boolean isAssetIndexMalformed(Throwable failure) {
        return failure instanceof org.jackhuang.hmcl.download.game.GameAssetIndexDownloadTask.GameAssetIndexMalformedException;
    }

    /// Returns whether a task row is a redundant game-install component stage.
    public static boolean isRedundantGameInstallStage(Task<?> task, @Nullable TaskStage stage) {
        return task instanceof org.jackhuang.hmcl.download.game.GameInstallTask
                && stage instanceof InstallStage.Component component
                && component.type() == GameComponentType.GAME;
    }

    /// Creates a task that downloads and installs a new game instance.
    ///
    /// The returned installation exposes a cleanup action for aborting the reserved builder.
    /// Successful completion selects the installed instance in the repository.
    public static GameInstallation installGame(ManagedGameRepository repository, GameInstanceID instanceId,
                                               String gameVersion, List<DownloadVersion> components, boolean isolated) {
        DefaultDependencyManager dependencyManager = repository.getDependency();
        AtomicReference<@Nullable DefaultGameBuilder> builderReference = new AtomicReference<>();
        Task<?> task = Task.composeAsync(() -> {
            try (DefaultGameBuilder builder = dependencyManager.newGameBuilder(instanceId)) {
                builderReference.set(builder);
                builder.component(GameComponentType.GAME, gameVersion);
                components.forEach(version -> builder.component(version.implementation()));
                if (isolated) {
                    builder.enableIsolation();
                }
                Task<?> buildTask = builder.buildAsync();
                buildTask.whenCompleteAsync(Schedulers.io(), (ignored, exception) -> {
                    if (exception == null) {
                        repository.setSelectedInstance(repository.getInstance(instanceId));
                    }
                });
                return buildTask;
            }
        });
        return new GameInstallation(task, () -> {
            @Nullable DefaultGameBuilder builder = builderReference.get();
            if (builder != null) {
                try {
                    builder.abort();
                } catch (IOException e) {
                    LOG.warning("Failed to abort game builder", e);
                }
            }
        });
    }

    /// Handle for a running or pending game installation.
    ///
    /// @param task the installation task
    /// @param abort aborts a reserved builder when installation is cancelled
    public record GameInstallation(Task<?> task, Runnable abort) {
    }
}
