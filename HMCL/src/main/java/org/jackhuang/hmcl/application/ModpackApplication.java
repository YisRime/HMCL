// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.game.GameInstanceID;
import org.jackhuang.hmcl.game.HMCLGameRepository;
import org.jackhuang.hmcl.game.ModpackHelper;
import org.jackhuang.hmcl.modpack.ModpackExportInfo;
import org.jackhuang.hmcl.modpack.ModAdviser;
import org.jackhuang.hmcl.modpack.mcbbs.McbbsModpackExportTask;
import org.jackhuang.hmcl.modpack.modrinth.ModrinthModpackExportTask;
import org.jackhuang.hmcl.modpack.server.ServerModpackExportTask;
import org.glavo.url.WebURL;
import org.jackhuang.hmcl.setting.AuthlibInjectorServerList;
import org.jackhuang.hmcl.setting.LauncherSettings;
import org.jackhuang.hmcl.game.ManuallyCreatedModpackException;
import org.jackhuang.hmcl.modpack.MismatchedModpackTypeException;
import org.jackhuang.hmcl.modpack.Modpack;
import org.jackhuang.hmcl.modpack.ModpackConfiguration;
import org.jackhuang.hmcl.modpack.ModpackManifest;
import org.jackhuang.hmcl.modpack.server.ServerModpackManifest;
import org.jackhuang.hmcl.modpack.UnsupportedModpackException;
import org.jackhuang.hmcl.task.GetTask;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.io.JarUtils;
import org.jackhuang.hmcl.util.io.Zipper;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Stable application entry points for modpack operations used by the UI.
@NotNullByDefault
public final class ModpackApplication {
    /// Export option for the MCBBS modpack format.
    public static final ModpackExportInfo.Options OPTION_MCBBS = McbbsModpackExportTask.OPTION;
    /// Export option for the Modrinth modpack format.
    public static final ModpackExportInfo.Options OPTION_MODRINTH = ModrinthModpackExportTask.OPTION;
    /// Export option for the server modpack format.
    public static final ModpackExportInfo.Options OPTION_SERVER = ServerModpackExportTask.OPTION;
    /// Font extensions bundled with an exported launcher.
    public static final @org.jetbrains.annotations.Unmodifiable List<String> EXPORT_FONT_EXTENSIONS = List.of("ttf", "otf", "woff");

    /// Prevents instantiation.
    private ModpackApplication() {
    }

    /// Returns the export option for a modpack type identifier.
    public static ModpackExportInfo.Options getExportOption(String modpackType) {
        return switch (modpackType) {
            case "mcbbs" -> OPTION_MCBBS;
            case "modrinth" -> OPTION_MODRINTH;
            case "server" -> OPTION_SERVER;
            default -> throw new IllegalArgumentException("Unrecognized modpack type " + modpackType);
        };
    }

    /// Suggests whether a file should be included in an exported modpack.
    public static ModAdviser.ModSuggestion suggestMod(String fileName, boolean isDirectory) {
        return ModAdviser.suggestMod(fileName, isDirectory);
    }

    /// One selectable node in an instance's modpack export file tree.
    ///
    /// @param name the displayed name
    /// @param path the path relative to the virtual `minecraft` root
    /// @param directory whether the node is a directory
    /// @param suggestion the adviser suggestion used to choose the initial state
    /// @param selected whether the node starts selected
    /// @param indeterminate whether the node starts partially selected
    /// @param children immutable child nodes in display order
    public record ExportFileNode(String name, String path, boolean directory,
                                 ModAdviser.ModSuggestion suggestion,
                                 boolean selected, boolean indeterminate,
                                 @Unmodifiable List<ExportFileNode> children) {
    }

    /// Builds the export file tree with hidden files removed and initial selection state applied.
    public static @Nullable ExportFileNode buildExportFileTree(ManagedGameInstance gameInstance) {
        return buildExportFileTree(gameInstance, ModAdviser::suggestMod, gameInstance.getRunDirectory(), "minecraft", 0);
    }

    /// Recursively builds one export tree node while preserving the existing file filtering rules.
    private static @Nullable ExportFileNode buildExportFileTree(ManagedGameInstance gameInstance, ModAdviser adviser,
                                                                 Path file, String basePath, int level) {
        if (Files.notExists(file)) {
            return null;
        }

        boolean directory = Files.isDirectory(file);
        ModAdviser.ModSuggestion state = ModAdviser.ModSuggestion.SUGGESTED;
        if (level > 0) {
            state = adviser.advise(StringUtils.substringAfter(basePath, "minecraft/") + (directory ? "/" : ""), directory);
            String fileName = FileUtils.getName(file);

            if (!directory) {
                switch (fileName) {
                    case ".DS_Store", "desktop.ini", "Thumbs.db" -> state = ModAdviser.ModSuggestion.HIDDEN;
                    default -> {
                    }
                }
                if (fileName.startsWith("._")) {
                    state = ModAdviser.ModSuggestion.HIDDEN;
                }
                if (FileUtils.getNameWithoutExtension(file).equals(gameInstance.getId().toString())) {
                    state = ModAdviser.ModSuggestion.HIDDEN;
                }
            } else {
                if (fileName.equals(gameInstance.getId() + "-natives")) {
                    state = ModAdviser.ModSuggestion.HIDDEN;
                }
                if (level == 1 && fileName.startsWith("natives-")) {
                    state = ModAdviser.ModSuggestion.HIDDEN;
                }
            }
            if (state == ModAdviser.ModSuggestion.HIDDEN) {
                return null;
            }
        }

        String name = level == 0 ? gameInstance.getId().toString() : StringUtils.substringAfterLast(basePath, '/');
        boolean selected = state == ModAdviser.ModSuggestion.SUGGESTED;
        if (!directory) {
            return new ExportFileNode(name, basePath, false, state, selected, false, List.of());
        }

        ArrayList<ExportFileNode> children = new ArrayList<>();
        boolean indeterminate = false;
        try (var stream = Files.list(file)) {
            List<Path> paths = stream.sorted((first, second) -> {
                boolean firstDirectory = Files.isDirectory(first);
                boolean secondDirectory = Files.isDirectory(second);
                if (firstDirectory == secondDirectory) {
                    return FileUtils.getName(first).compareToIgnoreCase(FileUtils.getName(second));
                }
                return firstDirectory ? -1 : 1;
            }).toList();
            for (Path child : paths) {
                @Nullable ExportFileNode subNode = buildExportFileTree(gameInstance, adviser,
                        child, basePath + "/" + FileUtils.getName(child), level + 1);
                if (subNode != null) {
                    selected = selected || subNode.selected();
                    if (!subNode.selected()) {
                        indeterminate = true;
                    }
                    children.add(subNode);
                }
            }
        } catch (IOException e) {
            LOG.warning("Failed to list contents of " + file, e);
        }

        if (!selected) {
            indeterminate = false;
        }
        if (children.isEmpty()) {
            return null;
        }
        return new ExportFileNode(name, basePath, true, state, selected, indeterminate, List.copyOf(children));
    }

    /// Creates a task that exports an instance as a modpack, optionally bundling the launcher.
    public static Task<?> exportModpack(ManagedGameInstance gameInstance, String modpackType, ModpackExportInfo exportInfo, Path modpackFile) {
        @Nullable Path launcherJar = JarUtils.thisJarPath();
        boolean packWithLauncher = exportInfo.isPackWithLauncher() && launcherJar != null;
        return new Task<>() {
            @Nullable Path tempModpack;
            @Nullable Task<?> exportTask;

            {
                setSignificance(Task.Significance.MODERATE);
            }

            @Override
            public boolean doPreExecute() {
                return true;
            }

            @Override
            public void preExecute() throws Exception {
                Path dest;
                if (packWithLauncher) {
                    dest = tempModpack = Files.createTempFile("hmcl", ".zip");
                } else {
                    dest = modpackFile;
                }
                ManagedGameInstance current = gameInstance.getRepository().getInstance(gameInstance.getId());
                exportTask = switch (modpackType) {
                    case "mcbbs" -> new McbbsModpackExportTask(current, exportInfo, dest);
                    case "server" -> new ServerModpackExportTask(current, exportInfo, dest);
                    case "modrinth" -> new ModrinthModpackExportTask(current, current.getModManager(), exportInfo, dest);
                    default -> throw new IllegalStateException("Unrecognized modpack type " + modpackType);
                };
            }

            @Override
            public Collection<Task<?>> getDependents() {
                return Collections.singleton(exportTask);
            }

            @Override
            public void execute() throws Exception {
                if (!packWithLauncher) return;
                try (Zipper zip = new Zipper(modpackFile)) {
                    LauncherSettings exported = new LauncherSettings();
                    LauncherSettings current = SettingsApplication.settings();

                    exported.versionListSourceProperty().set(current.versionListSourceProperty().get());
                    exported.fileDownloadSourceProperty().set(current.fileDownloadSourceProperty().get());
                    exported.preferredLoginTypeProperty().set(current.preferredLoginTypeProperty().get());

                    zip.putTextFile(exported.toJson(), ".hmcl/config/launcher-settings.json");
                    AuthlibInjectorServerList exportedServers = new AuthlibInjectorServerList();
                    exportedServers.setServers(SettingsApplication.getAuthlibInjectorServers());
                    zip.putTextFile(
                            JsonUtils.GSON.toJson(exportedServers, AuthlibInjectorServerList.class),
                            ".hmcl/config/authlib-injector-servers.json");

                    String packageName = "modrinth".equals(modpackType)
                            ? "modpack.mrpack"
                            : "modpack.zip";
                    zip.putFile(tempModpack, ".hmcl/" + Metadata.BUNDLED_MODPACK_DIRECTORY_NAME + "/" + packageName);

                    for (String extension : EXPORT_FONT_EXTENSIONS) {
                        String fileName = "font." + extension;
                        Path font = Metadata.HMCL_LOCAL_HOME.resolve(fileName);
                        if (!Files.isRegularFile(font))
                            font = Metadata.CURRENT_DIRECTORY.resolve(fileName);
                        if (Files.isRegularFile(font))
                            zip.putFile(font, ".hmcl/" + fileName);
                    }

                    zip.putFile(launcherJar, launcherJar.getFileName().toString());
                } finally {
                    if (tempModpack != null) {
                        try {
                            Files.deleteIfExists(tempModpack);
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        };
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

    /// Reads the saved modpack configuration for an instance.
    public static ModpackConfiguration<?> readModpackConfiguration(ManagedGameRepository repository, GameInstanceID instanceId) throws IOException {
        return readModpackConfiguration(repository.getModpackConfigurationFile(instanceId));
    }

    /// Reads the saved modpack configuration for a managed instance.
    public static ModpackConfiguration<?> readModpackConfiguration(ManagedGameInstance instance) throws IOException {
        return instance.readModpackConfiguration();
    }

    /// Loads optional file metadata for a modpack manifest.
    public static ModpackManifest loadOptionalFiles(Modpack modpack) {
        return modpack.getManifest().getProvider().loadFiles(DownloadApplication.requireProvider(DownloadApplication.getDownloadSource()), modpack.getManifest());
    }

    /// Normalizes a modpack name for use as an instance identifier.
    public static @Nullable String processModpackName(@Nullable String name) {
        if (name == null)
            return null;
        return name.trim()
                .replace(':', '_')
                .replace('/', '_')
                .replace('\\', '_');
    }

    /// Creates a temporary archive path for a downloaded modpack.
    public static Path createTempModpackFile() throws IOException {
        return Files.createTempFile("modpack", ".zip");
    }

    /// Downloads and parses a server modpack manifest URL.
    public static Task<@Nullable ServerModpackManifest> fetchServerModpackManifest(String url) {
        return new GetTask(WebURL.parse(url))
                .thenApplyAsync(json -> JsonUtils.fromMaybeMalformedJson(json, ServerModpackManifest.class));
    }

    /// Creates the install task for a server-hosted modpack.
    public static Task<?> getInstallTask(ManagedGameRepository repository, ServerModpackManifest manifest, GameInstanceID instanceId, Modpack modpack) {
        return ModpackHelper.getInstallTask((HMCLGameRepository) repository, manifest, instanceId, modpack);
    }

    /// Creates a task for installing a manually assembled modpack archive.
    public static Task<?> getInstallManuallyCreatedModpackTask(Path zipFile, String name) {
        return ModpackHelper.getInstallManuallyCreatedModpackTask(zipFile, name);
    }

    /// Creates the install task for a local modpack archive with an optional icon URL.
    public static Task<?> getInstallTask(ManagedGameRepository repository, Path zipFile, GameInstanceID instanceId, Modpack modpack, @Nullable String iconUrl) {
        return ModpackHelper.getInstallTask((HMCLGameRepository) repository, zipFile, instanceId, modpack, iconUrl);
    }

    /// Creates the automatic install task for the bundled modpack, or null when none is present.
    /// The task deletes the bundled archive after a successful installation.
    public static @Nullable Task<?> getInstallBundledModpackTask(ManagedGameRepository repository) {
        @Nullable Path modpackFile = Metadata.findBundledModpackFile();
        if (modpackFile == null) {
            return null;
        }

        LOG.info("Found bundled modpack at " + modpackFile + "; starting automatic install");
        return Task.composeAsync(Schedulers.io(), () -> {
                    Modpack modpack = readModpackManifest(modpackFile);
                    return getInstallTask(repository, modpackFile, new GameInstanceID(modpack.getName()), modpack, null);
                })
                .whenCompleteAsync((ignored, exception) -> {
                    if (exception != null) {
                        LOG.warning("Failed to install bundled modpack", exception);
                        return;
                    }
                    try {
                        Files.deleteIfExists(modpackFile);
                    } catch (IOException e) {
                        LOG.warning("Failed to delete bundled modpack: " + modpackFile, e);
                    }
                });
    }

    /// Creates the install task for a local modpack archive while excluding selected optional files.
    public static Task<?> getInstallTask(
            ManagedGameRepository repository,
            Path zipFile,
            GameInstanceID instanceId,
            Modpack modpack,
            @Nullable String iconUrl,
            @Nullable Set<String> excludedFiles) {
        return ModpackHelper.getInstallTask((HMCLGameRepository) repository, zipFile, instanceId, modpack, iconUrl, excludedFiles);
    }

    /// Creates the update task for a server-hosted modpack.
    public static Task<Void> getUpdateTask(
            ManagedGameRepository repository,
            ServerModpackManifest manifest,
            GameInstanceID instanceId,
            ModpackConfiguration<?> configuration) throws UnsupportedModpackException {
        return ModpackHelper.getUpdateTask((HMCLGameRepository) repository, manifest, instanceId, configuration);
    }

    /// Creates an update task for a local archive while excluding selected optional files.
    public static Task<?> getUpdateTask(
            ManagedGameRepository repository,
            Path zipFile,
            GameInstanceID instanceId,
            ModpackConfiguration<?> configuration,
            @Nullable Set<String> excludedFiles)
            throws UnsupportedModpackException, ManuallyCreatedModpackException, MismatchedModpackTypeException {
        return ModpackHelper.getUpdateTask((HMCLGameRepository) repository, zipFile, instanceId, configuration, excludedFiles);
    }
}
