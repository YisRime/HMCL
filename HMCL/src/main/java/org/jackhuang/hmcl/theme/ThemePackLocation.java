// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.theme;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.Objects;

/// Identifies where an installed theme pack is stored.
public sealed interface ThemePackLocation permits ThemePackLocation.Local, ThemePackLocation.Builtin {
    /// Returns whether this location points to launcher-bundled resources.
    ///
    /// @return `true` for built-in theme packs
    boolean builtin();

    /// Returns the backing filesystem path for local theme packs.
    ///
    /// @return the backing file or directory, or `null` for non-filesystem locations
    @Nullable Path file();

    /// A theme pack stored as a filesystem file or directory.
    ///
    /// @param file the backing file or directory
    @NotNullByDefault
    record Local(Path file) implements ThemePackLocation {
        /// Creates a local theme-pack location.
        ///
        /// @param file the backing file or directory
        public Local {
            file = Objects.requireNonNull(file).toAbsolutePath().normalize();
        }

        /// Returns whether this location points to launcher-bundled resources.
        @Override
        public boolean builtin() {
            return false;
        }
    }

    /// A theme pack bundled in launcher classpath resources.
    ///
    /// @param id the built-in theme-pack ID
    @NotNullByDefault
    record Builtin(String id) implements ThemePackLocation {
        /// Creates a built-in theme-pack location.
        ///
        /// @param id the built-in theme-pack ID
        public Builtin {
            id = ThemePackManifest.requirePackageId(id);
        }

        /// Returns whether this location points to launcher-bundled resources.
        @Override
        public boolean builtin() {
            return true;
        }

        /// Returns the backing filesystem path for local theme packs.
        @Override
        public @Nullable Path file() {
            return null;
        }
    }
}
