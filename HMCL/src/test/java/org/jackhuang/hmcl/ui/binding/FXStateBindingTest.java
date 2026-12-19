// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies thread confinement, burst coalescing and subscription disposal for business state views.
@NotNullByDefault
@EnabledIf("org.jackhuang.hmcl.JavaFXLauncher#isStarted")
final class FXStateBindingTest {
    /// Many background changes queue a single refresh that reads the latest value on FX.
    @Test
    void coalescesBackgroundChangesOnFxThread() throws Exception {
        MutableState<Integer> state = new MutableState<>(0);
        AtomicInteger notifications = new AtomicInteger();
        FXStateBinding<Integer> binding = onFx(() -> {
            FXStateBinding<Integer> result = new FXStateBinding<>(state.view());
            assertEquals(0, result.get());
            result.addListener((InvalidationListener) observable -> {
                assertTrue(Platform.isFxApplicationThread());
                notifications.incrementAndGet();
                assertEquals(1000, result.get());
            });
            CompletableFuture.runAsync(() -> {
                for (int i = 1; i <= 1000; i++)
                    state.set(i);
            }).get(10, TimeUnit.SECONDS);
            return result;
        });
        onFx(() -> {
            assertEquals(1000, binding.get());
            assertEquals(1, notifications.get());
            binding.dispose();
            return null;
        });
    }

    /// Disposing before a queued refresh suppresses it and prevents further registrations from firing.
    @Test
    void disposalCancelsQueuedAndFutureRefreshes() throws Exception {
        MutableState<Boolean> state = new MutableState<>(false);
        AtomicInteger notifications = new AtomicInteger();
        onFx(() -> {
            FXStateBinding<Boolean> binding = new FXStateBinding<>(state.view());
            assertFalse(binding.get());
            binding.addListener((InvalidationListener) observable -> notifications.incrementAndGet());
            CompletableFuture.runAsync(() -> state.set(true)).get(10, TimeUnit.SECONDS);
            binding.dispose();
            binding.dispose();
            return null;
        });
        CompletableFuture.runAsync(() -> state.set(false)).get(10, TimeUnit.SECONDS);
        onFx(() -> {
            assertEquals(0, notifications.get());
            return null;
        });
    }

    /// Changes already made on FX update a validated binding immediately.
    @Test
    void fxChangesAreVisibleImmediately() throws Exception {
        MutableState<Integer> state = new MutableState<>(0);
        onFx(() -> {
            FXStateBinding<Integer> binding = new FXStateBinding<>(state.view());
            AtomicInteger current = new AtomicInteger();
            binding.addListener((observable, previous, value) -> current.set(value));
            state.set(4);
            assertEquals(4, current.get());
            assertEquals(4, binding.get());
            binding.dispose();
            return null;
        });
    }

    /// Runs an assertion on FX and propagates failures to the test thread with a bounded timeout.
    private static <T extends @org.jetbrains.annotations.Nullable Object> T onFx(Callable<T> action) throws Exception {
        FutureTask<T> result = new FutureTask<>(action);
        Platform.runLater(result);
        return result.get(15, TimeUnit.SECONDS);
    }
}
