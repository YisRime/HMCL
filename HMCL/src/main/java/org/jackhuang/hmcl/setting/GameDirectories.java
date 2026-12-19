// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import org.jackhuang.hmcl.util.gson.JsonSchema;
import org.jackhuang.hmcl.util.gson.JsonSerializable;
import org.jackhuang.hmcl.util.gson.JsonSetting;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/// Stores game directories independently from the main config file.
///
/// The JSON representation is saved under the `config` directory in either the current
/// HMCL directory or the user HMCL directory.
///
/// @author Glavo
@JsonAdapter(GameDirectories.Adapter.class)
@NotNullByDefault
@JsonSerializable
public final class GameDirectories extends JsonSetting implements JsonSchemaSetting {
    /// The JSON schema supported by this game directory store.
    public static final JsonSchema CURRENT_SCHEMA =
            new JsonSchema("game-directories", new JsonSchema.Version(1, 0, 0));

    /// Creates an empty game directory store.
    public GameDirectories() {
        tracker.markDirty(schema);
        gameDirectories.subscribe((previous, current) -> reconcileDirectorySubscriptions());
        registerStates();
    }

    /// The schema used by this game directory store file.
    @SerializedName(JsonSchema.PROPERTY_SCHEMA)
    private final MutableState<JsonSchema> schema = new MutableState<>(CURRENT_SCHEMA);

    /// Returns read-only schema state for compatibility and persistence observers.
    public State<JsonSchema> schemaState() {
        return schema.view();
    }

    /// Returns the schema used by this game directory store file.
    public JsonSchema getSchema() {
        return schema.get();
    }

    /// Sets the schema used by this game directory store file.
    public void setSchema(JsonSchema schema) {
        this.schema.set(Objects.requireNonNull(schema));
    }

    /// Whether this game directory store may be saved back to its JSON file.
    private transient boolean savable = true;

    /// Whether the next successful save should back up the current on-disk file first.
    private transient boolean backupOnNextSave;

    /// Returns whether this game directory store may be saved back to its JSON file.
    @Override
    public boolean isSavable() {
        return savable;
    }

    /// Sets whether this game directory store may be saved back to its JSON file.
    @Override
    public void setSavable(boolean savable) {
        this.savable = savable;
    }

    /// Returns whether the next successful save should back up the current on-disk file first.
    @Override
    public boolean isBackupOnNextSave() {
        return backupOnNextSave;
    }

    /// Sets whether the next successful save should back up the current on-disk file first.
    @Override
    public void setBackupOnNextSave(boolean backupOnNextSave) {
        this.backupOnNextSave = backupOnNextSave;
    }

    /// Game directories stored in this file.
    @SerializedName("directories")
    private final MutableState<@Unmodifiable List<GameDirectory>> gameDirectories = new MutableState<>(List.of());

    /// Owned metadata subscriptions for entries currently contained in this store.
    private transient final Map<GameDirectory, Subscription> directorySubscriptions = new IdentityHashMap<>();

    /// Whether this store represents `HMCL_USER_HOME/config/user-game-directories.json`.
    private transient boolean userFile;

    /// Returns an immutable snapshot of the directories stored in this file.
    public @Unmodifiable List<GameDirectory> getGameDirectories() {
        return gameDirectories.get();
    }

    /// Returns read-only directory-list state; contained metadata changes are reported by [#onChange].
    public State<@Unmodifiable List<GameDirectory>> gameDirectoriesState() {
        return gameDirectories.view();
    }

    /// Appends a directory and publishes a new immutable snapshot.
    public void addGameDirectory(GameDirectory directory) {
        Objects.requireNonNull(directory);
        gameDirectories.update(current -> {
            List<GameDirectory> updated = new ArrayList<>(current);
            updated.add(directory);
            return List.copyOf(updated);
        });
    }

    /// Replaces a directory at its current list position and releases the replaced entry's subscription.
    public void setGameDirectory(int index, GameDirectory directory) {
        Objects.requireNonNull(directory);
        gameDirectories.update(current -> {
            List<GameDirectory> updated = new ArrayList<>(current);
            updated.set(index, directory);
            return List.copyOf(updated);
        });
    }

    /// Removes the first occurrence of a directory, leaving prior snapshots unchanged.
    public void removeGameDirectory(GameDirectory directory) {
        gameDirectories.update(current -> {
            List<GameDirectory> updated = new ArrayList<>(current);
            updated.remove(directory);
            return List.copyOf(updated);
        });
    }

    /// Keeps exactly one owned subscription per contained directory, including duplicate list entries.
    private void reconcileDirectorySubscriptions() {
        synchronized (directorySubscriptions) {
            @Unmodifiable List<GameDirectory> current = gameDirectories.get();
            directorySubscriptions.entrySet().removeIf(entry -> {
                if (current.contains(entry.getKey()))
                    return false;
                entry.getValue().close();
                return true;
            });
            for (GameDirectory directory : current) {
                directorySubscriptions.computeIfAbsent(directory, entry -> entry.onChange(() -> {
                    if (gameDirectories.get().contains(entry))
                        markChanged(gameDirectories);
                }));
            }
        }
    }

    /// Sets whether this store represents `HMCL_USER_HOME/config/user-game-directories.json`.
    void setUserFile(boolean userFile) {
        this.userFile = userFile;
    }

    /// Returns whether this store represents `HMCL_USER_HOME/config/user-game-directories.json`.
    public boolean isUserFile() {
        return userFile;
    }

    /// Whether this store was created because its JSON file did not exist.
    private transient boolean newlyCreated;

    /// Returns whether this store was created because its JSON file did not exist.
    public boolean isNewlyCreated() {
        return newlyCreated;
    }

    /// Sets whether this store was created because its JSON file did not exist.
    void setNewlyCreated(boolean newlyCreated) {
        this.newlyCreated = newlyCreated;
    }

    /// JSON adapter for [GameDirectories].
    public static final class Adapter extends JsonSetting.Adapter<GameDirectories> {
        /// Creates an empty game directory store for deserialization.
        @Override
        protected GameDirectories createInstance() {
            return new GameDirectories();
        }
    }
}
