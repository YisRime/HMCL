// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.theme;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.Objects;

/// A theme pack available to the launcher.
///
/// @param location where this theme pack is stored
/// @param manifest the parsed manifest
public record InstalledThemePack(ThemePackLocation location, ThemePackManifest manifest) {
    /// Creates an installed user theme-pack descriptor.
    ///
    /// @param file     the installed theme-pack file
    /// @param manifest the parsed manifest
    public InstalledThemePack(Path file, ThemePackManifest manifest) {
        this(new ThemePackLocation.Local(file), manifest);
    }

    /// Creates an available theme-pack descriptor.
    ///
    /// @param location where this theme pack is stored
    /// @param manifest the parsed manifest
    public InstalledThemePack {
        Objects.requireNonNull(location);
        Objects.requireNonNull(manifest);
    }

    /// Returns whether this package is bundled with the launcher resources.
    ///
    /// @return `true` for built-in theme packs
    public boolean builtin() {
        return location.builtin();
    }

    /// Returns the backing filesystem path for local theme packs.
    ///
    /// @return the backing file or directory, or `null` for built-in theme packs
    public @Nullable Path file() {
        return location.file();
    }
}
