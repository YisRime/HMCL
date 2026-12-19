// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.theme;

import javafx.scene.paint.Color;
import org.glavo.monetfx.Brightness;
import org.glavo.monetfx.ColorStyle;
import org.glavo.monetfx.Contrast;
import org.jackhuang.hmcl.theme.ResolvedTheme;
import org.jackhuang.hmcl.theme.ThemeColor;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/// Tests conversion between neutral theme colors and UI color schemes.
@NotNullByDefault
public final class ThemeColorValuesTest {
    /// Named HMCL seeds retain their previous JavaFX RGB values.
    @Test
    public void builtInSeedsKeepTheirDisplayColors() {
        assertEquals(Color.web("#5C6BC0"), ThemeColorValues.toColor(ThemeColor.DEFAULT));
        assertEquals(Color.web("#283593"), ThemeColorValues.toColor(new ThemeColor("darker_blue")));
        assertEquals(Color.web("#43A047"), ThemeColorValues.toColor(new ThemeColor("green")));
        assertEquals(Color.web("#E67E22"), ThemeColorValues.toColor(new ThemeColor("orange")));
        assertEquals(Color.web("#9C27B0"), ThemeColorValues.toColor(new ThemeColor("purple")));
        assertEquals(Color.web("#B71C1C"), ThemeColorValues.toColor(new ThemeColor("red")));
    }

    /// Picker colors preserve the prior uppercase RGB token format and MonetFX seed.
    @Test
    public void convertsPickerColorsAndResolvedSchemes() {
        assertEquals(new ThemeColor("#336699"), ThemeColorValues.fromColor(Color.web("#336699")));
        var scheme = ThemeColorValues.toColorScheme(new ResolvedTheme(
                ThemeColor.DEFAULT,
                Brightness.DEFAULT,
                ColorStyle.FIDELITY,
                Contrast.DEFAULT));
        assertEquals(Color.web("#5C6BC0"), scheme.getPrimaryColorSeed());
    }
}
