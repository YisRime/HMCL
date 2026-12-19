// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonObject;
import org.jackhuang.hmcl.util.FileSaver;
import org.jackhuang.hmcl.util.PortablePath;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.i18n.LocalizedText;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises detached directory persistence, format compatibility and owned automatic-save subscriptions.
@NotNullByDefault
final class JsonSettingFileTest {
    /// Nested edits reach disk, removed entries stop notifying, and closing automatic save detaches it.
    @Test
    void automaticallySavesNestedChangesAndReleasesObservers(@TempDir Path temporary) throws Exception {
        Path location = temporary.resolve("directories.json");
        JsonSettingFile<GameDirectories> file = file(location);
        GameDirectories directories = file.load(null).value();
        GameDirectory directory = new GameDirectory(GameDirectoryID.generate(), null, PortablePath.of("games/first"));
        Subscription saving = file.installAutoSave(directories);
        try {
            directories.addGameDirectory(directory);
            FileSaver.waitForAllSaves();
            assertEquals("games/first", storedDirectory(location).get("path").getAsString());
            directory.setName(LocalizedText.plain("Renamed"));
            directory.setPath(PortablePath.of("games/renamed"));
            FileSaver.waitForAllSaves();
            JsonObject saved = storedDirectory(location);
            assertEquals("Renamed", saved.get("name").getAsString());
            assertEquals("games/renamed", saved.get("path").getAsString());
            assertFalse(directories.isSavePending());
            directories.removeGameDirectory(directory);
            FileSaver.waitForAllSaves();
            Files.writeString(location, "removed-marker");
            directory.setName(null);
            directory.setPath(PortablePath.of("games/removed"));
            FileSaver.waitForAllSaves();
            assertEquals("removed-marker", Files.readString(location));
            saving.close();
            saving.close();
            directories.addGameDirectory(directory);
            FileSaver.waitForAllSaves();
            assertEquals("removed-marker", Files.readString(location));
        } finally {
            saving.close();
        }
    }

    /// A malformed file is backed up once before defaults replace it, preserving its original bytes.
    @Test
    void preservesMalformedFileBeforeAutomaticSave(@TempDir Path temporary) throws Exception {
        Path location = temporary.resolve("directories.json");
        Files.writeString(location, "{");
        JsonSettingFile<GameDirectories> file = file(location);
        GameDirectories directories = file.load(null).value();
        assertTrue(directories.isBackupOnNextSave());
        try (Subscription ignored = file.installAutoSave(directories)) {
            directories.addGameDirectory(new GameDirectory(GameDirectoryID.generate(), null, PortablePath.of("games/first")));
            FileSaver.waitForAllSaves();
            assertEquals("{", Files.readString(temporary.resolve("directories.json.1")));
            assertEquals("games/first", storedDirectory(location).get("path").getAsString());
            assertFalse(directories.isBackupOnNextSave());
        }
    }

    /// Newer patch schemas and unknown JSON members survive a load/edit/save cycle.
    @Test
    void retainsPatchSchemaAndUnknownData(@TempDir Path temporary) throws Exception {
        Path location = temporary.resolve("directories.json");
        Files.writeString(location, """
                {"$schema":"https://schemas.glavo.site/hmcl/game-directories/1.0.1",
                 "directories":[],"futureOption":{"enabled":true}}
                """);
        JsonSettingFile<GameDirectories> file = file(location);
        JsonSettingFile.LoadResult<GameDirectories> loaded = file.load(null);
        assertEquals(SettingFileAccess.READ_WRITE, loaded.access());
        try (Subscription ignored = file.installAutoSave(loaded.value())) {
            loaded.value().addGameDirectory(new GameDirectory(GameDirectoryID.generate(), null, PortablePath.of("games/first")));
            FileSaver.waitForAllSaves();
        }
        JsonObject saved = JsonUtils.fromNonNullJson(Files.readString(location), JsonObject.class);
        assertEquals("https://schemas.glavo.site/hmcl/game-directories/1.0.1", saved.get("$schema").getAsString());
        assertTrue(saved.getAsJsonObject("futureOption").get("enabled").getAsBoolean());
    }

    /// Constructs the real file helper with a neutral codec instead of global launcher settings.
    private static JsonSettingFile<GameDirectories> file(Path location) {
        return new JsonSettingFile<>(location, "test directories", GameDirectories.class,
                GameDirectories.CURRENT_SCHEMA, GameDirectories::new, JsonUtils.GSON);
    }

    /// Reads the first stored directory, surfacing failed asynchronous writes as test failures.
    private static JsonObject storedDirectory(Path location) throws Exception {
        return JsonUtils.fromNonNullJson(Files.readString(location), JsonObject.class)
                .getAsJsonArray("directories").get(0).getAsJsonObject();
    }
}
