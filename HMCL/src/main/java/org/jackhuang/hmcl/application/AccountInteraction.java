// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.AuthInfo;
import org.jetbrains.annotations.NotNullByDefault;

/// UI interactions required by account authentication workflows.
///
/// Presentation implementations own login dialogs and credential prompts; account services
/// depend only on this framework-independent port.
@NotNullByDefault
public interface AccountInteraction {
    /// Prompts for new credentials after an account's stored credentials have expired.
    AuthInfo promptLogin(Account account) throws Exception;
}
