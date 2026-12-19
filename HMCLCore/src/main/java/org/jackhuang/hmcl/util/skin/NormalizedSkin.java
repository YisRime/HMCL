// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.skin;

import org.jackhuang.hmcl.image.RasterImage;
import org.jetbrains.annotations.NotNullByDefault;

/// Validates Minecraft skin dimensions and converts legacy skins using immutable ARGB pixels.
///
/// @author yushijinhun
@NotNullByDefault
public final class NormalizedSkin {
    /// Original decoded pixels, retained without a toolkit image object.
    private final RasterImage texture;
    /// Modern square skin pixels, including mirrored limbs for legacy input.
    private final RasterImage normalizedTexture;
    /// Integer scale relative to a 64-pixel-wide skin.
    private final int scale;
    /// Whether the input used the legacy half-height layout.
    private final boolean oldFormat;

    /// Validates dimensions, copies pixels and converts legacy limbs without changing the input.
    public NormalizedSkin(RasterImage texture) throws InvalidSkinException {
        this.texture = texture;
        int width = texture.width();
        int height = texture.height();
        if (width % 64 != 0 || width != height && width != height * 2)
            throw new InvalidSkinException("Invalid size " + width + "x" + height);
        oldFormat = width != height;
        scale = width / 64;
        int[] pixels = new int[Math.multiplyExact(width, width)];
        int[] original = texture.copyPixels();
        System.arraycopy(original, 0, pixels, 0, original.length);
        if (oldFormat)
            convertOldSkin(pixels, width);
        normalizedTexture = new RasterImage(width, width, pixels);
    }

    /// Copies a legacy texture rectangle into its mirrored modern position using scale-relative coordinates.
    private void copyImageRelative(int[] pixels, int width, int sx, int sy, int dx, int dy, int w, int h) {
        sx *= scale;
        sy *= scale;
        dx *= scale;
        dy *= scale;
        w *= scale;
        h *= scale;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++)
                pixels[(dy + y) * width + dx + w - x - 1] = pixels[(sy + y) * width + sx + x];
        }
    }

    /// Reconstructs the left leg and arm from the legacy right-side texture regions.
    private void convertOldSkin(int[] pixels, int width) {
        copyImageRelative(pixels, width, 4, 16, 20, 48, 4, 4); // Top leg
        copyImageRelative(pixels, width, 8, 16, 24, 48, 4, 4); // Bottom leg
        copyImageRelative(pixels, width, 0, 20, 24, 52, 4, 12); // Outer leg
        copyImageRelative(pixels, width, 4, 20, 20, 52, 4, 12); // Front leg
        copyImageRelative(pixels, width, 8, 20, 16, 52, 4, 12); // Inner leg
        copyImageRelative(pixels, width, 12, 20, 28, 52, 4, 12); // Back leg
        copyImageRelative(pixels, width, 44, 16, 36, 48, 4, 4); // Top arm
        copyImageRelative(pixels, width, 48, 16, 40, 48, 4, 4); // Bottom arm
        copyImageRelative(pixels, width, 40, 20, 40, 52, 4, 12); // Outer arm
        copyImageRelative(pixels, width, 44, 20, 36, 52, 4, 12); // Front arm
        copyImageRelative(pixels, width, 48, 20, 32, 52, 4, 12); // Inner arm
        copyImageRelative(pixels, width, 52, 20, 44, 52, 4, 12); // Back arm
    }

    /// Returns the immutable original pixel data.
    public RasterImage getOriginalTexture() {
        return texture;
    }

    /// Returns the immutable modern square layout.
    public RasterImage getNormalizedTexture() {
        return normalizedTexture;
    }

    /// Returns the integer scale relative to a standard-width skin.
    public int getScale() {
        return scale;
    }

    /// Returns whether legacy limb conversion was required.
    public boolean isOldFormat() {
        return oldFormat;
    }

    /// Detects the slim model using the existing transparent-or-all-black arm-region rules.
    public boolean isSlim() {
        return hasTransparencyRelative(50, 16, 2, 4)
                || hasTransparencyRelative(54, 20, 2, 12)
                || hasTransparencyRelative(42, 48, 2, 4)
                || hasTransparencyRelative(46, 52, 2, 12)
                || isAreaBlackRelative(50, 16, 2, 4)
                && isAreaBlackRelative(54, 20, 2, 12)
                && isAreaBlackRelative(42, 48, 2, 4)
                && isAreaBlackRelative(46, 52, 2, 12);
    }

    /// Tests whether a scale-relative region contains any nonopaque pixel.
    private boolean hasTransparencyRelative(int x0, int y0, int width, int height) {
        for (int y = y0 * scale; y < (y0 + height) * scale; y++) {
            for (int x = x0 * scale; x < (x0 + width) * scale; x++) {
                if (normalizedTexture.argb(x, y) >>> 24 != 0xff)
                    return true;
            }
        }
        return false;
    }

    /// Tests whether every pixel in a scale-relative region is opaque black.
    private boolean isAreaBlackRelative(int x0, int y0, int width, int height) {
        for (int y = y0 * scale; y < (y0 + height) * scale; y++) {
            for (int x = x0 * scale; x < (x0 + width) * scale; x++) {
                if (normalizedTexture.argb(x, y) != 0xff000000)
                    return false;
            }
        }
        return true;
    }
}
