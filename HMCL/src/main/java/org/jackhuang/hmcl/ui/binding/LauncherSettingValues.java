// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import com.google.gson.JsonParseException;
import javafx.scene.paint.Color;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Paint;
import javafx.scene.paint.RadialGradient;
import org.glavo.monetfx.ColorStyle;
import org.jackhuang.hmcl.theme.ThemeColor;
import org.jackhuang.hmcl.java.JavaRuntime;
import org.jackhuang.hmcl.setting.LauncherSettings;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;

/// Converts persisted appearance text to presentation values without modifying the stored configuration.
@NotNullByDefault
public final class LauncherSettingValues {
    /// Prevents construction of this conversion utility.
    private LauncherSettingValues() {
    }

    /// Reads the animation preference without constructing FX bindings; UI defaults are inspected only when unset.
    public static boolean animationDisabled(LauncherSettings source) {
        return Objects.requireNonNullElseGet(source.animationDisabledProperty().get(), () ->
                FXUtils.REDUCED_MOTION == Boolean.TRUE || !JavaRuntime.CURRENT_JIT_ENABLED || !FXUtils.GPU_ACCELERATION_ENABLED);
    }

    /// Resolves named and CSS colors with the same default as the former color JSON adapter.
    public static @Nullable ThemeColor themeColor(@Nullable String value) {
        return value == null ? null : Objects.requireNonNullElse(ThemeColor.of(value), ThemeColor.DEFAULT);
    }

    /// Resolves a rendering style; unsupported names retain their stored text and use the caller's fallback.
    public static @Nullable ColorStyle colorStyle(@Nullable String value) {
        if (value == null)
            return null;
        try {
            return ColorStyle.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /// Parses CSS paint, retaining the former usable fallback when the text is unsupported.
    public static @Nullable Paint paint(@Nullable String value, @Nullable Paint fallback) {
        if (value == null)
            return null;
        try {
            return Paint.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    /// Uses the existing JSON paint format, including byte-rounded color channels and gradient text.
    public static @Nullable String paintText(@Nullable Paint value) {
        if (value == null)
            return null;
        if (value instanceof Color color) {
            int red = (int) Math.round(color.getRed() * 255.0);
            int green = (int) Math.round(color.getGreen() * 255.0);
            int blue = (int) Math.round(color.getBlue() * 255.0);
            int opacity = (int) Math.round(color.getOpacity() * 255.0);
            return opacity < 255
                    ? String.format(Locale.ROOT, "#%02x%02x%02x%02x", red, green, blue, opacity)
                    : String.format(Locale.ROOT, "#%02x%02x%02x", red, green, blue);
        }
        if (value instanceof LinearGradient || value instanceof RadialGradient)
            return value.toString();
        throw new JsonParseException("Unsupported Paint type: " + value.getClass().getName());
    }
}
