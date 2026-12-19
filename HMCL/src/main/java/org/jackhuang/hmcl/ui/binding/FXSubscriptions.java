// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.util.state.ChangeSource;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/// Owns page-lifetime invalidation listeners on neutral sources and coalesces background delivery onto FX.
/// Business sources retain weak registrations; closing, replacing or collecting the page releases its UI listeners.
@NotNullByDefault
public final class FXSubscriptions implements AutoCloseable {
    /// Registrations keyed by source and listener identity, independent of mutable source equality.
    private final Map<ChangeSource, Map<InvalidationListener, Registration>> registrations = new IdentityHashMap<>();

    /// Creates an empty owner; listener installation and removal must take place on FX.
    public FXSubscriptions() {
    }

    /// Observes a source once for this listener; callbacks carry no business object as a JavaFX observable.
    public void listen(ChangeSource source, InvalidationListener listener) {
        FXUtils.checkFxUserThread();
        Map<InvalidationListener, Registration> listeners = registrations.computeIfAbsent(source, ignored -> new IdentityHashMap<>());
        if (listeners.containsKey(listener))
            return;
        Registration registration = new Registration(listener);
        WeakReference<Registration> owner = new WeakReference<>(registration);
        AtomicReference<@Nullable Subscription> subscription = new AtomicReference<>();
        subscription.set(source.onChange(() -> notify(owner, subscription)));
        registration.subscription = subscription.get();
        listeners.put(listener, registration);
    }

    /// Removes the current and any queued delivery for the exact source/listener registration.
    public void unlisten(ChangeSource source, InvalidationListener listener) {
        FXUtils.checkFxUserThread();
        @Nullable Map<InvalidationListener, Registration> listeners = registrations.get(source);
        if (listeners == null)
            return;
        @Nullable Registration registration = listeners.remove(listener);
        if (registration != null)
            registration.close();
        if (listeners.isEmpty())
            registrations.remove(source);
    }

    /// Removes all owned registrations while leaving this owner available for later reuse.
    @Override
    public void close() {
        FXUtils.checkFxUserThread();
        registrations.values().forEach(listeners -> listeners.values().forEach(Registration::close));
        registrations.clear();
    }

    /// Marshals invalidation without retaining a page while work waits in the FX queue.
    private static void notify(WeakReference<Registration> owner, AtomicReference<@Nullable Subscription> subscription) {
        @Nullable Registration registration = owner.get();
        if (registration == null) {
            @Nullable Subscription handle = subscription.getAndSet(null);
            if (handle != null)
                handle.close();
        } else if (registration.active) {
            if (Platform.isFxApplicationThread()) {
                registration.listener.invalidated(null);
            } else if (registration.queued.compareAndSet(false, true)) {
                Platform.runLater(() -> {
                    @Nullable Registration current = owner.get();
                    if (current != null) {
                        current.queued.set(false);
                        if (current.active)
                            current.listener.invalidated(null);
                    }
                });
            }
        }
    }

    /// A page-owned listener and its source cancellation handle.
    @NotNullByDefault
    private static final class Registration {
        /// UI callback retained by its page, never strongly by the business source.
        private final InvalidationListener listener;
        /// Whether this registration may still dispatch a callback.
        private volatile boolean active = true;
        /// Whether a background invalidation is already waiting on FX.
        private final AtomicBoolean queued = new AtomicBoolean();
        /// Source handle, absent only during installation.
        private @Nullable Subscription subscription;

        /// Creates a registration before subscribing so reentrant sources see an initialized owner.
        private Registration(InvalidationListener listener) {
            this.listener = listener;
        }

        /// Cancels source and queued delivery idempotently.
        private void close() {
            active = false;
            if (subscription != null)
                subscription.close();
        }
    }
}
