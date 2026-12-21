// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Selects the launcher interface design language applied on top of the theme color scheme.
///
/// The UI style controls shapes, spacing, elevation and control silhouettes, while the
/// selected theme still owns colors, brightness and background.
@NotNullByDefault
public enum UiStyle {
    /// The long-standing HMCL compact interface.
    DEFAULT("/assets/css/style/default.css"),

    /// A soft, layered interface with large rounded surfaces and subtle borders.
    AURORA("/assets/css/style/aurora.css"),

    /// Google Material 3 with extra-large tonal surfaces and pill-shaped controls.
    MATERIAL3("/assets/css/style/material3.css"),

    /// Xiaomi MIUI/HyperOS with separated rounded rows and soft grouped cards.
    MIUIX("/assets/css/style/miuix.css"),

    /// Microsoft Fluent with small corner radii, crisp strokes and subtle elevation.
    FLUENT("/assets/css/style/fluent.css"),

    /// Apple iOS/macOS with inset grouped lists on a soft page background.
    CUPERTINO("/assets/css/style/cupertino.css"),

    /// GNOME Adwaita with boxed grouped lists and flat surfaces.
    ADWAITA("/assets/css/style/adwaita.css"),

    /// Bootstrap 5 with compact flat cards and rectangular controls.
    BOOTSTRAP("/assets/css/style/bootstrap.css");

    /// Resource path of the stylesheet that implements this UI style.
    private final String stylesheet;

    /// Creates a UI style backed by the given stylesheet resource.
    ///
    /// @param stylesheet the absolute classpath resource path of the style's stylesheet
    UiStyle(String stylesheet) {
        this.stylesheet = stylesheet;
    }

    /// Returns the classpath resource path of this UI style's stylesheet.
    ///
    /// @return the absolute resource path
    public String stylesheet() {
        return stylesheet;
    }

    /// Returns the stylesheet resource path, falling back to [#DEFAULT] when the stored value is unknown.
    ///
    /// @param style the stored style, or `null` when the setting is missing
    /// @return the stylesheet of the effective UI style
    public static String stylesheetOf(@Nullable UiStyle style) {
        return (style != null ? style : DEFAULT).stylesheet;
    }
}
