// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jackhuang.hmcl.game.GameInstanceID;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies compatibility and immutable snapshots for persisted per-directory selections.
@NotNullByDefault
final class LauncherSelectionStateTest {
    /// Untouched defaults remain absent, and changed selections retain the existing JSON object shape.
    @Test
    void selectionKeepsExistingJsonShape() {
        LauncherSettings settings = new LauncherSettings();
        assertFalse(JsonParser.parseString(settings.toJson()).getAsJsonObject().has("selectedInstance"));
        GameDirectoryID directory = GameDirectoryID.generate();
        GameInstanceID instance = new GameInstanceID("1.20.1");
        settings.setSelectedInstance(directory, instance);
        JsonObject json = JsonParser.parseString(settings.toJson()).getAsJsonObject();
        assertEquals(instance.toString(), json.getAsJsonObject("selectedInstance").get(directory.toString()).getAsString());
        LauncherSettings loaded = LauncherSettings.fromJson(json);
        assertEquals(instance, loaded.getSelectedInstance(directory));
        assertEquals(settings.getSelectedInstance(), loaded.getSelectedInstance());
    }

    /// Previously returned snapshots remain unchanged and cannot bypass persistence notifications.
    @Test
    void selectionSnapshotsAreImmutable() {
        LauncherSettings settings = new LauncherSettings();
        GameDirectoryID directory = GameDirectoryID.generate();
        GameInstanceID first = new GameInstanceID("first");
        GameInstanceID second = new GameInstanceID("second");
        settings.setSelectedInstance(directory, first);
        @Unmodifiable Map<GameDirectoryID, GameInstanceID> snapshot = settings.getSelectedInstance();
        assertThrows(UnsupportedOperationException.class, () -> snapshot.put(directory, second));
        settings.setSelectedInstance(directory, second);
        assertEquals(first, snapshot.get(directory));
        assertEquals(second, settings.getSelectedInstance(directory));
        settings.setSelectedInstance(directory, null);
        assertTrue(settings.getSelectedInstance().isEmpty());
        assertTrue(JsonParser.parseString(settings.toJson()).getAsJsonObject().getAsJsonObject("selectedInstance").isEmpty());
    }

    /// Invalid null collection data retains a usable default and unknown fields survive round trips.
    @Test
    void invalidSelectionAndUnknownFieldsPreserveCompatibility() {
        JsonObject json = JsonParser.parseString("""
                {"selectedInstance": null, "futureOption": {"enabled": true}}
                """).getAsJsonObject();
        LauncherSettings settings = LauncherSettings.fromJson(json);
        assertTrue(settings.getSelectedInstance().isEmpty());
        JsonObject saved = JsonParser.parseString(settings.toJson()).getAsJsonObject();
        assertEquals(json.get("futureOption"), saved.get("futureOption"));
        assertTrue(saved.getAsJsonObject("selectedInstance").isEmpty());
    }

    /// An observer sees the committed selection and equal commands do not emit duplicate changes.
    @Test
    void selectionNotificationFollowsCommit() {
        LauncherSettings settings = new LauncherSettings();
        GameDirectoryID directory = GameDirectoryID.generate();
        GameInstanceID instance = new GameInstanceID("selected");
        int[] notifications = {0};
        try (Subscription ignored = settings.selectedInstanceState().subscribe((previous, current) -> {
            notifications[0]++;
            assertSame(current, settings.getSelectedInstance());
            assertEquals(instance, settings.getSelectedInstance(directory));
        })) {
            settings.setSelectedInstance(directory, instance);
            settings.setSelectedInstance(directory, instance);
        }
        assertEquals(1, notifications[0]);
    }
}
