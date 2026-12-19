// SPDX-FileCopyrightText: Copyright (C) 2025 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.text.Font;
import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.util.Lazy;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jackhuang.hmcl.util.i18n.LocaleUtils;
import org.jackhuang.hmcl.util.io.JarUtils;
import org.jackhuang.hmcl.util.platform.SystemInfo;
import org.jackhuang.hmcl.util.platform.SystemUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

import static org.jackhuang.hmcl.application.SettingsApplication.settings;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Resolves and presents the launcher font using the persisted family preference or platform defaults.
@NotNullByDefault
public final class FontManager {

    /// File extensions accepted for user-provided font files.
    public static final @Unmodifiable List<String> FONT_EXTENSIONS = List.of("ttf", "otf", "woff");

    /// Font size used when loading font files.
    public static final double DEFAULT_FONT_SIZE = 12.0f;

    /// Lazily resolves a localized, legacy, or platform-default font; absence is allowed.
    private static final Lazy<@Nullable Font> DEFAULT_FONT = new Lazy<>(() -> {
        @Nullable Font font;

        // Recommended

        font = tryLoadLocalizedFont(Metadata.HMCL_LOCAL_HOME.resolve("font"));
        if (font != null)
            return font;

        font = tryLoadLocalizedFont(Metadata.HMCL_USER_HOME.resolve("font"));
        if (font != null)
            return font;

        // Legacy

        font = tryLoadDefaultFont(Metadata.HMCL_LOCAL_HOME);
        if (font != null)
            return font;

        font = tryLoadDefaultFont(Metadata.CURRENT_DIRECTORY);
        if (font != null)
            return font;

        font = tryLoadDefaultFont(Metadata.HMCL_USER_HOME);
        if (font != null)
            return font;

        @Nullable Path thisJar = JarUtils.thisJarPath();
        if (thisJar != null && thisJar.getParent() != null) {
            font = tryLoadDefaultFont(thisJar.getParent());
            if (font != null)
                return font;
        }

        // Default

        String fcMatchPattern;
        if (SystemInfo.isXdgPreferred()
                && !(fcMatchPattern = I18n.getLocale().getFcMatchPattern()).isEmpty())
            return findByFcMatch(fcMatchPattern);
        else
            return null;
    });

    /// Currently selected font, or null when the system font should be used.
    private static final ObjectProperty<@Nullable FontReference> font = new SimpleObjectProperty<>();

    static {
        updateFont();
        LOG.info("Font: " + (font.get() != null ? font.get().family() : "System"));
    }

    /// Recomputes the selected font from settings and environment overrides.
    private static void updateFont() {
        @Nullable String fontFamily = settings().launcherFontFamilyProperty().get();
        if (fontFamily == null)
            fontFamily = System.getProperty("hmcl.font.override");
        if (fontFamily == null)
            fontFamily = System.getenv("HMCL_FONT");

        if (fontFamily == null) {
            @Nullable Font defaultFont = DEFAULT_FONT.get();
            font.set(defaultFont != null ? new FontReference(defaultFont) : null);
        } else {
            font.set(new FontReference(fontFamily));
        }
    }

    /// Tries the supported conventional font filenames in one directory.
    ///
    /// @param dir directory containing optional font files
    /// @return the first successfully loaded font, or null when none can be loaded
    private static @Nullable Font tryLoadDefaultFont(Path dir) {
        for (String extension : FONT_EXTENSIONS) {
            Path path = dir.resolve("font." + extension);
            if (Files.isRegularFile(path)) {
                LOG.info("Load font file: " + path);
                try {
                    @Nullable Font font = Font.loadFont(path.toUri().toURL().toExternalForm(), DEFAULT_FONT_SIZE);
                    if (font != null) {
                        return font;
                    }
                } catch (MalformedURLException ignored) {
                }

                LOG.warning("Failed to load font " + path);
            }
        }

        return null;
    }

    /// Tries localized font files in the current locale's fallback order.
    ///
    /// @param dir directory containing localized font files
    /// @return the first successfully loaded font, or null when none can be loaded
    private static @Nullable Font tryLoadLocalizedFont(Path dir) {
        Map<String, Map<String, Path>> fontFiles = LocaleUtils.findAllLocalizedFiles(dir, "font", Set.copyOf(FONT_EXTENSIONS));
        if (fontFiles.isEmpty())
            return null;

        List<Locale> candidateLocales = I18n.getLocale().getCandidateLocales();

        for (Locale locale : candidateLocales) {
            @Nullable Map<String, Path> extToFiles = fontFiles.get(LocaleUtils.toLanguageKey(locale));
            if (extToFiles != null) {
                for (String ext : FONT_EXTENSIONS) {
                    @Nullable Path fontFile = extToFiles.get(ext);
                    if (fontFile != null) {
                        LOG.info("Load font file: " + fontFile);
                        try {
                            @Nullable Font font = Font.loadFont(
                                    fontFile.toAbsolutePath().normalize().toUri().toURL().toExternalForm(),
                                    DEFAULT_FONT_SIZE);
                            if (font != null)
                                return font;
                        } catch (MalformedURLException ignored) {
                        }

                        LOG.warning("Failed to load font " + fontFile);
                    }
                }
            }
        }

        return null;
    }

    /// Uses the platform's fontconfig matcher to find a preferred font.
    ///
    /// @param pattern fontconfig family pattern
    /// @return the matching font, or null when fontconfig is unavailable or no match can be loaded
    public static @Nullable Font findByFcMatch(String pattern) {
        @Nullable Path fcMatch = SystemUtils.which("fc-match");
        if (fcMatch == null)
            return null;

        try {
            String result = SystemUtils.run(fcMatch.toString(),
                    pattern,
                    "--format", "%{family}\\n%{file}").trim();
            String[] results = result.split("\\n");
            if (results.length != 2 || results[0].isEmpty() || results[1].isEmpty()) {
                LOG.warning("Unexpected output from fc-match: " + result);
                return null;
            }

            String family = results[0].trim();
            String path = results[1];

            Path file = Paths.get(path).toAbsolutePath().normalize();
            if (!Files.isRegularFile(file)) {
                LOG.warning("Font file does not exist: " + path);
                return null;
            }

            LOG.info("Load font file: " + path);
            Font @Nullable [] fonts = Font.loadFonts(file.toUri().toURL().toExternalForm(), DEFAULT_FONT_SIZE);
            if (fonts == null) {
                LOG.warning("Failed to load font from " + path);
                return null;
            } else if (fonts.length == 0) {
                LOG.warning("No fonts loaded from " + path);
                return null;
            }

            for (Font font : fonts) {
                if (font.getFamily().equalsIgnoreCase(family)) {
                    return font;
                }
            }

            if (family.indexOf(',') >= 0) {
                for (String candidateFamily : family.split(",")) {
                    for (Font font : fonts) {
                        if (font.getFamily().equalsIgnoreCase(candidateFamily)) {
                            return font;
                        }
                    }
                }
            }

            LOG.warning(String.format("Family '%s' not found in font file '%s'", family, path));
            return fonts[0];
        } catch (Throwable e) {
            LOG.warning("Failed to get default font with fc-match", e);
            return null;
        }
    }

    /// Returns the JavaFX property containing the selected font reference.
    ///
    /// @return the read-only font property; its value is null when the system font is used
    public static ReadOnlyObjectProperty<@Nullable FontReference> fontProperty() {
        return font;
    }

    /// Returns the selected font, or null when the system font should be used.
    public static @Nullable FontReference getFont() {
        return font.get();
    }

    /// Stores a preferred font family and refreshes the JavaFX font selection.
    ///
    /// @param fontFamily preferred family, or null to use the default font
    public static void setFontFamily(@Nullable String fontFamily) {
        settings().launcherFontFamilyProperty().set(fontFamily);
        updateFont();
    }

    /// Value object describing the family and optional style of a selected font.
    @NotNullByDefault
    public record FontReference(@NotNull String family, @Nullable String style) {
        /// Requires a nonnull family name.
        public FontReference {
            Objects.requireNonNull(family);
        }

        /// Creates a font reference with no explicit style.
        public FontReference(@NotNull String family) {
            this(family, null);
        }

        /// Creates a font reference from a JavaFX font.
        public FontReference(@NotNull Font font) {
            this(font.getFamily(), font.getStyle());
        }
    }

    /// Prevents instances of this static utility class.
    private FontManager() {
    }
}

