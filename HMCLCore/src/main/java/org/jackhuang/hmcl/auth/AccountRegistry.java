// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth;

import org.jackhuang.hmcl.util.state.ChangeSource;
import org.jackhuang.hmcl.util.state.ChangeSupport;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/// Owns the ordered account entries, canonical selection and content-change subscriptions.
///
/// Commands publish immutable snapshots. Replacing credentials with an equal account still publishes the
/// new object, while duplicate commands using the same objects are suppressed. No method selects a UI thread.
@NotNullByDefault
public final class AccountRegistry implements ChangeSource {
    /// Ordered live entries, compared by identity so replacement credentials are not suppressed by account equality.
    private final MutableState<@Unmodifiable List<Account>> accounts =
            new MutableState<>(List.of(), AccountRegistry::sameEntries);
    /// Current member selected by identity; null is valid only for an empty registry.
    private final MutableState<@Nullable Account> selected = new MutableState<>(null, (previous, current) -> previous == current);
    /// Subscriptions owned by the current entries, using identity independently of mutable portability.
    private final Map<Account, Subscription> entrySubscriptions = new IdentityHashMap<>();
    /// Entry additions, removals, replacements and committed account-content changes.
    private final ChangeSupport changes = new ChangeSupport();

    /// Creates an empty registry and installs internal bookkeeping before external observers can register.
    public AccountRegistry() {
        accounts.subscribe((previous, current) -> {
            reconcileEntries(current);
            select(selected.get());
            changes.invalidate();
        });
    }

    /// Returns the current immutable entry snapshot.
    public @Unmodifiable List<Account> getAccounts() {
        return accounts.get();
    }

    /// Returns read-only ordered entry state.
    public State<@Unmodifiable List<Account>> accountsState() {
        return accounts.view();
    }

    /// Returns the current canonical member or null when the registry is empty.
    public @Nullable Account getSelectedAccount() {
        return selected.get();
    }

    /// Returns selection state that distinguishes equal replacement entries by identity.
    public State<@Nullable Account> selectedAccountState() {
        return selected.view();
    }

    /// Resolves a requested entry to the current member, falling back to the first entry when unavailable.
    public void select(@Nullable Account requested) {
        @Unmodifiable List<Account> current = accounts.get();
        @Nullable Account resolved = null;
        if (requested != null) {
            int index = current.indexOf(requested);
            if (index >= 0)
                resolved = current.get(index);
        }
        if (resolved == null && !current.isEmpty())
            resolved = current.get(0);
        selected.set(resolved);
    }

    /// Adds a loaded entry at the end without replacing an existing entry.
    public void add(Account account) {
        Objects.requireNonNull(account);
        accounts.update(current -> {
            List<Account> updated = new ArrayList<>(current);
            updated.add(account);
            return List.copyOf(updated);
        });
    }

    /// Removes an entry, detaches its content listener and normalizes selection when needed.
    public void remove(Account account) {
        accounts.update(current -> {
            int index = current.indexOf(account);
            if (index < 0)
                return current;
            List<Account> updated = new ArrayList<>(current);
            updated.remove(index);
            return List.copyOf(updated);
        });
    }

    /// Installs login results at their existing position and selects the newly authenticated object.
    /// A reauthenticated account may replace a different old entry, preserving that entry's position.
    public void completeLogin(Account account, @Nullable Account replaced) {
        Objects.requireNonNull(account);
        accounts.update(current -> {
            List<Account> updated = new ArrayList<>(current);
            int replacedIndex = replaced == null ? -1 : updated.indexOf(replaced);
            if (replacedIndex >= 0)
                updated.remove(replacedIndex);
            int existingIndex = updated.indexOf(account);
            if (existingIndex >= 0) {
                updated.set(existingIndex, account);
            } else if (replacedIndex >= 0) {
                updated.add(Math.min(replacedIndex, updated.size()), account);
            } else {
                updated.add(account);
            }
            return List.copyOf(updated);
        });
        select(account);
    }

    /// Moves an entry between workspace and shared storage using the established remove-then-add ordering.
    /// Workspace entries precede shared entries when moving into workspace storage.
    public void move(Account account) {
        remove(account);
        account.setPortable(!account.isPortable());
        accounts.update(current -> {
            if (current.contains(account))
                return current;
            List<Account> updated = new ArrayList<>(current);
            int index = updated.size();
            if (account.isPortable()) {
                index = 0;
                for (int i = updated.size() - 1; i >= 0; i--) {
                    if (updated.get(i).isPortable()) {
                        index = i + 1;
                        break;
                    }
                }
            }
            updated.add(index, account);
            return List.copyOf(updated);
        });
    }

    /// Registers for committed entry or account-content changes, without an initial event.
    @Override
    public Subscription onChange(Runnable listener) {
        return changes.onChange(listener);
    }

    /// Updates owned content subscriptions in publication order and detaches removed or replaced identities.
    private void reconcileEntries(@Unmodifiable List<Account> current) {
        entrySubscriptions.entrySet().removeIf(entry -> {
            boolean retained = current.stream().anyMatch(account -> account == entry.getKey());
            if (!retained)
                entry.getValue().close();
            return !retained;
        });
        for (Account account : current) {
            entrySubscriptions.computeIfAbsent(account, key -> key.onChange(() -> {
                if (accounts.get().stream().anyMatch(candidate -> candidate == key))
                    changes.invalidate();
            }));
        }
    }

    /// Compares snapshot contents by identity, preserving replacement events for equal account IDs.
    private static boolean sameEntries(List<Account> previous, List<Account> current) {
        if (previous.size() != current.size())
            return false;
        for (int i = 0; i < previous.size(); i++) {
            if (previous.get(i) != current.get(i))
                return false;
        }
        return true;
    }
}
