// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorServer;
import org.jackhuang.hmcl.util.gson.JsonSchema;
import org.jackhuang.hmcl.util.gson.JsonSerializable;
import org.jackhuang.hmcl.util.gson.JsonSetting;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/// Stores per-workspace authlib-injector authentication servers.
///
/// The JSON representation is saved as `config/authlib-injector-servers.json`
/// under the current HMCL directory.
///
/// @author Glavo
@JsonAdapter(AuthlibInjectorServerList.Adapter.class)
@NotNullByDefault
@JsonSerializable
public final class AuthlibInjectorServerList extends JsonSetting implements JsonSchemaSetting {
    /// The LittleSkin Yggdrasil API endpoint bundled into newly created server lists.
    public static final String LITTLE_SKIN_URL = "https://littleskin.cn/api/yggdrasil/";

    /// The JSON schema supported by this authlib-injector server list.
    public static final JsonSchema CURRENT_SCHEMA =
            new JsonSchema("authlib-injector-servers", new JsonSchema.Version(1, 0, 0));

    /// Creates an empty authlib-injector server list.
    public AuthlibInjectorServerList() {
        tracker.markDirty(schema);
        registerStates();
    }

    /// Creates the default authlib-injector server list for a newly created file.
    public static AuthlibInjectorServerList createDefault() {
        AuthlibInjectorServerList result = new AuthlibInjectorServerList();
        result.addLittleSkinIfAbsent();
        return result;
    }

    /// Adds the bundled LittleSkin server when it is not already present.
    public void addLittleSkinIfAbsent() {
        addServer(new AuthlibInjectorServer(LITTLE_SKIN_URL));
    }

    /// The schema used by this authlib-injector server list file.
    @SerializedName(JsonSchema.PROPERTY_SCHEMA)
    private final MutableState<JsonSchema> schema = new MutableState<>(CURRENT_SCHEMA);

    /// Returns read-only schema state.
    public State<JsonSchema> schemaState() {
        return schema.view();
    }

    /// Returns the schema used by this authlib-injector server list file.
    @Override
    public JsonSchema getSchema() {
        return schema.get();
    }

    /// Sets the schema used by this authlib-injector server list file.
    @Override
    public void setSchema(JsonSchema schema) {
        this.schema.set(Objects.requireNonNull(schema));
    }

    /// Whether this server list may be saved back to `config/authlib-injector-servers.json`.
    private transient boolean savable = true;

    /// Whether the next successful save should back up the current `config/authlib-injector-servers.json` first.
    private transient boolean backupOnNextSave;

    /// Returns whether this server list may be saved back to `config/authlib-injector-servers.json`.
    @Override
    public boolean isSavable() {
        return savable;
    }

    /// Sets whether this server list may be saved back to `config/authlib-injector-servers.json`.
    @Override
    public void setSavable(boolean savable) {
        this.savable = savable;
    }

    /// Returns whether the next successful save should back up the current `config/authlib-injector-servers.json` first.
    @Override
    public boolean isBackupOnNextSave() {
        return backupOnNextSave;
    }

    /// Sets whether the next successful save should back up the current `config/authlib-injector-servers.json` first.
    @Override
    public void setBackupOnNextSave(boolean backupOnNextSave) {
        this.backupOnNextSave = backupOnNextSave;
    }

    /// Authlib-injector authentication servers available for account login.
    @SerializedName("servers")
    private final MutableState<@Unmodifiable List<AuthlibInjectorServer>> servers = new MutableState<>(List.of());

    /// Returns an immutable snapshot of configured endpoints; derived metadata is persisted separately.
    public @Unmodifiable List<AuthlibInjectorServer> getServers() {
        return servers.get();
    }

    /// Returns read-only configured endpoint state.
    public State<@Unmodifiable List<AuthlibInjectorServer>> serversState() {
        return servers.view();
    }

    /// Adds an endpoint when its normalized URL is absent, returning whether membership changed.
    public boolean addServer(AuthlibInjectorServer server) {
        AtomicBoolean added = new AtomicBoolean();
        servers.update(current -> {
            if (current.contains(server))
                return current;
            List<AuthlibInjectorServer> updated = new ArrayList<>(current);
            updated.add(server);
            added.set(true);
            return List.copyOf(updated);
        });
        return added.get();
    }

    /// Removes the matching endpoint, returning whether membership changed.
    public boolean removeServer(AuthlibInjectorServer server) {
        AtomicBoolean removed = new AtomicBoolean();
        servers.update(current -> {
            List<AuthlibInjectorServer> updated = new ArrayList<>(current);
            removed.set(updated.remove(server));
            return removed.get() ? List.copyOf(updated) : current;
        });
        return removed.get();
    }

    /// Replaces the configured endpoints with an immutable copy, preserving persisted order.
    public void setServers(Collection<AuthlibInjectorServer> values) {
        servers.set(List.copyOf(values));
    }

    /// JSON adapter for [AuthlibInjectorServerList].
    @NotNullByDefault
    public static final class Adapter extends JsonSetting.Adapter<AuthlibInjectorServerList> {
        /// Creates an empty authlib-injector server list for deserialization.
        @Override
        protected AuthlibInjectorServerList createInstance() {
            return new AuthlibInjectorServerList();
        }
    }
}
