// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.addon.AddonLoader;
import org.jackhuang.hmcl.addon.AddonProjectInfo;
import org.jackhuang.hmcl.addon.AddonProjectInfoRegistry;
import org.jackhuang.hmcl.addon.LocalAddonFile;
import org.jackhuang.hmcl.addon.mod.LocalModFile;
import org.jackhuang.hmcl.addon.mod.ModLoaderType;
import org.jackhuang.hmcl.addon.mod.ModProjectInfo;
import org.jackhuang.hmcl.addon.RemoteAddon;
import org.jackhuang.hmcl.addon.RemoteAddonRepository;
import org.jackhuang.hmcl.addon.resourcepack.ResourcePackFile;
import org.jackhuang.hmcl.image.ImageLoader;
import org.jackhuang.hmcl.addon.repository.CurseForgeRemoteAddonRepository;
import org.jackhuang.hmcl.addon.repository.ModrinthRemoteAddonRepository;
import org.jackhuang.hmcl.addon.update.AddonCheckUpdatesTask;
import org.jackhuang.hmcl.addon.update.AddonUpdate;
import org.jackhuang.hmcl.addon.update.AddonUpdateTask;
import org.jackhuang.hmcl.addon.update.AddonUpdates;
import org.jackhuang.hmcl.download.DownloadSource;
import org.jackhuang.hmcl.game.LocalizedRemoteAddonRepository;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.task.TaskStage;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.io.CSVTable;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/// Application queries and commands for remote add-on sources, project metadata and updates.
///
/// Presentation code obtains sources through this boundary instead of depending on
/// concrete remote implementations or constructing update tasks directly.
@NotNullByDefault
public final class AddonApplication {
    /// Stable source identifier for Modrinth.
    public static final String SOURCE_MODRINTH = "modrinth";
    /// Stable source identifier for CurseForge.
    public static final String SOURCE_CURSEFORGE = "curseforge";
    /// Stage hint shared by add-on update checks.
    public static final TaskStage CHECK_UPDATES_STAGE = AddonCheckUpdatesTask.STAGE;

    /// One row of the exported add-on update list.
    ///
    /// @param fileName local add-on file name
    /// @param currentVersion current version string
    /// @param targetVersion target version string
    /// @param source update source display name
    public record UpdateListRow(String fileName, String currentVersion, String targetVersion, String source) {
    }

    /// Prevents instantiation.
    private AddonApplication() {
    }

    /// Exports the add-on update list as a timestamped CSV file in the current directory.
    public static Path exportUpdateList(List<UpdateListRow> rows) throws IOException {
        String fileName = "hmcl-mod-update-list-" + LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss")) + ".csv";
        Path path = Metadata.CURRENT_DIRECTORY.resolve(fileName).toAbsolutePath();

        CSVTable csvTable = new CSVTable();
        csvTable.set(0, 0, "Source File Name");
        csvTable.set(1, 0, "Current Version");
        csvTable.set(2, 0, "Target Version");
        csvTable.set(3, 0, "Update Source");
        for (int i = 0; i < rows.size(); i++) {
            UpdateListRow row = rows.get(i);
            csvTable.set(0, i + 1, row.fileName());
            csvTable.set(1, i + 1, row.currentVersion());
            csvTable.set(2, i + 1, row.targetVersion());
            csvTable.set(3, i + 1, row.source());
        }
        csvTable.write(path);
        return path;
    }

    /// Returns the source identifiers available for the requested feature flags.
    ///
    /// Modrinth is listed first; CurseForge is appended only when requested and configured.
    public static List<String> getAvailableSources(boolean allowCurseForge, boolean allowModrinth) {
        boolean curseForge = allowCurseForge && CurseForgeRemoteAddonRepository.isAvailable();
        if (allowModrinth) {
            return curseForge ? List.of(SOURCE_MODRINTH, SOURCE_CURSEFORGE) : List.of(SOURCE_MODRINTH);
        }
        return curseForge ? List.of(SOURCE_CURSEFORGE) : List.of();
    }

    /// Selects the initial source from the user's default-source preference.
    ///
    /// @param available the available source identifiers
    /// @param preferred the configured default source identifier
    /// @param allowModrinth whether Modrinth is enabled for this view
    /// @return the selected source identifier
    /// @throws IllegalStateException when no source is available
    public static String selectInitialSource(List<String> available, @Nullable String preferred, boolean allowModrinth) {
        if (SOURCE_CURSEFORGE.equalsIgnoreCase(preferred) && available.contains(SOURCE_CURSEFORGE)) {
            return SOURCE_CURSEFORGE;
        }
        if (allowModrinth && available.contains(SOURCE_MODRINTH)) {
            return SOURCE_MODRINTH;
        }
        if (available.contains(SOURCE_CURSEFORGE)) {
            return SOURCE_CURSEFORGE;
        }
        throw new IllegalStateException("No add-on source is available");
    }

    /// Returns the application source contract for a stable source identifier.
    public static AddonSource getSource(String sourceId) {
        return new AddonSource(() -> repository(sourceId), null);
    }

    /// Returns the application source contract for a typed source.
    public static AddonSource getSource(RemoteAddon.Source source) {
        return getSource(source == RemoteAddon.Source.CURSEFORGE ? SOURCE_CURSEFORGE : SOURCE_MODRINTH);
    }

    /// Returns a selectable application source initialized with Modrinth.
    public static AddonSource createSelectableSource() {
        SelectableLocalizedRepository repository = new SelectableLocalizedRepository(() -> SOURCE_MODRINTH);
        return new AddonSource(() -> repository, repository);
    }

    /// Updates the source selected by a selectable application source.
    public static void selectSource(AddonSource source, String sourceId) {
        if (source.selectable == null) {
            throw new IllegalArgumentException("Add-on source is not selectable");
        }
        source.selectable.setSourceId(sourceId);
    }

    /// Returns the remote repository for a stable source identifier.
    private static RemoteAddonRepository repository(String sourceId) {
        if (SOURCE_MODRINTH.equals(sourceId)) {
            return ModrinthRemoteAddonRepository.getInstance();
        }
        if (SOURCE_CURSEFORGE.equals(sourceId)) {
            return CurseForgeRemoteAddonRepository.getInstance();
        }
        throw new IllegalArgumentException("Unknown add-on source: " + sourceId);
    }

    /// Returns the project metadata for an add-on slug, or `null` when unavailable.
    public static @Nullable AddonProjectInfo getProjectInfo(RemoteAddon.Type type, @Nullable String slug) {
        @Nullable AddonProjectInfoRegistry<?> registry = AddonProjectInfoRegistry.getByAddonType(type);
        return registry != null ? registry.getInfoByCurseForgeId(slug) : null;
    }

    /// Returns the project metadata matching a local add-on id and name, or `null` when unavailable.
    public static @Nullable AddonProjectInfo getProjectInfo(RemoteAddon.Type type, @Nullable String id, @Nullable String name) {
        @Nullable AddonProjectInfoRegistry<?> registry = AddonProjectInfoRegistry.getByAddonType(type);
        return registry != null ? registry.getInfo(id, name) : null;
    }

    /// Returns metadata for a local mod, or `null` when it cannot be identified.
    public static @Nullable ModProjectInfo getModProjectInfo(@Nullable String id, @Nullable String name) {
        return AddonProjectInfoRegistry.MOD.getInfo(id, name);
    }

    /// Returns the display title for remote metadata, honoring Chinese localization when available.
    public static String getProjectTitle(RemoteAddon addon, @Nullable AddonProjectInfo info) {
        return info != null && I18n.isUseChinese() ? info.displayName() : addon.title();
    }

    /// Returns the source-specific fallback display name for a category.
    private static String getCategoryName(RemoteAddonRepository.Category category) {
        Object self = category.self();
        if (self instanceof CurseForgeRemoteAddonRepository.Category curseCategory) {
            return curseCategory.getName();
        }
        if (self instanceof ModrinthRemoteAddonRepository.Category modrinthCategory) {
            return modrinthCategory.name();
        }
        return category.id();
    }

    /// Returns translated loader display names for a remote add-on version.
    public static @Unmodifiable List<String> getLoaderDisplayNames(RemoteAddon.Version version) {
        return version.loaders().stream()
                .map(I18n::translateLoaderName)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /// Returns the supported mod loader types for a remote add-on version.
    public static @Unmodifiable Set<ModLoaderType> getLoaderTypes(RemoteAddon.Version version) {
        return version.loaders().stream()
                .map(AddonLoader::type)
                .filter(ModLoaderType.class::isInstance)
                .map(ModLoaderType.class::cast)
                .collect(Collectors.toUnmodifiableSet());
    }

    /// Returns the local file name of an add-on update.
    public static String getUpdateFileName(AddonUpdate update) {
        return update.localAddonFile().getFileName();
    }

    /// Returns the display title of an add-on update.
    public static String getUpdateDisplayName(AddonUpdate update) {
        LocalAddonFile<?> file = update.localAddonFile();
        if (file instanceof LocalModFile modFile) {
            return modFile.getName();
        }
        if (file instanceof ResourcePackFile resourcePackFile) {
            return resourcePackFile.getFileName();
        }
        return file.getFileName();
    }

    /// Returns the mod id for a mod update, or `null` for other add-on types.
    public static @Nullable String getUpdateModId(AddonUpdate update) {
        return update.localAddonFile() instanceof LocalModFile modFile ? modFile.getId() : null;
    }

    /// Returns the mod loader type for a mod update, or `null` for other add-on types.
    public static @Nullable ModLoaderType getUpdateModLoaderType(AddonUpdate update) {
        return update.localAddonFile() instanceof LocalModFile modFile ? modFile.getModLoaderType() : null;
    }

    /// Returns whether the update's local file is disabled.
    public static boolean isUpdateDisabled(AddonUpdate update) {
        return update.localAddonFile().isDisabled();
    }

    /// Loads the icon of an add-on update through a framework-independent image loader.
    public static <I> @Nullable I loadUpdateIcon(AddonUpdate update, ImageLoader<I> loader) {
        LocalAddonFile<?> file = update.localAddonFile();
        if (file instanceof LocalModFile modFile) {
            return modFile.loadIcon(loader);
        }
        if (file instanceof ResourcePackFile resourcePackFile) {
            return resourcePackFile.loadIcon(loader);
        }
        return null;
    }

    /// Creates a task that checks the selected local add-ons for updates.
    public static Task<AddonUpdates> checkUpdates(DownloadSource downloadProvider, String gameVersion, Collection<? extends ContentApplication.AddonEntry> addons) {
        List<LocalAddonFile<?>> files = addons.stream().map(ContentApplication.AddonEntry::implementation).toList();
        return new AddonCheckUpdatesTask(DownloadApplication.requireProvider(downloadProvider), gameVersion, files);
    }

    /// Creates the task that installs the selected add-on updates.
    public static AddonUpdateTask createUpdateTask(DownloadSource downloadProvider, Path addonDirectory, List<AddonUpdate> updates) {
        return new AddonUpdateTask(DownloadApplication.requireProvider(downloadProvider), addonDirectory, updates);
    }

    /// Creates a task that installs add-on updates and reports failures as a value.
    public static Task<AddonUpdateResult> updateAddons(DownloadSource downloadProvider, Path addonDirectory, List<AddonUpdate> updates) {
        AddonUpdateTask task = new AddonUpdateTask(DownloadApplication.requireProvider(downloadProvider), addonDirectory, updates);
        return task.thenSupplyAsync(Schedulers.io(), () -> new AddonUpdateResult(List.copyOf(task.getFailedAddons())));
    }

    /// Result of an add-on update command.
    ///
    /// @param failedAddons add-ons whose files could not be updated
    public record AddonUpdateResult(@Unmodifiable List<LocalAddonFile<?>> failedAddons) {
        /// Creates an immutable result.
        public AddonUpdateResult {
            failedAddons = List.copyOf(failedAddons);
        }

        /// Returns the display file names of failed add-ons.
        public @Unmodifiable List<String> failedAddonFileNames() {
            return failedAddons.stream().map(LocalAddonFile::getFileName).toList();
        }
    }

    /// Creates a task that loads and converts an add-on version changelog for display.
    public static Task<String> loadChangelog(DownloadSource downloadProvider, RemoteAddon.Version version) {
        return Task.supplyAsync(Schedulers.io(), () -> {
            String raw = repository(version.source() == RemoteAddon.Source.CURSEFORGE ? SOURCE_CURSEFORGE : SOURCE_MODRINTH)
                    .getAddonChangelog(
                            DownloadApplication.requireProvider(downloadProvider),
                            version.projectId(),
                            version.versionId());
            if ("238222".equals(version.projectId())) {
                return raw;
            }
            return StringUtils.convertToHtml(raw);
        });
    }

    /// Creates a task that resolves an add-on version's public page URL.
    public static Task<String> loadVersionPageUrl(RemoteAddon.Version version) {
        return Task.supplyAsync(Schedulers.io(), () ->
                repository(version.source() == RemoteAddon.Source.CURSEFORGE ? SOURCE_CURSEFORGE : SOURCE_MODRINTH)
                        .getVersionPageUrl(version));
    }

    /// Returns the public base URL for the add-on's source.
    public static String getBaseUrl(RemoteAddon.Source source) {
        return getSource(source).getBaseUrl();
    }

    /// Creates a task that fetches a remote add-on by id from the given source.
    public static Task<RemoteAddon> loadAddonById(RemoteAddon.Source source, DownloadSource downloadProvider, String id) {
        return Task.supplyAsync(Schedulers.io(), () -> repository(
                source == RemoteAddon.Source.CURSEFORGE ? SOURCE_CURSEFORGE : SOURCE_MODRINTH)
                .getAddonById(DownloadApplication.requireProvider(downloadProvider), id));
    }

    /// Resolves an add-on dependency through the application boundary.
    public static RemoteAddon loadDependency(RemoteAddon.Dependency dependency, DownloadSource provider) throws IOException {
        return dependency.load(DownloadApplication.requireProvider(provider));
    }

    /// Application contract for querying and loading remote add-on content from one source.
    ///
    /// Presentation code uses this handle instead of accessing a repository implementation.
    public static final class AddonSource {
        /// Supplies the current backing repository, allowing source switching.
        private final Supplier<RemoteAddonRepository> repositorySupplier;

        /// Selectable localized repository when this handle follows a mutable selection, otherwise `null`.
        private final @Nullable SelectableLocalizedRepository selectable;

        /// Creates a source handle.
        private AddonSource(Supplier<RemoteAddonRepository> repositorySupplier,
                            @Nullable SelectableLocalizedRepository selectable) {
            this.repositorySupplier = repositorySupplier;
            this.selectable = selectable;
        }

        /// Returns the stable source identifier.
        public String getId() {
            return repositorySupplier.get().getSourceId();
        }

        /// Returns whether this source denotes Modrinth.
        public boolean isModrinth() {
            return SOURCE_MODRINTH.equals(getId());
        }

        /// Returns the public base URL for this source.
        public String getBaseUrl() {
            return repositorySupplier.get().getBaseUrl();
        }

        /// Searches add-ons and materializes the result stream off the caller thread.
        public SearchResult search(DownloadSource provider,
                                   RemoteAddon.Type type,
                                   String gameVersion,
                                   @Nullable Category category,
                                   int pageOffset,
                                   int pageSize,
                                   String searchFilter,
                                   SortType sort) throws IOException {
            RemoteAddonRepository.SearchResult result = repositorySupplier.get().search(
                    DownloadApplication.requireProvider(provider), type, gameVersion, category != null ? category.raw : null,
                    pageOffset, pageSize, searchFilter, sort.toRepositorySortType(),
                    RemoteAddonRepository.SortOrder.DESC);
            try (Stream<RemoteAddon> stream = result.results()) {
                return new SearchResult(stream.toList(), result.totalPages());
            }
        }

        /// Loads the category tree for an add-on type.
        public List<Category> getCategories(RemoteAddon.Type type) throws IOException {
            try (Stream<RemoteAddonRepository.Category> stream = repositorySupplier.get().getCategories(type)) {
                List<Category> result = new ArrayList<>();
                stream.forEach(category -> result.add(new Category(category)));
                return List.copyOf(result);
            }
        }

        /// Finds the remote version matching a local add-on file.
        public Optional<RemoteAddon.Version> getRemoteVersionByLocalFile(Path file) throws IOException {
            return repositorySupplier.get().getRemoteVersionByLocalFile(file);
        }

        /// Loads a remote add-on by its project id.
        public RemoteAddon getAddonById(DownloadSource provider, String id) throws IOException {
            return repositorySupplier.get().getAddonById(DownloadApplication.requireProvider(provider), id);
        }

        /// Loads all versions for a remote add-on.
        public List<RemoteAddon.Version> loadVersions(RemoteAddon addon, DownloadSource provider) throws IOException {
            try (Stream<RemoteAddon.Version> stream = addon.data().loadVersions(repositorySupplier.get(), DownloadApplication.requireProvider(provider))) {
                return stream.toList();
            }
        }
    }

    /// Application-level add-on category node with a resolved display fallback.
    public static final class Category {
        /// Raw repository category retained for repository queries.
        private final RemoteAddonRepository.Category raw;

        /// Nested categories.
        private final List<Category> subcategories;

        /// Creates a category node.
        private Category(RemoteAddonRepository.Category raw) {
            this.raw = raw;
            this.subcategories = raw.subcategories().stream().map(Category::new).toList();
        }

        /// Returns the stable category id.
        public String id() {
            return raw.id();
        }

        /// Returns the source-specific fallback display name.
        public String displayName() {
            return getCategoryName(raw);
        }

        /// Returns immutable nested categories.
        public @Unmodifiable List<Category> subcategories() {
            return subcategories;
        }
    }

    /// Sort fields supported by remote add-on search.
    public enum SortType {
        /// Sort by search relevancy.
        RELEVANCY,
        /// Sort by popularity.
        POPULARITY,
        /// Sort by creation date.
        DATE_CREATED,
        /// Sort by last update date.
        LAST_UPDATED,
        /// Sort by total downloads.
        TOTAL_DOWNLOADS;

        /// Converts to the repository sort enum.
        private RemoteAddonRepository.SortType toRepositorySortType() {
            return RemoteAddonRepository.SortType.valueOf(name());
        }
    }

    /// Materialized add-on search results.
    ///
    /// @param results matched add-ons
    /// @param totalPages total available pages
    public record SearchResult(@Unmodifiable List<RemoteAddon> results, int totalPages) {
        /// Creates an immutable search result.
        public SearchResult {
            results = List.copyOf(results);
        }
    }

    /// Localized repository that delegates to the source selected by the supplied supplier.
    private static final class SelectableLocalizedRepository extends LocalizedRemoteAddonRepository {
        /// Mutable source selector owned by the presentation selection.
        private final Supplier<String> sourceId;

        /// Explicit source override selected by the presentation.
        private @Nullable String sourceIdOverride;

        /// Creates a selectable localized repository.
        private SelectableLocalizedRepository(Supplier<String> sourceId) {
            this.sourceId = sourceId;
        }

        /// Updates the selected source identifier.
        private void setSourceId(String sourceId) {
            this.sourceIdOverride = sourceId;
        }

        /// Returns the currently selected backing repository.
        @Override
        protected RemoteAddonRepository getBackedRemoteModRepository() {
            String id = sourceIdOverride != null ? sourceIdOverride : sourceId.get();
            return AddonApplication.repository(id);
        }
    }
}
