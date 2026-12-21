// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.*;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.auth.AccountID;
import org.jackhuang.hmcl.game.GameInstanceID;
import org.jackhuang.hmcl.theme.BackgroundLoadPolicy;
import org.jackhuang.hmcl.theme.NetworkBackgroundImageCachePolicy;
import org.jackhuang.hmcl.theme.ThemeReference;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.gson.*;
import org.jackhuang.hmcl.util.i18n.SupportedLocale;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.WritableState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.*;

/// Stores the current workspace's main launcher settings.
///
/// This file keeps launcher-level choices such as UI preferences, network settings, selected game directory,
/// selected instances, and account selection. Larger domain-specific stores, such as game directories,
/// game settings presets, accounts, launcher state, and authlib-injector servers, are persisted in detached
/// JSON files managed by [SettingsManager].
@JsonAdapter(value = LauncherSettings.Adapter.class)
@NotNullByDefault
public final class LauncherSettings extends JsonSetting implements JsonSchemaSetting {

    /// The JSON schema supported by this launcher settings class.
    public static final JsonSchema CURRENT_SCHEMA = new JsonSchema("launcher-settings", new JsonSchema.Version(1, 0, 0));

    /// The JSON property name for the default game setting preset ID.
    static final String PROPERTY_DEFAULT_GAME_SETTINGS_PRESET = "defaultGameSettingsPreset";

    /// The JSON property name for the selected game directory ID.
    static final String PROPERTY_SELECTED_GAME_DIRECTORY = "selectedGameDirectory";

    /// The JSON property name for selected instance IDs keyed by game directory ID.
    static final String PROPERTY_SELECTED_INSTANCE = "selectedInstance";

    /// Default launcher theme used when no stored theme reference is available.
    public static final ThemeReference DEFAULT_THEME_REFERENCE = new ThemeReference("hmcl.default", null);

    /// Theme appearance override key for theme brightness mode.
    public static final String THEME_APPEARANCE_BRIGHTNESS_MODE = "themeBrightnessMode";

    /// Theme appearance override key for theme color seed.
    public static final String THEME_APPEARANCE_COLOR = "themeColor";

    /// Theme appearance override key for theme color style.
    public static final String THEME_APPEARANCE_COLOR_STYLE = "themeColorStyle";

    /// Theme appearance override key for title-bar transparency.
    public static final String THEME_APPEARANCE_TITLE_BAR_TRANSPARENT = "titleBarTransparent";

    /// Theme appearance override key for window transparency.
    public static final String THEME_APPEARANCE_WINDOW_TRANSPARENT = "windowTransparent";

    /// Theme appearance override key for the primary background source.
    public static final String THEME_APPEARANCE_BACKGROUND = "background";

    /// Theme appearance override key for background opacity.
    public static final String THEME_APPEARANCE_BACKGROUND_OPACITY = "backgroundOpacity";

    /// Framework-independent codec retaining the established launcher settings JSON representation.
    public static final Gson SETTINGS_GSON = new GsonBuilder()
            .registerTypeAdapter(java.nio.file.Path.class, PathTypeAdapter.INSTANCE)
            .registerTypeAdapter(UUID.class, UUIDTypeAdapter.INSTANCE)
            .setPrettyPrinting()
            .setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE)
            .create();

    /// Deserializes launcher settings from JSON.
    ///
    /// @param json the JSON object to read
    /// @return the deserialized launcher settings
    /// @throws JsonParseException if the JSON cannot be deserialized as launcher settings
    public static @Nullable LauncherSettings fromJson(JsonObject json) throws JsonParseException {
        return SETTINGS_GSON.fromJson(json, LauncherSettings.class);
    }

    /// Creates empty launcher settings using current defaults.
    public LauncherSettings() {
        tracker.markDirty(schema);
        registerStates();
    }

    /// Serializes these launcher settings to formatted JSON.
    public String toJson() {
        return SETTINGS_GSON.toJson(this);
    }

    // Properties

    /// The schema used by this launcher settings file.
    @SerializedName(JsonSchema.PROPERTY_SCHEMA)
    private final MutableState<JsonSchema> schema = new MutableState<>(CURRENT_SCHEMA);

    /// Returns the schema state and mutation contract.
    public WritableState<JsonSchema> schemaProperty() {
        return schema;
    }

    /// Returns the schema used by this launcher settings file.
    @Override
    public JsonSchema getSchema() {
        return schema.get();
    }

    /// Sets the schema used by this launcher settings file.
    @Override
    public void setSchema(JsonSchema schema) {
        this.schema.set(Objects.requireNonNull(schema));
    }

    /// Whether this launcher settings object may be saved back to `config/launcher-settings.json`.
    private transient boolean savable = true;

    /// Whether the next successful save should back up the current `config/launcher-settings.json` first.
    private transient boolean backupOnNextSave = false;

    /// Returns whether this launcher settings object may be saved back to `config/launcher-settings.json`.
    @Override
    public boolean isSavable() {
        return savable;
    }

    /// Sets whether this launcher settings object may be saved back to `config/launcher-settings.json`.
    @Override
    public void setSavable(boolean savable) {
        this.savable = savable;
    }

    /// Returns whether the next successful save should back up the current `config/launcher-settings.json` first.
    @Override
    public boolean isBackupOnNextSave() {
        return backupOnNextSave;
    }

    /// Sets whether the next successful save should back up the current `config/launcher-settings.json` first.
    @Override
    public void setBackupOnNextSave(boolean backupOnNextSave) {
        this.backupOnNextSave = backupOnNextSave;
    }

    /// The launcher UI language.
    @SerializedName("language")
    private final MutableState<@Nullable SupportedLocale> language = new MutableState<>(SupportedLocale.DEFAULT);

    /// Returns the launcher UI language state and mutation contract.
    public WritableState<@Nullable SupportedLocale> languageProperty() {
        return language;
    }

    /// Whether preview builds are accepted by update checks.
    @SerializedName("acceptPreviewUpdate")
    private final MutableState<Boolean> acceptPreviewUpdate = new MutableState<>(false);

    /// Returns the preview update opt-in state and mutation contract.
    public WritableState<Boolean> acceptPreviewUpdateProperty() {
        return acceptPreviewUpdate;
    }

    /// Whether automatic update dialogs are disabled.
    @SerializedName("disableAutoShowUpdateDialog")
    private final MutableState<Boolean> disableAutoShowUpdateDialog = new MutableState<>(false);

    /// Returns the automatic update dialog disable state and mutation contract.
    public WritableState<Boolean> disableAutoShowUpdateDialogProperty() {
        return disableAutoShowUpdateDialog;
    }

    /// Whether April Fools features are disabled.
    @SerializedName("disableAprilFools")
    private final MutableState<Boolean> disableAprilFools = new MutableState<>(false);

    /// Returns the April Fools disable state and mutation contract.
    public WritableState<Boolean> disableAprilFoolsProperty() {
        return disableAprilFools;
    }

    /// The common Minecraft directory selection mode.
    @SerializedName("commonDirectoryType")
    private final RawPreservingState<@Nullable EnumCommonDirectory> commonDirectoryType = new RawPreservingState<>(EnumCommonDirectory.DEFAULT);

    /// Returns the common Minecraft directory selection mode state and mutation contract.
    public WritableState<@Nullable EnumCommonDirectory> commonDirectoryTypeProperty() {
        return commonDirectoryType;
    }

    /// The custom common Minecraft directory path.
    @SerializedName("commonDirectory")
    private final MutableState<@Nullable String> commonDirectory = new MutableState<>(null);

    /// Returns the custom common Minecraft directory state and mutation contract.
    public WritableState<@Nullable String> commonDirectoryProperty() {
        return commonDirectory;
    }

    /// Returns the default common Minecraft directory path.
    public static String getDefaultCommonDirectory() {
        return Metadata.MINECRAFT_DIRECTORY.toString();
    }

    /// Resolves the effective common Minecraft directory from the current directory settings.
    ///
    /// @return the effective directory path, or `null` when the configured mode is not recognized
    public String getResolvedCommonDirectory() {
        @Nullable EnumCommonDirectory type = commonDirectoryType.get();
        @Nullable String customPath = commonDirectory.get();

        return type == EnumCommonDirectory.CUSTOM && StringUtils.isNotBlank(customPath)
                ? customPath
                : getDefaultCommonDirectory();
    }

    /// The maximum number of log lines kept in log views.
    @SerializedName("logLines")
    private final MutableState<@Nullable Integer> logLines = new MutableState<>(null);

    /// Returns the log line limit state and mutation contract.
    public WritableState<@Nullable Integer> logLinesProperty() {
        return logLines;
    }

    // UI

    // Theme selection

    /// The installed theme selected by the launcher, or `null` when older settings do not contain a theme reference.
    @SerializedName("selectedTheme")
    private final MutableState<@Nullable ThemeReference> selectedTheme = new MutableState<>(DEFAULT_THEME_REFERENCE);

    /// Returns the selected installed theme state and mutation contract.
    public WritableState<@Nullable ThemeReference> selectedThemeProperty() {
        return selectedTheme;
    }

    /// Returns the selected installed theme, falling back to the built-in default theme.
    public ThemeReference getSelectedThemeOrDefault() {
        return Objects.requireNonNullElse(selectedTheme.get(), DEFAULT_THEME_REFERENCE);
    }

    // Interface style

    /// The launcher interface design style applied on top of the selected theme.
    @SerializedName("uiStyle")
    private final RawPreservingState<@Nullable UiStyle> uiStyle = new RawPreservingState<>(UiStyle.DEFAULT);

    /// Returns the launcher interface design style state and mutation contract.
    public WritableState<@Nullable UiStyle> uiStyleProperty() {
        return uiStyle;
    }

    /// Returns the launcher interface design style, falling back to [#UiStyle.DEFAULT].
    public UiStyle getUiStyleOrDefault() {
        return Objects.requireNonNullElse(uiStyle.get(), UiStyle.DEFAULT);
    }

    // Theme appearance overrides

    /// Theme appearance setting keys overridden by the launcher.
    @SerializedName("themeAppearanceOverrides")
    private final MutableState<@Unmodifiable Set<String>> themeAppearanceOverrides = new MutableState<>(Set.of());

    /// Returns the theme appearance setting keys overridden by the launcher.
    public @Unmodifiable Set<String> getThemeAppearanceOverrides() {
        return themeAppearanceOverrides.get();
    }

    /// Observes immutable membership snapshots independently from presentation collections.
    public State<@Unmodifiable Set<String>> themeAppearanceOverridesState() {
        return themeAppearanceOverrides.view();
    }

    /// Replaces the owned override snapshot while preserving insertion order.
    public void setThemeAppearanceOverrides(Collection<String> overrides) {
        themeAppearanceOverrides.set(Collections.unmodifiableSet(new LinkedHashSet<>(overrides)));
    }

    /// Adds or removes one appearance override atomically.
    public void setThemeAppearanceOverridden(String key, boolean overridden) {
        themeAppearanceOverrides.update(previous -> {
            Set<String> updated = new LinkedHashSet<>(previous);
            if (overridden)
                updated.add(key);
            else
                updated.remove(key);
            return Collections.unmodifiableSet(updated);
        });
    }

    // Theme appearance values

    /// The configured theme brightness mode identifier.
    @SerializedName("themeBrightnessMode")
    private final MutableState<@Nullable String> themeBrightnessMode = new MutableState<>("auto");

    /// Returns the theme brightness mode state and mutation contract.
    public WritableState<@Nullable String> themeBrightnessModeProperty() {
        return themeBrightnessMode;
    }

    /// Serialized color name or CSS color text preserved while dynamic color extraction is used.
    @SerializedName("customThemeColor")
    private final RawPreservingState<@Nullable String> customThemeColor = new RawPreservingState<>("blue");

    /// Returns the custom launcher theme color state and mutation contract.
    public WritableState<@Nullable String> customThemeColorProperty() {
        return customThemeColor;
    }

    /// The source used to choose the launcher Monet theme color seed.
    @SerializedName("themeColorType")
    private final RawPreservingState<@Nullable ThemeColorType> themeColorType = new RawPreservingState<>(ThemeColorType.DEFAULT);

    /// Returns the launcher theme color source type state and mutation contract.
    public WritableState<@Nullable ThemeColorType> themeColorTypeProperty() {
        return themeColorType;
    }

    /// Serialized color-style identifier interpreted by the presentation adapter.
    @SerializedName("themeColorStyle")
    private final RawPreservingState<@Nullable String> themeColorStyle = new RawPreservingState<>("FIDELITY");

    /// Returns the launcher theme color style state and mutation contract.
    public WritableState<@Nullable String> themeColorStyleProperty() {
        return themeColorStyle;
    }

    /// Whether the launcher title bar is transparent.
    @SerializedName("titleBarTransparent")
    private final MutableState<Boolean> titleBarTransparent = new MutableState<>(false);

    /// Returns the transparent title-bar state and mutation contract.
    public WritableState<Boolean> titleBarTransparentProperty() {
        return titleBarTransparent;
    }

    /// Whether translucent launcher backgrounds reveal content behind the window.
    @SerializedName("windowTransparent")
    private final MutableState<Boolean> windowTransparent = new MutableState<>(false);

    /// Returns the window transparency state and mutation contract.
    public WritableState<Boolean> windowTransparentProperty() {
        return windowTransparent;
    }

    // Background source

    /// The launcher background source type.
    @SerializedName("backgroundType")
    private final RawPreservingState<@Nullable BackgroundType> backgroundType = new RawPreservingState<>(BackgroundType.DEFAULT);

    /// Returns the launcher background source type state and mutation contract.
    public WritableState<@Nullable BackgroundType> backgroundTypeProperty() {
        return backgroundType;
    }

    /// The selected built-in launcher wallpaper ID.
    @SerializedName("builtinBackgroundId")
    private final MutableState<@Nullable String> builtinBackgroundId = new MutableState<>("2021-08-26");

    /// Returns the selected built-in launcher wallpaper ID state and mutation contract.
    public WritableState<@Nullable String> builtinBackgroundIdProperty() {
        return builtinBackgroundId;
    }

    /// The local custom launcher background image path.
    @SerializedName("customBackgroundImagePath")
    private final MutableState<@Nullable String> customBackgroundImagePath = new MutableState<>(null);

    /// Returns the local custom launcher background image path state and mutation contract.
    public WritableState<@Nullable String> customBackgroundImagePathProperty() {
        return customBackgroundImagePath;
    }

    /// The remote network launcher background image URL.
    @SerializedName("networkBackgroundImageUrl")
    private final MutableState<@Nullable String> networkBackgroundImageUrl = new MutableState<>(null);

    /// Returns the remote network launcher background image URL state and mutation contract.
    public WritableState<@Nullable String> networkBackgroundImageUrlProperty() {
        return networkBackgroundImageUrl;
    }

    /// Serialized CSS background paint interpreted by the presentation adapter.
    @SerializedName("customBackgroundPaint")
    private final RawPreservingState<@Nullable String> customBackgroundPaint = new RawPreservingState<>(null);

    /// Returns the custom launcher background paint state and mutation contract.
    public WritableState<@Nullable String> customBackgroundPaintProperty() {
        return customBackgroundPaint;
    }

    // Background appearance

    /// The launcher background opacity value.
    @SerializedName("backgroundOpacity")
    private final MutableState<Double> backgroundOpacity = new MutableState<>(1.0);

    /// Returns the custom launcher background opacity value state and mutation contract.
    public WritableState<Double> backgroundOpacityProperty() {
        return backgroundOpacity;
    }

    // Background loading

    /// The URL image cache policy for network launcher backgrounds.
    @SerializedName("networkBackgroundImageCachePolicy")
    private final RawPreservingState<@Nullable NetworkBackgroundImageCachePolicy> networkBackgroundImageCachePolicy = new RawPreservingState<>(NetworkBackgroundImageCachePolicy.ENABLED);

    /// Returns the URL image cache policy for network launcher backgrounds.
    public WritableState<@Nullable NetworkBackgroundImageCachePolicy> networkBackgroundImageCachePolicyProperty() {
        return networkBackgroundImageCachePolicy;
    }

    /// The fallback source used when the selected launcher background cannot be loaded.
    @SerializedName("backgroundFallbackType")
    private final RawPreservingState<@Nullable BackgroundType> backgroundFallbackType = new RawPreservingState<>(BackgroundType.BUILTIN);

    /// Returns the launcher background fallback source type state and mutation contract.
    public WritableState<@Nullable BackgroundType> backgroundFallbackTypeProperty() {
        return backgroundFallbackType;
    }

    /// Serialized CSS fallback paint used when the selected background cannot be loaded.
    @SerializedName("backgroundFallbackPaint")
    private final RawPreservingState<@Nullable String> backgroundFallbackPaint = new RawPreservingState<>("#ffffff");

    /// Returns the launcher background fallback paint state and mutation contract.
    public WritableState<@Nullable String> backgroundFallbackPaintProperty() {
        return backgroundFallbackPaint;
    }

    /// How the launcher displays its window while the selected background is loading.
    @SerializedName("backgroundLoadPolicy")
    private final RawPreservingState<@Nullable BackgroundLoadPolicy> backgroundLoadPolicy = new RawPreservingState<>(BackgroundLoadPolicy.WAIT_FOR_BACKGROUND);

    /// Returns the launcher background loading policy state and mutation contract.
    public WritableState<@Nullable BackgroundLoadPolicy> backgroundLoadPolicyProperty() {
        return backgroundLoadPolicy;
    }

    // Fonts

    /// The font family used by launcher log views.
    @SerializedName("logFontFamily")
    private final MutableState<@Nullable String> logFontFamily = new MutableState<>(null);

    /// Returns the launcher log font family state and mutation contract.
    public WritableState<@Nullable String> logFontFamilyProperty() {
        return logFontFamily;
    }

    /// The launcher log font size.
    @SerializedName("logFontSize")
    private final MutableState<Double> logFontSize = new MutableState<>(12.0);

    /// Returns the launcher log font size state and mutation contract.
    public WritableState<Double> logFontSizeProperty() {
        return logFontSize;
    }

    /// The font family used by launcher chrome.
    @SerializedName("launcherFontFamily")
    private final MutableState<@Nullable String> launcherFontFamily = new MutableState<>(null);

    /// Returns the launcher chrome font family state and mutation contract.
    public WritableState<@Nullable String> launcherFontFamilyProperty() {
        return launcherFontFamily;
    }

    // General UI

    /// Whether UI animations are disabled.
    @SerializedName("animationDisabled")
    private final MutableState<@Nullable Boolean> animationDisabled = new MutableState<>(null);

    /// Returns the UI animation disable state and mutation contract.
    public WritableState<@Nullable Boolean> animationDisabledProperty() {
        return animationDisabled;
    }

    // Networks

    /// Whether HMCL automatically selects the number of download threads.
    @SerializedName("autoDownloadThreads")
    private final MutableState<Boolean> autoDownloadThreads = new MutableState<>(true);

    /// Returns the automatic download thread count state and mutation contract.
    public WritableState<Boolean> autoDownloadThreadsProperty() {
        return autoDownloadThreads;
    }

    /// The configured number of download threads.
    @SerializedName("downloadThreads")
    private final MutableState<Integer> downloadThreads = new MutableState<>(64);

    /// Returns the download thread count state and mutation contract.
    public WritableState<Integer> downloadThreadsProperty() {
        return downloadThreads;
    }

    /// The selected game version list download source.
    @SerializedName("versionListSource")
    private final RawPreservingState<@Nullable DownloadSource> versionListSource = new RawPreservingState<>(DownloadSource.DEFAULT);

    /// Returns the selected game version list download source state and mutation contract.
    public WritableState<@Nullable DownloadSource> versionListSourceProperty() {
        return versionListSource;
    }

    /// The selected file download source.
    @SerializedName("fileDownloadSource")
    private final RawPreservingState<@Nullable DownloadSource> fileDownloadSource = new RawPreservingState<>(DownloadSource.DEFAULT);

    /// Returns the selected file download source state and mutation contract.
    public WritableState<@Nullable DownloadSource> fileDownloadSourceProperty() {
        return fileDownloadSource;
    }

    /// The selected default add-on source ID.
    @SerializedName("defaultAddonSource")
    private final MutableState<@Nullable String> defaultAddonSource = new MutableState<>("modrinth");

    /// Returns the selected default add-on source ID state and mutation contract.
    public WritableState<@Nullable String> defaultAddonSourceProperty() {
        return defaultAddonSource;
    }

    /// Whether proxy authentication is enabled.
    @SerializedName("hasProxyAuth")
    private final MutableState<Boolean> hasProxyAuth = new MutableState<>(false);

    /// Returns the proxy authentication enable state and mutation contract.
    public WritableState<Boolean> hasProxyAuthProperty() {
        return hasProxyAuth;
    }

    /// The configured network proxy selection mode.
    @SerializedName("proxyType")
    private final MutableState<@Nullable ProxyType> proxyType = new MutableState<>(ProxyType.SYSTEM);

    /// Returns the network proxy selection mode state and mutation contract.
    public WritableState<@Nullable ProxyType> proxyTypeProperty() {
        return proxyType;
    }

    /// The configured network proxy host.
    @SerializedName("proxyHost")
    private final MutableState<@Nullable String> proxyHost = new MutableState<>(null);

    /// Returns the network proxy host state and mutation contract.
    public WritableState<@Nullable String> proxyHostProperty() {
        return proxyHost;
    }

    /// The configured network proxy port.
    @SerializedName("proxyPort")
    private final MutableState<Integer> proxyPort = new MutableState<>(0);

    /// Returns the network proxy port state and mutation contract.
    public WritableState<Integer> proxyPortProperty() {
        return proxyPort;
    }

    /// The configured proxy authentication username.
    @SerializedName("proxyUser")
    private final MutableState<@Nullable String> proxyUser = new MutableState<>(null);

    /// Returns the proxy authentication username state and mutation contract.
    public WritableState<@Nullable String> proxyUserProperty() {
        return proxyUser;
    }

    /// The configured proxy authentication password.
    @SerializedName("proxyPassword")
    private final MutableState<@Nullable String> proxyPassword = new MutableState<>(null);

    /// Returns the proxy authentication password state and mutation contract.
    public WritableState<@Nullable String> proxyPasswordProperty() {
        return proxyPassword;
    }

    /// The selected game directory ID.
    ///
    /// This field is owned by [GameDirectoryManager]. Code outside [GameDirectoryManager] should not modify it directly.
    @SerializedName(PROPERTY_SELECTED_GAME_DIRECTORY)
    private final MutableState<@Nullable GameDirectoryID> selectedGameDirectory = new MutableState<>(null);

    /// Returns the selected game directory ID state and mutation contract.
    ///
    /// This property is exposed for persistence and [GameDirectoryManager] integration. Code outside [GameDirectoryManager]
    /// should use `GameDirectoryManager.setSelectedGameDirectory` instead of modifying this property directly.
    public WritableState<@Nullable GameDirectoryID> selectedGameDirectoryProperty() {
        return selectedGameDirectory;
    }

    /// The default game setting preset ID.
    @SerializedName(PROPERTY_DEFAULT_GAME_SETTINGS_PRESET)
    private final MutableState<@Nullable GameSettingsPresetID> defaultGameSettingsPreset = new MutableState<>(null);

    /// Returns the default game setting preset ID state and mutation contract.
    public WritableState<@Nullable GameSettingsPresetID> defaultGameSettingsPresetProperty() {
        return defaultGameSettingsPreset;
    }

    /// Immutable selected-instance IDs keyed by game directory, replaced atomically on each edit.
    @SerializedName(PROPERTY_SELECTED_INSTANCE)
    private final MutableState<@Unmodifiable Map<GameDirectoryID, GameInstanceID>> selectedInstance =
            new MutableState<>(Map.of());

    /// Returns read-only state for persisted per-directory selection IDs.
    public State<@Unmodifiable Map<GameDirectoryID, GameInstanceID>> selectedInstanceState() {
        return selectedInstance.view();
    }

    /// Returns the immutable snapshot of persisted selected-instance IDs.
    public @Unmodifiable Map<GameDirectoryID, GameInstanceID> getSelectedInstance() {
        return selectedInstance.get();
    }

    /// Returns the selected instance ID for a game directory, or `null` if no selection is stored.
    public @Nullable GameInstanceID getSelectedInstance(@Nullable GameDirectoryID gameDirectoryId) {
        return gameDirectoryId != null ? selectedInstance.get().get(gameDirectoryId) : null;
    }

    /// Persists a selection atomically; `null` removes the directory's stored selection.
    public void setSelectedInstance(@Nullable GameDirectoryID gameDirectoryId, @Nullable GameInstanceID selectedInstance) {
        if (gameDirectoryId == null)
            return;
        this.selectedInstance.update(current -> {
            Map<GameDirectoryID, GameInstanceID> updated = new HashMap<>(current);
            if (selectedInstance != null)
                updated.put(gameDirectoryId, selectedInstance);
            else
                updated.remove(gameDirectoryId);
            return Map.copyOf(updated);
        });
    }

    // Accounts

    /// The preferred login type to use when the user wants to add an account.
    @SerializedName("preferredLoginType")
    private final MutableState<@Nullable String> preferredLoginType = new MutableState<>(null);

    /// Returns the preferred login type state and mutation contract.
    public WritableState<@Nullable String> preferredLoginTypeProperty() {
        return preferredLoginType;
    }

    /// The selected account reference.
    @SerializedName("selectedAccount")
    private final MutableState<@Nullable AccountID> selectedAccount = new MutableState<>(null);

    /// Returns the selected account reference state and mutation contract.
    public WritableState<@Nullable AccountID> selectedAccountProperty() {
        return selectedAccount;
    }

    /// JSON adapter for [LauncherSettings].
    public static final class Adapter extends JsonSetting.Adapter<LauncherSettings> {
        /// Creates empty launcher settings for deserialization.
        @Override
        protected LauncherSettings createInstance() {
            return new LauncherSettings();
        }
    }
}
