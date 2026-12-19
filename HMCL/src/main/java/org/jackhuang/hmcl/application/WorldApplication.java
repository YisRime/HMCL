// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.game.ChunkBaseLinks;
import org.jackhuang.hmcl.game.World;
import org.jackhuang.hmcl.game.WorldLockedException;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Application queries and commands for world listing, installation, export, backup, and deletion.
@NotNullByDefault
public final class WorldApplication {
    /// Timestamp format used in world backup file names.
    public static final DateTimeFormatter BACKUP_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    /// Prevents instantiation.
    private WorldApplication() {
    }

    /// Lists worlds in a saves directory.
    public static @Unmodifiable List<World> listWorlds(Path savesDir) {
        return World.getWorlds(savesDir);
    }

    /// Returns whether quick-play is supported for the given game version.
    public static boolean supportsQuickPlay(GameVersionNumber gameVersion) {
        return World.supportQuickPlay(gameVersion);
    }

    /// Returns whether quick-play is supported for a world.
    public static boolean supportsQuickPlay(World world) {
        return world.supportQuickPlay();
    }

    /// Returns whether a world supports data packs.
    public static boolean supportsDataPacks(World world) {
        return world.supportDataPacks();
    }

    /// Chunk Base tools exposed for a world.
    public enum ChunkBaseTool {
        SEED_MAP,
        STRONGHOLD_FINDER,
        NETHER_FORTRESS_FINDER,
        END_CITY_FINDER
    }

    /// Returns the Chunk Base tools available for the supplied world, in display order.
    public static @Unmodifiable List<ChunkBaseTool> chunkBaseTools(World world) {
        if (!ChunkBaseLinks.isSupported(world)) {
            return List.of();
        }
        ArrayList<ChunkBaseTool> tools = new ArrayList<>(List.of(
                ChunkBaseTool.SEED_MAP,
                ChunkBaseTool.STRONGHOLD_FINDER,
                ChunkBaseTool.NETHER_FORTRESS_FINDER));
        if (ChunkBaseLinks.supportEndCity(world)) {
            tools.add(ChunkBaseTool.END_CITY_FINDER);
        }
        return List.copyOf(tools);
    }

    /// Builds the Chunk Base URL for a world and a tool returned by [#chunkBaseTools(World)].
    public static String chunkBaseUrl(World world, ChunkBaseTool tool) {
        return switch (tool) {
            case SEED_MAP -> ChunkBaseLinks.seedMapUrl(world);
            case STRONGHOLD_FINDER -> ChunkBaseLinks.strongholdFinderUrl(world);
            case NETHER_FORTRESS_FINDER -> ChunkBaseLinks.netherFortressFinderUrl(world);
            case END_CITY_FINDER -> ChunkBaseLinks.endCityFinderUrl(world);
        };
    }

    /// Reloads world metadata from disk.
    public static void reloadWorldData(World world) throws IOException {
        world.reloadWorldData();
    }

    /// Parses a world archive.
    public static World parseWorldArchive(Path zipFile) throws IOException {
        return new World(zipFile);
    }

    /// Installs a parsed world archive under a new save name.
    public static void installWorld(World world, Path savesDir, String name) throws IOException {
        world.install(savesDir, name);
    }

    /// Exports a world archive to the destination.
    public static void exportWorld(World world, Path destination, String worldName) throws IOException {
        world.export(destination, worldName);
    }

    /// Creates an asynchronous world export task.
    public static Task<Void> createExportTask(World world, Path destination, String worldName) {
        return Task.runAsync(() -> exportWorld(world, destination, worldName))
                .setName(worldName)
                .setSignificance(Task.Significance.MAJOR);
    }

    /// Deletes a world directory.
    public static void deleteWorld(World world) throws IOException {
        world.delete();
    }

    /// Replaces a world's icon with the supplied image file.
    public static void saveWorldIcon(World world, Path source) throws IOException {
        FileUtils.copyFile(source, world.getFile().resolve("icon.png"));
    }

    /// Deletes a world's stored icon when present.
    public static void deleteWorldIcon(World world) throws IOException {
        Files.deleteIfExists(world.getFile().resolve("icon.png"));
    }

    /// Returns whether a world copy target already exists beside the source world.
    public static boolean copyTargetExists(World world, String targetName) {
        return Files.exists(world.getFile().resolveSibling(targetName));
    }

    /// Duplicates a world under a new save name.
    public static void copyWorld(World world, String targetName) throws IOException {
        world.copy(targetName);
    }

    /// Acquires a world session lock, or returns `null` when the world is already locked.
    public static @Nullable FileChannel lock(World world) {
        try {
            FileChannel lock = world.lock();
            LOG.info("Acquired lock on world " + world.getFileName());
            return lock;
        } catch (WorldLockedException ignored) {
            return null;
        }
    }

    /// Releases a world session lock.
    public static void closeLock(World world, @Nullable FileChannel sessionLockChannel) throws IOException {
        if (sessionLockChannel != null) {
            try {
                sessionLockChannel.close();
                LOG.info("Closed session lock channel of the world " + world.getFileName());
            } catch (IOException e) {
                throw new IOException("Failed to close session lock channel of the world " + world.getFile(), e);
            }
        }
    }

    /// Creates an asynchronous backup task returning the created backup metadata.
    public static Task<Backup> createBackupTask(World world, Path backupsDir, boolean needLock) {
        return new WorldBackupTask(world, backupsDir, needLock).thenApplyAsync(path -> parseBackup(world, path));
    }

    /// Lists backup files for a world.
    public static @Unmodifiable List<Backup> listBackups(World world, Path backupsDir) {
        if (!Files.isDirectory(backupsDir)) {
            return List.of();
        }

        Pattern pattern = backupPattern(world);
        List<Backup> result = new ArrayList<>();
        try (var paths = Files.list(backupsDir)) {
            paths.forEach(path -> {
                if (Files.isRegularFile(path)) {
                    try {
                        Matcher matcher = pattern.matcher(path.getFileName().toString());
                        if (matcher.matches()) {
                            LocalDateTime time = LocalDateTime.parse(matcher.group("datetime"), BACKUP_TIME_FORMATTER);
                            int count = matcher.group("count") != null ? Integer.parseInt(matcher.group("count")) : 0;
                            result.add(new Backup(path, new World(path), time, count));
                        }
                    } catch (Throwable e) {
                        LOG.warning("Failed to load backup file " + path, e);
                    }
                }
            });
        } catch (IOException e) {
            LOG.warning("Failed to load backups", e);
            return List.of();
        }
        result.sort(Comparator.naturalOrder());
        return List.copyOf(result);
    }

    /// Deletes a backup file.
    public static void deleteBackup(Path file) throws IOException {
        Files.delete(file);
    }

    /// Parses a backup file path into application metadata.
    public static Backup parseBackup(World world, Path path) {
        Matcher matcher = backupPattern(world).matcher(path.getFileName().toString());
        if (!matcher.matches()) {
            throw new AssertionError("Wrong backup file name" + path);
        }
        LocalDateTime time = LocalDateTime.parse(matcher.group("datetime"), BACKUP_TIME_FORMATTER);
        int count = matcher.group("count") != null ? Integer.parseInt(matcher.group("count")) : 0;
        try {
            return new Backup(path, new World(path), time, count);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to open backup world " + path, e);
        }
    }

    /// Builds the file-name pattern for backups of one world.
    private static Pattern backupPattern(World world) {
        return Pattern.compile("(?<datetime>[0-9]{4}-[0-9]{2}-[0-9]{2}_[0-9]{2}-[0-9]{2}-[0-9]{2})_"
                + Pattern.quote(world.getFileName()) + "( (?<count>[0-9]+))?\\.zip");
    }

    /// Metadata for one world backup archive.
    ///
    /// @param file backup archive path
    /// @param world parsed world inside the archive
    /// @param time backup timestamp parsed from the file name
    /// @param count duplicate sequence number
    public record Backup(Path file, World world, LocalDateTime time, int count) implements Comparable<Backup> {
        /// Orders backups by timestamp and then duplicate sequence.
        @Override
        public int compareTo(Backup that) {
            int c = this.time.compareTo(that.time);
            return c != 0 ? c : Integer.compare(this.count, that.count);
        }
    }
}
