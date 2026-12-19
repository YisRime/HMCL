// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Guards the source dependency rules between UI, application entry points, and business implementations.
@NotNullByDefault
final class ApplicationBoundaryTest {
    /// HMCL main source root relative to this Gradle subproject's test working directory.
    private static final Path HMCL_SOURCES = Path.of("src/main/java");
    /// Repository root derived from the HMCL subproject directory.
    private static final Path PROJECT_ROOT = Path.of("..").toAbsolutePath().normalize();

    /// Production source roots that must not depend on presentation code.
    private static final List<Path> PRODUCTION_SOURCE_ROOTS = List.of(
            HMCL_SOURCES,
            PROJECT_ROOT.resolve("HMCLCore/src/main/java"),
            PROJECT_ROOT.resolve("HMCLBoot/src/main/java"),
            PROJECT_ROOT.resolve("minecraft/libraries/HMCLMultiMCBootstrap/src/main/java"),
            PROJECT_ROOT.resolve("minecraft/libraries/HMCLTransformerDiscoveryService/src/main/java"));

    /// UI locations allowed to reference JavaFX, JFoenix, and the UI package.
    private static final List<String> PRESENTATION_LOCATIONS = List.of(
            "org/jackhuang/hmcl/ui/",
            "com/jfoenix/");

    /// Bootstrap classes that intentionally start the JavaFX application.
    private static final List<String> PRESENTATION_BOOTSTRAP = List.of(
            "org/jackhuang/hmcl/EntryPoint.java",
            "org/jackhuang/hmcl/Launcher.java",
            "org/jackhuang/hmcl/util/SelfDependencyPatcher.java");

    /// Workflow and repository implementations that UI callers must access through application entry points.
    private static final Pattern IMPLEMENTATIONS = Pattern.compile(
            "\\b(?:LauncherHelper|ModpackHelper|HMCLGameRepository|HMCLGameInstance|"
                    + "HMCLGameRepositorySnapshot|HMCLCacheRepository|DefaultGameRepository|"
                    + "DefaultGameInstance|SettingsManager|AccountManager|LocalModFile|"
                    + "LocalAddonManager|ResourcePackFile|DataPack|DownloadProvider|"
                    + "DefaultDependencyManager|JavaManager|TerracottaManager|ThemePackManager|"
                    + "UpdateHandler|UpdateChecker|LogExporter|CrashReportAnalyzer|AddonLoader|"
                    + "MicrosoftService|YggdrasilService|GameSettingsPresets|AccountMetadataStore|"
                    + "AuthlibInjectorAccountFactory)\\b");

    /// Concrete UI, JavaFX, and JFoenix references excluded from non-presentation production code.
    private static final Pattern UI_DEPENDENCIES = Pattern.compile(
            "\\b(?:org\\.jackhuang\\.hmcl\\.ui\\.|javafx\\.|com\\.jfoenix\\.)");

    /// Prevents pages and controllers from taking a dependency on business workflow implementations.
    @Test
    void uiUsesApplicationEntryPoints() throws IOException {
        Path uiRoot = HMCL_SOURCES.resolve("org/jackhuang/hmcl/ui");
        assertTrue(Files.isDirectory(uiRoot), "UI sources must be available to audit");
        assertNoReferences(uiRoot, HMCL_SOURCES, IMPLEMENTATIONS, "business implementation");
    }

    /// Keeps application entry points and extracted workflows independent of concrete UI packages.
    @Test
    void workflowsAndApplicationApiDoNotReferenceUi() throws IOException {
        Path applicationRoot = HMCL_SOURCES.resolve("org/jackhuang/hmcl/application");
        assertTrue(Files.isDirectory(applicationRoot), "Application sources must be available to audit");
        assertNoReferences(applicationRoot, HMCL_SOURCES, UI_DEPENDENCIES, "UI dependency");
        assertNoReferences(HMCL_SOURCES.resolve("org/jackhuang/hmcl/game/LauncherHelper.java"),
                HMCL_SOURCES, UI_DEPENDENCIES, "UI dependency");
        assertNoReferences(HMCL_SOURCES.resolve("org/jackhuang/hmcl/game/ModpackHelper.java"),
                HMCL_SOURCES, UI_DEPENDENCIES, "UI dependency");
    }

    /// Keeps every non-presentation production source independent of JavaFX, JFoenix, and UI types.
    @Test
    void nonUiProductionSourcesDoNotReferencePresentation() throws IOException {
        for (Path root : PRODUCTION_SOURCE_ROOTS) {
            assertTrue(Files.isDirectory(root), () -> "Production source root must exist: " + root);
            try (var sources = Files.walk(root)) {
                var files = sources.filter(path -> path.toString().endsWith(".java")).iterator();
                while (files.hasNext()) {
                    Path file = files.next();
                    String relativePath = root.relativize(file).toString().replace('\\', '/');
                    if (root == HMCL_SOURCES && isPresentationSource(relativePath)) {
                        continue;
                    }
                    assertFalse(UI_DEPENDENCIES.matcher(Files.readString(file)).find(),
                            () -> root.relativize(file) + " violates the presentation dependency boundary");
                }
            }
        }
    }

    /// Returns whether a main-source-relative path is presentation code or a JavaFX bootstrap class.
    private static boolean isPresentationSource(String relativePath) {
        return PRESENTATION_LOCATIONS.stream().anyMatch(relativePath::startsWith)
                || PRESENTATION_BOOTSTRAP.contains(relativePath);
    }

    /// Checks every Java source under the supplied file or directory without loading JavaFX.
    private static void assertNoReferences(Path root, Path reportedRoot, Pattern forbidden, String description)
            throws IOException {
        if (Files.isRegularFile(root)) {
            assertFalse(forbidden.matcher(Files.readString(root)).find(),
                    () -> reportedRoot.relativize(root) + " violates the application dependency boundary");
            return;
        }
        try (var sources = Files.walk(root)) {
            var files = sources.filter(path -> path.toString().endsWith(".java")).iterator();
            while (files.hasNext()) {
                Path file = files.next();
                assertFalse(forbidden.matcher(Files.readString(file)).find(),
                        () -> reportedRoot.relativize(file) + " violates the " + description + " boundary");
            }
        }
    }
}
