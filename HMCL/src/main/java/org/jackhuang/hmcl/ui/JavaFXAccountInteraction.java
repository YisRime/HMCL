// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui;

import org.jackhuang.hmcl.application.AccountInteraction;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.AuthInfo;
import org.jetbrains.annotations.NotNullByDefault;

/// JavaFX adapter that routes expired-credential prompts to the existing login dialogs.
@NotNullByDefault
public final class JavaFXAccountInteraction implements AccountInteraction {
    /// Creates the adapter.
    public JavaFXAccountInteraction() {
    }

    /// Prompts for credentials using the JavaFX login dialog flow.
    @Override
    public AuthInfo promptLogin(Account account) throws Exception {
        return DialogController.logIn(account);
    }
}
