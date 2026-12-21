// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Guards that every interface style restyles the same components without hiding content.
///
/// The launcher applies a style on top of `root.css`, so a style may only change shapes,
/// spacing and elevation. Styles may differ in which visual properties they need (for example
/// a bordered style declares borders while a tonal style does not), but every style must
/// target the same selector skeleton and must actually style each of those selectors.
@NotNullByDefault
final class UiStyleStylesheetTest {

    /// The default theme palette defining the `-monet-*` variables every style may use.
    private static final String THEME_CSS = "/assets/css/blue.css";
    /// The light brightness layer that also contributes `-monet-*` variables.
    private static final String BRIGHTNESS_CSS = "/assets/css/brightness-light.css";
    /// The shared component stylesheet that contributes `-monet-*` variables.
    private static final String ROOT_CSS = "/assets/css/root.css";

    /// Properties a style may set; anything else risks diverging content between styles.
    private static final @Unmodifiable Set<String> ALLOWED_PROPERTIES = Set.of(
            "-fx-background-color",
            "-fx-background-insets",
            "-fx-background-radius",
            "-fx-border-color",
            "-fx-border-insets",
            "-fx-border-radius",
            "-fx-border-width",
            "-fx-padding",
            "-fx-spacing",
            "-fx-effect",
            "-fx-font-size",
            "-fx-font-weight",
            "-fx-fill",
            "-fx-min-height",
            "-fx-max-height",
            "-fx-pref-height",
            "-fx-pref-width",
            "-jfx-size",
            "-jfx-vertical-gap",
            "-jfx-radius",
            "-jfx-corner-radius",
            "-jfx-feedback-radius",
            "-jfx-feedback-insets",
            "-jfx-rippler-mask-arc"
    );

    /// Every selectable style parses and only adjusts the visual properties of the shared skeleton.
    @Test
    void stylesOnlyChangeVisualProperties() throws IOException {
        for (UiStyle style : UiStyle.values()) {
            if (style == UiStyle.DEFAULT)
                continue;

            for (Map.Entry<String, Map<String, String>> rule : parse(style).entrySet()) {
                for (String property : rule.getValue().keySet()) {
                    assertTrue(ALLOWED_PROPERTIES.contains(property),
                            () -> style + " sets non-visual property " + property + " in " + rule.getKey());
                }
            }
        }
    }

    /// Styles never declare their own custom properties, because `root.css` would not read them.
    ///
    /// An earlier revision defined `-style-*` variables that no other stylesheet consumed, so they
    /// silently did nothing. Any custom property in a style file is dead configuration.
    @Test
    void stylesDeclareNoDeadCustomProperties() throws IOException {
        for (UiStyle style : UiStyle.values()) {
            if (style == UiStyle.DEFAULT)
                continue;

            for (Map.Entry<String, Map<String, String>> rule : parse(style).entrySet()) {
                for (String property : rule.getValue().keySet()) {
                    assertFalse(property.startsWith("-style-"),
                            () -> style + " defines unused custom property " + property + " in " + rule.getKey());
                }
            }
        }
    }

    /// All styles declare exactly the same selectors, and none of those rules is left empty.
    @Test
    void stylesShareIdenticalSkeleton() throws IOException {
        Map<String, Map<String, String>> baseline = parse(UiStyle.MATERIAL3);
        assertFalse(baseline.isEmpty(), "baseline style must not be empty");

        for (UiStyle style : UiStyle.values()) {
            if (style == UiStyle.DEFAULT || style == UiStyle.MATERIAL3)
                continue;

            Map<String, Map<String, String>> actual = parse(style);
            assertEquals(sortedKeys(baseline), sortedKeys(actual), () -> style + " changed the selector set");

            for (Map.Entry<String, Map<String, String>> rule : actual.entrySet()) {
                assertFalse(rule.getValue().isEmpty(),
                        () -> style + " left " + rule.getKey() + " without any declaration");
            }
        }
    }

    /// The default style must stay an empty overlay so it keeps the original launcher look.
    @Test
    void defaultStyleIsAnEmptyOverlay() throws IOException {
        assertTrue(parse(UiStyle.DEFAULT).isEmpty());
    }

    /// Styles reference only variables the theme layer defines, so nothing silently falls back.
    @Test
    void stylesReferenceDefinedThemeVariables() throws IOException {
        String theme = readResource(THEME_CSS) + readResource(BRIGHTNESS_CSS) + readResource(ROOT_CSS);
        for (UiStyle style : UiStyle.values()) {
            if (style == UiStyle.DEFAULT)
                continue;

            for (Map.Entry<String, Map<String, String>> rule : parse(style).entrySet()) {
                for (String value : rule.getValue().values()) {
                    for (String variable : value.split("[\\s,()]+")) {
                        if (!variable.startsWith("-monet-"))
                            continue;
                        assertTrue(theme.contains(variable + ":"),
                                () -> style + " uses undefined theme variable " + variable);
                    }
                }
            }
        }
    }

    /// Parses a style's stylesheet into ordered selector to property map pairs, ignoring comments.
    ///
    /// @param style the style whose classpath stylesheet should be read
    /// @return selectors mapped to their declared properties and literal values
    /// @throws IOException if the stylesheet resource cannot be read
    private static Map<String, Map<String, String>> parse(UiStyle style) throws IOException {
        String source = read(style);
        String stripped = stripComments(source);

        Map<String, Map<String, String>> rules = new LinkedHashMap<>();
        int position = 0;
        while (true) {
            int open = stripped.indexOf('{', position);
            if (open < 0)
                break;
            int close = stripped.indexOf('}', open);
            assertTrue(close > open, "unbalanced braces in " + style.stylesheet());

            String selectors = stripped.substring(position, open).trim();
            Map<String, String> declarations = parseDeclarations(stripped.substring(open + 1, close));
            for (String selector : selectors.split(",")) {
                String normalized = selector.trim().replaceAll("\\s+", " ");
                if (!normalized.isEmpty())
                    rules.put(normalized, declarations);
            }
            position = close + 1;
        }
        return rules;
    }

    /// Splits a declaration block into property names mapped to trimmed literal values.
    ///
    /// @param block the text between a rule's braces
    /// @return the declared properties in source order
    private static Map<String, String> parseDeclarations(String block) {
        Map<String, String> declarations = new LinkedHashMap<>();
        for (String declaration : block.split(";")) {
            int colon = declaration.indexOf(':');
            if (colon < 0)
                continue;
            String name = declaration.substring(0, colon).trim();
            String value = declaration.substring(colon + 1).trim();
            if (!name.isEmpty())
                declarations.put(name, value);
        }
        return declarations;
    }

    /// Removes block comments from a stylesheet, including multi-line license headers.
    ///
    /// @param source the raw stylesheet text
    /// @return the stylesheet text without comments
    private static String stripComments(String source) {
        StringBuilder result = new StringBuilder(source.length());
        int position = 0;
        while (true) {
            int start = source.indexOf("/*", position);
            if (start < 0) {
                result.append(source, position, source.length());
                return result.toString();
            }
            result.append(source, position, start);
            int end = source.indexOf("*/", start + 2);
            if (end < 0)
                return result.toString();
            position = end + 2;
        }
    }

    /// Returns the sorted selector names of a parsed stylesheet.
    private static Set<String> sortedKeys(Map<String, Map<String, String>> rules) {
        return new TreeSet<>(rules.keySet());
    }

    /// Reads a style's classpath resource as UTF-8 text.
    ///
    /// @param style the style whose stylesheet should be read
    /// @return the stylesheet contents
    /// @throws IOException if the resource is missing or unreadable
    private static String read(UiStyle style) throws IOException {
        return readResource(style.stylesheet());
    }

    /// Reads a classpath resource next to the style directory as UTF-8 text.
    ///
    /// @param path the absolute classpath resource path, such as `/assets/css/blue.css`
    /// @return the resource contents
    /// @throws IOException if the resource is missing or unreadable
    private static String readResource(String path) throws IOException {
        @Nullable InputStream input = UiStyle.class.getResourceAsStream(path);
        if (input == null)
            throw new IOException("Missing resource " + path);
        try (InputStream stream = input) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
