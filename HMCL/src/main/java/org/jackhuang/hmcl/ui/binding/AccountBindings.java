// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.ObservableList;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorServer;
import org.jackhuang.hmcl.application.AccountApplication;
import org.jackhuang.hmcl.application.SettingsApplication;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

/// Launcher-lifetime JavaFX projections of account entries, selection and authentication endpoints.
/// Initialize and access these views on the FX thread; business state never waits for UI delivery.
@NotNullByDefault
public final class AccountBindings {
    /// Read-only account snapshots presented as a JavaFX list.
    private static final FXStateList<Account> accounts = new FXStateList<>(AccountApplication.accountsState());
    /// Read-only endpoint snapshots presented as a JavaFX list.
    private static final FXStateList<AuthlibInjectorServer> servers =
            new FXStateList<>(SettingsApplication.authlibInjectorServers().serversState());
    /// Source selection with background changes dispatched to FX.
    private static final FXStateBinding<@Nullable Account> selectedSource =
            new FXStateBinding<>(AccountApplication.selectedAccountState());
    /// Writable presentation selection; changes issue the business selection command.
    private static final ObjectProperty<@Nullable Account> selected = new SimpleObjectProperty<>(selectedSource.get());

    static {
        // Invalidation preserves identity replacements even when the account IDs compare equal.
        selectedSource.addListener(observable -> selected.set(selectedSource.get()));
        selected.addListener((observable, previous, current) -> {
            if (current != AccountApplication.getSelectedAccount())
                AccountApplication.setSelectedAccount(current);
        });
    }

    /// Prevents construction of the shared presentation views.
    private AccountBindings() {
    }

    /// Returns account snapshots for list bindings without permitting list mutation.
    public static @UnmodifiableView ObservableList<Account> getAccounts() {
        return accounts;
    }

    /// Returns endpoint snapshots for list and selection controls.
    public static @UnmodifiableView ObservableList<AuthlibInjectorServer> getServers() {
        return servers;
    }

    /// Returns UI-owned selection suitable for bidirectional control bindings.
    public static ObjectProperty<@Nullable Account> selectedAccountProperty() {
        return selected;
    }
}
