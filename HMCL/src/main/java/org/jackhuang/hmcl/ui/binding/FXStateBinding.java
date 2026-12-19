// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.application.Platform;
import javafx.beans.binding.ObjectBinding;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/// Presents framework-independent state as a JavaFX binding, coalescing changes to the latest value.
///
/// Create and use this binding on the FX thread. The source retains only a weak reference to
/// the binding; explicit disposal unsubscribes immediately. Otherwise a later change removes
/// a collected binding's registration. Queued refreshes do nothing after disposal.
@NotNullByDefault
public final class FXStateBinding<T extends @Nullable Object> extends ObjectBinding<T> {
    /// Business state read only on demand by this view.
    private final State<T> source;
    /// Owned source registration.
    private final Subscription subscription;
    /// Whether this binding has been disposed on the FX thread.
    private volatile boolean disposed;

    /// Subscribes without exposing a JavaFX object to the business state.
    public FXStateBinding(State<T> source) {
        FXUtils.checkFxUserThread();
        this.source = Objects.requireNonNull(source);
        WeakReference<FXStateBinding<T>> reference = new WeakReference<>(this);
        AtomicReference<@Nullable Subscription> registration = new AtomicReference<>();
        AtomicBoolean refreshQueued = new AtomicBoolean();
        subscription = source.subscribe((previous, current) -> refresh(reference, registration, refreshQueued));
        registration.set(subscription);
    }

    /// Dispatches invalidation to FX without retaining the binding in an application-lifetime source.
    private static <T extends @Nullable Object> void refresh(WeakReference<FXStateBinding<T>> reference,
                                                            AtomicReference<@Nullable Subscription> registration,
                                                            AtomicBoolean refreshQueued) {
        @Nullable FXStateBinding<T> binding = reference.get();
        if (binding == null) {
            @Nullable Subscription subscription = registration.getAndSet(null);
            if (subscription != null)
                subscription.close();
            return;
        }
        if (binding.disposed)
            return;
        if (Platform.isFxApplicationThread()) {
            binding.refresh();
        } else if (refreshQueued.compareAndSet(false, true)) {
            Platform.runLater(() -> {
                refreshQueued.set(false);
                @Nullable FXStateBinding<T> current = reference.get();
                if (current != null)
                    current.refresh();
            });
        }
    }

    /// Invalidates only a live binding; lazy reads pick up the latest committed state.
    private void refresh() {
        if (!disposed)
            invalidate();
    }

    /// Reads the current business value without changing it.
    @Override
    protected T computeValue() {
        return source.get();
    }

    /// Removes the subscription and prevents already queued updates from reaching controls.
    @Override
    public void dispose() {
        FXUtils.checkFxUserThread();
        disposed = true;
        subscription.close();
    }
}
