// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonParseException;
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

import java.util.Objects;

/// Stores launcher state shared by all workspaces for the current user.
@NotNullByDefault
@JsonAdapter(UserState.Adapter.class)
@JsonSerializable
public final class UserState extends JsonSetting implements JsonSchemaSetting {
    /// The JSON schema supported by this user state store.
    public static final JsonSchema CURRENT_SCHEMA =
            new JsonSchema("user-state", new JsonSchema.Version(1, 0, 0));

    /// Deserializes user state from JSON.
    ///
    /// @param json the JSON content to parse
    /// @return the parsed state, or {@code null} when the JSON value is {@code null}
    public static @Nullable UserState fromJson(String json) throws JsonParseException {
        return JsonUtils.fromJson(JsonUtils.GSON, json, UserState.class);
    }

    /// Creates empty user state with default values.
    public UserState() {
        tracker.markDirty(schema);
        registerStates();
    }

    /// Serializes this state to JSON.
    public String toJson() {
        return JsonUtils.GSON.toJson(this);
    }

    /// The schema used by this user state file.
    @SerializedName(JsonSchema.PROPERTY_SCHEMA)
    private final MutableState<JsonSchema> schema = new MutableState<>(CURRENT_SCHEMA);

    /// Returns read-only state for the persisted schema.
    public State<JsonSchema> schemaState() {
        return schema.view();
    }

    /// Returns the schema used by this user state file.
    @Override
    public JsonSchema getSchema() {
        return schema.get();
    }

    /// Sets the schema used by this user state file.
    @Override
    public void setSchema(JsonSchema schema) {
        this.schema.set(Objects.requireNonNull(schema));
    }

    /// Whether this user state store may be saved back to `state/user-state.json`.
    private transient boolean savable = true;

    /// Whether the next successful save should back up the current `state/user-state.json` first.
    private transient boolean backupOnNextSave;

    /// Returns whether this user state store may be saved back to `state/user-state.json`.
    @Override
    public boolean isSavable() {
        return savable;
    }

    /// Sets whether this user state store may be saved back to `state/user-state.json`.
    @Override
    public void setSavable(boolean savable) {
        this.savable = savable;
    }

    /// Returns whether the next successful save should back up the current `state/user-state.json` first.
    @Override
    public boolean isBackupOnNextSave() {
        return backupOnNextSave;
    }

    /// Sets whether the next successful save should back up the current `state/user-state.json` first.
    @Override
    public void setBackupOnNextSave(boolean backupOnNextSave) {
        this.backupOnNextSave = backupOnNextSave;
    }

    /// The accepted launcher agreement version.
    @SerializedName("agreementVersion")
    private final MutableState<Integer> agreementVersion = new MutableState<>(0);

    /// Returns read-only state for the accepted launcher agreement version.
    public State<Integer> agreementVersionState() {
        return agreementVersion.view();
    }

    /// Returns the accepted launcher agreement version.
    public int getAgreementVersion() {
        return agreementVersion.get();
    }

    /// Updates the accepted launcher agreement version.
    public void setAgreementVersion(int version) {
        agreementVersion.set(version);
    }

    /// The accepted Terracotta agreement version.
    @SerializedName("terracottaAgreementVersion")
    private final MutableState<Integer> terracottaAgreementVersion = new MutableState<>(0);

    /// Returns read-only state for the accepted Terracotta agreement version.
    public State<Integer> terracottaAgreementVersionState() {
        return terracottaAgreementVersion.view();
    }

    /// Returns the accepted Terracotta agreement version.
    public int getTerracottaAgreementVersion() {
        return terracottaAgreementVersion.get();
    }

    /// Updates the accepted Terracotta agreement version.
    public void setTerracottaAgreementVersion(int version) {
        terracottaAgreementVersion.set(version);
    }

    /// The platform prompt version shown to the user.
    @SerializedName("platformPromptVersion")
    private final MutableState<Integer> platformPromptVersion = new MutableState<>(0);

    /// Returns read-only state for the platform prompt version shown to the user.
    public State<Integer> platformPromptVersionState() {
        return platformPromptVersion.view();
    }

    /// Returns the platform prompt version shown to the user.
    public int getPlatformPromptVersion() {
        return platformPromptVersion.get();
    }

    /// Updates the platform prompt version shown to the user.
    public void setPlatformPromptVersion(int version) {
        platformPromptVersion.set(version);
    }

    /// Gson adapter for framework-independent user state.
    static final class Adapter extends JsonSetting.Adapter<UserState> {
        /// Creates an empty user state instance during deserialization.
        @Override
        protected UserState createInstance() {
            return new UserState();
        }
    }
}
