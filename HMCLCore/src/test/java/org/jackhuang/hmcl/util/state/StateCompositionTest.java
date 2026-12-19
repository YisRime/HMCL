// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises ownership and notification races in repository-selection state projections.
@NotNullByDefault
final class StateCompositionTest {
    /// Combining inputs observes both, filters equal results and releases both registrations.
    @Test
    void combinationOwnsBothInputs() {
        CountedState<Integer> first = new CountedState<>(1);
        CountedState<Integer> second = new CountedState<>(2);
        State<Integer> sum = first.combine(second, Integer::sum);
        assertEquals(0, first.observers.get());
        assertEquals(3, sum.get());
        List<Integer> values = new ArrayList<>();
        Subscription subscription = sum.subscribe((previous, current) -> values.add(current));
        assertEquals(1, first.observers.get());
        assertEquals(1, second.observers.get());
        first.value.set(3);
        second.value.set(4);
        assertEquals(List.of(5, 7), values);
        subscription.close();
        subscription.close();
        assertEquals(0, first.observers.get());
        assertEquals(0, second.observers.get());
    }

    /// Switching follows the new source and promptly detaches the old one.
    @Test
    void switchingDetachesOldSelection() {
        CountedState<@Nullable String> first = new CountedState<>("first");
        CountedState<@Nullable String> second = new CountedState<>("second");
        MutableState<Boolean> selection = new MutableState<>(false);
        State<@Nullable String> selected = selection.flatMap(value -> value ? second : first);
        List<@Nullable String> values = new ArrayList<>();
        Subscription subscription = selected.subscribe((previous, current) -> values.add(current));
        assertEquals(1, first.observers.get());
        assertEquals(0, second.observers.get());
        first.value.set(null);
        selection.set(true);
        first.value.set("obsolete");
        second.value.set("new");
        assertEquals(3, values.size());
        assertNull(values.get(0));
        assertEquals("second", values.get(1));
        assertEquals("new", values.get(2));
        assertEquals("new", selected.get());
        assertEquals(0, first.observers.get());
        assertEquals(1, second.observers.get());
        subscription.close();
        assertEquals(0, second.observers.get());
    }

    /// An old source notification queued before a switch cannot overwrite the new selected value.
    @Test
    void queuedOldNotificationCannotRestoreOldSelection() {
        MutableState<Boolean> selection = new MutableState<>(false);
        CountedState<String> old = new CountedState<>("old");
        CountedState<String> next = new CountedState<>("next");
        old.value.subscribe((previous, current) -> selection.set(true));
        State<String> selected = selection.flatMap(value -> value ? next : old);
        List<String> values = new ArrayList<>();
        try (Subscription ignored = selected.subscribe((previous, current) -> values.add(current))) {
            old.value.set("obsolete");
            assertEquals(List.of("next"), values);
            assertEquals("next", selected.get());
            assertEquals(0, old.observers.get());
        }
    }

    /// A blocked downstream callback does not lock source mutation or lose the subsequent switch.
    @Test
    void switchDuringDeliveryReconcilesLatestSource() throws Exception {
        MutableState<Boolean> selection = new MutableState<>(false);
        CountedState<Integer> old = new CountedState<>(0);
        CountedState<Integer> next = new CountedState<>(10);
        State<Integer> selected = selection.flatMap(value -> value ? next : old);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        List<Integer> values = new ArrayList<>();
        try (Subscription ignored = selected.subscribe((previous, current) -> {
            values.add(current);
            if (current == 1) {
                entered.countDown();
                try {
                    assertTrue(release.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(exception);
                }
            }
        })) {
            CompletableFuture<Void> publishing = CompletableFuture.runAsync(() -> old.value.set(1));
            try {
                assertTrue(entered.await(10, TimeUnit.SECONDS));
                CompletableFuture.runAsync(() -> selection.set(true)).get(5, TimeUnit.SECONDS);
                next.value.set(11);
                assertEquals(11, selected.get());
            } finally {
                release.countDown();
            }
            publishing.get(10, TimeUnit.SECONDS);
            assertEquals(List.of(1, 11), values);
            assertEquals(0, old.observers.get());
            assertEquals(1, next.observers.get());
        }
        assertEquals(0, next.observers.get());
    }

    /// Closing while notification is blocked prevents a queued switch from installing an inner observer.
    @Test
    void closingDuringDeliveryDropsQueuedSwitch() throws Exception {
        MutableState<Boolean> selection = new MutableState<>(false);
        CountedState<Integer> old = new CountedState<>(0);
        CountedState<Integer> next = new CountedState<>(10);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Subscription subscription = selection.flatMap(value -> value ? next : old).subscribe((previous, current) -> {
            entered.countDown();
            try {
                assertTrue(release.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new AssertionError(exception);
            }
        });
        CompletableFuture<Void> publishing = CompletableFuture.runAsync(() -> old.value.set(1));
        try {
            assertTrue(entered.await(10, TimeUnit.SECONDS));
            selection.set(true);
            subscription.close();
        } finally {
            subscription.close();
            release.countDown();
        }
        publishing.get(10, TimeUnit.SECONDS);
        assertEquals(0, old.observers.get());
        assertEquals(0, next.observers.get());
    }

    /// Reentrant switches from an observer are queued without retaining intermediate subscriptions.
    @Test
    void reentrantSwitchesKeepLatestSelection() {
        MutableState<Integer> selection = new MutableState<>(0);
        CountedState<String> first = new CountedState<>("first");
        CountedState<String> second = new CountedState<>("second");
        CountedState<String> third = new CountedState<>("third");
        State<String> selected = selection.flatMap(value -> value == 0 ? first : value == 1 ? second : third);
        List<String> values = new ArrayList<>();
        try (Subscription ignored = selected.subscribe((previous, current) -> {
            values.add(current);
            if (current.equals("second"))
                selection.set(2);
        })) {
            selection.set(1);
            assertEquals(List.of("second", "third"), values);
            assertEquals("third", selected.get());
            assertEquals(0, first.observers.get());
            assertEquals(0, second.observers.get());
            assertEquals(1, third.observers.get());
        }
        assertEquals(0, third.observers.get());
    }

    /// A fixed null state can represent an uninitialized repository without retaining any observer.
    @Test
    void constantAllowsMissingSelection() {
        State<@Nullable String> state = State.constant(null);
        assertNull(state.get());
        Subscription subscription = state.subscribe((previous, current) -> fail("Constant state changed"));
        subscription.close();
        subscription.close();
    }

    /// Test source exposing the number of active registrations for resource-lifetime assertions.
    @NotNullByDefault
    private static final class CountedState<T extends @Nullable Object> implements State<T> {
        /// Actual thread-safe state used for publication.
        private final MutableState<T> value;
        /// Number of registrations not yet closed.
        private final AtomicInteger observers = new AtomicInteger();

        /// Creates the source with no observers.
        private CountedState(T initial) {
            value = new MutableState<>(initial);
        }

        /// Returns the latest committed test value.
        @Override
        public T get() {
            return value.get();
        }

        /// Counts an owned observer and guards repeated close calls.
        @Override
        public Subscription subscribe(BiConsumer<? super T, ? super T> listener) {
            Subscription subscription = value.subscribe(listener);
            observers.incrementAndGet();
            return new Subscription() {
                /// Whether this registration already released its source.
                private boolean closed;

                /// Removes and decrements the registration once.
                @Override
                public synchronized void close() {
                    if (!closed) {
                        closed = true;
                        subscription.close();
                        observers.decrementAndGet();
                    }
                }
            };
        }
    }
}
