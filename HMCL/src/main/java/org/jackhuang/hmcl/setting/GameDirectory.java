// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.*;
import com.google.gson.annotations.JsonAdapter;
import org.jackhuang.hmcl.util.PortablePath;
import org.jackhuang.hmcl.util.ToStringBuilder;
import org.jackhuang.hmcl.util.i18n.LocalizedText;
import org.jackhuang.hmcl.util.state.ChangeSource;
import org.jackhuang.hmcl.util.state.ChangeSupport;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Type;
import java.util.Objects;

/// Persistent configuration for a game directory.
@JsonAdapter(GameDirectory.Serializer.class)
@NotNullByDefault
public final class GameDirectory implements ChangeSource {
    /// The stable game directory ID.
    private final GameDirectoryID id;

    /// Returns the stable game directory ID.
    public GameDirectoryID getId() {
        return id;
    }

    /// The game directory path.
    private final MutableState<PortablePath> path;

    /// Returns read-only path state; changes are delivered on the mutating thread.
    public State<PortablePath> pathState() {
        return path.view();
    }

    /// Returns the game directory path.
    public PortablePath getPath() {
        return path.get();
    }

    /// Sets the game directory path.
    public void setPath(PortablePath path) {
        this.path.set(Objects.requireNonNull(path));
    }

    /// The custom localized game directory name, or `null` when no name is stored.
    private final MutableState<@Nullable LocalizedText> name;

    /// Returns read-only custom-name state without selecting a presentation thread.
    public State<@Nullable LocalizedText> nameState() {
        return name.view();
    }

    /// Returns the custom localized game directory name, or `null` when no name is stored.
    public @Nullable LocalizedText getName() {
        return name.get();
    }

    /// Sets the custom localized game directory name.
    public void setName(@Nullable LocalizedText name) {
        this.name.set(name);
    }

    /// The migrated legacy game settings preset ID, or `null` when this game directory uses the default preset.
    private final MutableState<@Nullable GameSettingsPresetID> legacyGameSettings;

    /// Returns read-only state for the migrated legacy preset reference.
    public State<@Nullable GameSettingsPresetID> legacyGameSettingsState() {
        return legacyGameSettings.view();
    }

    /// Returns the migrated legacy game settings preset ID, or `null` when this game directory uses the default preset.
    public @Nullable GameSettingsPresetID getLegacyGameSettings() {
        return legacyGameSettings.get();
    }

    /// Sets the migrated legacy game settings preset ID.
    public void setLegacyGameSettings(@Nullable GameSettingsPresetID legacyGameSettings) {
        this.legacyGameSettings.set(legacyGameSettings);
    }

    /// Creates a game directory.
    public GameDirectory(GameDirectoryID id, @Nullable LocalizedText name, PortablePath path) {
        this(id, name, path, null);
    }

    /// Creates a game directory.
    public GameDirectory(
            GameDirectoryID id,
            @Nullable LocalizedText name,
            PortablePath path,
            @Nullable GameSettingsPresetID legacyGameSettings) {
        this.id = Objects.requireNonNull(id);
        this.name = new MutableState<>(name);
        this.path = new MutableState<>(Objects.requireNonNull(path));
        this.legacyGameSettings = new MutableState<>(legacyGameSettings);
        this.name.subscribe((previous, current) -> changes.invalidate());
        this.path.subscribe((previous, current) -> changes.invalidate());
        this.legacyGameSettings.subscribe((previous, current) -> changes.invalidate());
    }

    /// Returns a debug string containing the game directory path and display metadata.
    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("path", getPath())
                .append("name", getName())
                .toString();
    }

    /// Model notifications owned by this directory, independent of any presentation toolkit.
    private final ChangeSupport changes = new ChangeSupport();

    /// Observes committed metadata changes until the caller closes the returned handle.
    @Override
    public Subscription onChange(Runnable listener) {
        return changes.onChange(listener);
    }

    /// Serializes and deserializes game directories.
    @NotNullByDefault
    public static final class Serializer implements JsonSerializer<GameDirectory>, JsonDeserializer<GameDirectory> {
        /// Serializes a game directory to JSON.
        @Override
        public JsonElement serialize(@Nullable GameDirectory src, Type typeOfSrc, JsonSerializationContext context) {
            if (src == null)
                return JsonNull.INSTANCE;

            JsonObject jsonObject = new JsonObject();
            jsonObject.add("id", context.serialize(src.getId(), GameDirectoryID.class));
            if (src.getName() != null) {
                JsonElement name = context.serialize(src.getName(), LocalizedText.class);
                if (name != null && !name.isJsonNull()) {
                    jsonObject.add("name", name);
                }
            }
            jsonObject.add("path", context.serialize(src.getPath(), PortablePath.class));
            if (src.getLegacyGameSettings() != null) {
                jsonObject.add("legacyGameSettings", context.serialize(src.getLegacyGameSettings(), GameSettingsPresetID.class));
            }

            return jsonObject;
        }

        /// Deserializes a game directory from JSON.
        @Override
        public @Nullable GameDirectory deserialize(@Nullable JsonElement json, Type typeOfT, JsonDeserializationContext context) throws JsonParseException {
            if (!(json instanceof JsonObject obj)) return null;
            @Nullable GameDirectoryID id = context.deserialize(obj.get("id"), GameDirectoryID.class);
            if (id == null) {
                throw new JsonParseException("Game directory ID cannot be null");
            } else if (GameDirectoryID.NIL.equals(id)) {
                throw new JsonParseException("Game directory ID cannot be nil");
            }
            @Nullable PortablePath path = context.deserialize(obj.get("path"), PortablePath.class);
            if (path == null) {
                throw new JsonParseException("Game directory path cannot be null");
            }
            @Nullable LocalizedText name = context.deserialize(obj.get("name"), LocalizedText.class);

            return new GameDirectory(id,
                    name,
                    path,
                    context.deserialize(obj.get("legacyGameSettings"), GameSettingsPresetID.class));
        }

    }
}
