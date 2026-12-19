// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.theme;

import com.google.gson.annotations.JsonAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import org.jackhuang.hmcl.util.gson.JsonSerializable;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/// Identifies either one of HMCL's built-in theme seeds or a CSS color value.
///
/// Theme seed names are retained as text so manifests and settings can be parsed
/// without loading JavaFX. Rendering and color-picker conversion live in the UI.
@NotNullByDefault
@JsonAdapter(ThemeColor.TypeAdapter.class)
@JsonSerializable
public record ThemeColor(String name) {
    /// The default HMCL theme seed.
    public static final ThemeColor DEFAULT = new ThemeColor("blue");

    /// Built-in theme seeds in the launcher palette.
    public static final @Unmodifiable List<ThemeColor> STANDARD_COLORS = List.of(
            DEFAULT,
            new ThemeColor("darker_blue"),
            new ThemeColor("green"),
            new ThemeColor("orange"),
            new ThemeColor("purple"),
            new ThemeColor("red"));

    /// CSS named colors accepted by JavaFX Color.web, including aliases.
    private static final Set<String> CSS_COLOR_NAMES = Set.of(("aliceblue antiquewhite aqua aquamarine azure beige bisque "
            + "black blanchedalmond blue blueviolet brown burlywood cadetblue chartreuse chocolate coral "
            + "cornflowerblue cornsilk crimson cyan darkblue darkcyan darkgoldenrod darkgray darkgreen "
            + "darkgrey darkkhaki darkmagenta darkolivegreen darkorange darkorchid darkred darksalmon "
            + "darkseagreen darkslateblue darkslategray darkslategrey darkturquoise darkviolet deeppink "
            + "deepskyblue dimgray dimgrey dodgerblue firebrick floralwhite forestgreen fuchsia gainsboro "
            + "ghostwhite gold goldenrod gray green greenyellow grey honeydew hotpink indianred indigo ivory "
            + "khaki lavender lavenderblush lawngreen lemonchiffon lightblue lightcoral lightcyan "
            + "lightgoldenrodyellow lightgray lightgreen lightgrey lightpink lightsalmon lightseagreen "
            + "lightskyblue lightslategray lightslategrey lightsteelblue lightyellow lime limegreen linen "
            + "magenta maroon mediumaquamarine mediumblue mediumorchid mediumpurple mediumseagreen "
            + "mediumslateblue mediumspringgreen mediumturquoise mediumvioletred midnightblue mintcream "
            + "mistyrose moccasin navajowhite navy oldlace olive olivedrab orange orangered orchid "
            + "palegoldenrod palegreen paleturquoise palevioletred papayawhip peachpuff peru pink plum "
            + "powderblue purple rebeccapurple red rosybrown royalblue saddlebrown salmon sandybrown "
            + "seagreen seashell sienna silver skyblue slateblue slategray slategrey snow springgreen steelblue "
            + "tan teal thistle tomato turquoise violet wheat white whitesmoke yellow yellowgreen transparent")
            .toLowerCase(Locale.ROOT).split(" "));

    /// Color-function syntax supported by the JavaFX color picker and theme format.
    private static final Pattern COLOR_FUNCTION = Pattern.compile("(?i)^(rgb|rgba|hsl|hsb)\\((.*)\\)$");

    /// Creates a color token.
    ///
    /// @param name the named seed or CSS color expression
    public ThemeColor {
        Objects.requireNonNull(name);
    }

    /// Parses a known HMCL seed name or supported CSS color expression.
    ///
    /// @param name the seed name or CSS color expression
    /// @return the parsed token, or `null` when the value is not recognized
    public static @Nullable ThemeColor of(@Nullable String name) {
        if (name == null || name.isBlank()) {
            return null;
        }

        if (!name.startsWith("#") && !name.startsWith("0x")) {
            for (ThemeColor color : STANDARD_COLORS) {
                if (name.equalsIgnoreCase(color.name())) {
                    return color;
                }
            }
        }

        if (isHexColor(name) || CSS_COLOR_NAMES.contains(name.toLowerCase(Locale.ROOT)) || isColorFunction(name)) {
            return new ThemeColor(name);
        }
        return null;
    }

    /// Validates JavaFX-supported hexadecimal color forms without creating a JavaFX color.
    private static boolean isHexColor(String value) {
        String digits;
        if (value.startsWith("#")) {
            digits = value.substring(1);
        } else if (value.startsWith("0x") || value.startsWith("0X")) {
            digits = value.substring(2);
        } else {
            return false;
        }
        if (digits.length() != 3 && digits.length() != 4 && digits.length() != 6 && digits.length() != 8) {
            return false;
        }
        for (int index = 0; index < digits.length(); index++) {
            if (Character.digit(digits.charAt(index), 16) < 0) {
                return false;
            }
        }
        return true;
    }

    /// Validates the syntax and channel ranges of rgb, rgba, hsl, and hsb expressions.
    private static boolean isColorFunction(String value) {
        Matcher matcher = COLOR_FUNCTION.matcher(value.trim());
        if (!matcher.matches()) {
            return false;
        }
        String function = matcher.group(1).toLowerCase(Locale.ROOT);
        String[] channels = matcher.group(2).split(",", -1);
        int expectedCount = function.endsWith("a") ? 4 : 3;
        if (channels.length != expectedCount) {
            return false;
        }
        for (int index = 0; index < channels.length; index++) {
            String channel = channels[index].trim();
            boolean percentage = channel.endsWith("%");
            String numeric = percentage ? channel.substring(0, channel.length() - 1).trim() : channel;
            final double number;
            try {
                number = Double.parseDouble(numeric);
            } catch (NumberFormatException ignored) {
                return false;
            }
            if (!Double.isFinite(number)) {
                return false;
            }

            double maximum;
            double minimum = 0.0;
            if (function.startsWith("rgb")) {
                maximum = index == 3 ? (percentage ? 100.0 : 1.0) : (percentage ? 100.0 : 255.0);
            } else if (index == 0) {
                maximum = 360.0;
            } else {
                maximum = percentage ? 100.0 : 1.0;
            }
            if (number < minimum || number > maximum) {
                return false;
            }
        }
        return true;
    }

    /// Adapter retaining the theme-pack and settings JSON string representation.
    static final class TypeAdapter extends com.google.gson.TypeAdapter<ThemeColor> {
        /// Writes the color using its original text representation.
        @Override
        public void write(JsonWriter out, ThemeColor value) throws IOException {
            out.value(value.name());
        }

        /// Reads a color token, falling back to the launcher default for an invalid value.
        @Override
        public ThemeColor read(JsonReader in) throws IOException {
            return Objects.requireNonNullElse(of(in.nextString()), DEFAULT);
        }
    }
}
