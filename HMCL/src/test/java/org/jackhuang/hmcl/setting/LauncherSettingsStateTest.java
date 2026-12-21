// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jackhuang.hmcl.theme.ThemeReference;
import org.jackhuang.hmcl.util.FileSaver;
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

/// Verifies main settings persistence, appearance data and concurrent commands without presentation classes.
@NotNullByDefault
final class LauncherSettingsStateTest {
    /// Main settings can retain the existing appearance strings and theme identity without decoding UI values.
    @Test
    void preservesAppearanceFormatAndUntouchedDefaults() {
        LauncherSettings defaults = new LauncherSettings();
        assertEquals(Set.of("$schema"), json(defaults).keySet());
        assertEquals("blue", defaults.customThemeColorProperty().get());
        assertEquals("FIDELITY", defaults.themeColorStyleProperty().get());
        assertEquals("2021-08-26", defaults.builtinBackgroundIdProperty().get());
        assertEquals("#ffffff", defaults.backgroundFallbackPaintProperty().get());
        JsonObject original = JsonParser.parseString("""
                {"$schema":"https://schemas.glavo.site/hmcl/launcher-settings/1.0.1",
                 "customThemeColor":"#336699", "themeColorStyle":"TONAL_SPOT",
                 "customBackgroundPaint":"linear-gradient(from 0% 0% to 100% 100%, #336699 0%, #ffffff 100%)",
                 "backgroundFallbackPaint":"#10203080", "themeAppearanceOverrides":["themeColor","futureOverride"],
                 "selectedTheme":{"packId":"example.pack","themeId":"dark"},"futureSetting":{"keep":true}}
                """).getAsJsonObject();
        LauncherSettings settings = Objects.requireNonNull(LauncherSettings.fromJson(original));
        assertEquals("#336699", settings.customThemeColorProperty().get());
        assertEquals("TONAL_SPOT", settings.themeColorStyleProperty().get());
        assertEquals(new ThemeReference("example.pack", "dark"), settings.getSelectedThemeOrDefault());
        assertEquals(original, json(settings));
        assertEquals(new ThemeReference("example.pack", "dark"), new ThemeReference(" example.pack ", " dark "));
        assertThrows(IllegalArgumentException.class, () -> new ThemeReference("bad/id", null));
        assertThrows(IllegalArgumentException.class, () -> new ThemeReference("example.pack", ""));
    }

    /// Unsupported field shapes remain independent JSON values until an explicit value edit replaces them.
    @Test
    void preservesUnsupportedAppearanceDataUntilEdited() {
        LauncherSettings settings = Objects.requireNonNull(LauncherSettings.fromJson(JsonParser.parseString("""
                {"themeColorStyle":{"futureStyle":true},"customBackgroundPaint":{"futurePaint":[1,2]},
                 "commonDirectoryType":{"futureDirectory":true},"customThemeColor":"future-color"}
                """).getAsJsonObject()));
        assertEquals("FIDELITY", settings.themeColorStyleProperty().get());
        assertNull(settings.customBackgroundPaintProperty().get());
        JsonObject before = json(settings);
        AtomicInteger changes = new AtomicInteger();
        try (Subscription ignored = settings.onFieldChange(field -> {
            assertSame(settings.themeColorStyleProperty(), field);
            assertEquals("MONOCHROME", json(settings).get("themeColorStyle").getAsString());
            changes.incrementAndGet();
        })) {
            settings.themeColorStyleProperty().set("MONOCHROME");
        }
        assertEquals(1, changes.get());
        assertTrue(before.getAsJsonObject("themeColorStyle").get("futureStyle").getAsBoolean());
        JsonObject after = json(settings);
        assertEquals(before.get("customBackgroundPaint"), after.get("customBackgroundPaint"));
        assertEquals(before.get("commonDirectoryType"), after.get("commonDirectoryType"));
        assertEquals("future-color", after.get("customThemeColor").getAsString());
    }

    /// Primitive-style nulls still coerce to zero or false, while nullable preferences retain null.
    @Test
    void retainsNullCompatibilityAndImmutableOverrideSnapshots() {
        LauncherSettings settings = Objects.requireNonNull(LauncherSettings.fromJson(JsonParser.parseString("""
                {"downloadThreads":null,"autoDownloadThreads":null,"backgroundOpacity":null,
                 "logLines":null,"animationDisabled":null,"themeAppearanceOverrides":["background"]}
                """).getAsJsonObject()));
        assertEquals(0, settings.downloadThreadsProperty().get());
        assertFalse(settings.autoDownloadThreadsProperty().get());
        assertEquals(0.0, settings.backgroundOpacityProperty().get());
        assertNull(settings.logLinesProperty().get());
        assertNull(settings.animationDisabledProperty().get());
        @Unmodifiable Set<String> snapshot = settings.getThemeAppearanceOverrides();
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add("external"));
        settings.setThemeAppearanceOverridden("themeColor", true);
        settings.setThemeAppearanceOverridden("background", false);
        assertEquals(Set.of("background"), snapshot);
        assertEquals(Set.of("themeColor"), settings.getThemeAppearanceOverrides());
    }

    /// Concurrent per-key commands retain every update without exposing the store's mutable collection.
    @Test
    void atomicallyUpdatesOverrideMembership() throws Exception {
        LauncherSettings settings = new LauncherSettings();
        List<CompletableFuture<Void>> writers = new ArrayList<>();
        for (int writer = 0; writer < 4; writer++) {
            int current = writer;
            writers.add(CompletableFuture.runAsync(() -> {
                for (int index = 0; index < 100; index++)
                    settings.setThemeAppearanceOverridden(current + ":" + index, true);
            }));
        }
        CompletableFuture.allOf(writers.toArray(CompletableFuture<?>[]::new)).get(10, TimeUnit.SECONDS);
        assertEquals(400, settings.getThemeAppearanceOverrides().size());
        AtomicInteger changes = new AtomicInteger();
        try (Subscription ignored = settings.themeAppearanceOverridesState().onChange(changes::incrementAndGet)) {
            settings.setThemeAppearanceOverridden("0:0", true);
            settings.setThemeAppearanceOverridden("missing", false);
        }
        assertEquals(0, changes.get());
    }

    /// Real-file saves observe committed background edits and closing the owned subscription stops further writes.
    @Test
    void savesBackgroundCommandsAndPreservesUnknownFields(@TempDir Path temporary) throws Exception {
        Path location = temporary.resolve("launcher-settings.json");
        Files.writeString(location, """
                {"$schema":"https://schemas.glavo.site/hmcl/launcher-settings/1.0.1","futureSetting":{"keep":true}}
                """);
        JsonSettingFile<LauncherSettings> file = new JsonSettingFile<>(location, "launcher settings",
                LauncherSettings.class, LauncherSettings.CURRENT_SCHEMA, LauncherSettings::new, LauncherSettings.SETTINGS_GSON);
        LauncherSettings settings = file.load(null).value();
        try (Subscription ignored = file.installAutoSave(settings)) {
            CompletableFuture.runAsync(() -> {
                settings.downloadThreadsProperty().set(16);
                settings.customBackgroundPaintProperty().set("#33669980");
                settings.setThemeAppearanceOverridden("background", true);
            }).get(10, TimeUnit.SECONDS);
            FileSaver.waitForAllSaves();
            LauncherSettings restored = file.load(null).value();
            assertEquals(16, restored.downloadThreadsProperty().get());
            assertEquals("#33669980", restored.customBackgroundPaintProperty().get());
            assertTrue(restored.getThemeAppearanceOverrides().contains("background"));
            assertTrue(json(restored).getAsJsonObject("futureSetting").get("keep").getAsBoolean());
            assertEquals("https://schemas.glavo.site/hmcl/launcher-settings/1.0.1", json(restored).get("$schema").getAsString());
        }
        Files.writeString(location, "closed");
        settings.downloadThreadsProperty().set(32);
        FileSaver.waitForAllSaves();
        assertEquals("closed", Files.readString(location));
    }

    /// Parses the public codec output without introducing any alternative serialization configuration.
    private static JsonObject json(LauncherSettings settings) {
        return JsonParser.parseString(settings.toJson()).getAsJsonObject();
    }

    /// Interface style defaults to the compact design and round-trips explicit selections through the public codec.
    @Test
    void persistsExplicitInterfaceStyle() {
        LauncherSettings settings = new LauncherSettings();
        assertEquals(UiStyle.DEFAULT, settings.getUiStyleOrDefault());
        assertFalse(json(settings).has("uiStyle"));

        settings.uiStyleProperty().set(UiStyle.AURORA);
        assertEquals("AURORA", json(settings).get("uiStyle").getAsString());

        LauncherSettings restored = Objects.requireNonNull(LauncherSettings.fromJson(json(settings)));
        assertEquals(UiStyle.AURORA, restored.getUiStyleOrDefault());
        assertEquals("/assets/css/style/aurora.css", UiStyle.stylesheetOf(restored.uiStyleProperty().get()));
    }

    /// Missing or unknown style names resolve to the compact default instead of failing the load.
    @Test
    void fallsBackToDefaultInterfaceStyle() {
        assertEquals("/assets/css/style/default.css", UiStyle.stylesheetOf(null));

        LauncherSettings unknown = Objects.requireNonNull(LauncherSettings.fromJson(JsonParser.parseString("""
                {"uiStyle":"MIDNIGHT","futureSetting":{"keep":true}}
                """).getAsJsonObject()));
        assertEquals(UiStyle.DEFAULT, unknown.getUiStyleOrDefault());
        assertEquals("/assets/css/style/default.css", UiStyle.stylesheetOf(unknown.uiStyleProperty().get()));
        assertTrue(json(unknown).getAsJsonObject("futureSetting").get("keep").getAsBoolean());
    }

    /// Every selectable style ships the stylesheet its resource path points at.
    @Test
    void everyInterfaceStyleShipsItsStylesheet() {
        for (UiStyle style : UiStyle.values()) {
            assertNotNull(UiStyle.class.getResource(style.stylesheet()), style.name());
        }
    }
}
