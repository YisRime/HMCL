// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonParseException;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorServer;
import org.jackhuang.hmcl.util.gson.JsonSchema;
import org.jackhuang.hmcl.util.gson.JsonSerializable;
import org.jackhuang.hmcl.util.gson.JsonSetting;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Stores derived authlib-injector server metadata separately from the user-managed server list.
///
/// The JSON representation is saved as `cache/authlib-injector-server-metadata.json`
/// under the current HMCL directory.
@JsonAdapter(AuthlibInjectorServerMetadataCache.Adapter.class)
@NotNullByDefault
@JsonSerializable
final class AuthlibInjectorServerMetadataCache extends JsonSetting implements JsonSchemaSetting {
    /// The JSON schema supported by this metadata cache.
    static final JsonSchema CURRENT_SCHEMA =
            new JsonSchema("authlib-injector-server-metadata", new JsonSchema.Version(1, 0, 0));

    /// Creates an empty metadata cache.
    AuthlibInjectorServerMetadataCache() {
        tracker.markDirty(schema);
        registerStates();
    }

    /// The schema used by this metadata cache file.
    @SerializedName(JsonSchema.PROPERTY_SCHEMA)
    private final MutableState<JsonSchema> schema = new MutableState<>(CURRENT_SCHEMA);

    /// Returns read-only schema state.
    State<JsonSchema> schemaState() {
        return schema.view();
    }

    /// Returns the schema used by this metadata cache file.
    @Override
    public JsonSchema getSchema() {
        return schema.get();
    }

    /// Sets the schema used by this metadata cache file.
    @Override
    public void setSchema(JsonSchema schema) {
        this.schema.set(Objects.requireNonNull(schema));
    }

    /// Whether this metadata cache may be saved back to `cache/authlib-injector-server-metadata.json`.
    private transient boolean savable = true;

    /// Whether the next successful save should back up the current metadata cache file first.
    private transient boolean backupOnNextSave;

    /// Returns whether this metadata cache may be saved back to `cache/authlib-injector-server-metadata.json`.
    @Override
    public boolean isSavable() {
        return savable;
    }

    /// Sets whether this metadata cache may be saved back to `cache/authlib-injector-server-metadata.json`.
    @Override
    public void setSavable(boolean savable) {
        this.savable = savable;
    }

    /// Returns whether the next successful save should back up the current metadata cache file first.
    @Override
    public boolean isBackupOnNextSave() {
        return backupOnNextSave;
    }

    /// Sets whether the next successful save should back up the current metadata cache file first.
    @Override
    public void setBackupOnNextSave(boolean backupOnNextSave) {
        this.backupOnNextSave = backupOnNextSave;
    }

    /// Authlib-injector metadata entries.
    @SerializedName("servers")
    private final MutableState<@Unmodifiable List<Entry>> servers = new MutableState<>(List.of());

    /// Returns an immutable snapshot of cached responses.
    @Unmodifiable List<Entry> getServers() {
        return servers.get();
    }

    /// Initializes metadata for a server that is being connected to this cache.
    ///
    /// @param server the server to initialize
    /// @param storeExistingMetadata whether metadata already present on the server should replace cached metadata
    void initialize(AuthlibInjectorServer server, boolean storeExistingMetadata) {
        if (storeExistingMetadata && server.getMetadataResponse().isPresent()) {
            store(server);
        } else {
            restore(server);
        }
    }

    /// Restores cached metadata into the given server when a valid cache entry exists.
    void restore(AuthlibInjectorServer server) {
        @Nullable Entry entry = servers.get().stream()
                .filter(candidate -> server.getUrl().equals(candidate.getUrl())).findFirst().orElse(null);
        if (entry == null)
            return;
        String metadataResponse = entry.getMetadataResponse();
        if (metadataResponse.isEmpty()) {
            remove(server);
            return;
        }

        try {
            server.restoreMetadataCache(metadataResponse, entry.getMetadataTimestamp());
        } catch (JsonParseException e) {
            LOG.warning("Ignoring malformed authlib-injector server metadata cache: " + server.getUrl(), e);
            remove(server);
        }
    }

    /// Stores the current metadata response from the given server when it has one.
    void store(AuthlibInjectorServer server) {
        @Nullable AuthlibInjectorServer.Metadata metadata = server.getMetadata();
        if (metadata != null)
            putEntry(new Entry(server.getUrl(), metadata.response(), metadata.timestamp()));
    }

    /// Replaces one cached response by URL while preserving endpoint order and suppressing unchanged saves.
    void putEntry(Entry entry) {
        servers.update(current -> {
            List<Entry> updated = new ArrayList<>(current);
            for (int i = 0; i < updated.size(); i++) {
                Entry previous = updated.get(i);
                if (entry.getUrl().equals(previous.getUrl())) {
                    if (entry.getMetadataResponse().equals(previous.getMetadataResponse())
                            && entry.getMetadataTimestamp() == previous.getMetadataTimestamp())
                        return current;
                    updated.set(i, entry);
                    return List.copyOf(updated);
                }
            }
            updated.add(entry);
            return List.copyOf(updated);
        });
    }

    /// Removes cached metadata for the given server without exposing mutable storage.
    void remove(AuthlibInjectorServer server) {
        servers.update(current -> current.stream().filter(entry -> !server.getUrl().equals(entry.getUrl())).toList());
    }

    /// Metadata cached for one authlib-injector server.
    @NotNullByDefault
    @JsonSerializable
    static final class Entry {
        /// Normalized authlib-injector server URL.
        @SerializedName("url")
        private @Nullable String url = "";

        /// Raw metadata response returned by the authlib-injector endpoint.
        @SerializedName("metadataResponse")
        private @Nullable String metadataResponse = "";

        /// Wall-clock time when the metadata response was fetched.
        @SerializedName("metadataTimestamp")
        private long metadataTimestamp;

        /// Creates an empty metadata entry for deserialization.
        private Entry() {
        }

        /// Creates a metadata entry.
        ///
        /// @param url normalized authlib-injector server URL
        /// @param metadataResponse raw metadata response returned by the authlib-injector endpoint
        /// @param metadataTimestamp wall-clock time when the metadata response was fetched
        Entry(String url, String metadataResponse, long metadataTimestamp) {
            this.url = Objects.requireNonNull(url);
            this.metadataResponse = Objects.requireNonNull(metadataResponse);
            this.metadataTimestamp = metadataTimestamp;
        }

        /// Returns the normalized authlib-injector server URL.
        String getUrl() {
            return Objects.requireNonNullElse(url, "");
        }

        /// Returns the raw metadata response, or an empty string when the cache entry is incomplete.
        String getMetadataResponse() {
            return Objects.requireNonNullElse(metadataResponse, "");
        }

        /// Returns the wall-clock time when the metadata response was fetched.
        long getMetadataTimestamp() {
            return metadataTimestamp;
        }
    }

    /// JSON adapter for [AuthlibInjectorServerMetadataCache].
    @NotNullByDefault
    static final class Adapter extends JsonSetting.Adapter<AuthlibInjectorServerMetadataCache> {
        /// Creates an empty metadata cache for deserialization.
        @Override
        protected AuthlibInjectorServerMetadataCache createInstance() {
            return new AuthlibInjectorServerMetadataCache();
        }
    }
}
