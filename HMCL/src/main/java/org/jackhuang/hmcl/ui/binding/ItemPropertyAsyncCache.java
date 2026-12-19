// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import org.jackhuang.hmcl.task.Schedulers;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.SoftReference;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/// Cache for a property of an item of [javafx.scene.control.ListCell].
///
/// @param <T> type of the property value
/// @param <B> type of the bean, aka. the item
@NotNullByDefault
public abstract class ItemPropertyAsyncCache<T extends @Nullable Object, B> {

    /// List item whose identity guards delivery to recycled cells.
    private final B bean;

    /// Captures the item that owns the asynchronous property value.
    public ItemPropertyAsyncCache(B bean) {
        this.bean = Objects.requireNonNull(bean);
    }

    /// Computes the item value on an I/O worker.
    protected abstract @Nullable T getValue();

    /// Returns the placeholder used while asynchronous work is pending.
    protected abstract @Nullable T getDefault();

    /// @return the completable future that loads the value, or null if not set or already garbage-collected
    @Nullable
    protected abstract CompletableFuture<T> getFuture();

    /// Retains a future for reuse by later cell attachments.
    protected abstract void setFuture(CompletableFuture<T> imageFuture);

    /// Installs a cached value or placeholder, then delivers completion on FX if the cell still represents this item.
    public final void attachValue(ObjectProperty<T> property, @Nullable WeakReference<ObjectProperty<B>> current) {
        @Nullable CompletableFuture<T> future = getFuture();
        if (future != null) {
            @Nullable T value = future.getNow(null);
            if (value != null) {
                property.set(value);
                return;
            }
        } else {
            future = CompletableFuture.supplyAsync(this::getValue, Schedulers.io());
            setFuture(future);
        }
        property.set(getDefault());
        future.thenAcceptAsync(image -> {
            if (current != null) {
                @Nullable ObjectProperty<B> thisProperty = current.get();
                if (thisProperty == null || thisProperty.get() != bean) {
                    // The current ListCell has already switched to another object
                    return;
                }
            }

            property.set(image);
        }, Platform::runLater);
    }

    ///
    /// @param <T> {@inheritDoc}
    /// @param <B> {@inheritDoc}
    @NotNullByDefault
    private static abstract class Base<T extends @Nullable Object, B> extends ItemPropertyAsyncCache<T, B> {

        /// Supplies item pixels or another display value on an I/O worker.
        private final Supplier<T> valueSupplier;
        /// Supplies the presentation placeholder.
        private final Supplier<@Nullable T> defaultSupplier;

        ///
        /// @param bean the item of list cell
        /// @param valueSupplier supplier of the value
        /// @param defaultSupplier supplier of the placeholder value
        public Base(B bean, Supplier<T> valueSupplier, @Nullable Supplier<T> defaultSupplier) {
            super(bean);
            this.valueSupplier = Objects.requireNonNull(valueSupplier);
            this.defaultSupplier = Objects.requireNonNullElse(defaultSupplier, () -> null);
        }

        /// Computes the display value with the configured supplier.
        @Override
        protected @Nullable T getValue() {
            return valueSupplier.get();
        }

        /// Reads the configured placeholder or returns null.
        @Override
        protected @Nullable T getDefault() {
            return defaultSupplier.get();
        }
    }

    /// Implementation of [ItemPropertyAsyncCache], using a [SoftReference] to balance the cost of time and memory.
    ///
    /// @param <T> {@inheritDoc}
    /// @param <B> {@inheritDoc}
    @NotNullByDefault
    public static final class Soft<T extends @Nullable Object, B> extends Base<T, B> {

        /// Softly retained load result, absent before the first request.
        private @Nullable SoftReference<CompletableFuture<T>> cache;

        ///
        /// @param bean the item of list cell
        /// @param valueSupplier supplier of the value
        /// @param defaultSupplier supplier of the placeholder value
        public Soft(B bean, Supplier<T> valueSupplier, @Nullable Supplier<T> defaultSupplier) {
            super(bean, valueSupplier, defaultSupplier);
        }

        /// Returns the retained future if memory pressure has not reclaimed it.
        @Override
        protected @Nullable CompletableFuture<T> getFuture() {
            return cache != null ? cache.get() : null;
        }

        /// Retains a reusable future without preventing memory-pressure reclamation.
        @Override
        protected void setFuture(CompletableFuture<T> future) {
            this.cache = new SoftReference<>(future);
        }
    }
}
