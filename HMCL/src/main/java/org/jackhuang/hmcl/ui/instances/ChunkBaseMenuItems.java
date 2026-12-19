// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.instances;

import com.jfoenix.controls.JFXPopup;
import org.jackhuang.hmcl.application.WorldApplication;
import org.jackhuang.hmcl.game.World;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.SVG;
import org.jackhuang.hmcl.ui.construct.IconedMenuItem;
import org.jackhuang.hmcl.ui.construct.PopupMenu;
import org.jetbrains.annotations.NotNullByDefault;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// Renders Chunk Base application queries as world popup menu items.
@NotNullByDefault
final class ChunkBaseMenuItems {
    /// Prevents instantiation.
    private ChunkBaseMenuItems() {
    }

    /// Appends one menu item for every Chunk Base tool available for the world.
    static void addItems(PopupMenu menu, World world, JFXPopup popup) {
        for (WorldApplication.ChunkBaseTool tool : WorldApplication.chunkBaseTools(world)) {
            menu.getContent().add(new IconedMenuItem(icon(tool), label(tool),
                    () -> FXUtils.openLink(WorldApplication.chunkBaseUrl(world, tool)), popup));
        }
    }

    /// Returns the icon representing the supplied tool.
    private static SVG icon(WorldApplication.ChunkBaseTool tool) {
        return switch (tool) {
            case SEED_MAP -> SVG.EXPLORE;
            case STRONGHOLD_FINDER -> SVG.VISIBILITY;
            case NETHER_FORTRESS_FINDER -> SVG.FORT;
            case END_CITY_FINDER -> SVG.LOCATION_CITY;
        };
    }

    /// Returns the localized label for the supplied tool.
    private static String label(WorldApplication.ChunkBaseTool tool) {
        return switch (tool) {
            case SEED_MAP -> i18n("world.chunkbase.seed_map");
            case STRONGHOLD_FINDER -> i18n("world.chunkbase.stronghold");
            case NETHER_FORTRESS_FINDER -> i18n("world.chunkbase.nether_fortress");
            case END_CITY_FINDER -> i18n("world.chunkbase.end_city");
        };
    }
}
