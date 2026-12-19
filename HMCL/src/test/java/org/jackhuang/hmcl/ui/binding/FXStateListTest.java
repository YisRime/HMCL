// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/// Checks that immutable business snapshots become correctly owned JavaFX list notifications.
@NotNullByDefault
@EnabledIf("org.jackhuang.hmcl.JavaFXLauncher#isStarted")
final class FXStateListTest {
    /// List replacement is delivered on FX and exposes the old elements to list consumers.
    @Test
    void publishesReadOnlyReplacementOnFx() throws Exception {
        MutableState<@Unmodifiable List<String>> state = new MutableState<>(List.of("old"));
        AtomicInteger changes = new AtomicInteger();
        FXStateList<String> list = onFx(() -> {
            FXStateList<String> result = new FXStateList<>(state.view());
            result.addListener((ListChangeListener<String>) change -> {
                assertTrue(Platform.isFxApplicationThread());
                while (change.next()) {
                    assertEquals(List.of("old"), change.getRemoved());
                    assertEquals(List.of("one", "two"), change.getAddedSubList());
                    changes.incrementAndGet();
                }
            });
            CompletableFuture.runAsync(() -> state.set(List.of("one", "two"))).get(10, TimeUnit.SECONDS);
            return result;
        });
        onFx(() -> {
            assertEquals(List.of("one", "two"), list);
            assertEquals(1, changes.get());
            assertThrows(UnsupportedOperationException.class, () -> list.add("invalid"));
            list.close();
            state.set(List.of());
            assertEquals(List.of("one", "two"), list);
            return null;
        });
    }

    /// An empty snapshot clears the list using a removal notification.
    @Test
    void clearsSnapshotWithoutLosingRemovedItems() throws Exception {
        MutableState<@Unmodifiable List<String>> state = new MutableState<>(List.of("one", "two"));
        onFx(() -> {
            try (FXStateList<String> list = new FXStateList<>(state.view())) {
                AtomicInteger removed = new AtomicInteger();
                list.addListener((ListChangeListener<String>) change -> {
                    while (change.next())
                        removed.addAndGet(change.getRemovedSize());
                });
                state.set(List.of());
                assertTrue(list.isEmpty());
                assertEquals(2, removed.get());
            }
            return null;
        });
    }

    /// Equal entity identifiers still replace credentials objects in mapped UI lists.
    @Test
    void publishesEqualObjectsWithDifferentIdentity() throws Exception {
        String previous = new String("same-id");
        String replacement = new String("same-id");
        MutableState<@Unmodifiable List<String>> state = new MutableState<>(List.of(previous),
                (before, after) -> before.size() == after.size() && before.get(0) == after.get(0));
        onFx(() -> {
            try (FXStateList<String> list = new FXStateList<>(state.view())) {
                AtomicInteger changes = new AtomicInteger();
                list.addListener((ListChangeListener<String>) change -> {
                    while (change.next()) {
                        assertSame(previous, change.getRemoved().get(0));
                        assertSame(replacement, change.getAddedSubList().get(0));
                        changes.incrementAndGet();
                    }
                });
                state.set(List.of(replacement));
                assertSame(replacement, list.get(0));
                assertEquals(1, changes.get());
            }
            return null;
        });
    }

    /// Runs bounded assertions on the JavaFX thread.
    private static <T extends @Nullable Object> T onFx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(15, TimeUnit.SECONDS);
    }
}
