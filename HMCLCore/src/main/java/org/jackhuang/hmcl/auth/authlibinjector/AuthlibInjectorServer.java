// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth.authlibinjector;

import com.google.gson.*;
import com.google.gson.annotations.JsonAdapter;
import org.glavo.url.WebURL;
import org.jackhuang.hmcl.auth.yggdrasil.YggdrasilService;
import org.jackhuang.hmcl.util.io.HttpRequest;
import org.jackhuang.hmcl.util.io.NetworkUtils;
import org.jackhuang.hmcl.util.state.ChangeSource;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.lang.reflect.Type;
import java.net.HttpURLConnection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.jackhuang.hmcl.util.Lang.tryCast;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// A normalized authentication endpoint with immutable, atomically published derived metadata.
@JsonAdapter(AuthlibInjectorServer.Deserializer.class)
@NotNullByDefault
public class AuthlibInjectorServer implements ChangeSource {
    /// Parser used only for endpoint metadata responses.
    private static final Gson GSON = new GsonBuilder().create();
    /// Normalized endpoint URL; the only persisted member of a configured server.
    private final String url;
    /// Raw and parsed metadata committed together on the loading thread.
    private final transient MutableState<@Nullable Metadata> metadata = new MutableState<>(null);
    /// Whether metadata has been fetched in this process rather than restored from disk.
    private transient volatile boolean metadataRefreshed;
    /// Authentication and profile operations for this endpoint.
    private final transient YggdrasilService yggdrasilService;

    /// Resolves endpoint redirection and loads metadata synchronously; callers choose background execution.
    public static AuthlibInjectorServer locateServer(String url) throws IOException {
        try {
            url = NetworkUtils.addHttpsIfMissing(url);
            WebURL webURL = WebURL.parseBrowserInput(url);
            url = webURL.toString();
            HttpURLConnection conn = NetworkUtils.resolveConnection(NetworkUtils.createHttpConnection(webURL));
            @Nullable String ali = conn.getHeaderField("x-authlib-injector-api-location");
            if (ali != null) {
                WebURL absoluteAli = WebURL.parse(ali, WebURL.of(conn.getURL()));
                if (!urlEqualsIgnoreSlash(webURL.toString(), absoluteAli.toString())) {
                    conn.disconnect();
                    url = absoluteAli.toString();
                    conn = NetworkUtils.resolveConnection(NetworkUtils.createHttpConnection(absoluteAli));
                }
            }
            if (!url.endsWith("/"))
                url += "/";
            try {
                AuthlibInjectorServer server = new AuthlibInjectorServer(url);
                server.refreshMetadata(NetworkUtils.readFullyAsString(conn));
                return server;
            } finally {
                conn.disconnect();
            }
        } catch (IllegalArgumentException e) {
            throw new IOException(e);
        }
    }

    /// Compares endpoints while allowing one omitted trailing slash.
    private static boolean urlEqualsIgnoreSlash(String a, String b) {
        if (!a.endsWith("/"))
            a += "/";
        if (!b.endsWith("/"))
            b += "/";
        return a.equals(b);
    }

    /// Creates an endpoint without starting network requests.
    public AuthlibInjectorServer(String url) {
        this.url = url;
        this.yggdrasilService = new YggdrasilService(new AuthlibInjectorProvider(url));
    }

    /// Returns the normalized endpoint URL.
    public String getUrl() {
        return url;
    }

    /// Returns authentication and profile operations without a presentation dependency.
    public YggdrasilService getYggdrasilService() {
        return yggdrasilService;
    }

    /// Returns the current metadata snapshot, or null before a valid response has been installed.
    public @Nullable Metadata getMetadata() {
        return metadata.get();
    }

    /// Returns read-only metadata state with notifications on the publishing thread.
    public State<@Nullable Metadata> metadataState() {
        return metadata.view();
    }

    /// Returns a derived display name that falls back to the endpoint URL.
    public State<String> nameState() {
        return metadata.map(value -> value == null || value.name() == null ? url : value.name());
    }

    /// Registers for committed metadata replacements without selecting a UI dispatcher.
    @Override
    public Subscription onChange(Runnable listener) {
        return metadata.subscribe((previous, current) -> listener.run());
    }

    /// Returns the last valid raw response, including metadata restored from disk.
    public Optional<String> getMetadataResponse() {
        return Optional.ofNullable(metadata.get()).map(Metadata::response);
    }

    /// Returns the response timestamp, or zero before metadata is available.
    public long getMetadataTimestamp() {
        @Nullable Metadata value = metadata.get();
        return value == null ? 0 : value.timestamp();
    }

    /// Returns the server name, falling back to its URL.
    public String getName() {
        return nameState().get();
    }

    /// Returns an immutable snapshot of links advertised by the endpoint.
    public @Unmodifiable Map<String, String> getLinks() {
        @Nullable Metadata value = metadata.get();
        return value == null ? Map.of() : value.links();
    }

    /// Returns whether the endpoint supports usernames other than email addresses.
    public boolean isNonEmailLogin() {
        @Nullable Metadata value = metadata.get();
        return value != null && value.nonEmailLogin();
    }

    /// Fetches metadata when missing or restored and returns the raw response.
    public String fetchMetadataResponse() throws IOException {
        if (metadata.get() == null || !metadataRefreshed)
            refreshMetadata();
        return getMetadataResponse().orElseThrow();
    }

    /// Fetches a response synchronously and publishes only after parsing succeeds.
    public void refreshMetadata() throws IOException {
        refreshMetadata(HttpRequest.GET(url).getString());
    }

    /// Installs a fetched response while preserving malformed-response error text.
    private void refreshMetadata(String text) throws IOException {
        Metadata parsed;
        try {
            parsed = parseMetadata(text, System.currentTimeMillis());
        } catch (JsonParseException e) {
            throw new IOException("Malformed response\n" + text, e);
        }
        metadataRefreshed = true;
        publish(parsed);
        LOG.info("authlib-injector server metadata refreshed: " + url);
    }

    /// Parses all derived values before committing a response, leaving the previous snapshot intact on failure.
    private static Metadata parseMetadata(String text, long timestamp) throws JsonParseException {
        @Nullable JsonObject response = GSON.fromJson(text, JsonObject.class);
        if (response == null)
            throw new JsonParseException("Metadata response is empty");
        Optional<JsonObject> metaObject = tryCast(response.get("meta"), JsonObject.class);
        @Nullable String name = metaObject
                .flatMap(meta -> tryCast(meta.get("serverName"), JsonPrimitive.class).map(JsonPrimitive::getAsString))
                .orElse(null);
        Map<String, String> links = new LinkedHashMap<>();
        metaObject.flatMap(meta -> tryCast(meta.get("links"), JsonObject.class)).ifPresent(linksObject ->
                linksObject.entrySet().forEach(entry -> tryCast(entry.getValue(), JsonPrimitive.class)
                        .ifPresent(element -> links.put(entry.getKey(), element.getAsString()))));
        boolean nonEmailLogin = metaObject
                .flatMap(meta -> tryCast(meta.get("feature.non_email_login"), JsonPrimitive.class))
                .map(JsonPrimitive::getAsBoolean).orElse(false);
        return new Metadata(text, timestamp, name, Collections.unmodifiableMap(links), nonEmailLogin);
    }

    /// Publishes metadata without allowing an observer to turn a valid response into an authentication failure.
    private void publish(Metadata value) {
        try {
            metadata.set(value);
        } catch (RuntimeException | Error failure) {
            LOG.warning("Authlib-injector metadata listener failed after publication", failure);
        }
    }

    /// Restores a cached response without marking it freshly fetched.
    public void restoreMetadataCache(String response, long timestamp) throws JsonParseException {
        publish(parseMetadata(response, timestamp));
    }

    /// Requests a network refresh on the next metadata fetch while retaining cached display data.
    public void invalidateMetadataCache() {
        metadataRefreshed = false;
    }

    /// Returns a compact HTTPS host and optional path, falling back to the stored URL if parsing fails.
    public String getDisplayHostUrl() {
        try {
            WebURL parsed = WebURL.parseBrowserInput(url);
            if ("https".equals(parsed.getScheme())) {
                StringBuilder builder = new StringBuilder(parsed.getHost());
                if (parsed.getPort() != 443)
                    builder.append(':').append(parsed.getPort());
                if (!"/api/yggdrasil/".equals(parsed.getPath()))
                    builder.append(parsed.getPath());
                return builder.toString();
            }
        } catch (Exception e) {
            LOG.warning("Unparsable authlib-injector server url " + url, e);
        }
        return url;
    }

    /// Hashes the persisted endpoint identity.
    @Override
    public int hashCode() {
        return url.hashCode();
    }

    /// Compares normalized endpoint URLs independently of derived metadata.
    @Override
    public boolean equals(@Nullable Object obj) {
        return obj == this || obj instanceof AuthlibInjectorServer another && url.equals(another.url);
    }

    /// Returns the URL and optional advertised name for UI labels and diagnostics.
    @Override
    public String toString() {
        @Nullable Metadata value = metadata.get();
        return value == null || value.name() == null ? url : url + " (" + value.name() + ")";
    }

    /// One complete metadata response and its derived display and authentication capabilities.
    ///
    /// @param response original response text retained for the disk cache
    /// @param timestamp wall-clock fetch timestamp
    /// @param name optional advertised server name
    /// @param links immutable advertised links in response order
    /// @param nonEmailLogin whether non-email usernames are accepted
    @NotNullByDefault
    public record Metadata(String response, long timestamp, @Nullable String name,
                           @Unmodifiable Map<String, String> links, boolean nonEmailLogin) {
        /// Copies caller-owned links so published metadata cannot change without notification.
        public Metadata {
            links = Collections.unmodifiableMap(new LinkedHashMap<>(links));
        }
    }

    /// Reads persisted endpoint URLs; derived metadata is stored separately.
    @NotNullByDefault
    public static class Deserializer implements JsonDeserializer<AuthlibInjectorServer> {
        /// Creates an endpoint without fetching metadata during deserialization.
        @Override
        public AuthlibInjectorServer deserialize(JsonElement json, Type type, JsonDeserializationContext ctx) throws JsonParseException {
            return new AuthlibInjectorServer(json.getAsJsonObject().get("url").getAsString());
        }
    }
}
