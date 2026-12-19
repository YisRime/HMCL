// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.skin;

import org.jackhuang.hmcl.image.RasterImage;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/// Validates built-in model detection and legacy conversion without JavaFX or a graphics toolkit.
@NotNullByDefault
final class NormalizedSkinTest {
    /// Loads the same bundled skin pixels used by the launcher and offline authentication.
    private static NormalizedSkin getSkin(String name, boolean slim) throws IOException, InvalidSkinException {
        String resource = "/assets/img/skin/" + (slim ? "slim/" : "wide/") + name + ".png";
        return new NormalizedSkin(RasterImage.read(Objects.requireNonNull(NormalizedSkinTest.class.getResourceAsStream(resource))));
    }

    /// Every bundled character has correctly detected wide and slim variants.
    @Test
    void detectsAllBuiltInModels() throws Exception {
        String @Unmodifiable [] names = {"alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri"};
        for (String skin : names) {
            assertTrue(getSkin(skin, true).isSlim(), skin);
            assertFalse(getSkin(skin, false).isSlim(), skin);
        }
    }

    /// Legacy input is retained unchanged while missing limbs are mirrored into the modern lower half.
    @Test
    void convertsScaledLegacySkinWithoutMutatingInput() throws Exception {
        int[] pixels = new int[128 * 64];
        pixels[32 * 128 + 8] = 0xff123456;
        pixels[32 * 128 + 9] = 0xffabcdef;
        RasterImage original = new RasterImage(128, 64, pixels);
        NormalizedSkin skin = new NormalizedSkin(original);
        assertTrue(skin.isOldFormat());
        assertEquals(2, skin.getScale());
        assertSame(original, skin.getOriginalTexture());
        RasterImage modern = skin.getNormalizedTexture();
        assertEquals(128, modern.height());
        assertEquals(0xff123456, modern.argb(47, 96));
        assertEquals(0xffabcdef, modern.argb(46, 96));
        assertEquals(0xff123456, original.argb(8, 32));
        assertEquals(0xffabcdef, original.argb(9, 32));
        assertEquals(0, modern.argb(127, 127));
    }

    /// Unsupported dimensions retain the existing validation error rather than reaching pixel-copy logic.
    @Test
    void rejectsInvalidSkinDimensions() {
        InvalidSkinException failure = assertThrows(InvalidSkinException.class,
                () -> new NormalizedSkin(new RasterImage(32, 32, new int[1024])));
        assertEquals("Invalid size 32x32", failure.getMessage());
        assertThrows(InvalidSkinException.class,
                () -> new NormalizedSkin(new RasterImage(64, 48, new int[64 * 48])));
    }
}
