// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.download.DownloadProvider;
import org.jackhuang.hmcl.download.DownloadSource;
import org.jackhuang.hmcl.download.java.JavaPackageType;
import org.jackhuang.hmcl.download.java.disco.DiscoFetchJavaListTask;
import org.jackhuang.hmcl.download.java.disco.DiscoJavaDistribution;
import org.jackhuang.hmcl.download.java.disco.DiscoJavaRemoteVersion;
import org.jackhuang.hmcl.download.java.disco.DiscoRemoteFileInfo;
import org.jackhuang.hmcl.download.java.disco.DiscoResult;
import org.jackhuang.hmcl.game.GameJavaVersion;
import org.jackhuang.hmcl.java.JavaInfo;
import org.jackhuang.hmcl.java.JavaManager;
import org.jackhuang.hmcl.java.JavaRuntime;
import org.jackhuang.hmcl.task.GetTask;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.platform.NativePlatform;
import org.jackhuang.hmcl.util.platform.SystemInfo;
import org.jackhuang.hmcl.util.platform.UnsupportedPlatformException;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.tree.ArchiveFileTree;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Application entry point for Java runtime discovery and management commands.
@NotNullByDefault
public final class JavaApplication {
    /// Prefix reserved for Mojang-managed Java runtime names.
    public static final String MOJANG_JAVA_PREFIX = "mojang-";

    /// Prevents instantiation.
    private JavaApplication() {
    }

    /// Performs initial Java discovery on the calling worker thread.
    public static void initialize() {
        JavaManager.initialize();
    }

    /// Returns whether initial Java discovery has completed.
    public static boolean isInitialized() {
        return JavaManager.isInitialized();
    }

    /// Framework-independent snapshot of discovered Java runtimes.
    ///
    /// @param sorted immutable natural ordering of runtimes
    public record Snapshot(@Unmodifiable List<JavaRuntime> sorted) {
        /// Creates an immutable snapshot.
        public Snapshot {
            sorted = List.copyOf(sorted);
        }
    }

    /// Returns framework-independent Java discovery state.
    public static State<@Nullable Snapshot> allJavaState() {
        return JavaManager.allJavaState().map(snapshot -> snapshot == null ? null : new Snapshot(snapshot.sorted()));
    }

    /// Creates a task that refreshes discovered Java runtimes.
    public static Task<Void> getRefreshTask() {
        return JavaManager.getRefreshTask();
    }

    /// Creates a task that registers a Java executable.
    public static Task<JavaRuntime> getAddJavaTask(Path binary) {
        return JavaManager.getAddJavaTask(binary);
    }

    /// Creates a task that registers a Java executable from an installation home.
    ///
    /// @param home the Java installation directory containing `release` and `bin`
    public static Task<JavaRuntime> getAddJavaHomeTask(Path home) {
        return Task.composeAsync(() -> {
            Path releaseFile = home.resolve("release");
            if (Files.notExists(releaseFile)) {
                throw new IOException("Missing release file " + releaseFile);
            }
            return getAddJavaTask(home.resolve("bin").resolve(SystemInfo.CURRENT_OS.getJavaExecutable()));
        });
    }

    /// A persisted disabled Java path and its resolved filesystem presentation data.
    ///
    /// @param path the persisted executable path
    /// @param realPath the resolved executable path, or null when missing
    /// @param revealTarget the directory or file to reveal, or null when missing
    public record DisabledJavaEntry(String path, @Nullable Path realPath, @Nullable Path revealTarget) {
    }

    /// Resolves all disabled Java paths in display order.
    public static @Unmodifiable List<DisabledJavaEntry> getDisabledJavaEntries() {
        Set<String> paths = SettingsApplication.disabledJavaState().get();
        return paths.stream()
                .map(JavaApplication::describeDisabledJava)
                .sorted(Comparator.comparing((DisabledJavaEntry entry) -> entry.realPath() == null ? 0 : 1)
                        .thenComparing(DisabledJavaEntry::path))
                .toList();
    }

    /// Resolves one disabled Java path into filesystem display data.
    public static DisabledJavaEntry describeDisabledJava(String path) {
        @Nullable Path realPath = null;
        try {
            realPath = Paths.get(path).toRealPath();
        } catch (IOException ignored) {
        }

        @Nullable Path revealTarget = null;
        if (realPath != null) {
            @Nullable Path parent = realPath.getParent();
            if (parent != null
                    && parent.getParent() != null
                    && parent.getFileName() != null
                    && parent.getFileName().toString().equals("bin")
                    && Files.exists(parent.getParent().resolve("release"))) {
                revealTarget = parent.getParent();
            } else {
                revealTarget = realPath;
            }
        }
        return new DisabledJavaEntry(path, realPath, revealTarget);
    }

    /// Removes a disabled marker and starts registering the resolved executable again.
    ///
    /// @return the registration task, or a no-op task when the executable is missing
    public static Task<@Nullable JavaRuntime> restoreDisabledJava(String path) {
        DisabledJavaEntry entry = describeDisabledJava(path);
        if (entry.realPath() == null) {
            return Task.completed(null);
        }
        SettingsApplication.removeDisabledJava(path);
        return getAddJavaTask(entry.realPath());
    }

    /// Forgets a disabled Java path without touching the filesystem.
    public static void forgetDisabledJava(String path) {
        SettingsApplication.removeDisabledJava(path);
    }

    /// Creates a task that downloads and registers a Java runtime.
    public static Task<JavaRuntime> getDownloadJavaTask(DownloadSource downloadProvider, NativePlatform platform, GameJavaVersion gameJavaVersion) {
        return JavaManager.getDownloadJavaTask(DownloadApplication.requireProvider(downloadProvider), platform, gameJavaVersion);
    }

    /// Creates a task that installs and registers a Java runtime from an archive.
    public static Task<JavaRuntime> getInstallJavaTask(NativePlatform platform, String name, Map<String, Object> update, Path archiveFile) {
        return JavaManager.getInstallJavaTask(platform, name, update, archiveFile);
    }

    /// Creates a task that installs a downloaded Java archive and removes the temporary archive afterwards.
    public static Task<JavaRuntime> getInstallDownloadedJavaTask(NativePlatform platform, String name, Map<String, Object> update, Path archiveFile) {
        return getInstallJavaTask(platform, name, update, archiveFile).whenCompleteAsync((ignored, exception) -> {
            try {
                Files.delete(archiveFile);
            } catch (IOException e) {
                LOG.warning("Failed to delete file: " + archiveFile, e);
            }
        });
    }

    /// Creates a task that unregisters and removes a managed Java runtime.
    public static Task<Void> getUninstallJavaTask(JavaRuntime java) {
        return JavaManager.getUninstallJavaTask(java);
    }

    /// Returns whether the runtime platform is compatible with this launcher.
    public static boolean isCompatible(NativePlatform platform) {
        return JavaManager.isCompatible(platform);
    }

    /// Returns whether a managed runtime with the given name is installed.
    public static boolean isInstalled(NativePlatform platform, String name) {
        return JavaManager.REPOSITORY.isInstalled(platform, name);
    }

    /// Returns whether a managed runtime for the given game Java version is installed.
    public static boolean isInstalled(NativePlatform platform, GameJavaVersion gameJavaVersion) {
        return JavaManager.REPOSITORY.isInstalled(platform, gameJavaVersion);
    }

    /// Unregisters the supplied runtime.
    public static void removeJava(JavaRuntime java) throws InterruptedException {
        JavaManager.removeJava(java);
    }

    /// Returns Mojang Java versions supported on the platform.
    public static @Unmodifiable List<GameJavaVersion> getSupportedJavaVersions(NativePlatform platform) {
        return List.copyOf(GameJavaVersion.getSupportedVersions(platform));
    }

    /// Framework-independent selectable Java distribution.
    public static final class DistributionOption {
        /// The backing distribution implementation, kept inside the application boundary.
        private final DiscoJavaDistribution implementation;

        /// Creates an option for a supported distribution.
        private DistributionOption(DiscoJavaDistribution implementation) {
            this.implementation = implementation;
        }

        /// Returns the stable distribution identifier.
        public String id() {
            return implementation.getApiParameter();
        }

        /// Returns the localized distribution display name.
        public String displayName() {
            return implementation.getDisplayName();
        }

        /// Returns the backing implementation for application-internal commands.
        private DiscoJavaDistribution implementation() {
            return implementation;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof DistributionOption that && Objects.equals(id(), that.id());
        }

        @Override
        public int hashCode() {
            return id().hashCode();
        }
    }

    /// Framework-independent downloadable Java version.
    public static final class JavaDownloadVersion {
        /// The backing remote version, kept inside the application boundary.
        private final DiscoJavaRemoteVersion implementation;
        /// The distribution identifier.
        private final String distribution;
        /// The distribution display name.
        private final String distributionName;
        /// The distribution-specific version string.
        private final String distributionVersion;
        /// The Java version string.
        private final String javaVersion;
        /// The JDK feature version.
        private final int jdkVersion;
        /// Whether this version is a long-term support release.
        private final boolean lts;
        /// The archive file extension.
        private final String archiveType;

        /// Creates a version record from a distribution implementation.
        private JavaDownloadVersion(DiscoJavaRemoteVersion implementation) {
            this.implementation = implementation;
            this.distribution = implementation.getDistribution();
            this.distributionName = resolveDistributionName(implementation.getDistribution());
            this.distributionVersion = implementation.getDistributionVersion();
            this.javaVersion = implementation.getJavaVersion();
            this.jdkVersion = implementation.getJdkVersion();
            this.lts = implementation.isLTS();
            this.archiveType = implementation.getArchiveType();
        }

        /// Resolves a distribution display name from its persisted identifier.
        private static String resolveDistributionName(String distribution) {
            DiscoJavaDistribution value = DiscoJavaDistribution.of(distribution);
            return value != null ? value.getDisplayName() : distribution;
        }

        /// Returns the backing implementation for application-internal commands.
        private DiscoJavaRemoteVersion implementation() {
            return implementation;
        }

        /// Returns the distribution identifier.
        public String distribution() {
            return distribution;
        }

        /// Returns the distribution display name.
        public String distributionName() {
            return distributionName;
        }

        /// Returns the distribution-specific version string.
        public String distributionVersion() {
            return distributionVersion;
        }

        /// Returns the Java version string.
        public String javaVersion() {
            return javaVersion;
        }

        /// Returns the JDK feature version.
        public int jdkVersion() {
            return jdkVersion;
        }

        /// Returns whether this version is a long-term support release.
        public boolean isLTS() {
            return lts;
        }

        /// Returns the archive file extension.
        public String archiveType() {
            return archiveType;
        }
    }

    /// Returns downloadable Java distributions supported on the platform.
    public static @Unmodifiable List<DistributionOption> getSupportedDistributions(NativePlatform platform) {
        List<DistributionOption> result = new ArrayList<>();
        for (DiscoJavaDistribution distribution : DiscoJavaDistribution.values()) {
            if (distribution.isSupport(platform)) {
                result.add(new DistributionOption(distribution));
            }
        }
        return List.copyOf(result);
    }

    /// Loads and filters the versions offered by a Java distribution.
    public static Task<Map<JavaPackageType, List<JavaDownloadVersion>>> getDiscoJavaVersionsTask(
            DownloadSource downloadProvider, DistributionOption distribution, NativePlatform platform) {
        return new DiscoFetchJavaListTask(DownloadApplication.requireProvider(downloadProvider), distribution.implementation(), platform)
                .setExecutor(Schedulers.io())
                .thenApplyAsync(versions -> {
                    EnumMap<JavaPackageType, List<JavaDownloadVersion>> result = new EnumMap<>(JavaPackageType.class);
                    for (Map.Entry<JavaPackageType, TreeMap<Integer, DiscoJavaRemoteVersion>> entry : versions.entrySet()) {
                        List<JavaDownloadVersion> selected = new ArrayList<>();
                        for (DiscoJavaRemoteVersion version : entry.getValue().values()) {
                            if (version.isLTS()
                                    || version.getJdkVersion() == entry.getValue().lastKey()
                                    || version.getJdkVersion() == 16) {
                                selected.add(new JavaDownloadVersion(version));
                            }
                        }
                        Collections.reverse(selected);
                        result.put(entry.getKey(), List.copyOf(selected));
                    }
                    return result;
                });
    }

    /// Result of preparing a distribution Java archive for installation.
    ///
    /// @param archiveFile downloaded archive on a temporary path
    /// @param info runtime metadata
    /// @param version remote version used for display
    /// @param updateInfo metadata persisted with the installed runtime
    /// @param defaultName suggested runtime name
    public record DiscoJavaDownload(Path archiveFile, JavaInfo info, JavaDownloadVersion version,
                                    @Unmodifiable Map<String, Object> updateInfo, String defaultName) {
        /// Creates an immutable download result.
        public DiscoJavaDownload {
            updateInfo = Map.copyOf(updateInfo);
        }
    }

    /// Downloads a distribution Java package and prepares its installation metadata.
    public static Task<DiscoJavaDownload> downloadDiscoJava(DownloadSource downloadProvider, NativePlatform platform,
                                                            DistributionOption distribution, JavaDownloadVersion version,
                                                            JavaPackageType packageType) {
        DownloadProvider provider = DownloadApplication.requireProvider(downloadProvider);
        DiscoJavaDistribution rawDistribution = distribution.implementation();
        DiscoJavaRemoteVersion rawVersion = version.implementation();
        return new GetTask(provider.getDownloadCandidates(rawVersion.getLinks().pkgInfoUri()))
                .setExecutor(Schedulers.io())
                .thenComposeAsync(json -> {
                    DiscoResult<DiscoRemoteFileInfo> result = JsonUtils.fromNonNullJson(json,
                            DiscoResult.typeOf(DiscoRemoteFileInfo.class));
                    if (result.getResult().size() != 1) {
                        throw new IOException("Illegal result: " + json);
                    }

                    DiscoRemoteFileInfo fileInfo = result.getResult().get(0);
                    if (StringUtils.isNotBlank(fileInfo.checksumType())
                            && !fileInfo.checksumType().equals("sha1")
                            && !fileInfo.checksumType().equals("sha256")
                            && !fileInfo.checksumType().equals("md5")) {
                        throw new IOException("Unsupported checksum type: " + fileInfo.checksumType());
                    }
                    if (StringUtils.isBlank(fileInfo.directDownloadUri())) {
                        throw new IOException("Missing download URI: " + json);
                    }

                    Path targetFile = Files.createTempFile("hmcl-java-", "." + rawVersion.getArchiveType());
                    targetFile.toFile().deleteOnExit();

                    Task<DownloadApplication.IntegrityCheck> getIntegrityCheck;
                    if (StringUtils.isNotBlank(fileInfo.checksum())) {
                        getIntegrityCheck = Task.completed(new DownloadApplication.IntegrityCheck(
                                fileInfo.checksumType(), fileInfo.checksum()));
                    } else if (StringUtils.isNotBlank(fileInfo.checksumUri())) {
                        getIntegrityCheck = new GetTask(provider.getDownloadCandidates(fileInfo.checksumUri()))
                                .thenApplyAsync(checksum -> {
                                    checksum = checksum.trim();
                                    int idx = checksum.indexOf(' ');
                                    if (idx > 0) {
                                        checksum = checksum.substring(0, idx);
                                    }
                                    return new DownloadApplication.IntegrityCheck(fileInfo.checksumType(), checksum);
                                });
                    } else {
                        getIntegrityCheck = Task.completed(null);
                    }

                    return getIntegrityCheck.thenComposeAsync(integrityCheck ->
                            DownloadApplication.downloadFile(
                                    provider.getDownloadCandidates(fileInfo.directDownloadUri()),
                                    fileInfo.fileName(), targetFile, integrityCheck))
                            .thenApplyAsync(ignored -> targetFile);
                })
                .thenApplyAsync(targetFile -> {
                    String javaVersion = rawVersion.getJavaVersion();
                    JavaInfo info = new JavaInfo(platform, javaVersion, rawDistribution.getVendor());

                    Map<String, Object> updateInfo = new java.util.LinkedHashMap<>();
                    updateInfo.put("type", "disco");
                    updateInfo.put("info", rawVersion);

                    int idx = javaVersion.indexOf('+');
                    if (idx > 0) {
                        javaVersion = javaVersion.substring(0, idx);
                    }
                    String defaultName = rawDistribution.getApiParameter() + "-" + javaVersion + "-"
                            + packageType.name().toLowerCase(Locale.ROOT);
                    return new DiscoJavaDownload(targetFile, info, version, updateInfo, defaultName);
                });
    }

    /// Inspects a Java archive before installation.
    public static JavaArchiveInfo inspectJavaArchive(Path archiveFile) throws IOException, UnsupportedPlatformException {
        try (ArchiveFileTree<?, ?> tree = ArchiveFileTree.open(archiveFile)) {
            JavaInfo info = JavaInfo.fromArchive(tree);
            if (!isCompatible(info.getPlatform())) {
                throw new UnsupportedPlatformException(info.getPlatform().toString());
            }
            return new JavaArchiveInfo(tree.getRoot().getSubDirs().keySet().iterator().next(), info);
        }
    }

    /// Root directory and metadata of an inspected Java archive.
    ///
    /// @param rootName top-level archive directory
    /// @param info runtime metadata
    public record JavaArchiveInfo(String rootName, JavaInfo info) {
    }
}
