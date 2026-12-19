// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.game;

import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;

/// Builds Chunk Base tool URLs from a world's seed, Minecraft version and biome settings.
@NotNullByDefault
public final class ChunkBaseLinks {

    /// Base address for Chunk Base web tools.
    private static final String CHUNK_BASE_URL = "https://www.chunkbase.com";
    /// Minimum version supported by the seed map and stronghold finder.
    private static final GameVersionNumber MIN_GAME_VERSION = GameVersionNumber.asGameVersion("1.7");
    /// Minimum version supported by the end city finder.
    private static final GameVersionNumber MIN_END_CITY_VERSION = GameVersionNumber.asGameVersion("1.13");
    /// Supported game versions for the seed map, in newest-first order.
    private static final @Unmodifiable List<String> SEED_MAP_GAME_VERSIONS = List.of(
            "26.4", "26.3", "26.2", "26.1", "1.21.9", "1.21.6", "1.21.5", "1.21.4",
            "1.21.2", "1.21", "1.20", "1.19.3", "1.19", "1.18", "1.17", "1.16",
            "1.15", "1.14", "1.13", "1.12", "1.11", "1.10", "1.9", "1.8", "1.7"
    );
    /// Supported game versions for the stronghold finder, in newest-first order.
    private static final @Unmodifiable List<String> STRONGHOLD_FINDER_GAME_VERSIONS = List.of(
            "26.4", "26.3", "26.2", "26.1", "1.21.9", "1.21.6", "1.21.5", "1.21.4",
            "1.21.2", "1.21", "1.20", "1.19.3", "1.19", "1.18", "1.17", "1.16",
            "1.15", "1.14", "1.13", "1.12", "1.11", "1.10", "1.9", "1.8", "1.7"
    );
    /// Supported game versions for the nether fortress finder, in newest-first order.
    private static final @Unmodifiable List<String> NETHER_FORTRESS_GAME_VERSIONS = List.of(
            "26.4", "26.3", "26.2", "26.1", "1.21.9", "1.21.6", "1.21.5", "1.21.4",
            "1.21.2", "1.21", "1.20", "1.19.3", "1.19", "1.18", "1.17", "1.16",
            "1.15", "1.14", "1.13", "1.12", "1.11", "1.10", "1.9", "1.8", "1.7"
    );
    /// Supported game versions for the end city finder, in newest-first order.
    private static final @Unmodifiable List<String> END_CITY_GAME_VERSIONS = List.of(
            "26.4", "26.3", "26.2", "26.1", "1.21.9", "1.21.6", "1.21.5", "1.21.4",
            "1.21.2", "1.21", "1.20", "1.19.3", "1.19", "1.18", "1.17", "1.16",
            "1.15", "1.14", "1.13"
    );

    /// Creates URLs for Chunk Base tools without opening a browser.
    private ChunkBaseLinks() {
    }

    /// Returns whether the world has the seed and version needed by the seed map and fortress tools.
    ///
    /// @param world the world to inspect
    /// @return whether the world version is at least 1.7 and its seed is available
    public static boolean isSupported(World world) {
        return world.getSeed() != null && world.getGameVersion() != null
                && world.getGameVersion().compareTo(MIN_GAME_VERSION) >= 0;
    }

    /// Returns whether the world's version supports Chunk Base's end city finder.
    ///
    /// @param world the world to inspect
    /// @return whether the world version is at least 1.13 and its seed is available
    public static boolean supportEndCity(World world) {
        return world.getSeed() != null && world.getGameVersion() != null
                && world.getGameVersion().compareTo(MIN_END_CITY_VERSION) >= 0;
    }

    /// Builds the seed map URL, including the world's large-biomes setting.
    ///
    /// @param world the world whose seed and settings are included
    /// @return the Chunk Base seed map URL
    public static String seedMapUrl(World world) {
        return buildUrl("seed-map", world, world.isLargeBiomes(), SEED_MAP_GAME_VERSIONS);
    }

    /// Builds the stronghold finder URL, including the world's large-biomes setting.
    ///
    /// @param world the world whose seed and settings are included
    /// @return the Chunk Base stronghold finder URL
    public static String strongholdFinderUrl(World world) {
        return buildUrl("stronghold-finder", world, world.isLargeBiomes(), STRONGHOLD_FINDER_GAME_VERSIONS);
    }

    /// Builds the nether fortress finder URL.
    ///
    /// @param world the world whose seed is included
    /// @return the Chunk Base nether fortress finder URL
    public static String netherFortressFinderUrl(World world) {
        return buildUrl("nether-fortress-finder", world, false, NETHER_FORTRESS_GAME_VERSIONS);
    }

    /// Builds the end city finder URL.
    ///
    /// @param world the world whose seed is included
    /// @return the Chunk Base end city finder URL
    public static String endCityFinderUrl(World world) {
        return buildUrl("endcity-finder", world, false, END_CITY_GAME_VERSIONS);
    }

    /// Selects the newest supported tool version no newer than the world version and formats its URL.
    ///
    /// @param app the Chunk Base tool slug
    /// @param world the world whose seed and version are used
    /// @param largeBiomes whether the tool URL should request large biomes
    /// @param versionList supported tool versions in newest-first order
    /// @return the formatted URL
    private static String buildUrl(String app, World world, boolean largeBiomes, List<String> versionList) {
        assert isSupported(world);
        StringBuilder builder = new StringBuilder(CHUNK_BASE_URL)
                .append("/apps/").append(app)
                .append("#seed=").append(Objects.requireNonNull(world.getSeed()));
        GameVersionNumber gameVersion = Objects.requireNonNull(world.getGameVersion());
        String selectedVersion = versionList.stream()
                .filter(candidateVersion -> gameVersion.compareTo(candidateVersion) >= 0)
                .findFirst()
                .orElse(versionList.get(versionList.size() - 1));

        builder.append("&platform=java_").append(selectedVersion.replace('.', '_'));
        if (largeBiomes)
            builder.append("_lb");
        return builder.toString();
    }
}
