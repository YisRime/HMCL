// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jackhuang.hmcl.util.state.WritableState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.*;

/// Checks writable state and page-owned subscription delivery through the actual JavaFX event loop.
@NotNullByDefault
@EnabledIf("org.jackhuang.hmcl.JavaFXLauncher#isStarted")
final class FXWritableStateTest {
    /// Construction reconciles concurrent changes without issuing any outgoing mutation command.
    @Test
    void initializationNeverWritesBackToBusiness() throws Exception {
        onFx(() -> {
            TrackingState source = new TrackingState();
            try (FXStateProperty<Integer> property = new FXStateProperty<>(source)) {
                assertEquals(1, property.get());
                assertEquals(0, source.writes.get());
                property.set(2);
                assertEquals(2, source.get());
                assertEquals(1, source.writes.get());
                source.value.set(3);
                assertEquals(3, property.get());
                assertEquals(1, source.writes.get());
            }
            return null;
        });
    }

    /// Background changes are presented on FX and closing prevents both delivery and outgoing edits.
    @Test
    void writablePropertyOwnsItsSubscription() throws Exception {
        MutableState<Integer> source = new MutableState<>(0);
        FXStateProperty<Integer> property = onFx(() -> {
            FXStateProperty<Integer> result = new FXStateProperty<>(source);
            result.addListener((observable, previous, current) -> assertTrue(Platform.isFxApplicationThread()));
            CompletableFuture.runAsync(() -> source.set(5)).get(10, TimeUnit.SECONDS);
            assertEquals(0, result.get());
            return result;
        });
        onFx(() -> {
            assertEquals(5, property.get());
            property.close();
            property.close();
            source.set(6);
            assertEquals(5, property.get());
            property.set(7);
            assertEquals(6, source.get());
            return null;
        });
    }

    /// Repeated publications share one FX callback; unregistering suppresses an already queued callback.
    @Test
    void subscriptionsCoalesceAndCancelQueuedDelivery() throws Exception {
        MutableState<Integer> source = new MutableState<>(0);
        AtomicInteger notifications = new AtomicInteger();
        FXSubscriptions owner = new FXSubscriptions();
        InvalidationListener listener = observable -> {
            assertTrue(Platform.isFxApplicationThread());
            notifications.incrementAndGet();
        };
        onFx(() -> {
            owner.listen(source.view(), listener);
            owner.listen(source.view(), listener);
            CompletableFuture.runAsync(() -> {
                for (int i = 1; i <= 1000; i++)
                    source.set(i);
            }).get(10, TimeUnit.SECONDS);
            assertEquals(0, notifications.get());
            return null;
        });
        onFx(() -> {
            assertEquals(1, notifications.get());
            CompletableFuture.runAsync(() -> source.set(1001)).get(10, TimeUnit.SECONDS);
            owner.unlisten(source.view(), listener);
            return null;
        });
        onFx(() -> {
            assertEquals(1, notifications.get());
            source.set(1002);
            assertEquals(1, notifications.get());
            owner.listen(source.view(), listener);
            source.set(1003);
            assertEquals(2, notifications.get());
            owner.close();
            source.set(1004);
            assertEquals(2, notifications.get());
            return null;
        });
    }

    /// Represents a source that changes between the constructor's first read and subscription installation.
    @NotNullByDefault
    private static final class TrackingState implements WritableState<Integer> {
        /// Current committed business value.
        private final MutableState<Integer> value = new MutableState<>(0);
        /// Outgoing commands issued by the UI.
        private final AtomicInteger writes = new AtomicInteger();
        /// Whether the initial stale read has already been returned.
        private boolean read;

        /// Returns an initial stale value once, simulating a concurrent business publication.
        @Override
        public Integer get() {
            if (!read) {
                read = true;
                value.set(1);
                return 0;
            }
            return value.get();
        }

        /// Records explicit UI commands independently from direct business publications.
        @Override
        public void set(Integer current) {
            writes.incrementAndGet();
            value.set(current);
        }

        /// Owns the same cancellation and ordered-delivery contract as the underlying business state.
        @Override
        public Subscription subscribe(BiConsumer<? super Integer, ? super Integer> listener) {
            return value.subscribe(listener);
        }
    }

    /// Runs assertions on FX and propagates any failure through a bounded test-thread wait.
    private static <T extends @Nullable Object> T onFx(Callable<T> action) throws Exception {
        FutureTask<T> result = new FutureTask<>(action);
        Platform.runLater(result);
        return result.get(15, TimeUnit.SECONDS);
    }
}
