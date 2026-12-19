// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonObject;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises user preferences and Java-path membership with no presentation dependencies.
@NotNullByDefault
final class UserSettingsStateTest {
    /// Path edits preserve insertion order, suppress duplicates and detach closed observers.
    @Test
    void publishesImmutableOrderedPathSnapshots() {
        UserSettings settings = new UserSettings();
        List<Set<String>> changes = new ArrayList<>();
        @Unmodifiable Set<String> original = settings.getUserJava();
        try (Subscription ignored = settings.userJavaState().subscribe((previous, current) -> changes.add(current))) {
            assertTrue(settings.addUserJava("java-b"));
            assertTrue(settings.addUserJava("java-a"));
            assertFalse(settings.addUserJava("java-a"));
            assertFalse(settings.removeUserJava("missing"));
            assertTrue(settings.removeUserJava("java-b"));
            assertTrue(settings.addUserJava("java-b"));
        }
        assertTrue(original.isEmpty());
        assertEquals(4, changes.size());
        assertEquals(List.of("java-b"), new ArrayList<>(changes.get(0)));
        assertEquals(List.of("java-a", "java-b"), new ArrayList<>(settings.getUserJava()));
        assertThrows(UnsupportedOperationException.class, () -> settings.getUserJava().clear());
        settings.removeUserJava("java-a");
        assertEquals(4, changes.size());
        assertEquals(Set.of("java-b"), settings.getUserJava());
    }

    /// Disabled paths have independent ownership and notify after membership has committed.
    @Test
    void keepsDisabledPathsSeparateFromUserPaths() {
        UserSettings settings = new UserSettings();
        settings.addUserJava("java-a");
        List<Boolean> changes = new ArrayList<>();
        try (Subscription ignored = settings.disabledJavaState().subscribe((previous, current) -> {
            assertEquals(current, settings.getDisabledJava());
            changes.add(current.contains("java-a"));
        })) {
            assertTrue(settings.removeUserJava("java-a"));
            assertTrue(settings.addDisabledJava("java-a"));
            assertFalse(settings.addDisabledJava("java-a"));
            assertTrue(settings.removeDisabledJava("java-a"));
            assertFalse(settings.removeDisabledJava("java-a"));
            assertTrue(settings.addUserJava("java-a"));
        }
        assertEquals(List.of(true, false), changes);
        assertEquals(Set.of("java-a"), settings.getUserJava());
        assertTrue(settings.getDisabledJava().isEmpty());
    }

    /// Background editors do not overwrite other writers' path changes.
    @Test
    void preservesConcurrentPathMembershipEdits() throws Exception {
        UserSettings settings = new UserSettings();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> work = new ArrayList<>();
        try {
            for (int writer = 0; writer < 4; writer++) {
                int index = writer;
                work.add(pool.submit(() -> {
                    try {
                        assertTrue(start.await(10, TimeUnit.SECONDS));
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(exception);
                    }
                    for (int path = 0; path < 100; path++)
                        assertTrue(settings.addUserJava("java-" + index + "-" + path));
                }));
            }
            start.countDown();
            for (Future<?> future : work)
                future.get(10, TimeUnit.SECONDS);
            assertEquals(400, settings.getUserJava().size());
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    /// Existing JSON arrays, schema patches and unknown fields survive real asynchronous persistence.
    @Test
    void retainsFormatAndAutomaticallySavesPreferences(@TempDir Path temporary) throws Exception {
        Path location = temporary.resolve("user-settings.json");
        Files.writeString(location, """
                {"$schema":"https://schemas.glavo.site/hmcl/user-settings/1.0.1",
                 "logRetention":7,"enableOfflineAccount":true,"fontAntiAliasing":"gray",
                 "userJava":["java-b","java-a","java-b"],"disabledJava":["java-c"],
                 "futureOption":{"keep":true}}
                """);
        JsonSettingFile<UserSettings> file = new JsonSettingFile<>(location, "test user settings", UserSettings.class,
                UserSettings.CURRENT_SCHEMA, UserSettings::new, JsonUtils.GSON);
        UserSettings settings = file.load(null).value();
        assertEquals(List.of("java-b", "java-a"), new ArrayList<>(settings.getUserJava()));
        assertTrue(settings.isEnableOfflineAccount());
        try (Subscription ignored = file.installAutoSave(settings)) {
            settings.removeUserJava("java-b");
            settings.addDisabledJava("java-b");
            settings.setLogRetention(-1);
            settings.setFontAntiAliasing(null);
            FileSaver.waitForAllSaves();
            assertFalse(settings.isSavePending());
        }
        UserSettings restored = file.load(null).value();
        assertEquals(-1, restored.getLogRetention());
        assertNull(restored.getFontAntiAliasing());
        assertTrue(restored.isEnableOfflineAccount());
        assertEquals(Set.of("java-a"), restored.getUserJava());
        assertEquals(List.of("java-c", "java-b"), new ArrayList<>(restored.getDisabledJava()));
        JsonObject stored = JsonUtils.fromNonNullJson(Files.readString(location), JsonObject.class);
        assertEquals("https://schemas.glavo.site/hmcl/user-settings/1.0.1", stored.get("$schema").getAsString());
        assertTrue(stored.getAsJsonObject("futureOption").get("keep").getAsBoolean());
        assertFalse(stored.has("fontAntiAliasing"));
        Files.writeString(location, "closed");
        settings.setEnableOfflineAccount(false);
        FileSaver.waitForAllSaves();
        assertEquals("closed", Files.readString(location));
    }

    /// Primitive nulls keep legacy defaults and null collections cannot replace usable empty sets.
    @Test
    void preservesDefaultsForNullValues() {
        UserSettings settings = Objects.requireNonNull(UserSettings.fromJson("""
                {"logRetention":null,"enableOfflineAccount":null,"fontAntiAliasing":null,
                 "userJava":null,"disabledJava":null,"futureOption":true}
                """));
        assertEquals(0, settings.getLogRetention());
        assertFalse(settings.isEnableOfflineAccount());
        assertNull(settings.getFontAntiAliasing());
        assertTrue(settings.getUserJava().isEmpty());
        assertTrue(settings.getDisabledJava().isEmpty());
        settings.addUserJava("java-a");
        JsonObject stored = JsonUtils.GSON.toJsonTree(settings).getAsJsonObject();
        assertEquals(0, stored.get("logRetention").getAsInt());
        assertFalse(stored.get("enableOfflineAccount").getAsBoolean());
        assertTrue(stored.get("futureOption").getAsBoolean());
    }
}
