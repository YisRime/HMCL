// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth.authlibinjector;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

import static org.jackhuang.hmcl.util.io.NetworkUtils.decodeURL;

/// Decodes the authlib-injector launcher configuration URL carried by clipboard and drag-and-drop text.
@NotNullByDefault
public final class AuthlibInjectorUrls {
    /// Prevents construction of the protocol parser.
    private AuthlibInjectorUrls() {
    }

    /// Returns the decoded server URL when the text uses the supported three-part configuration scheme.
    public static Optional<String> parseServer(@Nullable String text) {
        if (text == null)
            return Optional.empty();
        String[] parts = text.split(":");
        if (parts.length == 3 && "authlib-injector".equals(parts[0]) && "yggdrasil-server".equals(parts[1]))
            return Optional.of(decodeURL(parts[2]));
        return Optional.empty();
    }
}
