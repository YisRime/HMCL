// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.image;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/// Immutable, row-major ARGB pixels for texture inspection and encoding without a windowing toolkit.
/// ImageIO is used only as a synchronous codec; presentation adapters own framework-specific image objects.
@NotNullByDefault
public final class RasterImage {
    /// Intrinsic width in pixels.
    private final int width;
    /// Intrinsic height in pixels.
    private final int height;
    /// Unmodifiable pixel storage, never exposed to callers.
    private final int @Unmodifiable [] pixels;

    /// Copies caller-owned ARGB pixels after validating dimensions and storage length.
    public RasterImage(int width, int height, int[] pixels) {
        if (width <= 0 || height <= 0 || Math.multiplyExact(width, height) != pixels.length)
            throw new IllegalArgumentException("Invalid image dimensions " + width + "x" + height);
        this.width = width;
        this.height = height;
        this.pixels = pixels.clone();
    }

    /// Returns intrinsic width.
    public int width() {
        return width;
    }

    /// Returns intrinsic height.
    public int height() {
        return height;
    }

    /// Returns an unpremultiplied ARGB pixel at the given image coordinate.
    public int argb(int x, int y) {
        Objects.checkIndex(x, width);
        Objects.checkIndex(y, height);
        return pixels[y * width + x];
    }

    /// Returns a caller-owned mutable copy suitable for bulk transfer to a presentation image.
    public int[] copyPixels() {
        return pixels.clone();
    }

    /// Decodes pixels synchronously and closes the input on both success and failure.
    public static RasterImage read(InputStream input) throws IOException {
        try (input) {
            @Nullable BufferedImage image = ImageIO.read(input);
            if (image == null)
                throw new IOException("No image found");
            int width = image.getWidth();
            int height = image.getHeight();
            return new RasterImage(width, height, image.getRGB(0, 0, width, height, null, 0, width));
        }
    }

    /// Encodes the immutable pixels as PNG bytes owned by the caller.
    public byte[] toPng() throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", output))
            throw new IOException("PNG encoder unavailable");
        return output.toByteArray();
    }
}
