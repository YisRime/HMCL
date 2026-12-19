// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting.property;

import com.google.gson.JsonElement;
import org.jackhuang.hmcl.setting.GameSettings;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.BiConsumer;

/// Stores a direct game-setting value and discards unsupported JSON before publishing an actual value change.
@NotNullByDefault
public class SimpleSettingProperty<T extends @Nullable Object> implements SettingProperty<T> {
    /// Owner used to identify this field within preset or instance settings.
    private final GameSettings bean;
    /// Persisted field name used by override markers.
    private final String name;
    /// Original fallback for an absent direct value.
    private final T defaultValue;
    /// Current direct value and ordered publisher-thread notifications.
    private final MutableState<T> value;
    /// Unsupported JSON retained until the direct value changes.
    private volatile @Nullable JsonElement rawJson;

    /// Captures the owning settings object, persisted name and default value.
    public SimpleSettingProperty(GameSettings bean, String name, T defaultValue) {
        this.bean = Objects.requireNonNull(bean);
        this.name = Objects.requireNonNull(name);
        this.defaultValue = defaultValue;
        // Object properties previously used reference identity to decide whether an edit invalidated raw JSON.
        value = new MutableState<>(defaultValue, (previous, current) -> previous == current);
    }

    /// Returns the committed direct value.
    @Override
    public T get() {
        return value.get();
    }

    /// Clears unsupported data before committing a different value identity and notifying persistence.
    @Override
    public void set(T newValue) {
        value.update(previous -> {
            if (previous != newValue)
                rawJson = null;
            return newValue;
        });
    }

    /// Observes committed changes until the returned registration is closed.
    @Override
    public Subscription subscribe(BiConsumer<? super T, ? super T> listener) {
        return value.subscribe(listener);
    }

    /// Returns the owner without introducing a presentation binding.
    @Override
    public GameSettings getBean() {
        return bean;
    }

    /// Returns the stable name used by instance override markers.
    @Override
    public String getName() {
        return name;
    }

    /// Returns the direct fallback chosen by the field declaration.
    @Override
    public T defaultValue() {
        return defaultValue;
    }

    /// Returns an independent copy so serializers and callers cannot mutate retained JSON.
    @Override
    public @Nullable JsonElement getRawJson() {
        @Nullable JsonElement current = rawJson;
        return current == null ? null : current.deepCopy();
    }

    /// Retains an independent copy of unsupported persisted JSON without changing the usable value.
    @Override
    public void setRawJson(@Nullable JsonElement rawJson) {
        this.rawJson = rawJson == null ? null : rawJson.deepCopy();
    }
}
