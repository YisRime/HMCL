// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.auth.AccountFactory;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorAccountFactory;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorServer;
import org.jackhuang.hmcl.auth.authlibinjector.BoundAuthlibInjectorAccountFactory;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftAccountFactory;
import org.jackhuang.hmcl.auth.offline.OfflineAccountFactory;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Framework-independent description of one account login method.
///
/// Presentation code uses this contract to render account-creation controls and
/// pass the selected method back to [AccountApplication].
@NotNullByDefault
public final class AccountLoginMethod {
    /// The underlying factory used by application commands.
    private final AccountFactory<?> factory;
    /// Stable login type identifier.
    private final String id;
    /// Localized display name.
    private final String displayName;

    /// Creates a login method wrapper for an application-owned factory.
    AccountLoginMethod(AccountFactory<?> factory, String id, String displayName) {
        this.factory = factory;
        this.id = id;
        this.displayName = displayName;
    }

    /// Returns the stable login type identifier.
    public String id() {
        return id;
    }

    /// Returns the localized display name.
    public String displayName() {
        return displayName;
    }

    /// Returns whether this method uses Microsoft browser authentication.
    public boolean isMicrosoft() {
        return factory instanceof MicrosoftAccountFactory;
    }

    /// Returns whether this method creates an offline account.
    public boolean isOffline() {
        return factory instanceof OfflineAccountFactory;
    }

    /// Returns whether this method authenticates against an authlib-injector server.
    public boolean isAuthlibInjector() {
        return factory instanceof AuthlibInjectorAccountFactory;
    }

    /// Returns whether this method is bound to a fixed authlib-injector server.
    public boolean isBoundAuthlibInjector() {
        return factory instanceof BoundAuthlibInjectorAccountFactory;
    }

    /// Returns the fixed server for a bound authlib-injector method, or null otherwise.
    public @Nullable AuthlibInjectorServer getBoundServer() {
        if (factory instanceof BoundAuthlibInjectorAccountFactory bound) {
            return bound.getServer();
        }
        return null;
    }

    /// Returns whether the method requires a username.
    public boolean requiresUsername() {
        return factory.getLoginType().requiresUsername;
    }

    /// Returns whether the method requires a password.
    public boolean requiresPassword() {
        return factory.getLoginType().requiresPassword;
    }

    /// Returns whether authlib-injector login requires an email-shaped username.
    public boolean requiresEmailAsUsername(@Nullable AuthlibInjectorServer server) {
        if (factory instanceof BoundAuthlibInjectorAccountFactory bound) {
            return !bound.getServer().isNonEmailLogin();
        }
        return factory instanceof AuthlibInjectorAccountFactory && server != null && !server.isNonEmailLogin();
    }

    /// Returns the factory used by application commands.
    AccountFactory<?> factory() {
        return factory;
    }
}
