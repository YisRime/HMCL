// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.theme;

import org.jetbrains.annotations.NotNullByDefault;

import java.util.regex.Pattern;

/// Validates persisted theme identities without loading theme rendering or manifest implementations.
@NotNullByDefault
final class ThemeIdentifiers {
    /// Package-style identifier syntax shared by theme packs and named themes.
    private static final Pattern PATTERN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]*(\\.[A-Za-z0-9][A-Za-z0-9_-]*)*");

    /// Prevents construction of this validation utility.
    private ThemeIdentifiers() {
    }

    /// Validates and trims a package ID, preserving the existing error messages.
    static String requirePackageId(String value) {
        return requireId(value, "id", "Theme-pack manifest ID must follow package ID format: ");
    }

    /// Validates and trims a named theme ID, preserving the existing error messages.
    static String requireThemeId(String value) {
        return requireId(value, "theme id", "Theme ID must follow package ID format: ");
    }

    /// Applies common blank and package-format checks without resolving any theme metadata.
    private static String requireId(String value, String field, String messagePrefix) {
        String id = value.trim();
        if (id.isEmpty())
            throw new IllegalArgumentException("Theme-pack manifest field is blank: " + field);
        if (!PATTERN.matcher(id).matches())
            throw new IllegalArgumentException(messagePrefix + value);
        return id;
    }
}
