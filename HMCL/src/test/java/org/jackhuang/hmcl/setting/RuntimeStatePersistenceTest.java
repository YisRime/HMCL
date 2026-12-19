// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonObject;
import org.jackhuang.hmcl.util.FileSaver;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies persisted launcher and user state without loading global settings or presentation types.
@NotNullByDefault
final class RuntimeStatePersistenceTest {
    /// Window movement is deferred, immediate changes flush it, and explicit flushing preserves newer geometry.
    @Test
    void defersWindowGeometryUntilAnImmediateChangeOrExplicitSave(@TempDir Path temporary) throws Exception {
        Path location = temporary.resolve("launcher-state.json");
        JsonSettingFile<LauncherState> file = launcherFile(location);
        LauncherState state = file.load(null).value();
        try (Subscription ignored = file.installAutoSave(state)) {
            state.setX(0.25);
            state.setY(0.5);
            state.setWidth(1280);
            state.setHeight(720);
            FileSaver.waitForAllSaves();
            assertFalse(Files.exists(location));
            assertTrue(state.isSavePending());

            state.setShownTip("javaVersionTip", 21);
            FileSaver.waitForAllSaves();
            JsonObject stored = read(location);
            assertEquals(0.25, stored.get("x").getAsDouble());
            assertEquals(0.5, stored.get("y").getAsDouble());
            assertEquals(1280.0, stored.get("width").getAsDouble());
            assertEquals(720.0, stored.get("height").getAsDouble());
            assertEquals(21, stored.getAsJsonObject("shownTips").get("javaVersionTip").getAsInt());
            assertFalse(state.isSavePending());

            state.setWidth(1440);
            FileSaver.waitForAllSaves();
            assertEquals(1280.0, read(location).get("width").getAsDouble());
            assertTrue(state.isSavePending());
            file.save(state);
            state.setSavePending(false);
            FileSaver.waitForAllSaves();
            LauncherState restored = launcherFile(location).load(null).value();
            assertEquals(1440.0, restored.getWidth());
            assertEquals(21.0, restored.getShownTips().get("javaVersionTip"));
        }
        Files.writeString(location, "closed");
        state.setPromptedVersion("3.6.15");
        FileSaver.waitForAllSaves();
        assertEquals("closed", Files.readString(location));
    }

    /// Existing state files keep unknown data and expose immutable, stable marker snapshots.
    @Test
    void retainsExistingLauncherFormatAndNullableTipMarkers(@TempDir Path temporary) throws Exception {
        Path location = temporary.resolve("launcher-state.json");
        Files.writeString(location, """
                {"$schema":"https://schemas.glavo.site/hmcl/launcher-state/1.0.1",
                 "x":0.25,"y":0.5,"width":1280.0,"height":720.0,"promptedVersion":"3.6.15",
                 "shownTips":{"javaVersionTip":21,"futureMarker":{"enabled":true},"nullMarker":null},
                 "futureState":{"keep":true}}
                """);
        JsonSettingFile<LauncherState> file = launcherFile(location);
        LauncherState state = file.load(null).value();
        @Unmodifiable Map<String, @Nullable Object> original = state.getShownTips();
        assertEquals("3.6.15", state.getPromptedVersion());
        assertTrue(original.containsKey("nullMarker"));
        assertNull(original.get("nullMarker"));
        assertThrows(UnsupportedOperationException.class, () -> original.put("external", true));
        try (Subscription ignored = file.installAutoSave(state)) {
            state.setShownTip("newMarker", true);
            state.setPromptedVersion(null);
            FileSaver.waitForAllSaves();
        }
        assertFalse(original.containsKey("newMarker"));
        JsonObject stored = read(location);
        assertEquals("https://schemas.glavo.site/hmcl/launcher-state/1.0.1", stored.get("$schema").getAsString());
        assertTrue(stored.getAsJsonObject("futureState").get("keep").getAsBoolean());
        assertTrue(stored.getAsJsonObject("shownTips").getAsJsonObject("futureMarker").get("enabled").getAsBoolean());
        assertTrue(stored.getAsJsonObject("shownTips").get("newMarker").getAsBoolean());
        assertFalse(stored.has("promptedVersion"));
        assertTrue(state.getShownTips().containsKey("nullMarker"));
    }

    /// Agreement acknowledgements publish committed values once and persist immediately without toolkit dispatch.
    @Test
    void persistsAgreementVersionsAndReleasesSubscribers(@TempDir Path temporary) throws Exception {
        Path location = temporary.resolve("user-state.json");
        Files.writeString(location, """
                {"$schema":"https://schemas.glavo.site/hmcl/user-state/1.0.1",
                 "agreementVersion":1,"terracottaAgreementVersion":2,"platformPromptVersion":3,
                 "futureState":{"enabled":true}}
                """);
        JsonSettingFile<UserState> file = new JsonSettingFile<>(location, "test user state", UserState.class,
                UserState.CURRENT_SCHEMA, UserState::new, JsonUtils.GSON);
        UserState state = file.load(null).value();
        List<Integer> versions = new ArrayList<>();
        try (Subscription saving = file.installAutoSave(state);
             Subscription observation = state.agreementVersionState().subscribe((previous, current) -> {
                 assertEquals(current.intValue(), state.getAgreementVersion());
                 versions.add(current);
             })) {
            state.setAgreementVersion(4);
            state.setAgreementVersion(4);
            state.setTerracottaAgreementVersion(5);
            state.setPlatformPromptVersion(6);
            FileSaver.waitForAllSaves();
            assertEquals(List.of(4), versions);
            assertFalse(state.isSavePending());
        }
        UserState restored = file.load(null).value();
        assertEquals(4, restored.getAgreementVersion());
        assertEquals(5, restored.getTerracottaAgreementVersion());
        assertEquals(6, restored.getPlatformPromptVersion());
        JsonObject stored = read(location);
        assertEquals("https://schemas.glavo.site/hmcl/user-state/1.0.1", stored.get("$schema").getAsString());
        assertTrue(stored.getAsJsonObject("futureState").get("enabled").getAsBoolean());
        Files.writeString(location, "closed");
        state.setAgreementVersion(7);
        FileSaver.waitForAllSaves();
        assertEquals(List.of(4), versions);
        assertEquals("closed", Files.readString(location));
    }

    /// Fresh defaults stay omitted and invalid marker containers do not replace the usable empty snapshot.
    @Test
    void omitsUnchangedDefaultsAndRetainsDefaultsForInvalidCollections() {
        LauncherState state = new LauncherState();
        JsonObject initial = JsonUtils.GSON.toJsonTree(state).getAsJsonObject();
        assertEquals(1, initial.size());
        state.setX(0.0);
        state.setPromptedVersion(null);
        assertEquals(initial, JsonUtils.GSON.toJsonTree(state));
        UserState user = new UserState();
        user.setAgreementVersion(0);
        assertEquals(1, JsonUtils.GSON.toJsonTree(user).getAsJsonObject().size());

        LauncherState invalid = Objects.requireNonNull(JsonUtils.GSON.fromJson(
                "{\"shownTips\":null,\"futureState\":true}", LauncherState.class));
        assertEquals(Map.of(), invalid.getShownTips());
        invalid.setShownTip("javaVersionTip", 21);
        assertTrue(JsonUtils.GSON.toJsonTree(invalid).getAsJsonObject().get("futureState").getAsBoolean());
    }

    /// Explicit null scalar values retain the zero defaults used by the previous numeric properties.
    @Test
    void readsNullNumericValuesAsZero() {
        LauncherState launcher = Objects.requireNonNull(JsonUtils.GSON.fromJson(
                "{\"x\":null,\"y\":null,\"width\":null,\"height\":null}", LauncherState.class));
        assertEquals(0.0, launcher.getX());
        assertEquals(0.0, launcher.getY());
        assertEquals(0.0, launcher.getWidth());
        assertEquals(0.0, launcher.getHeight());
        UserState user = Objects.requireNonNull(UserState.fromJson(
                "{\"agreementVersion\":null,\"terracottaAgreementVersion\":null,\"platformPromptVersion\":null}"));
        assertEquals(0, user.getAgreementVersion());
        assertEquals(0, user.getTerracottaAgreementVersion());
        assertEquals(0, user.getPlatformPromptVersion());
        JsonObject stored = JsonUtils.GSON.toJsonTree(user).getAsJsonObject();
        assertEquals(0, stored.get("agreementVersion").getAsInt());
        assertEquals(0, stored.get("terracottaAgreementVersion").getAsInt());
        assertEquals(0, stored.get("platformPromptVersion").getAsInt());
    }

    /// Creates the production persistence helper with only a neutral JSON codec.
    private static JsonSettingFile<LauncherState> launcherFile(Path location) {
        return new JsonSettingFile<>(location, "test launcher state", LauncherState.class,
                LauncherState.CURRENT_SCHEMA, LauncherState::new, JsonUtils.GSON);
    }

    /// Reads actual asynchronous save output, making failed or missing writes fail the test.
    private static JsonObject read(Path location) throws Exception {
        return JsonUtils.fromNonNullJson(Files.readString(location), JsonObject.class);
    }
}
