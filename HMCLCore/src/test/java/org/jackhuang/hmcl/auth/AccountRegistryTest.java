// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth;

import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies ordered account commands, canonical selection and ownership independently of UI and global settings.
@NotNullByDefault
final class AccountRegistryTest {
    /// Selected entries always resolve to current members and removal falls back to the first remaining account.
    @Test
    void normalizesSelectionAndPublishesImmutableSnapshots() {
        AccountRegistry registry = new AccountRegistry();
        TestAccount first = new TestAccount(AccountID.generate(), "first");
        TestAccount second = new TestAccount(AccountID.generate(), "second");
        assertNull(registry.getSelectedAccount());
        registry.add(first);
        @Unmodifiable List<Account> before = registry.getAccounts();
        registry.add(second);
        assertSame(first, registry.getSelectedAccount());
        assertEquals(List.of(first), before);
        assertThrows(UnsupportedOperationException.class, () -> before.add(second));
        registry.select(second);
        assertSame(second, registry.getSelectedAccount());
        registry.select(new TestAccount(AccountID.generate(), "missing"));
        assertSame(first, registry.getSelectedAccount());
        registry.select(second);
        registry.remove(second);
        assertSame(first, registry.getSelectedAccount());
        registry.remove(first);
        assertNull(registry.getSelectedAccount());
    }

    /// Replacing an equal account ID publishes the new credentials object and detaches the old account listener.
    @Test
    void replacesEqualCredentialsWithoutLosingIdentityChanges() {
        AccountRegistry registry = new AccountRegistry();
        AccountID id = AccountID.generate();
        TestAccount original = new TestAccount(id, "old");
        TestAccount replacement = new TestAccount(id, "new");
        registry.add(original);
        AtomicInteger listChanges = new AtomicInteger();
        AtomicInteger contentChanges = new AtomicInteger();
        List<Account> selected = new ArrayList<>();
        try (Subscription entries = registry.accountsState().subscribe((previous, current) -> {
            listChanges.incrementAndGet();
            assertSame(replacement, current.get(0));
        }); Subscription selection = registry.selectedAccountState().subscribe((previous, current) -> {
            assertSame(original, previous);
            assertSame(replacement, current);
            selected.add(current);
        }); Subscription contents = registry.onChange(contentChanges::incrementAndGet)) {
            assertEquals(original, replacement);
            registry.completeLogin(replacement, null);
            assertSame(replacement, registry.getAccounts().get(0));
            assertSame(replacement, registry.getSelectedAccount());
            assertEquals(1, listChanges.get());
            assertEquals(List.of(replacement), selected);
            assertEquals(1, contentChanges.get());
            original.changeName("orphaned");
            assertEquals(1, contentChanges.get());
            replacement.changeName("current");
            assertEquals(2, contentChanges.get());
            registry.completeLogin(replacement, null);
            assertEquals(1, listChanges.get());
            assertEquals(2, contentChanges.get());
        }
    }

    /// Reauthentication replaces a different entry at its old position, without duplicating an existing login result.
    @Test
    void reauthenticationPreservesPositionAndAvoidsDuplicates() {
        AccountRegistry registry = new AccountRegistry();
        TestAccount first = new TestAccount(AccountID.generate(), "first");
        TestAccount old = new TestAccount(AccountID.generate(), "old");
        TestAccount last = new TestAccount(AccountID.generate(), "last");
        registry.add(first);
        registry.add(old);
        registry.add(last);
        TestAccount renewed = new TestAccount(AccountID.generate(), "renewed");
        registry.completeLogin(renewed, old);
        assertEquals(List.of(first, renewed, last), registry.getAccounts());
        assertSame(renewed, registry.getSelectedAccount());
        TestAccount updatedFirst = new TestAccount(first.getAccountID(), "updated-first");
        registry.completeLogin(updatedFirst, renewed);
        assertEquals(2, registry.getAccounts().size());
        assertSame(updatedFirst, registry.getAccounts().get(0));
        assertSame(last, registry.getAccounts().get(1));
        assertSame(updatedFirst, registry.getSelectedAccount());
    }

    /// Moving an entry preserves the existing remove-before-add events and workspace-before-shared ordering.
    @Test
    void movesEntriesWithExistingStorageAndSelectionOrdering() {
        AccountRegistry registry = new AccountRegistry();
        TestAccount portable = new TestAccount(AccountID.generate(), "portable");
        portable.setPortable(true);
        TestAccount shared = new TestAccount(AccountID.generate(), "shared");
        registry.add(portable);
        registry.add(shared);
        registry.select(shared);
        List<String> stored = new ArrayList<>();
        try (Subscription ignored = registry.onChange(() -> stored.add(registry.getAccounts().stream()
                .map(account -> account.getProfileName() + ":" + account.isPortable()).toList().toString()))) {
            registry.move(shared);
            assertTrue(shared.isPortable());
            assertEquals(List.of(portable, shared), registry.getAccounts());
            assertSame(portable, registry.getSelectedAccount());
            assertEquals(List.of("[portable:true]", "[portable:true, shared:true]"), stored);
            stored.clear();
            registry.move(portable);
            assertFalse(portable.isPortable());
            assertEquals(List.of(shared, portable), registry.getAccounts());
            assertEquals(List.of("[shared:true]", "[shared:true, portable:false]"), stored);
        }
    }

    /// Removed accounts and closed subscribers stop producing persistence notifications, including background edits.
    @Test
    void ownsAccountListenersAndReleasesClosedObservers() throws Exception {
        AccountRegistry registry = new AccountRegistry();
        TestAccount account = new TestAccount(AccountID.generate(), "before");
        registry.add(account);
        AtomicInteger changes = new AtomicInteger();
        Subscription subscription = registry.onChange(changes::incrementAndGet);
        CompletableFuture.runAsync(() -> account.changeName("after")).get(10, TimeUnit.SECONDS);
        assertEquals("after", registry.getAccounts().get(0).getProfileName());
        assertEquals(1, changes.get());
        registry.remove(account);
        assertEquals(2, changes.get());
        account.changeName("removed");
        assertEquals(2, changes.get());
        subscription.close();
        registry.add(account);
        account.changeName("unobserved");
        assertEquals(2, changes.get());
    }

    /// Concurrent additions use atomic snapshot updates instead of overwriting other registered entries.
    @Test
    void concurrentAddsRetainAllEntries() throws Exception {
        AccountRegistry registry = new AccountRegistry();
        CompletableFuture<?>[] writers = new CompletableFuture<?>[4];
        for (int writer = 0; writer < writers.length; writer++) {
            int index = writer;
            writers[writer] = CompletableFuture.runAsync(() -> {
                for (int i = 0; i < 50; i++)
                    registry.add(new TestAccount(AccountID.generate(), index + ":" + i));
            });
        }
        CompletableFuture.allOf(writers).get(15, TimeUnit.SECONDS);
        assertEquals(200, registry.getAccounts().size());
        assertTrue(registry.getAccounts().stream().anyMatch(account -> account == registry.getSelectedAccount()));
    }

    /// Small account implementation that commits a new profile name before publishing the account revision.
    @NotNullByDefault
    private static final class TestAccount extends Account {
        /// Current profile name visible before notification.
        private volatile String name;

        /// Creates an account with independently selectable stable identity and display data.
        private TestAccount(AccountID accountID, String name) {
            super(accountID);
            this.name = name;
        }

        /// Commits a name change using the same notification path as real account refreshes.
        private void changeName(String value) {
            name = value;
            invalidate();
        }

        /// Returns the committed name.
        @Override
        public String getProfileName() {
            return name;
        }

        /// Returns a stable profile ID derived from the test account identity.
        @Override
        public UUID getProfileID() {
            return UUID.nameUUIDFromBytes(getAccountID().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }

        /// Produces authentication data without network resources.
        @Override
        public AuthInfo logIn() {
            return new AuthInfo(name, getProfileID(), "test-token", AuthInfo.USER_TYPE_MSA, "{}");
        }

        /// Reuses deterministic authentication data for offline operation.
        @Override
        public AuthInfo playOffline() {
            return logIn();
        }
    }
}
