// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.schematic.Schematic;
import org.jackhuang.hmcl.util.FileNameSet;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Application queries and commands for schematic files and directories.
@NotNullByDefault
public final class SchematicApplication {
    /// Prevents instantiation.
    private SchematicApplication() {
    }

    /// Returns whether a path is a supported schematic file.
    public static boolean isSchematicFile(Path file) {
        return Schematic.isFileSchematic(file);
    }

    /// Loads a schematic file.
    public static @Nullable Schematic load(Path file) throws IOException {
        return Schematic.load(file);
    }

    /// Lists directories and schematic files directly inside a directory.
    public static @Unmodifiable List<Entry> listEntries(Path directory) throws IOException {
        List<Entry> result = new ArrayList<>();
        try (Stream<Path> stream = Files.list(directory)) {
            stream.forEach(path -> {
                boolean isDirectory = Files.isDirectory(path);
                if (isDirectory || isSchematicFile(path)) {
                    result.add(new Entry(path, isDirectory));
                }
            });
        }
        return List.copyOf(result);
    }

    /// Copies schematic files into a directory, creating it first.
    public static void addFiles(List<Path> files, Path directory) throws IOException {
        Files.createDirectories(directory);
        for (Path file : files) {
            Files.copy(file, directory.resolve(file.getFileName()));
        }
    }

    /// Creates a directory, failing if it already exists.
    public static void createDirectory(Path directory) throws IOException {
        if (Files.exists(directory)) {
            throw new java.nio.file.FileAlreadyExistsException(directory.toString());
        }
        Files.createDirectories(directory);
    }

    /// Deletes a schematic directory recursively.
    public static void deleteDirectory(Path directory) throws IOException {
        org.jackhuang.hmcl.util.io.FileUtils.deleteDirectory(directory);
    }

    /// Deletes a schematic file if present.
    public static void deleteFile(Path file) throws IOException {
        Files.deleteIfExists(file);
    }

    /// Returns a predicate matching existing child names in a directory.
    public static Predicate<String> existingNamePredicate(Path directory) {
        FileNameSet names;
        try {
            names = FileNameSet.list(directory, null);
        } catch (Exception e) {
            LOG.warning("Failed to list folders in " + directory, e);
            names = new FileNameSet(false);
        }
        return names::contains;
    }

    /// Directory entry returned to presentation code.
    ///
    /// @param path entry path
    /// @param directory whether the entry is a directory
    public record Entry(Path path, boolean directory) {
    }
}
