// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.theme;

import org.glavo.monetfx.Brightness;
import org.glavo.monetfx.ColorStyle;
import org.glavo.monetfx.Contrast;
import org.jetbrains.annotations.NotNullByDefault;

import java.util.Objects;

/// Concrete theme settings resolved for one launcher environment.
///
/// This value contains theme data only. UI code turns it into a MonetFX color scheme.
///
/// @param primaryColorSeed the seed used to generate the color scheme
/// @param brightness the light or dark brightness
/// @param colorStyle the color style used to generate the scheme
/// @param contrast the contrast level used to generate the scheme
@NotNullByDefault
public record ResolvedTheme(
        ThemeColor primaryColorSeed,
        Brightness brightness,
        ColorStyle colorStyle,
        Contrast contrast) {

    /// Default launcher theme used when no custom values are configured.
    public static final ResolvedTheme DEFAULT = new ResolvedTheme(
            ThemeColor.DEFAULT,
            Brightness.DEFAULT,
            ColorStyle.FIDELITY,
            Contrast.DEFAULT);

    /// Creates resolved theme values.
    ///
    /// @param primaryColorSeed the seed used to generate the color scheme
    /// @param brightness the light or dark brightness
    /// @param colorStyle the color style used to generate the scheme
    /// @param contrast the contrast level used to generate the scheme
    public ResolvedTheme {
        Objects.requireNonNull(primaryColorSeed);
        Objects.requireNonNull(brightness);
        Objects.requireNonNull(colorStyle);
        Objects.requireNonNull(contrast);
    }
}
