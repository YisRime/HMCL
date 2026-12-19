// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import org.jackhuang.hmcl.addon.mod.ModLoaderType;
import org.jackhuang.hmcl.game.GameComponentType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Persisted instance-icon choices and the bundled resources used to display them.
@NotNullByDefault
public enum GameInstanceIconType {
    /// Chooses a custom file or a detected component icon.
    DEFAULT("/assets/img/grass.png"),
    /// Grass block.
    GRASS("/assets/img/grass.png"),
    /// Chest.
    CHEST("/assets/img/chest.png"),
    /// Chicken or LiteLoader.
    CHICKEN("/assets/img/chicken.png"),
    /// Command block or preview game version.
    COMMAND("/assets/img/command.png"),
    /// OptiFine.
    OPTIFINE("/assets/img/optifine.png"),
    /// Crafting table or old game version.
    CRAFT_TABLE("/assets/img/craft_table.png"),
    /// Fabric.
    FABRIC("/assets/img/fabric.png"),
    /// Forge.
    FORGE("/assets/img/forge.png"),
    /// NeoForge.
    NEO_FORGE("/assets/img/neoforge.png"),
    /// Furnace.
    FURNACE("/assets/img/furnace.png"),
    /// Quilt.
    QUILT("/assets/img/quilt.png"),
    /// April Fools release.
    APRIL_FOOLS("/assets/img/april_fools.png"),
    /// Cleanroom.
    CLEANROOM("/assets/img/cleanroom.png"),
    /// Legacy Fabric. Append future choices after this value to retain legacy ordinal compatibility.
    LEGACY_FABRIC("/assets/img/legacyfabric.png");

    /// Selects the bundled icon associated with a detected mod loader.
    public static GameInstanceIconType getIconType(ModLoaderType modLoaderType) {
        return switch (modLoaderType) {
            case FORGE -> FORGE;
            case NEO_FORGE -> NEO_FORGE;
            case FABRIC -> FABRIC;
            case LEGACY_FABRIC -> LEGACY_FABRIC;
            case QUILT -> QUILT;
            case LITE_LOADER -> CHICKEN;
            case CLEANROOM -> CLEANROOM;
            default -> COMMAND;
        };
    }

    /// Selects an installable component's icon, or null when that component has no icon.
    public static @Nullable GameInstanceIconType getIconType(GameComponentType componentType) {
        return switch (componentType) {
            case GAME -> GRASS;
            case FABRIC, FABRIC_API -> FABRIC;
            case LEGACY_FABRIC, LEGACY_FABRIC_API -> LEGACY_FABRIC;
            case FORGE -> FORGE;
            case CLEANROOM -> CLEANROOM;
            case LITELOADER -> CHICKEN;
            case OPTIFINE -> OPTIFINE;
            case QUILT, QUILT_API -> QUILT;
            case NEO_FORGE -> NEO_FORGE;
            default -> null;
        };
    }

    /// Resource location interpreted by the presentation image adapter.
    private final String resourceUrl;

    /// Captures the bundled resource without loading it.
    GameInstanceIconType(String resourceUrl) {
        this.resourceUrl = resourceUrl;
    }

    /// Returns the bundled resource path without initializing a graphics toolkit.
    public String resourceUrl() {
        return resourceUrl;
    }
}
