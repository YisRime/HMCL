// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jackhuang.hmcl.util.gson.JsonSchema;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/// Tests for detached launcher state migration.
@NotNullByDefault
public final class LauncherStateTest {
    /// Field notifications identify the changed container after its new value is available.
    @Test
    public void reportsChangedFieldToListeners() {
        LauncherState state = new LauncherState();
        List<Object> fields = new ArrayList<>();
        try (Subscription ignored = state.onFieldChange(source -> {
            assertEquals(state.getX(), state.xState().get());
            assertFalse(state.shouldSaveImmediately(source));
            fields.add(source);
        })) {
            state.setX(0.25);
            state.setX(0.5);
            state.setX(0.5);
        }
        state.setX(0.75);
        assertEquals(2, fields.size());
        assertSame(fields.get(0), fields.get(1));
    }

    /// Only committed window geometry changes defer automatic persistence.
    @Test
    public void identifiesDeferredWindowGeometryFields() {
        LauncherState state = new LauncherState();
        List<Boolean> immediate = new ArrayList<>();
        try (Subscription ignored = state.onFieldChange(field -> immediate.add(state.shouldSaveImmediately(field)))) {
            state.setX(0.25);
            state.setY(0.5);
            state.setWidth(1280);
            state.setHeight(720);
            state.setPromptedVersion("3.6.15");
            state.setShownTip("javaVersionTip", 21);
            state.setSchema(new JsonSchema("launcher-state", new JsonSchema.Version(1, 0, 1)));
        }
        assertEquals(List.of(false, false, false, false, true, true, true), immediate);
    }

    /// Tests extracting runtime state fields from a legacy config object.
    @Test
    public void extractsLauncherStateFromLegacyConfigJson() {
        JsonObject settings = JsonParser.parseString("""
                {
                  "x": 0.25,
                  "y": 0.5,
                  "width": 1280.0,
                  "height": 720.0,
                  "promptedVersion": "3.6.15",
                  "shownTips": {
                    "javaVersionTip": 21
                  },
                  "logLines": 5000,
                  "localization": "en"
                }
                """).getAsJsonObject();

        LauncherState state = LegacyConfigMigrator.extractLauncherState(settings);

        assertFalse(settings.has("x"));
        assertFalse(settings.has("y"));
        assertFalse(settings.has("width"));
        assertFalse(settings.has("height"));
        assertFalse(settings.has("promptedVersion"));
        assertFalse(settings.has("shownTips"));
        assertTrue(settings.has("logLines"));
        assertTrue(settings.has("localization"));

        assertEquals(0.25, state.getX(), 1e-9);
        assertEquals(0.5, state.getY(), 1e-9);
        assertEquals(1264.0, state.getWidth());
        assertEquals(704.0, state.getHeight());
        assertEquals("3.6.15", state.getPromptedVersion());
        assertEquals(21.0, state.getShownTips().get("javaVersionTip"));
        assertEquals(LauncherState.CURRENT_SCHEMA, state.getSchema());

        LauncherSettings config = Objects.requireNonNull(LauncherSettings.fromJson(settings));
        assertEquals(5000, config.logLinesProperty().get());
    }
}
