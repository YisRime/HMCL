// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Guards the source dependency rules for the launch and modpack application boundary.
@NotNullByDefault
final class ApplicationBoundaryTest {
    /// Main sources relative to this Gradle subproject's test working directory.
    private static final Path SOURCES = Path.of("src/main/java/org/jackhuang/hmcl");
    /// Workflow implementations that UI callers must access through application entry points.
    private static final Pattern IMPLEMENTATIONS = Pattern.compile("\\b(?:LauncherHelper|ModpackHelper)\\b");
    /// Concrete UI packages excluded from the application API and the extracted workflows.
    private static final Pattern UI_PACKAGES = Pattern.compile("\\b(?:org\\.jackhuang\\.hmcl\\.ui\\.|javafx\\.|com\\.jfoenix\\.)");

    /// Prevents pages and controllers from taking a dependency on the extracted workflow helpers.
    @Test
    void uiUsesApplicationEntryPoints() throws IOException {
        assertTrue(Files.isDirectory(SOURCES.resolve("ui")), "UI sources must be available to audit");
        assertNoReferences(SOURCES.resolve("ui"), IMPLEMENTATIONS);
    }

    /// Keeps the interaction port and workflows independent of concrete UI packages.
    @Test
    void workflowsAndApplicationApiDoNotReferenceUi() throws IOException {
        assertTrue(Files.isDirectory(SOURCES.resolve("application")), "Application sources must be available to audit");
        assertNoReferences(SOURCES.resolve("application"), UI_PACKAGES);
        assertNoReferences(SOURCES.resolve("game/LauncherHelper.java"), UI_PACKAGES);
        assertNoReferences(SOURCES.resolve("game/ModpackHelper.java"), UI_PACKAGES);
    }

    /// Checks every Java source under the supplied file or directory without loading JavaFX.
    private static void assertNoReferences(Path root, Pattern forbidden) throws IOException {
        try (var sources = Files.walk(root)) {
            var files = sources.filter(path -> path.toString().endsWith(".java")).iterator();
            while (files.hasNext()) {
                Path file = files.next();
                assertFalse(forbidden.matcher(Files.readString(file)).find(),
                        () -> SOURCES.relativize(file) + " violates the application dependency boundary");
            }
        }
    }
}
