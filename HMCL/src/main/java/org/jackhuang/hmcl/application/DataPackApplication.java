// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.addon.LocalAddonFile;
import org.jackhuang.hmcl.addon.datapack.DataPack;
import org.jackhuang.hmcl.game.World;
import org.jackhuang.hmcl.image.ImageLoader;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/// Application operations for a world's data packs.
@NotNullByDefault
public final class DataPackApplication {
    /// Underlying data pack collection.
    private final DataPack dataPack;

    /// Application-level entries derived from the underlying pack snapshots.
    private final State<@Unmodifiable List<PackEntry>> packsState;

    /// Creates a data pack application facade for a world.
    public DataPackApplication(World world) {
        this.dataPack = new DataPack(world.getFile().resolve("datapacks"));
        this.packsState = dataPack.packsState().map(packs -> packs.stream().map(PackEntry::new).toList());
    }

    /// Returns the observable application-level data pack listing.
    public State<@Unmodifiable List<PackEntry>> packsState() {
        return packsState;
    }

    /// Returns the data pack directory.
    public Path getPath() {
        return dataPack.getPath();
    }

    /// Loads data packs from the directory.
    public void loadFromDir() {
        dataPack.loadFromDir();
    }

    /// Installs a data pack archive for the supplied game version.
    public void installPack(Path source, GameVersionNumber gameVersion) throws IOException {
        dataPack.installPack(source, gameVersion);
    }

    /// Deletes a data pack through its application entry.
    public void deletePack(PackEntry pack) throws IOException {
        dataPack.deletePack(pack.pack);
    }

    /// Enables or disables a data pack through its application entry.
    public void setActive(PackEntry pack, boolean active) throws IOException {
        pack.pack.setActive(active);
    }

    /// Application-level view of one data pack, hiding the concrete storage model from presentation code.
    public static final class PackEntry {
        /// Underlying data pack model.
        private final DataPack.Pack pack;

        /// Creates an entry for the supplied pack.
        private PackEntry(DataPack.Pack pack) {
            this.pack = pack;
        }

        /// Returns the pack identifier.
        public String getId() {
            return pack.getId();
        }

        /// Returns the pack description.
        public LocalAddonFile.Description getDescription() {
            return pack.getDescription();
        }

        /// Returns the observable enabled state.
        public State<Boolean> activeState() {
            return pack.activeState();
        }

        /// Returns whether the pack is currently enabled.
        public boolean isActive() {
            return pack.isActive();
        }

        /// Returns the pack path for display and diagnostics.
        public Path getPath() {
            return pack.getPath();
        }

        /// Loads the pack icon with the supplied framework-neutral loader.
        public <I> @Nullable I loadIcon(ImageLoader<I> loader) {
            return pack.loadIcon(loader);
        }
    }
}
