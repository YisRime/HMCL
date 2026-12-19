// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/// Checks notification ordering, ownership and thread safety without any UI toolkit.
@NotNullByDefault
final class MutableStateTest {
    /// Nullable values are explicit and equal replacements produce no notification.
    @Test
    void nullableValuesAndReadOnlyView() {
        MutableState<@Nullable String> state = new MutableState<>(null);
        List<String> changes = new ArrayList<>();
        state.view().subscribe((previous, current) -> changes.add(previous + "->" + current));
        state.set("one");
        state.set(new String("one"));
        state.set(null);
        assertEquals(List.of("null->one", "one->null"), changes);
        assertNull(state.view().get());
        assertSame(state.view(), state.view());
        assertFalse(state.view() instanceof MutableState<?>);
    }

    /// A listener's update is queued after delivery of the current change to every listener.
    @Test
    void reentrantUpdatesKeepNotificationOrder() {
        MutableState<Integer> state = new MutableState<>(0);
        List<String> calls = new ArrayList<>();
        state.subscribe((previous, current) -> {
            calls.add("first:" + previous + "->" + current);
            if (current == 1)
                state.set(2);
        });
        state.subscribe((previous, current) -> calls.add("second:" + previous + "->" + current));
        state.set(1);
        assertEquals(List.of("first:0->1", "second:0->1", "first:1->2", "second:1->2"), calls);
    }

    /// Unsubscribing during delivery removes a listener from the current and queued notifications.
    @Test
    void closingSubscriptionDropsQueuedNotifications() {
        MutableState<Integer> state = new MutableState<>(0);
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<@Nullable Subscription> registration = new AtomicReference<>();
        state.subscribe((previous, current) -> {
            if (current == 1) {
                state.set(2);
                Subscription subscription = Objects.requireNonNull(registration.get());
                subscription.close();
                subscription.close();
            }
        });
        registration.set(state.subscribe((previous, current) -> calls.incrementAndGet()));
        state.set(1);
        assertEquals(2, state.get());
        assertEquals(0, calls.get());
    }

    /// Listener failures leave the notification queue usable and do not starve other subscribers.
    @Test
    void listenerFailureDoesNotLoseChanges() {
        MutableState<Integer> state = new MutableState<>(0);
        IllegalStateException failure = new IllegalStateException("listener failed");
        List<Integer> delivered = new ArrayList<>();
        Subscription failing = state.subscribe((previous, current) -> {
            if (current == 1)
                state.set(2);
            throw failure;
        });
        state.subscribe((previous, current) -> delivered.add(current));
        assertSame(failure, assertThrows(IllegalStateException.class, () -> state.set(1)));
        failing.close();
        state.set(3);
        assertEquals(List.of(1, 2, 3), delivered);
    }

    /// A mapped subscription filters unchanged derived values and closes its upstream registration.
    @Test
    void derivedViewsDoNotOwnPermanentSubscriptions() {
        MutableState<Integer> state = new MutableState<>(0);
        State<Boolean> even = state.view().map(value -> value % 2 == 0);
        List<Boolean> values = new ArrayList<>();
        Subscription subscription = even.subscribe((previous, current) -> values.add(current));
        state.set(2);
        state.set(3);
        state.set(5);
        subscription.close();
        state.set(6);
        assertEquals(List.of(false), values);
        assertTrue(even.get());
    }

    /// An update cannot lose increments even when many threads mutate concurrently.
    @Test
    void concurrentUpdatesAreAtomicAndOrdered() throws Exception {
        MutableState<Integer> state = new MutableState<>(0);
        List<Integer> values = new ArrayList<>();
        state.subscribe((previous, current) -> values.add(current));
        List<CompletableFuture<Void>> writers = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            writers.add(CompletableFuture.runAsync(() -> {
                for (int j = 0; j < 250; j++)
                    state.update(value -> value + 1);
            }));
        }
        CompletableFuture.allOf(writers.toArray(CompletableFuture[]::new)).get(10, TimeUnit.SECONDS);
        assertEquals(2000, state.get());
        assertEquals(2000, values.size());
        for (int i = 0; i < values.size(); i++)
            assertEquals(i + 1, values.get(i));
    }

    /// Callbacks run outside the state lock, and a second setter can commit during delivery.
    @Test
    void notificationsDoNotHoldStateLock() throws Exception {
        MutableState<Integer> state = new MutableState<>(0);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        List<Integer> changes = new ArrayList<>();
        state.subscribe((previous, current) -> {
            changes.add(current);
            if (current == 1) {
                entered.countDown();
                try {
                    assertTrue(release.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(exception);
                }
            }
        });
        CompletableFuture<Void> first = CompletableFuture.runAsync(() -> state.set(1));
        try {
            assertTrue(entered.await(10, TimeUnit.SECONDS));
            CompletableFuture.runAsync(() -> state.set(2)).get(5, TimeUnit.SECONDS);
            assertEquals(2, state.get());
        } finally {
            release.countDown();
        }
        first.get(10, TimeUnit.SECONDS);
        assertEquals(List.of(1, 2), changes);
    }
}
