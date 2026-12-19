// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jackhuang.hmcl.util.gson.JsonSchema;
import org.jackhuang.hmcl.util.gson.JsonSerializable;
import org.jackhuang.hmcl.util.gson.JsonSetting;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/// Stores reusable game settings presets independently from the main config file.
///
/// The JSON representation is saved as `config/game-settings.json` under the current HMCL
/// directory.
///
/// @author Glavo
@JsonAdapter(GameSettingsPresets.Adapter.class)
@NotNullByDefault
@JsonSerializable
public final class GameSettingsPresets extends JsonSetting implements JsonSchemaSetting {
    /// The JSON schema supported by this game settings preset store.
    public static final JsonSchema CURRENT_SCHEMA =
            new JsonSchema("game-settings", new JsonSchema.Version(1, 0, 1));

    /// Creates an empty game settings preset store.
    public GameSettingsPresets() {
        tracker.markDirty(schema);
        presets.subscribe((previous, current) -> observePresets(current));
        registerStates();
    }

    /// Copies another preset store into this instance.
    void copyFrom(GameSettingsPresets source) {
        if (source == this) {
            return;
        }

        setPresets(source.getPresets());
    }

    /// The schema used by this game settings preset store file.
    @SerializedName(JsonSchema.PROPERTY_SCHEMA)
    private final MutableState<JsonSchema> schema = new MutableState<>(CURRENT_SCHEMA);

    /// Returns read-only framework-independent schema state.
    public State<JsonSchema> schemaState() {
        return schema.view();
    }

    /// Returns the schema used by this game settings preset store file.
    public JsonSchema getSchema() {
        return schema.get();
    }

    /// Sets the schema used by this game settings preset store file.
    public void setSchema(JsonSchema schema) {
        this.schema.set(Objects.requireNonNull(schema));
    }

    /// Whether this preset store may be saved back to `config/game-settings.json`.
    private transient boolean savable = true;

    /// Whether the next successful save should back up the current `config/game-settings.json` first.
    private transient boolean backupOnNextSave;

    /// Returns whether this preset store may be saved back to `config/game-settings.json`.
    @Override
    public boolean isSavable() {
        return savable;
    }

    /// Sets whether this preset store may be saved back to `config/game-settings.json`.
    @Override
    public void setSavable(boolean savable) {
        this.savable = savable;
    }

    /// Returns whether the next successful save should back up the current `config/game-settings.json` first.
    @Override
    public boolean isBackupOnNextSave() {
        return backupOnNextSave;
    }

    /// Sets whether the next successful save should back up the current `config/game-settings.json` first.
    @Override
    public void setBackupOnNextSave(boolean backupOnNextSave) {
        this.backupOnNextSave = backupOnNextSave;
    }

    /// Reusable game setting presets.
    @SerializedName("presets")
    private final MutableState<@Unmodifiable List<GameSettings.Preset>> presets = new MutableState<>(List.of());

    /// One owned change subscription per current preset identity.
    private transient final Map<GameSettings.Preset, Subscription> presetSubscriptions = new IdentityHashMap<>();

    /// Returns an immutable membership snapshot; each preset exposes its own explicit state commands.
    public @Unmodifiable List<GameSettings.Preset> getPresets() {
        return presets.get();
    }

    /// Returns read-only membership state without a JavaFX collection.
    public State<@Unmodifiable List<GameSettings.Preset>> presetsState() {
        return presets.view();
    }

    /// Replaces preset membership during loading, migration or an application command.
    public void setPresets(Collection<GameSettings.Preset> settings) {
        presets.set(List.copyOf(settings));
    }

    /// Appends a preset while preserving current membership order.
    public void addPreset(GameSettings.Preset setting) {
        presets.update(current -> {
            var updated = new java.util.ArrayList<>(current);
            updated.add(setting);
            return List.copyOf(updated);
        });
    }

    /// Removes the first matching preset, preserving the remaining order.
    public void removePreset(GameSettings.Preset setting) {
        presets.update(current -> {
            var updated = new java.util.ArrayList<>(current);
            return updated.remove(setting) ? List.copyOf(updated) : current;
        });
    }

    /// Keeps nested edits saveable and detaches presets as soon as they leave the store.
    private void observePresets(@Unmodifiable List<GameSettings.Preset> current) {
        presetSubscriptions.entrySet().removeIf(entry -> {
            if (current.stream().anyMatch(preset -> preset == entry.getKey()))
                return false;
            entry.getValue().close();
            return true;
        });
        for (GameSettings.Preset preset : current) {
            presetSubscriptions.computeIfAbsent(preset, key -> key.onChange(() -> {
                if (presets.get().stream().anyMatch(item -> item == key))
                    markChanged(presets);
            }));
        }
    }

    /// Creates a preset ID that does not collide with existing presets.
    public GameSettingsPresetID newPresetId() {
        GameSettingsPresetID id;
        do {
            id = GameSettingsPresetID.generate();
        } while (getPreset(id) != null);
        return id;
    }

    /// Returns the first automatic preset number that is not used by existing presets.
    public int newPresetAutoNameNumber() {
        mainLoop:
        for (int index = 1; ; index++) {
            for (GameSettings.Preset setting : getPresets()) {
                @Nullable Integer autoNameNumber = setting.autoNameNumberProperty().getValue();
                if ((autoNameNumber != null && autoNameNumber == index)) {
                    continue mainLoop;
                }
            }

            return index;
        }
    }

    /// Returns the preset with the given ID.
    public GameSettings.@Nullable Preset getPreset(@Nullable GameSettingsPresetID id) {
        if (id == null) {
            return null;
        }

        for (GameSettings.Preset setting : presets.get()) {
            if (id.equals(setting.idProperty().getValue())) {
                return setting;
            }
        }
        return null;
    }

    /// JSON adapter for [GameSettingsPresets].
    public static final class Adapter extends JsonSetting.Adapter<GameSettingsPresets> {
        /// Creates an empty preset store for deserialization.
        @Override
        protected GameSettingsPresets createInstance() {
            return new GameSettingsPresets();
        }
    }
}
