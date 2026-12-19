// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.game;

import org.glavo.nbt.io.NBTCodec;
import org.glavo.nbt.tag.CompoundTag;
import org.glavo.nbt.tag.LongTag;
import org.jackhuang.hmcl.image.ImageLoader;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies that world metadata and encoded icons remain usable without a display toolkit.
@NotNullByDefault
final class WorldIconDataTest {
    /// Arbitrary encoded contents let the test validate ownership without depending on an image codec.
    private static final byte @Unmodifiable [] ICON = {1, 3, 5, 7};

    /// The caller controls decoding and receives the original icon size and filtering options.
    @Test
    void directoryIconUsesCallerDecoder(@TempDir Path directory) throws IOException {
        writeLevel(directory.resolve("level.dat"));
        Files.write(directory.resolve("icon.png"), ICON);
        World world = new World(directory);
        Files.delete(directory.resolve("icon.png"));
        AtomicInteger decodes = new AtomicInteger();
        ImageLoader<String> loader = (input, name, width, height, preserveRatio, smooth) -> {
            assertArrayEquals(ICON, input.readAllBytes());
            assertEquals("icon.png", name);
            assertEquals(64, width);
            assertEquals(64, height);
            assertTrue(preserveRatio);
            assertFalse(smooth);
            decodes.incrementAndGet();
            return "decoded";
        };
        assertEquals("decoded", world.loadIcon(loader));
        assertEquals("decoded", world.loadIcon(loader));
        assertEquals(2, decodes.get());
        assertEquals("test world", world.getWorldName());
    }

    /// Archive bytes survive closing the zip filesystem and removing the backing archive.
    @Test
    void archiveIconSurvivesFilesystemClosure(@TempDir Path directory) throws IOException {
        ByteArrayOutputStream metadata = new ByteArrayOutputStream();
        NBTCodec.of().writeTag(metadata, level());
        Path archive = directory.resolve("world.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(archive))) {
            output.putNextEntry(new ZipEntry("saved-world/level.dat"));
            output.write(metadata.toByteArray());
            output.closeEntry();
            output.putNextEntry(new ZipEntry("saved-world/icon.png"));
            output.write(ICON);
            output.closeEntry();
        }
        World world = new World(archive);
        Files.delete(archive);
        assertArrayEquals(ICON, world.loadIcon((input, name, width, height, ratio, smooth) -> input.readAllBytes()));
        assertEquals("test world", world.getWorldName());
    }

    /// A missing icon requires no decoder call and does not prevent metadata access.
    @Test
    void absentIconSkipsDecoder(@TempDir Path directory) throws IOException {
        writeLevel(directory.resolve("level.dat"));
        World world = new World(directory);
        assertNull(world.loadIcon((input, name, width, height, ratio, smooth) -> {
            fail("No icon should be decoded");
            return "unused";
        }));
    }

    /// An invalid image does not turn an otherwise valid world into a load failure.
    @Test
    void failedDecoderProducesMissingIcon(@TempDir Path directory) throws IOException {
        writeLevel(directory.resolve("level.dat"));
        Files.write(directory.resolve("icon.png"), ICON);
        World world = new World(directory);
        assertNull(world.loadIcon((input, name, width, height, ratio, smooth) -> {
            throw new IOException("invalid image");
        }));
        assertEquals("test world", world.getWorldName());
    }

    /// Creates the minimal metadata required to load a world.
    private static CompoundTag level() {
        CompoundTag data = new CompoundTag();
        data.addString("LevelName", "test world");
        data.addTag("LastPlayed", new LongTag(0));
        CompoundTag root = new CompoundTag();
        root.addTag("Data", data);
        return root;
    }

    /// Writes world metadata using the same codec as production.
    private static void writeLevel(Path file) throws IOException {
        try (OutputStream output = Files.newOutputStream(file)) {
            NBTCodec.of().writeTag(output, level());
        }
    }
}
