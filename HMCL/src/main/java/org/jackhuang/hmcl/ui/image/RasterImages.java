// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.image;

import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import org.jackhuang.hmcl.image.RasterImage;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Converts neutral immutable pixels to and from JavaFX image objects owned by the presentation layer.
@NotNullByDefault
public final class RasterImages {
    /// Prevents construction of the conversion utility.
    private RasterImages() {
    }

    /// Copies immutable pixels into a new JavaFX image without encoding or decoding PNG again.
    public static Image toFX(RasterImage source) {
        WritableImage image = new WritableImage(source.width(), source.height());
        image.getPixelWriter().setPixels(0, 0, source.width(), source.height(), PixelFormat.getIntArgbInstance(),
                source.copyPixels(), 0, source.width());
        return image;
    }

    /// Copies readable JavaFX pixels into an immutable neutral value for domain-level image inspection.
    public static RasterImage fromFX(Image source) {
        @Nullable PixelReader reader = source.getPixelReader();
        if (reader == null)
            throw new IllegalArgumentException("Image has no readable pixels");
        int width = (int) source.getWidth();
        int height = (int) source.getHeight();
        int[] pixels = new int[Math.multiplyExact(width, height)];
        reader.getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        return new RasterImage(width, height, pixels);
    }
}
