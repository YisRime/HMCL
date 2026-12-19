// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonObject;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import org.jackhuang.hmcl.util.gson.JsonSchema;
import org.jackhuang.hmcl.util.gson.JsonSerializable;
import org.jackhuang.hmcl.util.gson.JsonSetting;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/// Stores account metadata records in a detached JSON file.
///
/// The JSON representation is saved under the `config` directory and stores account metadata in the `accounts` list.
/// Private account data is persisted separately in [AccountPrivateData].
@JsonAdapter(AccountMetadataStore.Adapter.class)
@NotNullByDefault
@JsonSerializable
final class AccountMetadataStore extends JsonSetting implements JsonSchemaSetting {
    /// The JSON schema supported by this account metadata store.
    static final JsonSchema CURRENT_SCHEMA =
            new JsonSchema("accounts", new JsonSchema.Version(1, 0, 0));

    /// Creates an empty account metadata store.
    AccountMetadataStore() {
        tracker.markDirty(schema);
        tracker.markDirty(accounts);
        registerStates();
    }

    /// Creates an account metadata store from already serialized account records.
    ///
    /// @param records the serialized account records
    /// @return an account metadata store containing the given records
    static AccountMetadataStore fromRecords(List<JsonObject> records) {
        AccountMetadataStore result = new AccountMetadataStore();
        result.setAccounts(records);
        return result;
    }

    /// Creates a copy of this account metadata store with replacement account records.
    ///
    /// @param records the replacement account records
    /// @return a copy preserving this store's schema and unknown top-level members
    AccountMetadataStore copyWithRecords(List<JsonObject> records) {
        AccountMetadataStore result = new AccountMetadataStore();
        result.setSchema(getSchema());
        result.setAccounts(records);
        result.unknownFields.putAll(unknownFields);
        return result;
    }

    /// The schema used by this account metadata store file.
    @SerializedName(JsonSchema.PROPERTY_SCHEMA)
    private final MutableState<JsonSchema> schema = new MutableState<>(CURRENT_SCHEMA);

    /// Returns the schema as read-only framework-independent state.
    public State<JsonSchema> schemaState() {
        return schema.view();
    }

    /// Returns the schema used by this account metadata store file.
    @Override
    public JsonSchema getSchema() {
        return schema.get();
    }

    /// Sets the schema used by this account metadata store file.
    @Override
    public void setSchema(JsonSchema schema) {
        this.schema.set(Objects.requireNonNull(schema));
    }

    /// Whether this account metadata store may be saved back to its JSON file.
    private transient boolean savable = true;

    /// Whether the next successful save should back up the current on-disk file first.
    private transient boolean backupOnNextSave;

    /// Returns whether this account metadata store may be saved back to its JSON file.
    @Override
    public boolean isSavable() {
        return savable;
    }

    /// Sets whether this account metadata store may be saved back to its JSON file.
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

    /// Serialized account records.
    @SerializedName("accounts")
    private final MutableState<@Unmodifiable List<JsonObject>> accounts = new MutableState<>(List.of());

    /// Returns an unmodifiable snapshot whose JSON records are independent caller-owned copies.
    public @Unmodifiable List<JsonObject> getAccounts() {
        return accounts.get().stream().map(JsonObject::deepCopy).toList();
    }

    /// Commits replacement metadata records without retaining mutable JSON owned by the caller.
    void setAccounts(Collection<JsonObject> records) {
        accounts.set(records.stream().map(JsonObject::deepCopy).toList());
    }

    /// JSON adapter for [AccountMetadataStore].
    static final class Adapter extends JsonSetting.Adapter<AccountMetadataStore> {
        /// Creates an empty account metadata store for deserialization.
        @Override
        protected AccountMetadataStore createInstance() {
            return new AccountMetadataStore();
        }
    }
}
