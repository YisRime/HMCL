// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.beans.value.WeakChangeListener;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/// Reads an existing UI observable and forwards unbound property edits to a UI selection command.
@NotNullByDefault
public final class ReadWriteComposedProperty<T extends @Nullable Object> extends SimpleObjectProperty<T> {
    /// Keeps the weakly observed UI source alive for the property's lifetime.
    @SuppressWarnings({"unused", "FieldCanBeLocal"})
    private final ObservableValue<T> readSource;
    /// Command accepting both user edits and source reconciliation.
    private final Consumer<T> writeTarget;
    /// Strong owner of the listener weakly registered on the read source.
    @SuppressWarnings("FieldCanBeLocal")
    private final ChangeListener<T> listener;

    /// Creates an unnamed UI property without a bean.
    public ReadWriteComposedProperty(ObservableValue<T> readSource, Consumer<T> writeTarget) {
        this(null, "", readSource, writeTarget);
    }

    /// Installs the source listener and reconciles the initial selection.
    public ReadWriteComposedProperty(@Nullable Object bean, String name, ObservableValue<T> readSource, Consumer<T> writeTarget) {
        super(bean, name);
        this.readSource = readSource;
        this.writeTarget = writeTarget;
        listener = (observable, oldValue, newValue) -> {
            if (!isBound())
                set(newValue);
        };
        readSource.addListener(new WeakChangeListener<>(listener));
        set(readSource.getValue());
    }

    /// Forwards an effective property change to the UI selection command.
    @Override
    protected void invalidated() {
        writeTarget.accept(get());
    }
}
