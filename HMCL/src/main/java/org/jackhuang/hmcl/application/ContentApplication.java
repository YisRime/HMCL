// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.addon.LocalAddonFile;
import org.jackhuang.hmcl.addon.RemoteAddon;
import org.jackhuang.hmcl.addon.mod.LocalMod;
import org.jackhuang.hmcl.game.GameComponentType;
import org.jackhuang.hmcl.image.ImageLoader;
import org.jackhuang.hmcl.util.SynchronizedExceptionalLazy;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jackhuang.hmcl.addon.mod.LocalModFile;
import org.jackhuang.hmcl.addon.mod.ModLoaderType;
import org.jackhuang.hmcl.addon.mod.ModManager;
import org.jackhuang.hmcl.addon.resourcepack.ResourcePackFile;
import org.jackhuang.hmcl.addon.resourcepack.ResourcePackManager;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Application queries and commands for local mods and resource packs.
///
/// Presentation code obtains snapshots and invokes mutations here instead of retaining
/// concrete manager implementations.
@NotNullByDefault
public final class ContentApplication {
    /// File extensions accepted as local mods.
    public static final List<String> MOD_EXTENSIONS = ModManager.MOD_EXTENSIONS;

    /// Lazily fetched Litematica addon from Modrinth.
    private static final SynchronizedExceptionalLazy<RemoteAddon> LITEMATICA = new SynchronizedExceptionalLazy<>(() -> {
        try {
            return AddonApplication.getSource(RemoteAddon.Source.MODRINTH).getAddonById(DownloadApplication.getDownloadSource(), "litematica");
        } catch (IOException e) {
            LOG.warning("Failed to fetch litematica", e);
            throw e;
        }
    });

    /// Lazily fetched Forgematica addon from Modrinth.
    private static final SynchronizedExceptionalLazy<RemoteAddon> FORGEMATICA = new SynchronizedExceptionalLazy<>(() -> {
        try {
            return AddonApplication.getSource(RemoteAddon.Source.MODRINTH).getAddonById(DownloadApplication.getDownloadSource(), "forgematica");
        } catch (IOException e) {
            LOG.warning("Failed to fetch forgematica", e);
            throw e;
        }
    });

    /// Prevents instantiation.
    private ContentApplication() {
    }

    /// Returns whether a path has a supported mod file extension.
    public static boolean isModFile(Path file) {
        return MOD_EXTENSIONS.contains(org.jackhuang.hmcl.util.io.FileUtils.getExtension(file).toLowerCase(Locale.ROOT));
    }

    /// Framework-independent base handle for a local add-on file.
    public abstract static class AddonEntry {
        /// Returns the backing add-on file for application-internal commands.
        abstract LocalAddonFile<?> implementation();

        /// Returns the display file name without extension.
        public String getFileName() {
            return implementation().getFileName();
        }

        /// Returns the file path.
        public Path getFile() {
            return implementation().getFile();
        }

        /// Returns whether the file is disabled.
        public boolean isDisabled() {
            return implementation().isDisabled();
        }
    }

    /// Framework-independent snapshot entry for a local mod.
    public static final class ModEntry extends AddonEntry {
        /// The backing mod file, kept inside the application boundary.
        private final LocalModFile file;

        /// Creates an entry for a local mod file.
        private ModEntry(LocalModFile file) {
            this.file = file;
        }

        @Override
        LocalModFile implementation() {
            return file;
        }

        /// Returns the mod id.
        public String getId() {
            return file.getId();
        }

        /// Returns the display name.
        public String getName() {
            return file.getName();
        }

        /// Returns the mod version.
        public String getVersion() {
            return file.getVersion();
        }

        /// Returns the supported game version metadata.
        public String getGameVersion() {
            return file.getGameVersion();
        }

        /// Returns the authors metadata.
        public String getAuthors() {
            return file.getAuthors();
        }

        /// Returns the project URL metadata.
        public String getUrl() {
            return file.getUrl();
        }

        /// Returns the plain-text description.
        public String getDescriptionText() {
            return file.getDescription() != null ? file.getDescription().toString() : "";
        }

        /// Returns the mod loader type.
        public ModLoaderType getModLoaderType() {
            return file.getModLoaderType();
        }

        /// Returns the framework-independent enabled state.
        public State<Boolean> activeState() {
            return file.activeState();
        }

        /// Returns whether the mod is enabled.
        public boolean isActive() {
            return file.isActive();
        }

        /// Returns whether older versions are retained for rollback.
        public boolean hasOldVersions() {
            return !file.getMod().getOldFiles().isEmpty();
        }

        /// Returns retained older versions for rollback.
        public @Unmodifiable List<ModEntry> oldVersions() {
            return file.getMod().getOldFiles().stream().map(ModEntry::new).toList();
        }

        /// Loads the mod icon through the supplied framework-independent loader.
        public <I> @Nullable I loadIcon(ImageLoader<I> loader) {
            return file.loadIcon(loader);
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof ModEntry that && file.equals(that.file);
        }

        @Override
        public int hashCode() {
            return file.hashCode();
        }
    }

    /// Immutable mod listing for one instance.
    ///
    /// @param files loaded mod files
    /// @param supportedLoaders mod loaders supported by the instance
    public record ModSnapshot(@Unmodifiable List<ModEntry> files, @Unmodifiable Set<ModLoaderType> supportedLoaders) {
        /// Creates an immutable snapshot.
        public ModSnapshot {
            files = List.copyOf(files);
            supportedLoaders = Set.copyOf(supportedLoaders);
        }
    }

    /// Refreshes and returns the mod listing for an instance.
    public static ModSnapshot loadMods(ManagedGameInstance instance) throws IOException {
        ModManager manager = instance.getModManager();
        manager.refresh();
        return new ModSnapshot(manager.getLocalFiles().stream().map(ModEntry::new).toList(), manager.getSupportedLoaders());
    }

    /// Adds a local mod file to the instance.
    public static void addMod(ManagedGameInstance instance, Path file) throws IOException {
        instance.getModManager().addMod(file);
    }

    /// Returns the mod directory for an instance.
    public static Path getModDirectory(ManagedGameInstance instance) {
        return instance.getModManager().getDirectory();
    }

    /// Restores a backed-up mod file to the target version.
    public static void rollbackMod(ManagedGameInstance instance, ModEntry from, ModEntry to) throws IOException {
        instance.getModManager().rollback(from.implementation(), to.implementation());
    }

    /// Deletes a local mod file.
    public static void deleteMod(ModEntry file) throws IOException {
        file.implementation().delete();
    }

    /// Enables or disables a local mod file.
    public static void setModActive(ModEntry file, boolean active) throws IOException {
        file.implementation().setActive(active);
    }

    /// Compatibility classification for resource packs.
    public enum ResourcePackCompatibility {
        /// Pack is compatible with the instance.
        COMPATIBLE,
        /// Pack targets a newer Minecraft version.
        TOO_NEW,
        /// Pack targets an older Minecraft version.
        TOO_OLD,
        /// Pack metadata is invalid.
        INVALID,
        /// Pack metadata is missing.
        MISSING_PACK_META,
        /// Game metadata is missing.
        MISSING_GAME_META
    }

    /// Framework-independent snapshot entry for a resource pack.
    public static final class ResourcePackEntry extends AddonEntry {
        /// The backing resource pack file, kept inside the application boundary.
        private final ResourcePackFile file;

        /// Creates an entry for a resource pack file.
        private ResourcePackEntry(ResourcePackFile file) {
            this.file = file;
        }

        @Override
        ResourcePackFile implementation() {
            return file;
        }

        /// Returns the display name without extension.
        public String getFileNameWithExtension() {
            return file.getFileNameWithExtension();
        }

        /// Returns the plain-text description, or `null` when absent.
        public @Nullable String getDescriptionText() {
            LocalAddonFile.Description description = file.getDescription();
            return description != null ? description.toString() : null;
        }

        /// Returns the single-line description, or an empty string when absent.
        public String getDescriptionSingleLine() {
            LocalAddonFile.Description description = file.getDescription();
            return description != null ? description.toStringSingleLine() : "";
        }

        /// Returns plain-text description parts for searching.
        public @Unmodifiable List<String> getDescriptionParts() {
            LocalAddonFile.Description description = file.getDescription();
            return description != null
                    ? description.parts().stream().map(LocalAddonFile.Description.Part::text).toList()
                    : List.of();
        }

        /// Returns the compatibility classification.
        public ResourcePackCompatibility getCompatibility() {
            return ResourcePackCompatibility.valueOf(file.getCompatibility().name());
        }

        /// Returns whether the pack is compatible with the instance.
        public boolean isCompatible() {
            return file.isCompatible();
        }

        /// Loads the pack icon through the supplied framework-independent loader.
        public <I> @Nullable I loadIcon(ImageLoader<I> loader) {
            return file.loadIcon(loader);
        }
    }

    /// Immutable enabled state for one resource pack.
    ///
    /// @param file the pack file
    /// @param enabled whether the pack is enabled
    public record ResourcePackState(ResourcePackEntry file, boolean enabled) {
    }

    /// Immutable resource pack listing for one instance.
    ///
    /// @param packs loaded packs and their enabled state
    public record ResourcePackSnapshot(@Unmodifiable List<ResourcePackState> packs) {
        /// Creates an immutable snapshot.
        public ResourcePackSnapshot {
            packs = List.copyOf(packs);
        }
    }

    /// Returns whether a path can be imported as a resource pack.
    public static boolean isResourcePackFile(Path file) {
        return ResourcePackFile.isFileResourcePack(file);
    }

    /// Refreshes and returns the resource packs for an instance, or `null` when unsupported.
    public static @Nullable ResourcePackSnapshot loadResourcePacks(ManagedGameInstance instance) throws IOException {
        ResourcePackManager manager = instance.getResourcePackManager();
        if (!ResourcePackManager.isMcVersionSupported(manager.getMinecraftVersion())) {
            return null;
        }
        manager.refresh();
        List<ResourcePackFile> files = manager.getLocalFiles();
        return new ResourcePackSnapshot(manager.arePacksEnabled(files.stream())
                .map(pair -> new ResourcePackState(new ResourcePackEntry(pair.getKey()), pair.getValue()))
                .toList());
    }

    /// Imports a resource pack archive into the instance.
    public static void importResourcePack(ManagedGameInstance instance, Path file) throws IOException {
        instance.getResourcePackManager().importResourcePack(file);
    }

    /// Enables the supplied resource packs.
    public static boolean enableResourcePacks(ManagedGameInstance instance, List<ResourcePackEntry> packs) {
        return instance.getResourcePackManager().enableResourcePacks(packs.stream().map(ResourcePackEntry::implementation).toList());
    }

    /// Disables the supplied resource packs.
    public static boolean disableResourcePacks(ManagedGameInstance instance, List<ResourcePackEntry> packs) {
        return instance.getResourcePackManager().disableResourcePacks(packs.stream().map(ResourcePackEntry::implementation).toList());
    }

    /// Removes the supplied resource packs.
    public static boolean removeResourcePacks(ManagedGameInstance instance, List<ResourcePackEntry> packs) throws IOException {
        return instance.getResourcePackManager().removeResourcePacks(packs.stream().map(ResourcePackEntry::implementation).toList());
    }

    /// Sets the enabled state of one resource pack.
    public static void setResourcePackEnabled(ResourcePackEntry file, boolean enabled) {
        file.implementation().setEnabled(enabled);
    }

    /// Returns the resource pack directory for an instance.
    public static Path getResourcePackDirectory(ManagedGameInstance instance) {
        return instance.getResourcePackManager().getDirectory();
    }

    /// Returns the recommended schematic mod addon for an instance, or null when none is needed.
    public static @Nullable RemoteAddon getSchematicModDownload(ManagedGameInstance instance) throws IOException {
        ModManager modManager = instance.getModManager();
        modManager.analyze();
        var analyzer = modManager.getComponentAnalyzer();
        if (analyzer == null) return null;
        Set<String> modIds = modManager.getLocalFiles().stream()
                .map(LocalModFile::getMod)
                .map(LocalMod::getId)
                .collect(Collectors.toSet());
        if (modIds.contains("litematica") || modIds.contains("forgematica")) return null;
        GameVersionNumber gameVersionNumber = GameVersionNumber.asGameVersion(modManager.getGameVersion());
        if (!gameVersionNumber.isAtLeast("1.12", "17w31a")) return null;
        if ((analyzer.has(GameComponentType.FORGE) || analyzer.has(GameComponentType.NEO_FORGE))
                && gameVersionNumber.isAtLeast("1.16.4", "20w45a")) {
            return FORGEMATICA.get();
        }
        return LITEMATICA.get();
    }
}
