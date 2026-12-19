// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.game;

import org.glavo.nbt.io.NBTCodec;
import org.glavo.nbt.tag.CompoundTag;
import org.glavo.nbt.tag.LongTag;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies world-version selection and URL construction for Chunk Base tools.
@NotNullByDefault
final class ChunkBaseLinksTest {

    /// Preserves seed, version and large-biomes parameters for all four supported tools.
    @Test
    void buildsVersionSpecificUrls(@TempDir Path directory) throws IOException {
        World world = createWorld(directory, "1.21.4", 987654321L, true);

        assertTrue(ChunkBaseLinks.isSupported(world));
        assertTrue(ChunkBaseLinks.supportEndCity(world));
        assertEquals("https://www.chunkbase.com/apps/seed-map#seed=987654321&platform=java_1_21_4_lb",
                ChunkBaseLinks.seedMapUrl(world));
        assertEquals("https://www.chunkbase.com/apps/stronghold-finder#seed=987654321&platform=java_1_21_4_lb",
                ChunkBaseLinks.strongholdFinderUrl(world));
        assertEquals("https://www.chunkbase.com/apps/nether-fortress-finder#seed=987654321&platform=java_1_21_4",
                ChunkBaseLinks.netherFortressFinderUrl(world));
        assertEquals("https://www.chunkbase.com/apps/endcity-finder#seed=987654321&platform=java_1_21_4",
                ChunkBaseLinks.endCityFinderUrl(world));
    }

    /// Retains the existing version thresholds for the general and end city tools.
    @Test
    void appliesMinimumVersions(@TempDir Path directory) throws IOException {
        World olderThanAllTools = createWorld(directory.resolve("old"), "1.6.4", 7L, false);
        World beforeEndCity = createWorld(directory.resolve("end-city"), "1.12.2", 8L, false);
        World atMinimumVersion = createWorld(directory.resolve("minimum"), "1.7", 9L, false);

        assertFalse(ChunkBaseLinks.isSupported(olderThanAllTools));
        assertFalse(ChunkBaseLinks.supportEndCity(olderThanAllTools));
        assertTrue(ChunkBaseLinks.isSupported(beforeEndCity));
        assertFalse(ChunkBaseLinks.supportEndCity(beforeEndCity));
        assertTrue(ChunkBaseLinks.supportEndCity(createWorld(directory.resolve("end-city-minimum"), "1.13", 10L, false)));
        assertEquals("https://www.chunkbase.com/apps/seed-map#seed=9&platform=java_1_7",
                ChunkBaseLinks.seedMapUrl(atMinimumVersion));
    }

    /// Creates and writes the minimal NBT world fields consumed by world metadata queries.
    private static World createWorld(Path directory, String version, long seed, boolean largeBiomes) throws IOException {
        Files.createDirectories(directory);
        CompoundTag data = new CompoundTag();
        data.addString("LevelName", "test world");
        data.addTag("LastPlayed", new LongTag(0));
        data.addTag("RandomSeed", new LongTag(seed));
        data.addString("generatorName", largeBiomes ? "largeBiomes" : "default");
        CompoundTag versionTag = new CompoundTag();
        versionTag.addString("Name", version);
        data.addTag("Version", versionTag);
        CompoundTag root = new CompoundTag();
        root.addTag("Data", data);
        try (OutputStream output = Files.newOutputStream(directory.resolve("level.dat"))) {
            NBTCodec.of().writeTag(output, root);
        }
        return new World(directory);
    }
}
