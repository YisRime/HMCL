// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorServer;
import org.jackhuang.hmcl.setting.AuthlibInjectorServerList;
import org.jackhuang.hmcl.setting.GameSettings;
import org.jackhuang.hmcl.setting.GameSettingsPresetID;
import org.jackhuang.hmcl.setting.GameSettingsPresets;
import org.jackhuang.hmcl.setting.LauncherSettings;
import org.jackhuang.hmcl.setting.LauncherState;
import org.jackhuang.hmcl.setting.SettingsManager;
import org.jackhuang.hmcl.setting.UserSettings;
import org.jackhuang.hmcl.setting.UserState;
import org.jackhuang.hmcl.setting.property.SettingProperty;
import org.jackhuang.hmcl.theme.ThemeColor;
import org.jackhuang.hmcl.theme.ThemePackManager;
import org.jackhuang.hmcl.theme.ThemeResolveContext;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.platform.SystemInfo;
import org.jackhuang.hmcl.util.platform.hardware.PhysicalMemoryStatus;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jackhuang.hmcl.util.i18n.LocalizedText;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// Application entry point for launcher settings, state and preference commands.
///
/// Presentation code reads settings and state through this service rather than
/// directly depending on the settings persistence implementation.
@NotNullByDefault
public final class SettingsApplication {
    /// Prevents instantiation.
    private SettingsApplication() {
    }

    /// Returns launcher appearance and behavior settings.
    public static LauncherSettings settings() {
        return SettingsManager.settings();
    }

    /// Returns shared user preferences.
    public static UserSettings userSettings() {
        return SettingsManager.userSettings();
    }

    /// Returns transient user state.
    public static UserState userState() {
        return SettingsManager.userState();
    }

    /// Returns transient launcher state.
    public static LauncherState state() {
        return SettingsManager.state();
    }

    /// Returns authlib-injector server list state.
    public static AuthlibInjectorServerList authlibInjectorServers() {
        return SettingsManager.authlibInjectorServers();
    }

    /// Returns game settings presets.
    public static GameSettingsPresets gameSettingsPresets() {
        return SettingsManager.gameSettingsPresets();
    }

    /// Returns authlib-injector servers.
    public static @Unmodifiable List<AuthlibInjectorServer> getAuthlibInjectorServers() {
        return SettingsManager.getAuthlibInjectorServers();
    }

    /// Adds an authlib-injector server.
    public static void addAuthlibInjectorServer(AuthlibInjectorServer server) {
        SettingsManager.addAuthlibInjectorServer(server);
    }

    /// Removes an authlib-injector server.
    public static void removeAuthlibInjectorServer(AuthlibInjectorServer server) {
        SettingsManager.removeAuthlibInjectorServer(server);
    }

    /// Returns all configured game settings presets.
    public static @Unmodifiable List<GameSettings.Preset> getGameSettings() {
        return SettingsManager.getGameSettings();
    }

    /// Returns the game settings preset with the given ID, or null when absent.
    public static GameSettings.@Nullable Preset getGameSettings(@Nullable GameSettingsPresetID id) {
        return SettingsManager.getGameSettings(id);
    }

    /// Returns the default game settings preset, creating it when absent.
    public static GameSettings.Preset getDefaultGameSettingsPresetOrCreate() {
        return SettingsManager.getDefaultGameSettingsPresetOrCreate();
    }

    /// Returns the display name of a game settings preset in the current locale.
    public static String getPresetDisplayName(GameSettings.Preset setting) {
        @Nullable String name = getPresetCustomName(setting);
        if (StringUtils.isNotBlank(name)) {
            return name;
        }

        @Nullable Integer autoNameNumber = setting.autoNameNumberProperty().getValue();
        if (autoNameNumber == null) {
            return setting.idProperty().getValue().toString();
        }
        return i18n("settings.type.global.preset.auto_name", autoNameNumber);
    }

    /// Returns the localized custom name of a preset, or null when it uses an automatic name.
    public static @Nullable String getPresetCustomName(GameSettings.Preset setting) {
        @Nullable LocalizedText name = setting.nameProperty().getValue();
        return name != null ? name.getText(I18n.getLocale().getCandidateLocales()) : null;
    }

    /// Returns whether another preset already uses the given display name.
    public static boolean isPresetNameExists(String name, @Nullable GameSettings.Preset excludeSetting) {
        return getGameSettings().stream()
                .filter(setting -> excludeSetting == null || setting != excludeSetting)
                .anyMatch(setting -> Objects.equals(name, getPresetDisplayName(setting)));
    }

    /// Returns whether at least one preset may be removed.
    public static boolean canRemovePreset() {
        return getGameSettings().size() > 1;
    }

    /// Creates a preset using either a custom name or the next automatic name.
    ///
    /// @throws IllegalArgumentException when the custom name duplicates another preset
    public static GameSettings.Preset createPreset(@Nullable String name) {
        String trimmedName = name != null ? name.trim() : "";
        if (StringUtils.isNotBlank(trimmedName) && isPresetNameExists(trimmedName, null)) {
            throw new IllegalArgumentException(i18n("settings.type.global.preset.duplicate_name"));
        }

        GameSettings.Preset setting = new GameSettings.Preset(gameSettingsPresets().newPresetId());
        if (StringUtils.isBlank(trimmedName)) {
            setting.autoNameNumberProperty().setValue(gameSettingsPresets().newPresetAutoNameNumber());
        } else {
            setting.nameProperty().setValue(LocalizedText.plain(trimmedName));
        }
        gameSettingsPresets().addPreset(setting);
        return setting;
    }

    /// Renames a preset and clears its automatic name number.
    ///
    /// @throws IllegalArgumentException when the name is blank or duplicates another preset
    public static void renamePreset(GameSettings.Preset setting, @Nullable String name) {
        if (StringUtils.isBlank(name)) {
            throw new IllegalArgumentException(i18n("input.not_empty"));
        }

        String trimmedName = name.trim();
        if (isPresetNameExists(trimmedName, setting)) {
            throw new IllegalArgumentException(i18n("settings.type.global.preset.duplicate_name"));
        }

        setting.nameProperty().setValue(LocalizedText.plain(trimmedName));
        setting.autoNameNumberProperty().setValue(null);
    }

    /// Removes a preset, repairs the default preset ID and returns the preset to select next.
    ///
    /// @return the neighboring preset to select, or null when removal is not allowed
    public static GameSettings.@Nullable Preset removePreset(GameSettings.Preset setting) {
        @Unmodifiable List<GameSettings.Preset> presets = getGameSettings();
        int index = presets.indexOf(setting);
        if (index < 0 || presets.size() <= 1) {
            return null;
        }

        GameSettings.Preset next = presets.get(index == 0 ? 1 : index - 1);
        GameSettingsPresetID removedId = setting.idProperty().getValue();
        var defaultPreset = settings().defaultGameSettingsPresetProperty();
        if (Objects.equals(defaultPreset.get(), removedId)) {
            defaultPreset.set(next.idProperty().getValue());
        }

        gameSettingsPresets().removePreset(setting);
        if (getGameSettings(defaultPreset.get()) == null) {
            defaultPreset.set(next.idProperty().getValue());
        }
        return next;
    }

    /// Returns whether the setting uses its direct value instead of an inherited value.
    public static boolean isOverridden(GameSettings setting, SettingProperty<?> property) {
        return !(setting instanceof GameSettings.Instance instance)
                || instance.getOverrideProperties().contains(property.getName());
    }

    /// Changes whether an instance setting overrides its inherited value.
    public static void setOverridden(GameSettings setting, SettingProperty<?> property, boolean overridden) {
        if (setting instanceof GameSettings.Instance instance) {
            instance.setOverridden(property.getName(), overridden);
        }
    }

    /// Returns a property's direct value, falling back to its default value when null.
    public static <T> T getDirectValue(SettingProperty<T> property) {
        T value = property.getValue();
        return value != null ? value : property.defaultValue();
    }

    /// Resolves the effective value of a setting against its parent preset.
    public static <T extends @org.jetbrains.annotations.UnknownNullability Object> T getEffectiveValue(
            GameSettings setting,
            Function<GameSettings, ? extends SettingProperty<T>> propertyGetter,
            Function<GameSettings.Instance, GameSettings.Preset> parentGetter) {
        SettingProperty<T> property = propertyGetter.apply(setting);
        if (isOverridden(setting, property)) {
            return getDirectValue(property);
        }
        if (setting instanceof GameSettings.Instance instance) {
            return getDirectValue(propertyGetter.apply(parentGetter.apply(instance)));
        }
        return getDirectValue(property);
    }

    /// Resolves the effective parent preset for an instance, including repository migration fallback.
    public static GameSettings.Preset getEffectiveParentGameSettings(GameSettings.Instance instance,
                                                                    @Nullable ManagedGameInstance gameInstance) {
        if (gameInstance != null) {
            return gameInstance.getRepository().getParentGameSettings(instance);
        }

        GameSettingsPresetID parent = instance.parentProperty().getValue();
        GameSettings.Preset parentSetting = gameSettingsPresets().getPreset(parent);
        return parentSetting != null ? parentSetting : getDefaultGameSettingsPresetOrCreate();
    }

    /// Resolves the setting together with its effective parent preset for value queries.
    public static GameSettings.Effective resolveEffectiveSetting(GameSettings setting,
                                                                 @Nullable ManagedGameInstance gameInstance) {
        if (setting instanceof GameSettings.Preset preset) {
            return GameSettings.resolve(preset, null);
        }
        if (setting instanceof GameSettings.Instance instance) {
            return GameSettings.resolve(getEffectiveParentGameSettings(instance, gameInstance), instance);
        }
        throw new AssertionError("Unknown game setting type: " + setting.getClass());
    }

    /// Returns whether the window size uses direct width or height values.
    public static boolean isWindowSizeOverridden(GameSettings setting) {
        return isOverridden(setting, setting.widthProperty())
                || isOverridden(setting, setting.heightProperty());
    }

    /// Updates whether the window size uses direct width and height values.
    public static void setWindowSizeOverridden(GameSettings setting, boolean overridden,
                                               @Nullable ManagedGameInstance gameInstance) {
        if (!(setting instanceof GameSettings.Instance)) {
            return;
        }

        if (overridden) {
            Function<GameSettings.Instance, GameSettings.Preset> parentGetter =
                    instance -> getEffectiveParentGameSettings(instance, gameInstance);
            if (!isOverridden(setting, setting.widthProperty())) {
                setting.widthProperty().setValue(getEffectiveValue(setting, GameSettings::widthProperty, parentGetter));
            }
            if (!isOverridden(setting, setting.heightProperty())) {
                setting.heightProperty().setValue(getEffectiveValue(setting, GameSettings::heightProperty, parentGetter));
            }
        }

        setOverridden(setting, setting.widthProperty(), overridden);
        setOverridden(setting, setting.heightProperty(), overridden);
    }

    /// Converts a normalized slider value into a maximum memory value in MiB.
    public static int sliderValueToMaxMemory(double value, int totalMemoryMiB) {
        return Math.max(0, (int) (clampMemorySlider(value) * totalMemoryMiB));
    }

    /// Converts a maximum memory value in MiB into a normalized slider value.
    public static double maxMemoryToSliderValue(@Nullable Integer maxMemory, int totalMemoryMiB) {
        if (maxMemory == null || totalMemoryMiB <= 0) {
            return 0;
        }
        return clampMemorySlider(maxMemory.doubleValue() / totalMemoryMiB);
    }

    /// Clamps a memory slider value into the supported range.
    public static double clampMemorySlider(double value) {
        return Math.max(0, Math.min(1, value));
    }

    /// Formats a maximum memory value for display, defaulting to zero when absent.
    public static String maxMemoryToText(@Nullable Integer maxMemory) {
        return Integer.toString(Math.max(0, maxMemory != null ? maxMemory : 0));
    }

    /// Parses a non-negative maximum memory value, returning null for invalid input.
    public static @Nullable Integer parseMemoryText(String text) {
        if (StringUtils.isBlank(text)) {
            return null;
        }
        try {
            return Math.max(0, Integer.parseInt(text));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /// Calculates the memory allocation in bytes for the effective memory settings.
    public static long getAllocatedMemory(@Nullable Boolean autoMemory, @Nullable Integer maxMemory,
                                          PhysicalMemoryStatus memoryStatus) {
        if (Boolean.TRUE.equals(autoMemory)) {
            return InstanceApplication.getAutoAllocatedMemory(memoryStatus, SystemInfo.SYSTEM_PLATFORM);
        }
        if (maxMemory != null && maxMemory > 0) {
            return maxMemory * 1024L * 1024L;
        }
        return GameSettings.SUGGESTED_MEMORY * 1024L * 1024L;
    }

    /// Returns whether the settings store was newly created.
    public static boolean isNewlyCreated() {
        return SettingsManager.isNewlyCreated();
    }

    /// Returns whether game settings files are read-only.
    public static boolean isGameSettingsReadOnly() {
        return SettingsManager.isGameSettingsReadOnly();
    }

    /// Returns whether local game directory files are read-only.
    public static boolean isLocalGameDirectoriesReadOnly() {
        return SettingsManager.isLocalGameDirectoriesReadOnly();
    }

    /// Returns whether user game directory files are read-only.
    public static boolean isUserGameDirectoriesReadOnly() {
        return SettingsManager.isUserGameDirectoriesReadOnly();
    }

    /// Returns whether user game account files are read-only.
    public static boolean isUserGameAccountsReadOnly() {
        return SettingsManager.isUserGameAccountsReadOnly();
    }

    /// Returns whether authlib-injector server files are read-only.
    public static boolean isAuthlibInjectorServersReadOnly() {
        return SettingsManager.isAuthlibInjectorServersReadOnly();
    }

    /// Returns whether user settings files are read-only.
    public static boolean isUserSettingsReadOnly() {
        return SettingsManager.isUserSettingsReadOnly();
    }

    /// Forces overwriting read-only game settings files.
    public static void forceOverwriteGameSettings() {
        SettingsManager.forceOverwriteGameSettings();
    }

    /// Forces overwriting read-only local game directory files.
    public static void forceOverwriteLocalGameDirectories() {
        SettingsManager.forceOverwriteLocalGameDirectories();
    }

    /// Forces overwriting read-only user game directory files.
    public static void forceOverwriteUserGameDirectories() {
        SettingsManager.forceOverwriteUserGameDirectories();
    }

    /// Forces overwriting read-only user game account files.
    public static void forceOverwriteUserGameAccounts() throws IOException {
        SettingsManager.forceOverwriteUserGameAccounts();
    }

    /// Forces overwriting read-only authlib-injector server files.
    public static void forceOverwriteAuthlibInjectorServers() {
        SettingsManager.forceOverwriteAuthlibInjectorServers();
    }

    /// Creates an asynchronous task that clears the shared cache directory.
    ///
    /// @return a task that completes after the cache directory has been cleaned, or a no-op when no common directory is configured
    public static Task<@Nullable Void> clearCacheDirectory() {
        String commonDirectory = settings().getResolvedCommonDirectory();
        if (commonDirectory == null) {
            return Task.completed(null);
        }
        return Task.runAsync(Schedulers.io(), () -> FileUtils.cleanDirectoryQuietly(Path.of(commonDirectory, "cache")));
    }

    /// Returns the framework-independent state of disabled Java executable paths.
    public static State<@Unmodifiable Set<String>> disabledJavaState() {
        return userSettings().disabledJavaState();
    }

    /// Removes a path from the disabled Java executable list.
    public static void removeDisabledJava(String path) {
        userSettings().removeDisabledJava(path);
    }

    /// Exports the current appearance settings and referenced theme assets to a theme-pack file.
    ///
    /// @param outputFile the destination theme-pack path
    /// @param packId the package identifier
    /// @param version the package version
    /// @param packName the display name
    /// @param authorName the author name
    /// @param context the resolved condition context
    /// @param systemThemeColor the current system accent color
    /// @throws IOException if the theme pack cannot be written
    public static void exportThemePack(Path outputFile, String packId, String version, String packName,
                                       String authorName, ThemeResolveContext context, ThemeColor systemThemeColor) throws IOException {
        ThemePackManager.exportCurrent(outputFile, packId, version, packName, authorName, context, systemThemeColor);
    }
}
