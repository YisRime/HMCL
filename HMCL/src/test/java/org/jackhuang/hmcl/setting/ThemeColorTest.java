// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import org.jackhuang.hmcl.theme.ThemeColor;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/// Tests neutral parsing of theme color tokens.
@NotNullByDefault
public final class ThemeColorTest {
    /// Built-in names and supported CSS forms preserve their serialized value.
    @Test
    public void parsesNamedAndCssColors() {
        assertEquals(new ThemeColor("#AABBCC"), ThemeColor.of("#AABBCC"));
        assertEquals(new ThemeColor("blue"), ThemeColor.of("blue"));
        assertEquals(new ThemeColor("darker_blue"), ThemeColor.of("darker_blue"));
        assertEquals(new ThemeColor("green"), ThemeColor.of("green"));
        assertEquals(new ThemeColor("orange"), ThemeColor.of("orange"));
        assertEquals(new ThemeColor("purple"), ThemeColor.of("purple"));
        assertEquals(new ThemeColor("red"), ThemeColor.of("red"));
        assertNotNull(ThemeColor.of("rebeccapurple"));
        assertNotNull(ThemeColor.of("rgb(255, 128, 0)"));
        assertNotNull(ThemeColor.of("rgba(255, 128, 0, 0.5)"));
        assertNotNull(ThemeColor.of("hsl(30, 100%, 50%)"));
        assertNotNull(ThemeColor.of("hsb(30, 100%, 100%)"));
    }

    /// Invalid, blank, and absent color tokens are rejected without JavaFX.
    @Test
    public void rejectsInvalidTokens() {
        assertNull(ThemeColor.of(null));
        assertNull(ThemeColor.of(""));
        assertNull(ThemeColor.of("unknown"));
        assertNull(ThemeColor.of("#12"));
        assertNull(ThemeColor.of("rgb(300, 0, 0)"));
        assertNull(ThemeColor.of("rgba(1, 2, 3, 2)"));
    }
}
