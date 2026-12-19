// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.game;

import org.jackhuang.hmcl.setting.GameInstanceIconType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.Objects;

/// Describes an instance icon without loading or retaining a display image.
///
/// @param file optional custom image file, preferred over the bundled fallback
/// @param fallback bundled icon selected by settings or detected game components
/// @param revision distinguishes replacements of the contents at the same file path
@NotNullByDefault
public record GameInstanceIcon(@Nullable Path file, GameInstanceIconType fallback, long revision) {
    /// Requires a bundled fallback even when a custom file is available.
    public GameInstanceIcon {
        Objects.requireNonNull(fallback);
    }
}
