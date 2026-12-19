// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.addon.datapack;

import com.google.gson.JsonParseException;
import org.jackhuang.hmcl.addon.LocalAddonFile;
import org.jackhuang.hmcl.addon.meta.PackMcMeta;
import org.jackhuang.hmcl.image.ImageLoader;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.io.CompressingUtils;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.io.Unzipper;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Discovers, installs and manages the data packs stored in one world's data-pack directory.
public class DataPack {
    private static final String DISABLED_EXT = "disabled";
    private static final String ZIP_EXT = "zip";

    private final Path path;
    /// Immutable snapshots of discovered packs, independent of UI collection implementations.
    private final MutableState<@Unmodifiable List<Pack>> packs = new MutableState<>(List.of());

    public DataPack(Path path) {
        this.path = path;
    }

    public Path getPath() {
        return path;
    }

    /// Returns the latest immutable snapshot of discovered packs.
    public @Unmodifiable List<Pack> getPacks() {
        return packs.get();
    }

    /// Reports replacement snapshots on the publishing thread; UI adapters choose their own dispatcher.
    public State<@Unmodifiable List<Pack>> packsState() {
        return packs.view();
    }

    public static void installPack(Path sourceDataPackPath, Path targetDataPackDirectory, GameVersionNumber gameVersionNumber) throws IOException {
        boolean containsMultiplePacks;
        Set<String> packs = new HashSet<>();
        try (FileSystem fs = CompressingUtils.readonly(sourceDataPackPath).build()) {
            Path dataPacks = fs.getPath("datapacks");
            Path mcmeta = fs.getPath("pack.mcmeta");

            if (Files.exists(dataPacks)) {
                containsMultiplePacks = true;
            } else if (Files.exists(mcmeta)) {
                containsMultiplePacks = false;
            } else {
                throw new IOException("Malformed datapack zip");
            }

            if (containsMultiplePacks) {
                try (Stream<Path> s = Files.list(dataPacks)) {
                    packs = s.map(FileUtils::getNameWithoutExtension).collect(Collectors.toSet());
                }
            } else {
                packs.add(FileUtils.getNameWithoutExtension(sourceDataPackPath));
            }

            try (DirectoryStream<Path> stream = Files.newDirectoryStream(targetDataPackDirectory)) {
                for (Path dir : stream) {
                    String packName = FileUtils.getName(dir);
                    if (FileUtils.getExtension(dir).equals(DISABLED_EXT)) {
                        packName = StringUtils.removeSuffix(packName, "." + DISABLED_EXT);
                    }
                    packName = FileUtils.getNameWithoutExtension(packName);
                    if (packs.contains(packName)) {
                        if (Files.isDirectory(dir)) {
                            FileUtils.deleteDirectory(dir);
                        } else if (Files.isRegularFile(dir)) {
                            Files.delete(dir);
                        }
                    }
                }
            }
        }

        if (!containsMultiplePacks) {
            FileUtils.copyFile(sourceDataPackPath, targetDataPackDirectory.resolve(FileUtils.getName(sourceDataPackPath)));
        } else {
            new Unzipper(sourceDataPackPath, targetDataPackDirectory)
                    .setReplaceExistentFile(true)
                    .setSubDirectory("/datapacks/")
                    .unzip();

            Path targetResourceZipPath;
            // When the version cannot be obtained, the old version logic is used by default.
            boolean useNewResourcePath = gameVersionNumber != null
                    && gameVersionNumber.compareTo("26.1-snapshot-6") >= 0;

            if (useNewResourcePath) {
                Files.createDirectories(targetDataPackDirectory.getParent().resolve("resourcepacks"));
                targetResourceZipPath = targetDataPackDirectory.getParent().resolve("resourcepacks/resources.zip");
            } else {
                targetResourceZipPath = targetDataPackDirectory.getParent().resolve("resources.zip");
            }

            try (FileSystem outputResourcesZipFS = CompressingUtils.createWritableZipFileSystem(targetResourceZipPath);
                 FileSystem inputPackZipFS = CompressingUtils.createReadOnlyZipFileSystem(sourceDataPackPath)) {
                Path resourcesZip = inputPackZipFS.getPath("resources.zip");
                if (Files.isRegularFile(resourcesZip)) {
                    Path tempResourcesFile = Files.createTempFile("hmcl", ".zip");
                    try {
                        Files.copy(resourcesZip, tempResourcesFile, StandardCopyOption.REPLACE_EXISTING);
                        try (FileSystem resources = CompressingUtils.createReadOnlyZipFileSystem(tempResourcesFile)) {
                            FileUtils.copyDirectory(resources.getPath("/"), outputResourcesZipFS.getPath("/"));
                        }
                    } finally {
                        Files.deleteIfExists(tempResourcesFile);
                    }
                }
                Path packMcMeta = outputResourcesZipFS.getPath("pack.mcmeta");
                String metaContent = """
                        {
                            "pack": {
                                "pack_format": 4,
                                "description": "Modified by HMCL."
                            }
                        }
                        """;
                Files.writeString(packMcMeta, metaContent, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

                Path packPng = outputResourcesZipFS.getPath("pack.png");
                if (Files.isRegularFile(packPng))
                    Files.delete(packPng);
            }
        }
    }

    public void installPack(Path sourcePackPath, GameVersionNumber gameVersionNumber) throws IOException {
        installPack(sourcePackPath, path, gameVersionNumber);
        loadFromDir();
    }

    /// Deletes a pack's files before removing it from the published snapshot.
    public void deletePack(Pack packToDelete) throws IOException {
        Path pathToDelete = packToDelete.path;
        if (Files.isDirectory(pathToDelete))
            FileUtils.deleteDirectory(pathToDelete);
        else if (Files.isRegularFile(pathToDelete))
            Files.delete(pathToDelete);

        packs.update(current -> current.stream().filter(p -> !p.getId().equals(packToDelete.getId())).toList());
    }

    public void loadFromDir() {
        try {
            loadFromDir(path);
        } catch (Exception e) {
            LOG.warning("Failed to read datapacks " + path, e);
        }
    }

    /// Scans the directory and atomically publishes the sorted immutable result after the scan completes.
    private void loadFromDir(Path dir) throws IOException {
        @Unmodifiable List<Pack> discoveredPacks;
        try (Stream<Path> stream = Files.list(dir)) {
            discoveredPacks = stream
                    .parallel()
                    .map(this::loadSinglePackFromPath)
                    .flatMap(Optional::stream)
                    .sorted(Comparator.comparing(Pack::getId, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }
        this.packs.set(discoveredPacks);
    }

    private Optional<Pack> loadSinglePackFromPath(Path path) {
        if (Files.isDirectory(path)) {
            return loadSinglePackFromDirectory(path);
        } else if (Files.isRegularFile(path)) {
            return loadSinglePackFromZipFile(path);
        }
        return Optional.empty();
    }

    private Optional<Pack> loadSinglePackFromDirectory(Path path) {
        Path mcmeta = path.resolve("pack.mcmeta");
        Path mcmetaDisabled = path.resolve("pack.mcmeta.disabled");

        if (!Files.exists(mcmeta) && !Files.exists(mcmetaDisabled)) {
            return Optional.empty();
        }

        Path targetPath = Files.exists(mcmeta) ? mcmeta : mcmetaDisabled;
        return parsePack(path, true, FileUtils.getNameWithoutExtension(path), targetPath);
    }

    private Optional<Pack> loadSinglePackFromZipFile(Path path) {
        try (FileSystem fs = CompressingUtils.createReadOnlyZipFileSystem(path)) {
            Path mcmeta = fs.getPath("pack.mcmeta");

            if (!Files.exists(mcmeta)) {
                return Optional.empty();
            }

            String packName = FileUtils.getName(path);
            if (FileUtils.getExtension(path).equals(DISABLED_EXT)) {
                packName = FileUtils.getNameWithoutExtension(packName);
            }
            packName = FileUtils.getNameWithoutExtension(packName);

            return parsePack(path, false, packName, mcmeta);
        } catch (IOException e) {
            LOG.warning("IO error reading " + path, e);
            return Optional.empty();
        }
    }

    private Optional<Pack> parsePack(Path dataPackPath, boolean isDirectory, String name, Path mcmetaPath) {
        try {
            PackMcMeta mcMeta = JsonUtils.fromNonNullJson(Files.readString(mcmetaPath), PackMcMeta.class);
            return Optional.of(new Pack(dataPackPath, isDirectory, name, mcMeta.pack().description(), this));
        } catch (JsonParseException e) {
            LOG.warning("Invalid pack.mcmeta format in " + dataPackPath, e);
        } catch (IOException e) {
            LOG.warning("IO error reading " + dataPackPath, e);
        }
        return Optional.empty();
    }

    /// One directory or archive whose enabled state is changed by renaming its status file.
    public static class Pack {
        private Path path;
        private final boolean isDirectory;
        private Path statusFile;
        /// Enabled state, changed only after a successful status-file rename.
        private final MutableState<Boolean> activeState;
        private final String id;
        private final LocalAddonFile.Description description;
        private final DataPack parentDataPack;

        /// Derives the initial enabled state from the existing directory metadata or archive suffix.
        public Pack(Path path, boolean isDirectory, String id, LocalAddonFile.Description description, DataPack parentDataPack) {
            this.path = path;
            this.isDirectory = isDirectory;
            this.id = id;
            this.description = description;
            this.parentDataPack = parentDataPack;

            this.statusFile = initializeStatusFile(path, isDirectory);
            this.activeState = new MutableState<>(!FileUtils.getExtension(this.statusFile).equals(DISABLED_EXT));
        }

        private Path initializeStatusFile(Path path, boolean isDirectory) {
            if (isDirectory) {
                Path mcmeta = path.resolve("pack.mcmeta");
                return Files.exists(mcmeta) ? mcmeta : path.resolve("pack.mcmeta.disabled");
            }
            return path;
        }

        public String getId() {
            return id;
        }

        public LocalAddonFile.Description getDescription() {
            return description;
        }

        public DataPack getParentDataPack() {
            return parentDataPack;
        }

        /// Returns read-only enabled state without requiring a UI toolkit.
        public State<Boolean> activeState() {
            return activeState.view();
        }

        /// Returns whether this pack is currently enabled.
        public boolean isActive() {
            return activeState.get();
        }

        /// Renames the status file before publishing the new enabled state.
        public void setActive(boolean active) throws IOException {
            if (active == isActive())
                return;

            Path newStatusFile = active
                    ? statusFile.getParent().resolve(FileUtils.getNameWithoutExtension(statusFile))
                    : statusFile.getParent().resolve(FileUtils.getName(statusFile) + "." + DISABLED_EXT);

            Files.move(statusFile, newStatusFile);
            statusFile = newStatusFile;
            if (!isDirectory)
                path = newStatusFile;

            activeState.set(active);
        }

        public Path getPath() {
            return path;
        }

        public boolean isDirectory() {
            return isDirectory;
        }

        public <I> @Nullable I loadIcon(ImageLoader<I> loader) {
            try {
                if (isDirectory) {
                    try (var inputStream = Files.newInputStream(path.resolve("pack.png"))) {
                        return loader.load(inputStream, "pack.png", 64, 64, true, true);
                    }
                }

                try (FileSystem fs = CompressingUtils.createReadOnlyZipFileSystem(path);
                     var inputStream = Files.newInputStream(fs.getPath("/pack.png"))) {
                    return loader.load(inputStream, "pack.png", 64, 64, true, true);
                }
            } catch (Exception e) {
                LOG.warning("Failed to load data pack icon", e);
                return null;
            }
        }
    }
}
