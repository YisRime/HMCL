// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.util.io.FileUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/// Application queries and commands for instance screenshots.
@NotNullByDefault
public final class ScreenshotApplication {
    /// Prevents instantiation.
    private ScreenshotApplication() {
    }

    /// Returns the screenshots directory for an instance.
    public static Path getDirectory(ManagedGameInstance instance) {
        return instance.getRunDirectory().resolve("screenshots");
    }

    /// Returns whether a path is a PNG screenshot file.
    public static boolean isScreenshotFile(Path path) {
        return Files.isRegularFile(path) && "png".equalsIgnoreCase(FileUtils.getExtension(path));
    }

    /// Lists screenshot files for an instance in reverse path order.
    public static @Unmodifiable List<Path> list(ManagedGameInstance instance) throws IOException {
        Path directory = getDirectory(instance);
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(directory)) {
            return stream.filter(ScreenshotApplication::isScreenshotFile)
                    .sorted(Comparator.reverseOrder())
                    .toList();
        }
    }

    /// Deletes one screenshot file if present.
    public static void delete(Path path) throws IOException {
        Files.deleteIfExists(path);
    }

    /// Deletes all PNG screenshots for an instance.
    public static void clear(ManagedGameInstance instance) throws IOException {
        Path directory = getDirectory(instance);
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (Stream<Path> stream = Files.list(directory)) {
            for (Path path : stream.filter(ScreenshotApplication::isScreenshotFile).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
