// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jackhuang.hmcl.util.PortablePath;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.i18n.LocalizedText;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies directory persistence data and owned metadata subscriptions without loading a UI toolkit.
@NotNullByDefault
final class GameDirectoryStateTest {
    /// Stored directory fields retain their established JSON format and unknown store members.
    @Test
    void existingJsonRoundTripsWithUnknownMembers() {
        JsonObject original = JsonParser.parseString("""
                {
                  "$schema": "https://schemas.glavo.site/hmcl/game-directories/1.0.0",
                  "directories": [{
                    "id": "game-directory:123e4567-e89b-12d3-a456-426614174000",
                    "name": "Development",
                    "path": "games/dev",
                    "legacyGameSettings": "game-settings-preset:123e4567-e89b-12d3-a456-426614174001"
                  }],
                  "futureOption": { "enabled": true }
                }
                """).getAsJsonObject();
        GameDirectories directories = Objects.requireNonNull(JsonUtils.GSON.fromJson(original, GameDirectories.class));
        assertEquals(original, JsonUtils.GSON.toJsonTree(directories));
        GameDirectory directory = directories.getGameDirectories().get(0);
        directory.setName(LocalizedText.plain("Renamed"));
        JsonObject updated = JsonUtils.GSON.toJsonTree(directories).getAsJsonObject();
        assertEquals("Renamed", updated.getAsJsonArray("directories").get(0).getAsJsonObject().get("name").getAsString());
        assertEquals(original.get("futureOption"), updated.get("futureOption"));
    }

    /// List commands publish immutable snapshots, while nested changes notify the containing store.
    @Test
    void nestedChangesAreSavedUntilDirectoryIsRemoved() {
        GameDirectories directories = new GameDirectories();
        GameDirectory directory = directory("games/first");
        AtomicInteger changes = new AtomicInteger();
        try (Subscription ignored = directories.onChange(changes::incrementAndGet)) {
            directories.addGameDirectory(directory);
            @Unmodifiable List<GameDirectory> previous = directories.getGameDirectories();
            assertThrows(UnsupportedOperationException.class, () -> previous.clear());
            directory.setName(LocalizedText.plain("Renamed"));
            directory.setPath(PortablePath.of("games/renamed"));
            directory.setLegacyGameSettings(GameSettingsPresetID.generate());
            assertEquals(4, changes.get());
            directories.removeGameDirectory(directory);
            assertEquals(5, changes.get());
            assertEquals(List.of(directory), previous);
            assertTrue(directories.getGameDirectories().isEmpty());
            directory.setName(null);
            directory.setPath(PortablePath.of("games/removed"));
            assertEquals(5, changes.get());
            assertTrue(JsonUtils.GSON.toJsonTree(directories).getAsJsonObject().getAsJsonArray("directories").isEmpty());
        }
    }

    /// Duplicate entries share one metadata registration, retained until their last occurrence is removed.
    @Test
    void duplicatesAndReplacementOwnSubscriptions() {
        GameDirectories directories = new GameDirectories();
        GameDirectory first = directory("games/first");
        GameDirectory replacement = directory("games/replacement");
        directories.addGameDirectory(first);
        directories.addGameDirectory(first);
        AtomicInteger changes = new AtomicInteger();
        try (Subscription ignored = directories.onChange(changes::incrementAndGet)) {
            first.setName(LocalizedText.plain("First"));
            assertEquals(1, changes.get());
            directories.removeGameDirectory(first);
            first.setName(null);
            assertEquals(3, changes.get());
            directories.setGameDirectory(0, replacement);
            first.setPath(PortablePath.of("games/detached"));
            assertEquals(4, changes.get());
            replacement.setName(LocalizedText.plain("Replacement"));
            assertEquals(5, changes.get());
        }
    }

    /// Background edits synchronously report their committed value without requiring an FX dispatcher.
    @Test
    void backgroundChangesUsePublishingThread() throws Exception {
        GameDirectories directories = new GameDirectories();
        GameDirectory directory = directory("games/first");
        directories.addGameDirectory(directory);
        AtomicInteger changes = new AtomicInteger();
        try (Subscription ignored = directories.onChange(() -> {
            assertEquals("games/changed", directory.getPath().getPath());
            changes.incrementAndGet();
        })) {
            CompletableFuture.runAsync(() -> directory.setPath(PortablePath.of("games/changed")))
                    .get(10, TimeUnit.SECONDS);
            assertEquals(1, changes.get());
        }
    }

    /// Null collection data leaves a usable empty default while retaining unrelated future fields.
    @Test
    void invalidCollectionRetainsDefault() {
        GameDirectories directories = Objects.requireNonNull(JsonUtils.GSON.fromJson(
                "{\"directories\":null,\"futureOption\":42}", GameDirectories.class));
        assertTrue(directories.getGameDirectories().isEmpty());
        JsonObject encoded = JsonUtils.GSON.toJsonTree(directories).getAsJsonObject();
        assertTrue(encoded.getAsJsonArray("directories").isEmpty());
        assertEquals(42, encoded.get("futureOption").getAsInt());
        directories.addGameDirectory(directory("games/valid"));
        assertEquals(1, directories.getGameDirectories().size());
    }

    /// A fresh store writes its schema but omits an untouched empty directory list.
    @Test
    void untouchedDefaultsRemainOmitted() {
        JsonObject encoded = JsonUtils.GSON.toJsonTree(new GameDirectories()).getAsJsonObject();
        assertEquals(1, encoded.size());
        assertEquals(GameDirectories.CURRENT_SCHEMA.toString(), encoded.get("$schema").getAsString());
    }

    /// Creates metadata for a directory without touching the filesystem or global launcher settings.
    private static GameDirectory directory(String path) {
        return new GameDirectory(GameDirectoryID.generate(), null, PortablePath.of(path));
    }
}
