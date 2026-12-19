// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.glavo.monetfx.Brightness;
import org.glavo.monetfx.ColorStyle;
import org.glavo.monetfx.Contrast;
import org.jackhuang.hmcl.setting.BackgroundType;
import org.jackhuang.hmcl.theme.InstalledThemePack;
import org.jackhuang.hmcl.theme.ResolvedBackground;
import org.jackhuang.hmcl.theme.Theme;
import org.jackhuang.hmcl.theme.ThemeColorSource;
import org.jackhuang.hmcl.theme.ThemePackLocation;
import org.jackhuang.hmcl.theme.ThemePackManager;
import org.jackhuang.hmcl.theme.ThemePackResource;
import org.jackhuang.hmcl.theme.ThemeReference;
import org.jackhuang.hmcl.theme.ThemeResolveContext;
import org.jackhuang.hmcl.theme.BackgroundLoadPolicy;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/// Application entry point for theme-pack discovery, resolution, and management commands.
@NotNullByDefault
public final class ThemeApplication {
    /// Directory where imported theme packs are stored.
    public static final Path THEME_PACKS_DIRECTORY = ThemePackManager.THEME_PACKS_DIRECTORY;

    /// Default version used when exporting the current launcher appearance.
    public static final String CURRENT_THEME_PACK_VERSION = ThemePackManager.CURRENT_THEME_PACK_VERSION;

    /// Prevents instantiation.
    private ThemeApplication() {
    }

    /// Lists all installed theme packs.
    public static @Unmodifiable List<InstalledThemePack> listInstalled() throws IOException {
        return ThemePackManager.listInstalled();
    }

    /// Finds an installed theme pack by reference.
    public static @Nullable InstalledThemePack findInstalled(ThemeReference reference) throws IOException {
        return ThemePackManager.findInstalled(reference);
    }

    /// Installs a theme-pack file.
    public static InstalledThemePack install(Path file) throws IOException {
        return ThemePackManager.install(file);
    }

    /// Uninstalls a theme pack.
    public static void uninstall(InstalledThemePack themePack) throws IOException {
        ThemePackManager.uninstall(themePack);
    }

    /// Applies a theme pack's selected theme.
    public static void apply(InstalledThemePack themePack, Theme theme) throws IOException {
        ThemePackManager.apply(themePack, theme);
    }

    /// Resolves an installed theme-pack asset.
    public static ThemePackResource resolveInstalledAsset(ThemePackLocation location, String entryName) throws IOException {
        return ThemePackManager.resolveInstalledAsset(location, entryName);
    }

    /// Resolves the current theme brightness for a condition context.
    public static @Nullable Brightness resolveCurrentThemeBrightness(ThemeResolveContext context) throws IOException {
        return ThemePackManager.resolveCurrentThemeBrightness(context);
    }

    /// Resolves the current theme color style for a condition context.
    public static @Nullable ColorStyle resolveCurrentThemeColorStyle(ThemeResolveContext context) throws IOException {
        return ThemePackManager.resolveCurrentThemeColorStyle(context);
    }

    /// Resolves the current theme contrast for a condition context.
    public static @Nullable Contrast resolveCurrentThemeContrast(ThemeResolveContext context) throws IOException {
        return ThemePackManager.resolveCurrentThemeContrast(context);
    }

    /// Resolves the current theme color source for a condition context.
    public static @Nullable ThemeColorSource resolveCurrentThemeColorSource(ThemeResolveContext context) throws IOException {
        return ThemePackManager.resolveCurrentThemeColorSource(context);
    }

    /// Resolves the current title-bar transparency setting.
    public static @Nullable Boolean resolveCurrentTitleBarTransparent(ThemeResolveContext context) throws IOException {
        return ThemePackManager.resolveCurrentTitleBarTransparent(context);
    }

    /// Resolves the current window transparency setting.
    public static @Nullable Boolean resolveCurrentWindowTransparent(ThemeResolveContext context) throws IOException {
        return ThemePackManager.resolveCurrentWindowTransparent(context);
    }

    /// Resolves the current background for a condition context.
    public static ResolvedBackground resolveCurrentBackground(ThemeResolveContext context) throws IOException {
        return ThemePackManager.resolveCurrentBackground(context);
    }

    /// Resolves the background after applying a theme.
    public static ResolvedBackground resolveBackgroundAfterApplyingTheme(InstalledThemePack themePack,
                                                                         Theme theme,
                                                                         ThemeResolveContext context) throws IOException {
        return ThemePackManager.resolveBackgroundAfterApplyingTheme(themePack, theme, context);
    }

    /// Resolves the current fallback background.
    public static ResolvedBackground resolveCurrentBackgroundFallback(ThemeResolveContext context) throws IOException {
        return ThemePackManager.resolveCurrentBackgroundFallback(context);
    }

    /// Resolves the custom background settings.
    public static ResolvedBackground resolveCustomBackground() {
        return ThemePackManager.resolveCustomBackground();
    }

    /// Resolves the current background load policy.
    public static BackgroundLoadPolicy resolveCurrentBackgroundLoadPolicy() {
        return ThemePackManager.resolveCurrentBackgroundLoadPolicy();
    }

    /// Returns a default background value for fallback display.
    public static ResolvedBackground defaultBackground() {
        return new ResolvedBackground(BackgroundType.DEFAULT, null, null, null, null, null, null, null, 1.0);
    }
}
