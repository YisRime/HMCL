// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.*;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import org.jackhuang.hmcl.util.gson.JsonSchema;
import org.jackhuang.hmcl.util.gson.JsonSerializable;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.gson.JsonSetting;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/// Stores launcher settings shared by all workspaces for the current user.
@NotNullByDefault
@JsonAdapter(UserSettings.Adapter.class)
@JsonSerializable
public final class UserSettings extends JsonSetting implements JsonSchemaSetting {
    /// The JSON schema supported by this user settings store.
    public static final JsonSchema CURRENT_SCHEMA =
            new JsonSchema("user-settings", new JsonSchema.Version(1, 0, 0));

    /// Deserializes user settings from JSON.
    ///
    /// @param json the JSON content to parse
    /// @return the parsed settings, or {@code null} when the JSON value is {@code null}
    public static @Nullable UserSettings fromJson(String json) throws JsonParseException {
        return JsonUtils.fromJson(JsonUtils.GSON, json, UserSettings.class);
    }

    /// Creates empty user settings with default values.
    public UserSettings() {
        tracker.markDirty(schema);
        registerStates();
    }

    /// Serializes these settings to JSON.
    public String toJson() {
        return JsonUtils.GSON.toJson(this);
    }

    /// The schema used by this user settings file.
    @SerializedName(JsonSchema.PROPERTY_SCHEMA)
    private final MutableState<JsonSchema> schema = new MutableState<>(CURRENT_SCHEMA);

    /// Returns read-only state for the persisted schema.
    public State<JsonSchema> schemaState() {
        return schema.view();
    }

    /// Returns the schema used by this user settings file.
    @Override
    public JsonSchema getSchema() {
        return schema.get();
    }

    /// Sets the schema used by this user settings file.
    @Override
    public void setSchema(JsonSchema schema) {
        this.schema.set(Objects.requireNonNull(schema));
    }

    /// Whether this user settings store may be saved back to `config/user-settings.json`.
    private transient boolean savable = true;

    /// Whether the next successful save should back up the current `config/user-settings.json` first.
    private transient boolean backupOnNextSave;

    /// Returns whether this user settings store may be saved back to `config/user-settings.json`.
    @Override
    public boolean isSavable() {
        return savable;
    }

    /// Sets whether this user settings store may be saved back to `config/user-settings.json`.
    @Override
    public void setSavable(boolean savable) {
        this.savable = savable;
    }

    /// Returns whether the next successful save should back up the current `config/user-settings.json` first.
    @Override
    public boolean isBackupOnNextSave() {
        return backupOnNextSave;
    }

    /// Sets whether the next successful save should back up the current `config/user-settings.json` first.
    @Override
    public void setBackupOnNextSave(boolean backupOnNextSave) {
        this.backupOnNextSave = backupOnNextSave;
    }

    /// The number of launcher log files to retain.
    ///
    /// A positive value retains at most that many log files, `0` uses [org.jackhuang.hmcl.util.logging.Logger#DEFAULT_LOG_RETENTION],
    /// and a negative value disables automatic cleanup.
    @SerializedName("logRetention")
    private final MutableState<Integer> logRetention = new MutableState<>(0);

    /// Returns read-only state for the configured log retention count.
    public State<Integer> logRetentionState() {
        return logRetention.view();
    }

    /// Returns the configured count; zero uses the default and negative values disable cleanup.
    public int getLogRetention() {
        return logRetention.get();
    }

    /// Sets the retention count without changing the established zero and negative-value semantics.
    public void setLogRetention(int count) {
        logRetention.set(count);
    }

    /// Whether offline accounts are enabled for this user.
    @SerializedName("enableOfflineAccount")
    private final MutableState<Boolean> enableOfflineAccount = new MutableState<>(false);

    /// Returns read-only offline-account enablement state.
    public State<Boolean> enableOfflineAccountState() {
        return enableOfflineAccount.view();
    }

    /// Returns whether offline accounts are enabled for this user.
    public boolean isEnableOfflineAccount() {
        return enableOfflineAccount.get();
    }

    /// Updates offline-account enablement and notifies persistence on the publishing thread.
    public void setEnableOfflineAccount(boolean enabled) {
        enableOfflineAccount.set(enabled);
    }

    /// The persisted font antialiasing mode name, or null to use the presentation default.
    @SerializedName("fontAntiAliasing")
    private final MutableState<@Nullable String> fontAntiAliasing = new MutableState<>(null);

    /// Returns read-only state for the optional font antialiasing mode name.
    public State<@Nullable String> fontAntiAliasingState() {
        return fontAntiAliasing.view();
    }

    /// Returns the persisted mode name without resolving a display-framework type.
    public @Nullable String getFontAntiAliasing() {
        return fontAntiAliasing.get();
    }

    /// Stores a mode name, or null to restore the presentation default.
    public void setFontAntiAliasing(@Nullable String mode) {
        fontAntiAliasing.set(mode);
    }

    /// User-added Java executable paths.
    @SerializedName("userJava")
    private final MutableState<@Unmodifiable Set<String>> userJava = new MutableState<>(Set.of());

    /// Returns an immutable snapshot of user-added Java executable paths.
    public @Unmodifiable Set<String> getUserJava() {
        return userJava.get();
    }

    /// Returns read-only state for user-added Java executable paths.
    public State<@Unmodifiable Set<String>> userJavaState() {
        return userJava.view();
    }

    /// Adds a Java executable path, returning whether membership changed.
    public boolean addUserJava(String path) {
        return updatePath(userJava, path, true);
    }

    /// Removes a Java executable path, returning whether membership changed.
    public boolean removeUserJava(String path) {
        return updatePath(userJava, path, false);
    }

    /// Disabled Java executable paths.
    @SerializedName("disabledJava")
    private final MutableState<@Unmodifiable Set<String>> disabledJava = new MutableState<>(Set.of());

    /// Returns an immutable snapshot of disabled Java executable paths.
    public @Unmodifiable Set<String> getDisabledJava() {
        return disabledJava.get();
    }

    /// Returns read-only state for disabled Java executable paths.
    public State<@Unmodifiable Set<String>> disabledJavaState() {
        return disabledJava.view();
    }

    /// Disables a Java executable path, returning whether membership changed.
    public boolean addDisabledJava(String path) {
        return updatePath(disabledJava, path, true);
    }

    /// Removes a disabled path, returning whether membership changed.
    public boolean removeDisabledJava(String path) {
        return updatePath(disabledJava, path, false);
    }

    /// Commits one membership edit atomically while retaining insertion order and old snapshots.
    private static boolean updatePath(MutableState<@Unmodifiable Set<String>> state, String path, boolean add) {
        Objects.requireNonNull(path);
        AtomicBoolean changed = new AtomicBoolean();
        state.update(current -> {
            Set<String> updated = new LinkedHashSet<>(current);
            changed.set(add ? updated.add(path) : updated.remove(path));
            return changed.get() ? Collections.unmodifiableSet(updated) : current;
        });
        return changed.get();
    }

    /// Gson adapter for framework-independent user settings.
    static final class Adapter extends JsonSetting.Adapter<UserSettings> {
        /// Creates an empty user settings instance during deserialization.
        @Override
        protected UserSettings createInstance() {
            return new UserSettings();
        }
    }
}
