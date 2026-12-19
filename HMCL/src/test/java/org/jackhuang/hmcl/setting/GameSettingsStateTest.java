// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import org.jackhuang.hmcl.util.FileSaver;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises game-setting inheritance and durable preset ownership without any presentation classes.
@NotNullByDefault
final class GameSettingsStateTest {
    /// Untouched defaults stay omitted, preset identities remain mandatory and unknown members survive edits.
    @Test
    void retainsDefaultsIdentityAndUnknownFields() {
        JsonObject initial = JsonUtils.GSON.toJsonTree(new GameSettings.Instance()).getAsJsonObject();
        assertEquals(Set.of("$schema"), initial.keySet());
        assertThrows(JsonParseException.class, () -> JsonUtils.GSON.fromJson("{}", GameSettings.Preset.class));
        GameSettings.Instance setting = Objects.requireNonNull(JsonUtils.GSON.fromJson(
                "{\"jvmOptions\":\"-ea\",\"futureSetting\":{\"keep\":true}}", GameSettings.Instance.class));
        setting.jvmOptionsProperty().set("-esa");
        JsonObject encoded = JsonUtils.GSON.toJsonTree(setting).getAsJsonObject();
        assertEquals("-esa", encoded.get("jvmOptions").getAsString());
        assertTrue(encoded.getAsJsonObject("futureSetting").get("keep").getAsBoolean());
        assertFalse(encoded.has("width"));
    }

    /// Unsupported known-field JSON is copied and retained until an actual value edit replaces it.
    @Test
    void preservesUnsupportedJsonUntilAnEdit() {
        GameSettings.Instance setting = Objects.requireNonNull(JsonUtils.GSON.fromJson(
                "{\"maxMemory\":{\"futureAllocator\":{\"enabled\":true}}}", GameSettings.Instance.class));
        JsonObject raw = Objects.requireNonNull(setting.maxMemoryProperty().getRawJson()).getAsJsonObject();
        raw.addProperty("modifiedByCaller", true);
        assertEquals(GameSettings.SUGGESTED_MEMORY, setting.maxMemoryProperty().get());
        JsonObject retained = JsonUtils.GSON.toJsonTree(setting).getAsJsonObject().getAsJsonObject("maxMemory");
        assertFalse(retained.has("modifiedByCaller"));
        assertTrue(retained.getAsJsonObject("futureAllocator").get("enabled").getAsBoolean());
        AtomicInteger saved = new AtomicInteger();
        try (Subscription ignored = setting.onChange(() -> {
            assertNull(setting.maxMemoryProperty().getRawJson());
            assertEquals(768, JsonUtils.GSON.toJsonTree(setting).getAsJsonObject().get("maxMemory").getAsInt());
            saved.incrementAndGet();
        })) {
            setting.maxMemoryProperty().set(768);
        }
        assertEquals(1, saved.get());
    }

    /// Explicit null direct values retain fallback semantics and override membership is immutable and independent.
    @Test
    void preservesNullableOverridesAndLiveInheritance() {
        GameSettings.Preset preset = new GameSettings.Preset(GameSettingsPresetID.generate());
        preset.minMemoryProperty().set(512);
        GameSettings.Instance setting = Objects.requireNonNull(JsonUtils.GSON.fromJson(
                "{\"autoMemory\":null,\"minMemory\":null,\"overrideProperties\":[\"autoMemory\",\"minMemory\"]}",
                GameSettings.Instance.class));
        GameSettings.Effective effective = GameSettings.resolve(preset, setting);
        assertNull(setting.autoMemoryProperty().get());
        assertTrue(effective.getInheritable(GameSettings::autoMemoryProperty));
        assertNull(effective.getInheritable(GameSettings::minMemoryProperty));
        @Unmodifiable Set<String> original = setting.getOverrideProperties();
        assertThrows(UnsupportedOperationException.class, () -> original.add("other"));
        assertTrue(setting.setOverridden(GameSettings.PROPERTY_MIN_MEMORY, false));
        assertFalse(setting.setOverridden(GameSettings.PROPERTY_MIN_MEMORY, false));
        assertTrue(original.contains(GameSettings.PROPERTY_MIN_MEMORY));
        assertEquals(512, effective.getInheritable(GameSettings::minMemoryProperty));
        preset.minMemoryProperty().set(256);
        assertEquals(256, effective.getInheritable(GameSettings::minMemoryProperty));
        setting.addOverrides(List.of(GameSettings.PROPERTY_MIN_MEMORY, "futureOverride"));
        GameSettings.Instance restored = Objects.requireNonNull(JsonUtils.GSON.fromJson(
                JsonUtils.GSON.toJson(setting), GameSettings.Instance.class));
        assertEquals(setting.getOverrideProperties(), restored.getOverrideProperties());
        assertNull(GameSettings.resolve(preset, restored).getInheritable(GameSettings::minMemoryProperty));
    }

    /// Notifications see committed values on the publisher thread and closing detaches field observation.
    @Test
    void publishesCommittedChangesWithoutUiDispatch() throws Exception {
        GameSettings.Instance setting = new GameSettings.Instance();
        List<String> seen = new ArrayList<>();
        try (Subscription ignored = setting.onFieldChange(field -> {
            assertSame(setting.jvmOptionsProperty(), field);
            assertEquals("business-settings-writer", Thread.currentThread().getName());
            seen.add(setting.jvmOptionsProperty().get());
        })) {
            Thread writer = new Thread(() -> setting.jvmOptionsProperty().set("-ea"), "business-settings-writer");
            writer.start();
            writer.join(TimeUnit.SECONDS.toMillis(10));
            assertFalse(writer.isAlive());
        }
        setting.jvmOptionsProperty().set("-esa");
        assertEquals(List.of("-ea"), seen);
    }

    /// Real-file saves include nested edits and removal releases the old preset's automatic-save subscription.
    @Test
    void savesNestedPresetsAndDetachesRemovedEntries(@TempDir Path temporary) throws Exception {
        Path location = temporary.resolve("game-settings.json");
        JsonSettingFile<GameSettingsPresets> file = new JsonSettingFile<>(location, "game settings",
                GameSettingsPresets.class, GameSettingsPresets.CURRENT_SCHEMA, GameSettingsPresets::new, JsonUtils.GSON);
        GameSettingsPresets store = file.load(null).value();
        GameSettings.Preset preset = new GameSettings.Preset(GameSettingsPresetID.generate());
        try (Subscription ignored = file.installAutoSave(store)) {
            store.addPreset(preset);
            @Unmodifiable List<GameSettings.Preset> original = store.getPresets();
            assertThrows(UnsupportedOperationException.class, () -> original.add(preset));
            CompletableFuture.runAsync(() -> preset.jvmOptionsProperty().set("-ea")).get(10, TimeUnit.SECONDS);
            FileSaver.waitForAllSaves();
            GameSettingsPresets restored = file.load(null).value();
            assertEquals("-ea", restored.getPresets().get(0).jvmOptionsProperty().get());
            assertEquals(preset.idProperty().get(), restored.getPresets().get(0).idProperty().get());
            store.removePreset(preset);
            FileSaver.waitForAllSaves();
            assertEquals(List.of(preset), original);
            assertTrue(file.load(null).value().getPresets().isEmpty());
            Files.writeString(location, "removed");
            preset.jvmOptionsProperty().set("-esa");
            FileSaver.waitForAllSaves();
            assertEquals("removed", Files.readString(location));
            store.addPreset(preset);
            preset.jvmOptionsProperty().set("-da");
            FileSaver.waitForAllSaves();
            assertEquals("-da", file.load(null).value().getPresets().get(0).jvmOptionsProperty().get());
        }
    }
}
