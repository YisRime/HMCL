// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.image;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;

/// File formats accepted for launcher image assets, independent of their display decoder.
@NotNullByDefault
public final class ImageFormats {
    /// Accepted extensions in the existing custom-icon discovery order.
    public static final @Unmodifiable List<String> EXTENSIONS = List.of(
            "png", "jpg", "jpeg", "bmp", "gif", "webp", "svg", "apng");

    /// Prevents instances of this format catalog.
    private ImageFormats() {
    }
}
