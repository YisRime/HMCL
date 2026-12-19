// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.gson;

import com.google.gson.*;
import com.google.gson.annotations.SerializedName;
import org.jackhuang.hmcl.util.TypeUtils;
import org.jackhuang.hmcl.util.state.ChangeSource;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jackhuang.hmcl.util.state.WritableState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.*;
import java.util.function.Consumer;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Stores settings changes, omitted defaults and unknown JSON fields without a presentation dependency.
/// Subclasses call [#registerStates()] after initializing their persisted [WritableState] fields.
@NotNullByDefault
public abstract class JsonSetting implements ChangeSource {
    /// Cached persisted state fields, including fields declared by intermediate settings classes.
    private static final ClassValue<@Unmodifiable List<StoredField>> FIELDS = new ClassValue<>() {
        /// Resolves only persisted state fields; runtime bookkeeping must be transient.
        @Override
        protected @Unmodifiable List<StoredField> computeValue(Class<?> type) {
            List<StoredField> fields = new ArrayList<>();
            try {
                for (@Nullable Class<?> current = type; current != null && current != JsonSetting.class; current = current.getSuperclass()) {
                    MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(current, MethodHandles.lookup());
                    for (Field field : current.getDeclaredFields()) {
                        if (!Modifier.isStatic(field.getModifiers()) && !Modifier.isTransient(field.getModifiers()))
                            fields.add(new StoredField(field, lookup));
                    }
                }
            } catch (IllegalAccessException exception) {
                throw new ExceptionInInitializerError(exception);
            }
            return List.copyOf(fields);
        }
    };

    /// Unknown members retained verbatim when a newer settings file is read and saved.
    protected transient final Map<String, JsonElement> unknownFields = new LinkedHashMap<>();
    /// Identity-based dirty fields preserve omission of untouched default values.
    protected transient final DirtyFields tracker = new DirtyFields();
    /// Serialized mutation notifications; a new event identity permits repeated changes to one field.
    private transient final MutableState<@Nullable FieldChange> changes = new MutableState<>(null);
    /// Whether state-field registration has already completed.
    private transient boolean statesRegistered;
    /// Whether a deferred field change still needs to be persisted.
    private transient volatile boolean savePending;

    /// Creates settings bookkeeping without accessing subclass fields before initialization.
    protected JsonSetting() {
    }

    /// Registers each persisted state exactly once after the subclass fields have been initialized.
    protected final void registerStates() {
        if (statesRegistered)
            return;
        statesRegistered = true;
        for (StoredField field : FIELDS.get(getClass())) {
            WritableState<?> state = field.get(this);
            state.subscribe((previous, current) -> markChanged(state));
        }
    }

    /// Marks a stored field dirty before notifying persistence and other business subscribers.
    protected final void markChanged(Object field) {
        tracker.markDirty(field);
        changes.set(new FieldChange(field));
    }

    /// Registers committed field changes on their publishing thread, without an initial emission.
    public final Subscription onFieldChange(Consumer<Object> listener) {
        Objects.requireNonNull(listener);
        return changes.subscribe((previous, current) -> {
            if (current != null)
                listener.accept(current.field);
        });
    }

    /// Registers committed settings changes until the caller closes the returned handle.
    @Override
    public final Subscription onChange(Runnable listener) {
        Objects.requireNonNull(listener);
        return onFieldChange(field -> listener.run());
    }

    /// Returns whether the changed field should immediately trigger automatic persistence.
    public boolean shouldSaveImmediately(Object field) {
        return true;
    }

    /// Returns whether a deferred change has not yet been saved.
    public final boolean isSavePending() {
        return savePending;
    }

    /// Records whether the owner must flush deferred settings changes later.
    public final void setSavePending(boolean savePending) {
        this.savePending = savePending;
    }

    /// An event instance distinguishes each mutation, including successive edits of the same field.
    @NotNullByDefault
    private static final class FieldChange {
        /// Identity of the persisted state or collection that changed.
        private final Object field;

        /// Captures the already committed field mutation.
        private FieldChange(Object field) {
            this.field = field;
        }
    }

    /// Tracks field identities explicitly loaded or subsequently changed during this object's lifetime.
    @NotNullByDefault
    protected static final class DirtyFields {
        /// Fields requiring serialization, using identity rather than value equality.
        private final Set<Object> dirty = Collections.newSetFromMap(new IdentityHashMap<>());

        /// Returns whether a stored field must be serialized.
        public synchronized boolean isDirty(Object field) {
            return dirty.contains(field);
        }

        /// Includes a field in future serialization without modifying its value.
        public synchronized void markDirty(Object field) {
            dirty.add(field);
        }
    }

    /// Serialization metadata for one framework-independent mutable state field.
    @NotNullByDefault
    private static final class StoredField {
        /// Primary persisted field name.
        private final String name;
        /// Older field names accepted when reading existing files.
        private final @Unmodifiable List<String> alternate;
        /// Access to the final mutable-state container without replacing its identity.
        private final VarHandle handle;
        /// Declared contained type, including collection and map generic arguments.
        private final Type valueType;

        /// Resolves the state container and existing Gson field-name annotations.
        private StoredField(Field field, MethodHandles.Lookup lookup) throws IllegalAccessException {
            if (!WritableState.class.isAssignableFrom(field.getType()))
                throw new IllegalArgumentException("Persisted field must be a mutable state: " + field);
            @Nullable SerializedName serialized = field.getAnnotation(SerializedName.class);
            name = serialized != null ? serialized.value() : field.getName();
            alternate = serialized != null ? List.of(serialized.alternate()) : List.of();
            handle = lookup.unreflectVarHandle(field);
            Type stateType = TypeUtils.getSupertype(field.getGenericType(), field.getType(), State.class);
            if (!(stateType instanceof ParameterizedType parameterized))
                throw new IllegalArgumentException("Cannot resolve state value type: " + field);
            valueType = parameterized.getActualTypeArguments()[0];
        }

        /// Returns a stored state without changing its identity or value.
        private WritableState<?> get(JsonSetting setting) {
            return (WritableState<?>) handle.get(setting);
        }

        /// Writes the contained value using the established JSON field shape, omitting null scalars.
        private void serialize(JsonObject result, JsonSetting setting, JsonSerializationContext context) {
            WritableState<?> state = get(setting);
            if (state instanceof RawPreservingValue<?> preserving) {
                @Nullable JsonElement raw = preserving.getRawJson();
                if (raw != null) {
                    result.add(name, raw);
                    return;
                }
            }
            JsonElement encoded = context.serialize(state.get(), valueType);
            if (!encoded.isJsonNull())
                result.add(name, encoded);
        }

        /// Validates and freezes decoded collection snapshots before committing them to the setting.
        @SuppressWarnings("unchecked")
        private void deserialize(JsonSetting setting, JsonElement json, JsonDeserializationContext context) {
            WritableState<@Nullable Object> state = (WritableState<@Nullable Object>) get(setting);
            @Nullable Object value;
            try {
                value = context.deserialize(json, valueType);
            } catch (RuntimeException failure) {
                if (state instanceof RawPreservingValue<?> preserving) {
                    preserving.setRawJson(json);
                    return;
                }
                throw failure;
            }
            @Nullable Object current = state.get();
            // Primitive-style states coerce null to zero/false; direct game-setting values retain nullable overrides.
            if (!(state instanceof RawPreservingValue<?>)) {
                if (value == null && current instanceof Number)
                    value = context.deserialize(new JsonPrimitive(0), valueType);
                else if (value == null && current instanceof Boolean)
                    value = false;
            }
            if (value == null && (current instanceof Collection<?> || current instanceof Map<?, ?>))
                throw new JsonParseException("Collection setting must not be null");
            if (value instanceof List<?> list)
                value = List.copyOf(list);
            else if (value instanceof Set<?> set)
                value = Collections.unmodifiableSet(new LinkedHashSet<>(set));
            else if (value instanceof Map<?, ?> map)
                value = Collections.unmodifiableMap(new LinkedHashMap<>(map));
            state.set(value);
        }
    }

    /// Reads and writes settings while retaining modified-field omission and unknown-member compatibility.
    @NotNullByDefault
    public abstract static class Adapter<T extends JsonSetting> implements JsonSerializer<T>, JsonDeserializer<T> {
        /// Constructs defaults before applying persisted values.
        protected abstract T createInstance();

        /// Writes explicitly loaded or changed fields and preserves unknown fields from newer files.
        @Override
        public final JsonElement serialize(@Nullable T setting, Type type, JsonSerializationContext context) {
            if (setting == null)
                return JsonNull.INSTANCE;
            JsonObject result = new JsonObject();
            for (StoredField field : FIELDS.get(setting.getClass())) {
                if (setting.tracker.isDirty(field.get(setting)))
                    field.serialize(result, setting, context);
            }
            setting.unknownFields.forEach(result::add);
            return result;
        }

        /// Reads known names and alternates, retaining usable defaults for invalid fields.
        @Override
        public @Nullable T deserialize(@Nullable JsonElement json, Type type, JsonDeserializationContext context) {
            if (json == null || json.isJsonNull())
                return null;
            if (!json.isJsonObject())
                throw new JsonParseException("Config is not an object: " + json);
            T setting = createInstance();
            Map<String, JsonElement> values = new LinkedHashMap<>(json.getAsJsonObject().asMap());
            for (StoredField field : FIELDS.get(setting.getClass())) {
                @Nullable JsonElement value = values.remove(field.name);
                if (value == null) {
                    for (String name : field.alternate) {
                        value = values.remove(name);
                        if (value != null)
                            break;
                    }
                }
                if (value != null) {
                    setting.tracker.markDirty(field.get(setting));
                    try {
                        field.deserialize(setting, value, context);
                    } catch (RuntimeException exception) {
                        LOG.warning("Ignoring invalid setting field " + setting.getClass().getName() + "." + field.name, exception);
                    }
                }
            }
            setting.unknownFields.putAll(values);
            return setting;
        }
    }
}
