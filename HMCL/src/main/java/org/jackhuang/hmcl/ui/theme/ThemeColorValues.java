// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.theme;

import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import javafx.beans.WeakListener;
import javafx.beans.property.Property;
import javafx.scene.control.ColorPicker;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import org.glavo.monetfx.ColorScheme;
import org.glavo.monetfx.ColorSpecVersion;
import org.jackhuang.hmcl.ui.binding.LauncherSettingValues;
import org.jackhuang.hmcl.theme.ResolvedTheme;
import org.jackhuang.hmcl.theme.ThemeColor;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/// Converts neutral theme color values to JavaFX and MonetFX presentation values.
@NotNullByDefault
public final class ThemeColorValues {
    /// JavaFX colors corresponding to HMCL's named theme seeds.
    private static final Map<String, String> STANDARD_COLOR_VALUES = Map.of(
            "blue", "#5C6BC0",
            "darker_blue", "#283593",
            "green", "#43A047",
            "orange", "#E67E22",
            "purple", "#9C27B0",
            "red", "#B71C1C");

    /// Prevents construction of this presentation conversion utility.
    private ThemeColorValues() {
    }

    /// Converts a theme color token to a JavaFX color.
    ///
    /// @param themeColor the neutral theme color token
    /// @return the corresponding JavaFX color
    public static Color toColor(ThemeColor themeColor) {
        Objects.requireNonNull(themeColor);
        String value = STANDARD_COLOR_VALUES.getOrDefault(
                themeColor.name().toLowerCase(Locale.ROOT),
                themeColor.name());
        return Color.web(value);
    }

    /// Converts a JavaFX color to the existing theme color text representation.
    ///
    /// @param color the JavaFX color, or `null`
    /// @return the corresponding theme color token, or `null`
    public static @Nullable ThemeColor fromColor(@Nullable Color color) {
        String name = getColorDisplayName(color);
        return name == null ? null : ThemeColor.of(name);
    }

    /// Formats an opaque JavaFX color as uppercase RGB hexadecimal.
    ///
    /// @param color the JavaFX color, or `null`
    /// @return the display name, or `null`
    public static @Nullable String getColorDisplayName(@Nullable Color color) {
        return color != null ? String.format(Locale.ROOT, "#%02X%02X%02X",
                Math.round(color.getRed() * 255.0),
                Math.round(color.getGreen() * 255.0),
                Math.round(color.getBlue() * 255.0)) : null;
    }

    /// Formats a JavaFX color and opacity as uppercase RGBA hexadecimal.
    ///
    /// @param color the JavaFX color, or `null`
    /// @param opacity the requested opacity
    /// @return the display name, or `null`
    public static @Nullable String getColorDisplayNameWithOpacity(@Nullable Color color, double opacity) {
        return color != null ? String.format(Locale.ROOT, "#%02X%02X%02X%02X",
                Math.round(color.getRed() * 255.0),
                Math.round(color.getGreen() * 255.0),
                Math.round(color.getBlue() * 255.0),
                Math.round(opacity * 255.0)) : null;
    }

    /// Parses a serialized paint value using JavaFX's paint parser.
    ///
    /// @param value the serialized paint text, or `null`
    /// @param fallback the fallback paint for invalid text
    /// @return the parsed paint, or `fallback` when no value is available
    public static @Nullable Paint paint(@Nullable String value, @Nullable Paint fallback) {
        if (value == null) {
            return null;
        }
        try {
            return Paint.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    /// Serializes a JavaFX paint in the same form used by launcher settings.
    ///
    /// @param value the paint value, or `null`
    /// @return serialized paint text, or `null`
    public static @Nullable String paintText(@Nullable Paint value) {
        return LauncherSettingValues.paintText(value);
    }

    /// Creates a MonetFX scheme from resolved, framework-neutral theme values.
    ///
    /// @param theme the resolved theme values
    /// @return the generated MonetFX color scheme
    public static ColorScheme toColorScheme(ResolvedTheme theme) {
        Objects.requireNonNull(theme);
        return ColorScheme.newBuilder()
                .setPrimaryColorSeed(toColor(theme.primaryColorSeed()))
                .setColorStyle(theme.colorStyle())
                .setBrightness(theme.brightness())
                .setSpecVersion(ColorSpecVersion.SPEC_2025)
                .setContrast(theme.contrast())
                .build();
    }

    /// Binds a JavaFX color picker to a nullable theme color property.
    ///
    /// The listener holds weak references to both participants, matching JavaFX's
    /// weak listener lifecycle used by the previous theme color property binding.
    ///
    /// @param colorPicker the picker to bind
    /// @param property the theme color property to bind
    public static void bindBidirectional(ColorPicker colorPicker, Property<@Nullable ThemeColor> property) {
        Objects.requireNonNull(colorPicker);
        Objects.requireNonNull(property);
        var binding = new BidirectionalBinding(colorPicker, property);
        colorPicker.valueProperty().removeListener(binding);
        property.removeListener(binding);
        ThemeColor themeColor = property.getValue();
        colorPicker.setValue(themeColor != null ? toColor(themeColor) : null);
        colorPicker.valueProperty().addListener(binding);
        property.addListener(binding);
    }

    /// Weakly couples picker and property changes without retaining either owner.
    private static final class BidirectionalBinding implements InvalidationListener, WeakListener {
        /// Weak reference to the color picker.
        private final WeakReference<ColorPicker> colorPickerRef;
        /// Weak reference to the bound theme property.
        private final WeakReference<Property<@Nullable ThemeColor>> propertyRef;
        /// Cached identity hash used by JavaFX listener removal.
        private final int hashCode;
        /// Prevents changes from being reflected back to their source.
        private boolean updating;

        /// Creates a weak binding between the picker and theme property.
        private BidirectionalBinding(ColorPicker colorPicker, Property<@Nullable ThemeColor> property) {
            colorPickerRef = new WeakReference<>(colorPicker);
            propertyRef = new WeakReference<>(property);
            hashCode = System.identityHashCode(colorPicker) ^ System.identityHashCode(property);
        }

        /// Synchronizes the value from whichever participant changed.
        @Override
        public void invalidated(Observable sourceProperty) {
            if (updating) {
                return;
            }
            ColorPicker colorPicker = colorPickerRef.get();
            Property<@Nullable ThemeColor> property = propertyRef.get();
            if (colorPicker == null || property == null) {
                if (colorPicker != null) {
                    colorPicker.valueProperty().removeListener(this);
                }
                if (property != null) {
                    property.removeListener(this);
                }
                return;
            }

            updating = true;
            try {
                if (property == sourceProperty) {
                    ThemeColor newValue = property.getValue();
                    colorPicker.setValue(newValue != null ? toColor(newValue) : null);
                } else {
                    property.setValue(fromColor(colorPicker.getValue()));
                }
            } finally {
                updating = false;
            }
        }

        /// Returns whether either binding participant has been collected.
        @Override
        public boolean wasGarbageCollected() {
            return colorPickerRef.get() == null || propertyRef.get() == null;
        }

        /// Returns the cached identity hash.
        @Override
        public int hashCode() {
            return hashCode;
        }

        /// Compares live binding participants by identity.
        @Override
        public boolean equals(@Nullable Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof BidirectionalBinding that)) {
                return false;
            }
            ColorPicker colorPicker = colorPickerRef.get();
            Property<@Nullable ThemeColor> property = propertyRef.get();
            return colorPicker != null && property != null
                    && colorPicker == that.colorPickerRef.get()
                    && property == that.propertyRef.get();
        }
    }
}
