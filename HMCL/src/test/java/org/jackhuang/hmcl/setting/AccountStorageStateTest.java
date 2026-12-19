// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.JsonObject;
import org.jackhuang.hmcl.auth.AccountID;
import org.jackhuang.hmcl.util.FileSaver;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/// Checks account JSON ownership, state publication and real-file compatibility without global launcher settings.
@NotNullByDefault
final class AccountStorageStateTest {
    /// Account metadata cannot be changed through either the input JSON or a returned JSON snapshot.
    @Test
    void isolatesMetadataSnapshotsAndRetainsUnknownFields() {
        AccountID id = AccountID.generate();
        JsonObject input = metadata(id, "before");
        AccountMetadataStore store = AccountMetadataStore.fromRecords(List.of(input));
        AtomicInteger changes = new AtomicInteger();
        try (Subscription ignored = store.onChange(changes::incrementAndGet)) {
            input.addProperty("profileName", "mutated-input");
            @Unmodifiable List<JsonObject> snapshot = store.getAccounts();
            snapshot.get(0).addProperty("profileName", "mutated-output");
            assertThrows(UnsupportedOperationException.class, snapshot::clear);
            assertEquals("before", store.getAccounts().get(0).get("profileName").getAsString());
            assertEquals(0, changes.get());
            store.setAccounts(List.of(metadata(id, "before")));
            assertEquals(0, changes.get());
            store.setAccounts(List.of(metadata(id, "after")));
            assertEquals(1, changes.get());
            assertEquals("mutated-output", snapshot.get(0).get("profileName").getAsString());
        }
        JsonObject serialized = JsonUtils.GSON.toJsonTree(store).getAsJsonObject();
        serialized.addProperty("futureOption", true);
        AccountMetadataStore restored = Objects.requireNonNull(JsonUtils.GSON.fromJson(serialized, AccountMetadataStore.class));
        AccountMetadataStore copy = restored.copyWithRecords(List.of(metadata(id, "copied")));
        JsonObject copied = JsonUtils.GSON.toJsonTree(copy).getAsJsonObject();
        assertTrue(copied.get("futureOption").getAsBoolean());
        assertEquals("copied", copied.getAsJsonArray("accounts").get(0).getAsJsonObject().get("profileName").getAsString());
        assertFalse(copied.has("privateData"));
    }

    /// Private data has the same ownership guarantees and publishes only committed membership changes.
    @Test
    void isolatesPrivateDataAndPreservesSearchOrder() {
        AccountID id = AccountID.generate();
        JsonObject original = credentials("original");
        AccountPrivateData first = new AccountPrivateData();
        AccountPrivateData second = new AccountPrivateData();
        AtomicInteger changes = new AtomicInteger();
        try (Subscription ignored = first.onChange(changes::incrementAndGet)) {
            first.putPrivateData(id, original);
            assertEquals(1, changes.get());
            original.addProperty("accessToken", "input-mutated");
            @Unmodifiable Map<AccountID, JsonObject> snapshot = first.getPrivateData();
            snapshot.get(id).addProperty("accessToken", "output-mutated");
            assertThrows(UnsupportedOperationException.class, snapshot::clear);
            second.putPrivateData(id, credentials("second"));
            JsonObject found = Objects.requireNonNull(AccountPrivateData.findPrivateData(id, List.of(first, second)));
            assertEquals("original", found.get("accessToken").getAsString());
            found.addProperty("accessToken", "search-mutated");
            first.putPrivateData(id, credentials("original"));
            assertEquals(1, changes.get());
            AccountPrivateData copy = new AccountPrivateData();
            copy.replaceWith(first);
            first.putPrivateData(id, new JsonObject());
            assertEquals(2, changes.get());
            assertFalse(first.removePrivateData(id));
            assertEquals(2, changes.get());
            assertEquals("original", copy.getPrivateData().get(id).get("accessToken").getAsString());
            assertEquals("second", Objects.requireNonNull(AccountPrivateData.findPrivateData(id, List.of(first, second)))
                    .get("accessToken").getAsString());
        }
    }

    /// Background edits save through neutral codecs, keep patch/unknown data and stop saving after disposal.
    @Test
    void persistsBackgroundChangesAndProtectedPayloads(@TempDir Path directory) throws Exception {
        AccountID id = AccountID.generate();
        Path metadataPath = directory.resolve("accounts.json");
        String patchSchema = "https://schemas.glavo.site/hmcl/accounts/1.0.1";
        Files.writeString(metadataPath, "{\"$schema\":\"" + patchSchema + "\",\"accounts\":[],\"futureOption\":true}");
        JsonSettingFile<AccountMetadataStore> metadataFile = metadataFile(metadataPath);
        AccountMetadataStore metadata = metadataFile.load(null).value();
        Path privatePath = directory.resolve("private.json");
        JsonSettingFile<AccountPrivateData> privateFile = privateFile(privatePath);
        AccountPrivateData privateData = privateFile.load(null).value();
        Subscription savingMetadata = metadataFile.installAutoSave(metadata);
        Subscription savingPrivate = privateFile.installAutoSave(privateData);
        try {
            CompletableFuture.runAsync(() -> {
                privateData.putPrivateData(id, credentials("secret-token"));
                metadata.setAccounts(List.of(metadata(id, "player")));
            }).get(10, TimeUnit.SECONDS);
            FileSaver.waitForAllSaves();
            JsonObject stored = JsonUtils.fromNonNullJson(Files.readString(metadataPath), JsonObject.class);
            assertEquals(patchSchema, stored.get("$schema").getAsString());
            assertTrue(stored.get("futureOption").getAsBoolean());
            assertFalse(Files.readString(metadataPath).contains("secret-token"));
            assertFalse(Files.readString(privatePath).contains("secret-token"));
            AccountPrivateData restored = privateFile.load(null).value();
            assertEquals("secret-token", restored.getPrivateData().get(id).get("accessToken").getAsString());
            JsonObject envelope = JsonUtils.fromNonNullJson(Files.readString(privatePath), JsonObject.class);
            assertEquals("hmcl-obfuscated-v1", envelope.get("protection").getAsString());
            assertEquals(256, envelope.getAsJsonArray("payload").size());
            savingMetadata.close();
            savingPrivate.close();
            Files.writeString(metadataPath, "closed-metadata");
            Files.writeString(privatePath, "closed-private");
            metadata.setAccounts(List.of());
            privateData.removePrivateData(id);
            FileSaver.waitForAllSaves();
            assertEquals("closed-metadata", Files.readString(metadataPath));
            assertEquals("closed-private", Files.readString(privatePath));
        } finally {
            savingMetadata.close();
            savingPrivate.close();
        }
    }

    /// A failed synchronous write leaves committed data available for a later successful save.
    @Test
    void retainsDataAfterWriteFailureAndRecovers(@TempDir Path directory) throws Exception {
        AccountID id = AccountID.generate();
        Path parent = directory.resolve("blocked");
        Files.writeString(parent, "file in place of directory");
        JsonSettingFile<AccountPrivateData> file = privateFile(parent.resolve("private.json"));
        AccountPrivateData data = new AccountPrivateData();
        data.putPrivateData(id, credentials("recoverable"));
        assertThrows(IOException.class, () -> file.saveSync(data));
        assertTrue(data.containsPrivateData(id));
        Files.delete(parent);
        Files.createDirectories(parent);
        file.saveSync(data);
        assertEquals("recoverable", file.load(null).value().getPrivateData().get(id).get("accessToken").getAsString());
    }

    /// Returns public metadata with no credential fields.
    private static JsonObject metadata(AccountID id, String name) {
        JsonObject record = new JsonObject();
        record.addProperty("accountID", id.toString());
        record.addProperty("type", "microsoft");
        record.addProperty("profileName", name);
        return record;
    }

    /// Returns representative private credential data.
    private static JsonObject credentials(String token) {
        JsonObject record = new JsonObject();
        record.addProperty("accessToken", token);
        return record;
    }

    /// Uses the neutral JSON codec for the public metadata file.
    private static JsonSettingFile<AccountMetadataStore> metadataFile(Path location) {
        return new JsonSettingFile<>(location, "test accounts", AccountMetadataStore.class,
                AccountMetadataStore.CURRENT_SCHEMA, AccountMetadataStore::new, JsonUtils.GSON);
    }

    /// Uses the same protected payload codec as production without global launcher settings.
    private static JsonSettingFile<AccountPrivateData> privateFile(Path location) {
        return new JsonSettingFile<>(location, "test private data", AccountPrivateData.class,
                AccountPrivateData.CURRENT_SCHEMA, AccountPrivateData::new, JsonUtils.GSON);
    }
}
