// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account;

import org.jackhuang.hmcl.auth.OAuthPageRenderer;
import org.jackhuang.hmcl.ui.theme.ThemeColorValues;
import org.jackhuang.hmcl.ui.theme.Themes;
import org.jetbrains.annotations.NotNullByDefault;

/// Renders the OAuth callback page stylesheet from the current launcher theme.
@NotNullByDefault
public final class ThemeOAuthPageRenderer implements OAuthPageRenderer {
    /// Creates a theme-aware callback page renderer.
    public ThemeOAuthPageRenderer() {
    }

    @Override
    public String styleSheet() {
        return ThemeColorValues.toColorScheme(Themes.getTheme())
                .toStyleSheet()
                .replace("-monet", "--monet");
    }
}
