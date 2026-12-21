// SPDX-FileCopyrightText: Copyright (C) 2025 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui;

import javafx.beans.binding.Bindings;
import javafx.beans.property.Property;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Scene;
import javafx.scene.paint.Color;
import org.glavo.monetfx.Brightness;
import org.glavo.monetfx.ColorRole;
import org.glavo.monetfx.ColorScheme;
import org.jackhuang.hmcl.setting.UiStyle;
import org.jackhuang.hmcl.theme.ResolvedTheme;
import org.jackhuang.hmcl.ui.theme.ThemeColorValues;
import org.jackhuang.hmcl.ui.theme.Themes;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;

import static org.jackhuang.hmcl.ui.binding.LauncherSettingsBindings.settings;

/// Builds and attaches the launcher stylesheets from the selected font and theme.
@NotNullByDefault
public final class StyleSheets {
    /// Stylesheet position updated when the selected font changes.
    private static final int FONT_STYLE_SHEET_INDEX = 0;
    /// Stylesheet position updated when the resolved theme changes.
    private static final int THEME_STYLE_SHEET_INDEX = 1;
    /// Stylesheet position updated when the resolved brightness changes.
    private static final int BRIGHTNESS_SHEET_INDEX = 2;
    /// Stylesheet position updated when the selected interface style changes.
    private static final int UI_STYLE_SHEET_INDEX = 4;

    /// Interface-style property that already owns the shared-list listener, or `null` before the first scene.
    private static @Nullable Property<@Nullable UiStyle> observedUiStyleProperty;

    /// Mutable JavaFX stylesheet list shared by all launcher scenes.
    private static final ObservableList<String> stylesheets;

    static {
        String[] array = new String[]{
                getFontStyleSheet(),
                getThemeStyleSheet(),
                getBrightnessStyleSheet(),
                "/assets/css/root.css",
                UiStyle.DEFAULT.stylesheet()
        };
        stylesheets = FXCollections.observableList(Arrays.asList(array));

        FontManager.fontProperty().addListener(o -> stylesheets.set(FONT_STYLE_SHEET_INDEX, getFontStyleSheet()));
        Themes.colorSchemeProperty().addListener(o -> {
            stylesheets.set(THEME_STYLE_SHEET_INDEX, getThemeStyleSheet());
            stylesheets.set(BRIGHTNESS_SHEET_INDEX, getBrightnessStyleSheet());
        });
    }

    /// Encodes stylesheet text as a UTF-8 data URI.
    private static String toStyleSheetUri(String styleSheet) {
        return "data:text/css;charset=UTF-8;base64," + Base64.getEncoder().encodeToString(styleSheet.getBytes(StandardCharsets.UTF_8));
    }

    /// Builds the CSS font rule or uses the bundled default font stylesheet.
    private static String getFontStyleSheet() {
        final String defaultCss = "/assets/css/font.css";
        final @Nullable FontManager.FontReference font = FontManager.getFont();

        if (font == null || "System".equals(font.family()))
            return defaultCss;

        String fontFamily = font.family();
        @Nullable String style = font.style();
        @Nullable String weight = null;
        @Nullable String posture = null;

        if (style != null) {
            style = style.toLowerCase(Locale.ROOT);

            if (style.contains("thin"))
                weight = "100";
            else if (style.contains("extralight") || style.contains("extra light") || style.contains("ultralight") | style.contains("ultra light"))
                weight = "200";
            else if (style.contains("medium"))
                weight = "500";
            else if (style.contains("semibold") || style.contains("semi bold") || style.contains("demibold") || style.contains("demi bold"))
                weight = "600";
            else if (style.contains("extrabold") || style.contains("extra bold") || style.contains("ultrabold") || style.contains("ultra bold"))
                weight = "800";
            else if (style.contains("black") || style.contains("heavy"))
                weight = "900";
            else if (style.contains("light"))
                weight = "lighter";
            else if (style.contains("bold"))
                weight = "bold";

            posture = style.contains("italic") || style.contains("oblique") ? "italic" : null;
        }

        StringBuilder builder = new StringBuilder();
        builder.append(".root {");
        builder.append("-fx-font-family:\"").append(fontFamily).append("\";");

        if (weight != null)
            builder.append("-fx-font-weight:").append(weight).append(";");

        if (posture != null)
            builder.append("-fx-font-style:").append(posture).append(";");

        builder.append('}');

        return toStyleSheetUri(builder.toString());
    }

    /// Returns the light or dark brightness stylesheet for the resolved theme.
    private static String getBrightnessStyleSheet() {
        return Themes.getColorScheme().getBrightness() == Brightness.LIGHT
                ? "/assets/css/brightness-light.css"
                : "/assets/css/brightness-dark.css";
    }

    /// Returns the stylesheet implementing the selected interface design style.
    private static String getUiStyleSheet() {
        @Nullable UiStyle style = settings().uiStyleProperty().get();
        return UiStyle.stylesheetOf(style);
    }

    /// Appends one opaque theme color variable.
    private static void addColor(StringBuilder builder, String name, Color color) {
        builder.append("  ").append(name)
                .append(": ").append(ThemeColorValues.getColorDisplayName(color)).append(";\n");
    }

    /// Appends one theme color variable with the requested opacity.
    private static void addColor(StringBuilder builder, String name, Color color, double opacity) {
        builder.append("  ").append(name)
                .append(": ").append(ThemeColorValues.getColorDisplayNameWithOpacity(color, opacity)).append(";\n");
    }

    /// Appends a Monet role color variable with the requested opacity.
    private static void addColor(StringBuilder builder, ColorScheme scheme, ColorRole role, double opacity) {
        builder.append("  ").append(role.getVariableName()).append("-transparent-%02d".formatted((int) (100 * opacity)))
                .append(": ").append(ThemeColorValues.getColorDisplayNameWithOpacity(scheme.getColor(role), opacity))
                .append(";\n");
    }

    /// Builds theme CSS variables or uses the bundled default-theme stylesheet.
    private static String getThemeStyleSheet() {
        final String blueCss = "/assets/css/blue.css";

        if (ResolvedTheme.DEFAULT.equals(Themes.getTheme()))
            return blueCss;

        ColorScheme scheme = Themes.getColorScheme();

        StringBuilder builder = new StringBuilder();
        builder.append("* {\n");
        for (ColorRole colorRole : ColorRole.ALL) {
            addColor(builder, colorRole.getVariableName(), scheme.getColor(colorRole));
        }

        addColor(builder, "-monet-primary-seed", scheme.getPrimaryColorSeed());

        addColor(builder, scheme, ColorRole.PRIMARY, 0.5);
        addColor(builder, scheme, ColorRole.PRIMARY, 0.8);
        addColor(builder, scheme, ColorRole.SECONDARY_CONTAINER, 0.5);
        addColor(builder, scheme, ColorRole.SURFACE, 0.5);
        addColor(builder, scheme, ColorRole.SURFACE, 0.8);
        addColor(builder, scheme, ColorRole.ON_SURFACE_VARIANT, 0.38);
        addColor(builder, scheme, ColorRole.SURFACE_CONTAINER_LOW, 0.8);
        addColor(builder, scheme, ColorRole.SECONDARY_CONTAINER, 0.8);
        addColor(builder, scheme, ColorRole.INVERSE_SURFACE, 0.8);

        builder.append("}\n");
        return toStyleSheetUri(builder.toString());
    }

    /// Adds the current launcher stylesheets to a scene and keeps them synchronized.
    ///
    /// @param scene scene whose stylesheet list should follow the shared launcher list
    public static void init(Scene scene) {
        installUiStyleListener();
        Bindings.bindContent(scene.getStylesheets(), stylesheets);
    }

    /// Attaches the interface-style listener and applies the persisted selection on the FX thread.
    private static void installUiStyleListener() {
        Property<@Nullable UiStyle> uiStyle = settings().uiStyleProperty();
        if (observedUiStyleProperty == uiStyle) {
            syncUiStyleSheet();
            return;
        }
        observedUiStyleProperty = uiStyle;
        uiStyle.addListener(o -> syncUiStyleSheet());
        syncUiStyleSheet();
    }

    /// Applies the effective interface stylesheet when it differs from the attached one.
    private static void syncUiStyleSheet() {
        String stylesheet = getUiStyleSheet();
        if (!stylesheet.equals(stylesheets.get(UI_STYLE_SHEET_INDEX))) {
            stylesheets.set(UI_STYLE_SHEET_INDEX, stylesheet);
        }
    }

    /// Prevents instances of this static utility class.
    private StyleSheets() {
    }
}
