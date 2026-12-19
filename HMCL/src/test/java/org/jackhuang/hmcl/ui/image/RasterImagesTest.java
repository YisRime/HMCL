// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.image;

import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import org.jackhuang.hmcl.image.RasterImage;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies that neutral skin pixels render identically through the existing JavaFX image pipeline.
@NotNullByDefault
@EnabledIf("org.jackhuang.hmcl.JavaFXLauncher#isStarted")
final class RasterImagesTest {
    /// Both decoders produce the same rendered pixels for all bundled skin variants, including alpha handling.
    @Test
    void preservesRenderedBuiltInSkins() throws Exception {
        String @Unmodifiable [] names = {"alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri"};
        String @Unmodifiable [] models = {"wide", "slim"};
        for (String model : models) {
            for (String name : names) {
                String resource = "/assets/img/skin/" + model + '/' + name + ".png";
                RasterImage pixels = RasterImage.read(Objects.requireNonNull(getClass().getResourceAsStream(resource)));
                onFx(() -> {
                    Image previous = new Image(resource);
                    Image current = RasterImages.toFX(pixels);
                    PixelReader before = Objects.requireNonNull(previous.getPixelReader());
                    PixelReader after = Objects.requireNonNull(current.getPixelReader());
                    assertEquals(previous.getWidth(), current.getWidth());
                    assertEquals(previous.getHeight(), current.getHeight());
                    for (int y = 0; y < pixels.height(); y++) {
                        for (int x = 0; x < pixels.width(); x++)
                            assertEquals(before.getArgb(x, y), after.getArgb(x, y), resource + ": " + x + ',' + y);
                    }
                    return null;
                });
            }
        }
    }

    /// Presentation conversion copies pixels in both directions rather than sharing writable storage with business state.
    @Test
    void copiesPixelOwnershipAcrossTheBoundary() throws Exception {
        onFx(() -> {
            RasterImage original = new RasterImage(2, 1, new int[]{0xff123456, 0xffabcdef});
            Image image = RasterImages.toFX(original);
            RasterImage copy = RasterImages.fromFX(image);
            assertArrayEquals(original.copyPixels(), copy.copyPixels());
            assertNotSame(original, copy);
            assertThrows(IllegalArgumentException.class, () -> RasterImages.fromFX(new Image("file:/missing/skin.png")));
            return null;
        });
    }

    /// Runs presentation assertions on FX with a bounded wait.
    private static <T extends @Nullable Object> T onFx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(15, TimeUnit.SECONDS);
    }
}
