// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.application.Platform;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import org.glavo.monetfx.ColorStyle;
import org.jackhuang.hmcl.setting.LauncherSettings;
import org.jackhuang.hmcl.theme.ThemeColor;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises main-settings conversion, command ownership and dispatch through the real JavaFX event loop.
@NotNullByDefault
@EnabledIf("org.jackhuang.hmcl.JavaFXLauncher#isStarted")
final class LauncherSettingsBindingsTest {
    /// Constructing and reading the UI adapter must retain unsupported encoded settings without writing fallbacks.
    @Test
    void readsDisplayFallbacksWithoutNormalizingPersistence() throws Exception {
        LauncherSettings source = Objects.requireNonNull(LauncherSettings.fromJson(JsonParser.parseString("""
                {"themeColorStyle":{"futureStyle":true},"customThemeColor":"future-color",
                 "customBackgroundPaint":"future-paint","backgroundFallbackPaint":"future-fallback"}
                """).getAsJsonObject()));
        String before = source.toJson();
        AtomicInteger changes = new AtomicInteger();
        try (Subscription ignored = source.onChange(changes::incrementAndGet)) {
            onFx(() -> {
                try (LauncherSettingsBindings view = new LauncherSettingsBindings(source)) {
                    assertEquals(ColorStyle.FIDELITY, view.themeColorStyleProperty().get());
                    assertEquals(ThemeColor.DEFAULT, view.customThemeColorProperty().get());
                    assertNull(view.customBackgroundPaintProperty().get());
                    assertEquals(Color.WHITE, view.backgroundFallbackPaintProperty().get());
                }
                return null;
            });
        }
        assertEquals(0, changes.get());
        assertEquals(before, source.toJson());
    }

    /// Explicit appearance edits retain byte-rounded color and gradient serialization from existing settings files.
    @Test
    void writesExistingAppearanceFormatForUserEdits() throws Exception {
        LauncherSettings source = new LauncherSettings();
        onFx(() -> {
            try (LauncherSettingsBindings view = new LauncherSettingsBindings(source)) {
                view.customThemeColorProperty().set(Objects.requireNonNull(ThemeColor.of("#336699")));
                view.themeColorStyleProperty().set(ColorStyle.TONAL_SPOT);
                view.customBackgroundPaintProperty().set(Color.web("#10203080"));
                Paint gradient = Paint.valueOf("linear-gradient(from 0% 0% to 100% 100%, #336699 0%, #ffffff 100%)");
                view.backgroundFallbackPaintProperty().set(gradient);
                view.getThemeAppearanceOverrides().add("background");
                JsonObject json = JsonParser.parseString(source.toJson()).getAsJsonObject();
                assertEquals("#336699", json.get("customThemeColor").getAsString());
                assertEquals("TONAL_SPOT", json.get("themeColorStyle").getAsString());
                assertEquals("#10203080", json.get("customBackgroundPaint").getAsString());
                assertEquals(gradient.toString(), json.get("backgroundFallbackPaint").getAsString());
                assertEquals(Set.of("background"), source.getThemeAppearanceOverrides());
                assertEquals(gradient, LauncherSettingValues.paint(source.backgroundFallbackPaintProperty().get(), null));
                view.getThemeAppearanceOverrides().remove("background");
                assertTrue(source.getThemeAppearanceOverrides().isEmpty());
            }
            return null;
        });
    }

    /// Background state changes become FX events; closing suppresses queued events and all outgoing UI commands.
    @Test
    void ownsDispatchAndReleasesEveryCommandPath() throws Exception {
        LauncherSettings source = new LauncherSettings();
        AtomicInteger notifications = new AtomicInteger();
        LauncherSettingsBindings view = onFx(() -> {
            LauncherSettingsBindings result = new LauncherSettingsBindings(source);
            result.downloadThreadsProperty().addListener((observable, previous, current) -> {
                assertTrue(Platform.isFxApplicationThread());
                notifications.incrementAndGet();
            });
            CompletableFuture.runAsync(() -> {
                source.downloadThreadsProperty().set(8);
                source.launcherFontFamilyProperty().set("test font");
                source.setThemeAppearanceOverridden("background", true);
            }).get(10, TimeUnit.SECONDS);
            assertEquals(64, result.downloadThreadsProperty().get());
            return result;
        });
        onFx(() -> {
            assertEquals(8, view.downloadThreadsProperty().get());
            assertEquals("test font", view.launcherFontFamilyProperty().get());
            assertEquals(Set.of("background"), view.getThemeAppearanceOverrides());
            assertEquals(1, notifications.get());
            CompletableFuture.runAsync(() -> source.downloadThreadsProperty().set(16)).get(10, TimeUnit.SECONDS);
            view.close();
            view.close();
            view.downloadThreadsProperty().set(32);
            view.launcherFontFamilyProperty().set("closed");
            view.customBackgroundPaintProperty().set(Color.RED);
            view.getThemeAppearanceOverrides().add("themeColor");
            assertEquals(16, source.downloadThreadsProperty().get());
            assertEquals("test font", source.launcherFontFamilyProperty().get());
            assertNull(source.customBackgroundPaintProperty().get());
            assertEquals(Set.of("background"), source.getThemeAppearanceOverrides());
            return null;
        });
        onFx(() -> {
            assertEquals(32, view.downloadThreadsProperty().get());
            assertEquals(2, notifications.get());
            return null;
        });
    }

    /// A nullable string editor uses the existing text-property API without losing nulls or issuing extra commands.
    @Test
    void bridgesNullableTextAndPrimitiveValues() throws Exception {
        LauncherSettings source = new LauncherSettings();
        onFx(() -> {
            try (LauncherSettingsBindings view = new LauncherSettingsBindings(source)) {
                assertNull(view.proxyHostProperty().get());
                view.proxyHostProperty().set("127.0.0.1");
                view.proxyPortProperty().set(8080);
                view.hasProxyAuthProperty().set(true);
                assertEquals("127.0.0.1", source.proxyHostProperty().get());
                assertEquals(8080, source.proxyPortProperty().get());
                assertTrue(source.hasProxyAuthProperty().get());
                source.proxyHostProperty().set(null);
                assertNull(view.proxyHostProperty().get());
                source.proxyPortProperty().set(1080);
                assertEquals(1080, view.proxyPortProperty().get());
            }
            return null;
        });
    }

    /// Executes assertions on FX and propagates any failure through a bounded wait on the test thread.
    private static <T extends @Nullable Object> T onFx(Callable<T> action) throws Exception {
        FutureTask<T> result = new FutureTask<>(action);
        Platform.runLater(result);
        return result.get(15, TimeUnit.SECONDS);
    }
}
