// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.theme;

import javafx.scene.paint.Color;
import org.glavo.monetfx.Brightness;
import org.jackhuang.hmcl.setting.LauncherSettings;
import org.jackhuang.hmcl.theme.ThemeColor;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.platform.OperatingSystem;
import org.jackhuang.hmcl.util.platform.SystemInfo;
import org.jackhuang.hmcl.util.platform.SystemUtils;
import org.jackhuang.hmcl.util.platform.windows.WinReg;
import org.jackhuang.hmcl.util.platform.windows.WinRegRoot;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Reads appearance capabilities without constructing the launcher's FX property graph or loading theme windows.
@NotNullByDefault
public final class ThemeEnvironment {
    /// Cached native brightness when the JavaFX platform exposes no live dark-mode setting.
    private static volatile @Nullable Brightness defaultBrightness;

    /// Prevents construction of this appearance adapter.
    private ThemeEnvironment() {
    }

    /// Returns the brightness used for resolving theme conditions without reading the selected theme's brightness value.
    ///
    /// @return the brightness used by theme condition matching
    public static Brightness getThemeConditionBrightness(LauncherSettings source) {
        if (!source.getThemeAppearanceOverrides().contains(LauncherSettings.THEME_APPEARANCE_BRIGHTNESS_MODE)) {
            return getAutomaticBrightness();
        }

        @Nullable String themeBrightnessMode = source.themeBrightnessModeProperty().get();
        return switch (Objects.toString(themeBrightnessMode, "").trim().toLowerCase(Locale.ROOT)) {
            case "light" -> Brightness.LIGHT;
            case "dark" -> Brightness.DARK;
            default -> getAutomaticBrightness();
        };
    }

    /// Returns the brightness requested by the current system or platform settings.
    public static Brightness getAutomaticBrightness() {
        if (FXUtils.DARK_MODE != null) {
            return FXUtils.DARK_MODE.get() ? Brightness.DARK : Brightness.LIGHT;
        }
        return getDefaultBrightness();
    }

    /// Detects and returns the system default brightness.
    private static Brightness getDefaultBrightness() {
        if (defaultBrightness != null)
            return defaultBrightness;

        LOG.info("Detecting system theme brightness");
        Brightness brightness = Brightness.DEFAULT;
        if (SystemInfo.CURRENT_OS == OperatingSystem.WINDOWS) {
            @Nullable WinReg reg = WinReg.INSTANCE;
            if (reg != null) {
                @Nullable Object appsUseLightTheme = reg.queryValue(WinRegRoot.HKEY_CURRENT_USER, "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "AppsUseLightTheme");
                if (appsUseLightTheme instanceof Integer value) {
                    brightness = value == 0 ? Brightness.DARK : Brightness.LIGHT;
                }
            }
        } else if (SystemInfo.CURRENT_OS == OperatingSystem.MACOS) {
            try {
                String result = SystemUtils.run("/usr/bin/defaults", "read", "-g", "AppleInterfaceStyle").trim();
                brightness = "Dark".equalsIgnoreCase(result) ? Brightness.DARK : Brightness.LIGHT;
            } catch (Exception e) {
                // If the key does not exist, it means Light mode is used
                brightness = Brightness.LIGHT;
            }
        } else if (SystemInfo.CURRENT_OS == OperatingSystem.LINUX) {
            @Nullable Path dbusSend = SystemUtils.which("dbus-send");
            if (dbusSend != null) {
                try {
                    String[] result = SystemUtils.run(List.of(
                            FileUtils.getAbsolutePath(dbusSend),
                            "--session",
                            "--print-reply=literal",
                            "--reply-timeout=1000",
                            "--dest=org.freedesktop.portal.Desktop",
                            "/org/freedesktop/portal/desktop",
                            "org.freedesktop.portal.Settings.Read",
                            "string:org.freedesktop.appearance",
                            "string:color-scheme"
                    ), Duration.ofSeconds(2)).trim().split(" ");

                    if (result.length > 0) {
                        String value = result[result.length - 1];
                        // 1: prefer dark
                        // 2: prefer light
                        if ("1".equals(value)) {
                            brightness = Brightness.DARK;
                        } else if ("2".equals(value)) {
                            brightness = Brightness.LIGHT;
                        }
                    }
                } catch (Exception e) {
                    LOG.warning("Failed to get system theme from D-Bus", e);
                }
            }
        }
        LOG.info("Detected system theme brightness: " + brightness);

        return defaultBrightness = brightness;
    }

    /// Returns the current operating system accent color, or the launcher default when unavailable.
    public static ThemeColor getSystemThemeColor() {
        if (FXUtils.ACCENT_COLOR == null) {
            return ThemeColor.DEFAULT;
        }
        @Nullable Color accentColor = FXUtils.ACCENT_COLOR.get();
        return accentColor != null
                ? Objects.requireNonNull(ThemeColorValues.fromColor(accentColor))
                : ThemeColor.DEFAULT;
    }

}
