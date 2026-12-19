// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;

/// Owns presentation listener removal on JavaFX releases predating the built-in subscription API.
@NotNullByDefault
@FunctionalInterface
public interface FXSubscription {
    /// Handle with no associated listeners.
    FXSubscription EMPTY = () -> {};

    /// Registers a presentation invalidation callback and returns its removal handle.
    static FXSubscription subscribe(Observable observable, Runnable invalidationSubscriber) {
        Objects.requireNonNull(invalidationSubscriber, "invalidationSubscriber cannot be null");
        InvalidationListener listener = ignored -> invalidationSubscriber.run();
        observable.addListener(listener);
        return () -> observable.removeListener(listener);
    }

    /// Captures the supplied handles and removes their listeners in order when unsubscribed.
    static FXSubscription combine(FXSubscription... subscriptions) {
        @Unmodifiable List<FXSubscription> list = List.of(subscriptions);
        return () -> list.forEach(FXSubscription::unsubscribe);
    }

    /// Removes the associated presentation listeners.
    void unsubscribe();

    /// Composes this removal handle followed by another.
    default FXSubscription and(FXSubscription other) {
        Objects.requireNonNull(other, "other cannot be null");
        return () -> {
            unsubscribe();
            other.unsubscribe();
        };
    }
}
