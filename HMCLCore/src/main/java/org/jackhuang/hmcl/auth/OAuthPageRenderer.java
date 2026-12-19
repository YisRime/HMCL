// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth;

import org.jetbrains.annotations.NotNullByDefault;

/// Supplies the presentation stylesheet used by the local OAuth callback page.
///
/// The authentication server only depends on this framework-neutral port; the
/// UI composition supplies the implementation backed by the current launcher theme.
@NotNullByDefault
public interface OAuthPageRenderer {
    /// Returns CSS custom properties and rules for the OAuth callback page.
    ///
    /// @return the stylesheet text
    String styleSheet();
}
