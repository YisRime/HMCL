// SPDX-FileCopyrightText: Copyright (C) 2025 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.theme;

import org.jackhuang.hmcl.application.ThemeApplication;
import com.sun.jna.Pointer;
import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.binding.ObjectBinding;
import javafx.beans.binding.ObjectExpression;
import javafx.beans.property.*;
import javafx.beans.value.ChangeListener;
import javafx.collections.SetChangeListener;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.scene.image.Image;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.BackgroundImage;
import javafx.scene.layout.BackgroundPosition;
import javafx.scene.layout.BackgroundRepeat;
import javafx.scene.layout.BackgroundSize;
import javafx.scene.layout.CornerRadii;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import org.glavo.monetfx.Brightness;
import org.glavo.monetfx.ColorScheme;
import org.glavo.monetfx.ColorRole;
import org.glavo.monetfx.ColorStyle;
import org.glavo.monetfx.Contrast;
import org.glavo.monetfx.beans.property.ColorSchemeProperty;
import org.glavo.monetfx.beans.property.ReadOnlyColorSchemeProperty;
import org.glavo.monetfx.beans.property.SimpleColorSchemeProperty;
import org.glavo.url.WebURL;
import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.application.SettingsApplication;
import org.jackhuang.hmcl.theme.*;
import org.jackhuang.hmcl.ui.binding.LauncherSettingValues;
import org.jackhuang.hmcl.ui.image.ImageLoaders;
import org.jackhuang.hmcl.setting.BackgroundType;
import org.jackhuang.hmcl.setting.LauncherSettings;
import org.jackhuang.hmcl.setting.ThemeColorType;
import org.jackhuang.hmcl.task.CacheFileTask;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.MacOSNativeUtils;
import org.jackhuang.hmcl.ui.WindowsNativeUtils;
import org.jackhuang.hmcl.util.MathUtils;
import org.jackhuang.hmcl.util.platform.NativeUtils;
import org.jackhuang.hmcl.util.platform.OSVersion;
import org.jackhuang.hmcl.util.platform.OperatingSystem;
import org.jackhuang.hmcl.util.platform.SystemInfo;
import org.jackhuang.hmcl.util.platform.windows.Dwmapi;
import org.jackhuang.hmcl.util.platform.windows.WinConstants;
import org.jackhuang.hmcl.util.platform.windows.WinTypes;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.jackhuang.hmcl.ui.binding.LauncherSettingsBindings.settings;
import static org.jackhuang.hmcl.ui.FXUtils.newBuiltinImage;
import static org.jackhuang.hmcl.util.io.FileUtils.getExtension;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Provides the current launcher MonetFX theme and derived color bindings.
@NotNullByDefault
public final class Themes {
    /// The stage property retaining the listener for native appearance updates and marking completed registration.
    private static final String NATIVE_DARK_MODE_LISTENER = "Themes.applyNativeDarkMode.listener";

    /// The seed color extracted from the last loaded wallpaper image.
    private static final ReadOnlyObjectWrapper<@Nullable ThemeColor> wallpaperThemeColor = new ReadOnlyObjectWrapper<>();

    /// Returns a condition context using the current UI-aware system brightness.
    public static ThemeResolveContext currentResolveContext() {
        return ThemeResolveContext.current(
                ThemeEnvironment.getThemeConditionBrightness(SettingsApplication.settings()));
    }

    /// The resolved launcher theme used to build the current MonetFX color scheme.
    private static final ObjectExpression<ResolvedTheme> theme = new ObjectBinding<>() {
        {
            List<Observable> observables = new ArrayList<>();

            observables.add(settings().selectedThemeProperty());
            observables.add(settings().getThemeAppearanceOverrides());
            observables.add(settings().themeBrightnessModeProperty());
            observables.add(settings().customThemeColorProperty());
            observables.add(settings().themeColorTypeProperty());
            observables.add(settings().themeColorStyleProperty());
            observables.add(settings().backgroundTypeProperty());
            observables.add(settings().customBackgroundImagePathProperty());
            observables.add(settings().customBackgroundPaintProperty());
            observables.add(wallpaperThemeColor);
            if (FXUtils.DARK_MODE != null) {
                observables.add(FXUtils.DARK_MODE);
            }
            if (FXUtils.ACCENT_COLOR != null) {
                observables.add(FXUtils.ACCENT_COLOR);
            }
            bind(observables.toArray(new Observable[0]));
        }

        /// Returns the configured MonetFX color style.
        private ColorStyle getColorStyle() {
            if (settings().getThemeAppearanceOverrides().contains(LauncherSettings.THEME_APPEARANCE_COLOR_STYLE)) {
                return Objects.requireNonNullElse(
                        settings().themeColorStyleProperty().get(),
                        ResolvedTheme.DEFAULT.colorStyle());
            }
            try {
                return Objects.requireNonNullElse(
                        ThemeApplication.resolveCurrentThemeColorStyle(Themes.currentResolveContext()),
                        ResolvedTheme.DEFAULT.colorStyle());
            } catch (IOException | RuntimeException e) {
                return ResolvedTheme.DEFAULT.colorStyle();
            }
        }

        /// Returns the configured MonetFX contrast.
        private Contrast getContrast() {
            try {
                return Objects.requireNonNullElse(
                        ThemeApplication.resolveCurrentThemeContrast(Themes.currentResolveContext()),
                        ResolvedTheme.DEFAULT.contrast());
            } catch (IOException | RuntimeException e) {
                return ResolvedTheme.DEFAULT.contrast();
            }
        }

        /// Computes the resolved launcher theme.
        @Override
        protected ResolvedTheme computeValue() {
            return new ResolvedTheme(resolveCurrentThemeColor(), getCurrentBrightness(), getColorStyle(), getContrast());
        }
    };

    /// Returns the effective theme color for the current launcher settings.
    static ThemeColor resolveCurrentThemeColor() {
        ThemeColor fallback = settings().getThemeAppearanceOverrides().contains(LauncherSettings.THEME_APPEARANCE_COLOR)
                ? Objects.requireNonNullElse(settings().customThemeColorProperty().get(), ThemeColor.DEFAULT)
                : ThemeColor.DEFAULT;
        ThemeResolveContext context = Themes.currentResolveContext();
        BackgroundType backgroundType;
        try {
            backgroundType = ThemeApplication.resolveCurrentBackground(context).type();
        } catch (IOException | RuntimeException e) {
            backgroundType = BackgroundType.DEFAULT;
        }
        return resolveThemeColor(
                fallback,
                settings().getThemeAppearanceOverrides().contains(LauncherSettings.THEME_APPEARANCE_COLOR)
                        ? Objects.requireNonNullElse(settings().themeColorTypeProperty().get(), ThemeColorType.DEFAULT)
                        : null,
                backgroundType,
                context);
    }

    /// Resolves a Monet seed color from configured theme color and background sources.
    static ThemeColor resolveThemeColor(
            ThemeColor fallback,
            @Nullable ThemeColorType themeColorType,
            BackgroundType backgroundType,
            ThemeResolveContext context) {
        Objects.requireNonNull(fallback);
        Objects.requireNonNull(backgroundType);
        Objects.requireNonNull(context);

        if (themeColorType == null) {
            try {
                return resolveThemeColorSource(
                        fallback,
                        ThemeApplication.resolveCurrentThemeColorSource(context),
                        backgroundType);
            } catch (IOException | RuntimeException e) {
                return fallback;
            }
        }
        return switch (themeColorType) {
            case DEFAULT -> ThemeColor.DEFAULT;
            case SYSTEM -> getSystemThemeColor();
            case CUSTOM -> fallback;
            case BACKGROUND -> resolveWallpaperThemeColor(fallback, backgroundType);
        };
    }

    /// Resolves a theme-pack color source into a concrete Monet seed color.
    private static ThemeColor resolveThemeColorSource(
            ThemeColor fallback,
            @Nullable ThemeColorSource source,
            BackgroundType backgroundType) {
        if (source == null) {
            return fallback;
        }
        if (source instanceof ThemeColorSource.Default) {
            return ThemeColor.DEFAULT;
        }
        if (source instanceof ThemeColorSource.Custom custom) {
            return custom.color();
        }
        return resolveWallpaperThemeColor(fallback, backgroundType);
    }

    /// Resolves the Monet seed color represented by the effective wallpaper.
    private static ThemeColor resolveWallpaperThemeColor(ThemeColor fallback, BackgroundType backgroundType) {
        if (backgroundType == BackgroundType.THEME_COLOR) {
            return ThemeColor.DEFAULT;
        }
        @Nullable ThemeColor loadedWallpaperColor = wallpaperThemeColor.get();
        if (loadedWallpaperColor != null) {
            return loadedWallpaperColor;
        }
        return getBackgroundThemeColor(fallback);
    }

    /// Returns a Monet seed color extracted from the current background when possible.
    private static ThemeColor getBackgroundThemeColor(ThemeColor fallback) {
        try {
            ResolvedBackground background =
                    ThemeApplication.resolveCurrentBackground(Themes.currentResolveContext());
            return switch (background.type()) {
                case CUSTOM -> getImageThemeColor(background.imagePath(), background.imageResource(), fallback);
                case BUILTIN -> BuiltinBackground.fromIdOrFallback(background.builtinBackgroundId()).themeColor();
                case PAINT -> ThemeColorValues.paint(background.paint(), null) instanceof Color color
                        ? Objects.requireNonNull(ThemeColorValues.fromColor(color))
                        : fallback;
                case THEME_COLOR -> ThemeColor.DEFAULT;
                case DEFAULT, NETWORK -> fallback;
            };
        } catch (IOException | RuntimeException e) {
            return fallback;
        }
    }

    /// Returns a Monet seed color extracted from the current custom background image.
    private static ThemeColor getImageThemeColor(
            @Nullable Path imageFile,
            @Nullable ThemePackResource imageResource,
            ThemeColor fallback) {
        if (imageResource != null) {
            try {
                return WallpaperColorExtractor.extract(imageResource, fallback);
            } catch (IOException | RuntimeException e) {
                return fallback;
            }
        }

        if (imageFile == null) {
            return fallback;
        }

        try {
            if (!Files.isRegularFile(imageFile)) {
                return fallback;
            }
            return WallpaperColorExtractor.extract(imageFile, fallback);
        } catch (IOException | RuntimeException e) {
            return fallback;
        }
    }

    /// The current MonetFX color scheme generated from [#theme].
    private static final ColorSchemeProperty colorScheme = new SimpleColorSchemeProperty();

    /// Whether the current color scheme uses dark brightness.
    private static final BooleanBinding darkMode = Bindings.createBooleanBinding(
            () -> colorScheme.get().getBrightness() == Brightness.DARK,
            colorScheme
    );

    /// Whether the current color scheme brightness is inherited from system.
    private static final ReadOnlyBooleanWrapper autoBrightness = new ReadOnlyBooleanWrapper();

    /// The current JavaFX launcher background and its node opacity.
    private static final ReadOnlyObjectWrapper<LauncherBackground> background = new ReadOnlyObjectWrapper<>(
            new LauncherBackground(
                    new Background(new BackgroundFill(Color.WHITE, CornerRadii.EMPTY, Insets.EMPTY)),
                    1.0));

    /// The last loaded background source used to rebuild the JavaFX background without reloading images.
    private static @Nullable LoadedBackground loadedBackground;

    /// Current background load generation used to ignore obsolete asynchronous updates.
    private static int backgroundLoadGeneration = 0;

    /// Whether JavaFX background loading has been requested by the UI.
    private static boolean backgroundUpdatesStarted = false;

    /// Whether theme application is already installing a preloaded background.
    private static boolean suppressBackgroundRefresh = false;

    /// A loaded JavaFX background source and the wallpaper color extracted while loading it.
    private sealed interface LoadedBackground {
        /// Returns the loaded JavaFX background and its node opacity.
        LauncherBackground background();

        /// Returns whether this background is the configured fallback background.
        boolean fallbackBackground();

        /// Returns the seed color extracted from the actual wallpaper image, or `null` when unavailable.
        @Nullable ThemeColor wallpaperThemeColor();

        /// A loaded image background.
        ///
        /// @param background          the loaded JavaFX background
        /// @param image               the loaded image source
        /// @param wallpaperThemeColor the seed color extracted from [#image], or `null` when unavailable
        /// @param fallbackBackground  whether this background is the configured fallback background
        record Image(
                LauncherBackground background,
                javafx.scene.image.Image image,
                @Nullable ThemeColor wallpaperThemeColor,
                boolean fallbackBackground) implements LoadedBackground {
            /// Creates a loaded image background.
            ///
            /// @param background          the loaded JavaFX background
            /// @param image               the loaded image source
            /// @param wallpaperThemeColor the seed color extracted from [#image], or `null` when unavailable
            /// @param fallbackBackground  whether this background is the configured fallback background
            public Image {
                Objects.requireNonNull(background);
                Objects.requireNonNull(image);
            }
        }

        /// A loaded fixed-paint background.
        ///
        /// @param background          the loaded JavaFX background
        /// @param paint               the paint source, or `null` for the launcher default paint
        /// @param wallpaperThemeColor the seed color represented by [#paint], or `null` when unavailable
        /// @param fallbackBackground  whether this background is the configured fallback background
        record Paint(
                LauncherBackground background,
                @Nullable javafx.scene.paint.Paint paint,
                @Nullable ThemeColor wallpaperThemeColor,
                boolean fallbackBackground) implements LoadedBackground {
            /// Creates a loaded fixed-paint background.
            ///
            /// @param background          the loaded JavaFX background
            /// @param paint               the paint source, or `null` for the launcher default paint
            /// @param wallpaperThemeColor the seed color represented by [#paint], or `null` when unavailable
            /// @param fallbackBackground  whether this background is the configured fallback background
            public Paint {
                Objects.requireNonNull(background);
            }
        }

        /// A loaded background whose paint follows the current theme color scheme.
        ///
        /// @param background         the loaded JavaFX background
        /// @param fallbackBackground whether this background is the configured fallback background
        record ThemeColorFill(
                LauncherBackground background,
                boolean fallbackBackground) implements LoadedBackground {
            /// Creates a loaded theme-color background.
            ///
            /// @param background         the loaded JavaFX background
            /// @param fallbackBackground whether this background is the configured fallback background
            public ThemeColorFill {
                Objects.requireNonNull(background);
            }

            @Override
            public @Nullable ThemeColor wallpaperThemeColor() {
                return null;
            }
        }
    }

    static {
        Supplier<@Nullable Brightness> effectiveBrightnessSupplier = () -> {
            try {
                return ThemeApplication.resolveCurrentThemeBrightness(Themes.currentResolveContext());
            } catch (IOException | RuntimeException e) {
                return null;
            }
        };
        InvalidationListener autoBrightnessListener = o -> {
            boolean auto;
            if (settings().getThemeAppearanceOverrides().contains(LauncherSettings.THEME_APPEARANCE_BRIGHTNESS_MODE)) {
                String val = settings().themeBrightnessModeProperty().get();
                auto = val == null || switch (val.trim().toLowerCase(Locale.ROOT)) {
                    case "light", "dark" -> false;
                    default -> true;
                };
            } else {
                auto = effectiveBrightnessSupplier.get() == null;
            }
            autoBrightness.set(auto);
        };
        settings().selectedThemeProperty().addListener(autoBrightnessListener);
        settings().getThemeAppearanceOverrides().addListener(autoBrightnessListener);
        settings().themeBrightnessModeProperty().addListener(autoBrightnessListener);
        settings().backgroundTypeProperty().addListener(autoBrightnessListener);
        if (FXUtils.DARK_MODE != null) {
            FXUtils.DARK_MODE.addListener(autoBrightnessListener);
        }
        autoBrightnessListener.invalidated(null);

        ChangeListener<ResolvedTheme> listener = (observable, oldValue, newValue) -> {
            if (!Objects.equals(oldValue, newValue)) {
                colorScheme.set(ThemeColorValues.toColorScheme(newValue));
            }
        };
        colorScheme.set(ThemeColorValues.toColorScheme(theme.get()));
        theme.addListener(listener);

        InvalidationListener backgroundListener = ignored -> {
            if (backgroundUpdatesStarted && !suppressBackgroundRefresh) {
                refreshBackground();
            }
        };
        settings().selectedThemeProperty().addListener(backgroundListener);
        settings().getThemeAppearanceOverrides().addListener((SetChangeListener<String>) change -> {
            String setting = change.wasAdded() ? change.getElementAdded() : change.getElementRemoved();
            switch (setting) {
                case LauncherSettings.THEME_APPEARANCE_BRIGHTNESS_MODE,
                     LauncherSettings.THEME_APPEARANCE_BACKGROUND ->
                        backgroundListener.invalidated(settings().getThemeAppearanceOverrides());
                case LauncherSettings.THEME_APPEARANCE_BACKGROUND_OPACITY -> refreshBackgroundOpacity();
                default -> {
                }
            }
        });
        settings().backgroundTypeProperty().addListener(backgroundListener);
        settings().builtinBackgroundIdProperty().addListener(backgroundListener);
        settings().customBackgroundImagePathProperty().addListener(backgroundListener);
        settings().networkBackgroundImageUrlProperty().addListener(backgroundListener);
        settings().networkBackgroundImageCachePolicyProperty().addListener(backgroundListener);
        settings().customBackgroundPaintProperty().addListener(backgroundListener);
        settings().backgroundOpacityProperty().addListener(ignored -> refreshBackgroundOpacity());
        settings().backgroundFallbackTypeProperty().addListener(ignored -> refreshFallbackBackground());
        settings().backgroundFallbackPaintProperty().addListener(ignored -> refreshFallbackBackground());
        settings().themeBrightnessModeProperty().addListener(backgroundListener);
        if (FXUtils.DARK_MODE != null) {
            FXUtils.DARK_MODE.addListener(backgroundListener);
        }
        colorSchemeProperty().addListener(ignored -> refreshThemeColorBackground());
    }

    /// Returns the brightness used for resolving theme conditions without reading the selected theme's brightness value.
    ///
    /// @return the brightness used by theme condition matching
    public static Brightness getThemeConditionBrightness() {
        return ThemeEnvironment.getThemeConditionBrightness(org.jackhuang.hmcl.application.SettingsApplication.settings());
    }

    /// Returns the effective brightness from launcher, theme, and system settings.
    ///
    /// @return the effective launcher brightness
    public static Brightness getCurrentBrightness() {
        Brightness contextBrightness = getThemeConditionBrightness();
        if (!settings().getThemeAppearanceOverrides().contains(LauncherSettings.THEME_APPEARANCE_BRIGHTNESS_MODE)) {
            try {
                return Objects.requireNonNullElse(
                        ThemeApplication.resolveCurrentThemeBrightness(ThemeResolveContext.current(contextBrightness)),
                        contextBrightness);
            } catch (IOException | RuntimeException ignored) {
            }
        }
        return contextBrightness;
    }

    /// Returns the current operating system accent color, or the launcher default when unavailable.
    public static ThemeColor getSystemThemeColor() {
        return ThemeEnvironment.getSystemThemeColor();
    }

    /// Returns the current resolved launcher theme.
    public static ResolvedTheme getTheme() {
        return theme.get();
    }

    /// Returns the current MonetFX color scheme property.
    public static ReadOnlyColorSchemeProperty colorSchemeProperty() {
        return colorScheme;
    }

    /// Returns the current MonetFX color scheme.
    public static ColorScheme getColorScheme() {
        return colorScheme.get();
    }

    /// Returns the current JavaFX launcher background and node opacity property.
    public static ReadOnlyObjectProperty<LauncherBackground> backgroundProperty() {
        startBackgroundUpdates();
        return background.getReadOnlyProperty();
    }

    /// Returns whether applying a theme should wait for its background before changing settings.
    public static boolean shouldWaitForThemeBackground() {
        return backgroundUpdatesStarted && getBackgroundLoadPolicy() == BackgroundLoadPolicy.WAIT_FOR_BACKGROUND;
    }

    /// Creates a task that applies one theme and waits for its background when requested.
    ///
    /// @param themePack the installed theme pack
    /// @param theme     the selected theme
    /// @return the task applying the theme
    public static Task<Void> applyTheme(InstalledThemePack themePack, Theme theme) {
        Objects.requireNonNull(themePack);
        Objects.requireNonNull(theme);

        if (!backgroundUpdatesStarted || getBackgroundLoadPolicy() != BackgroundLoadPolicy.WAIT_FOR_BACKGROUND) {
            return Task.runAsync(FXExecutors.executor(), () -> ThemeApplication.apply(themePack, theme));
        }

        ThemeResolveContext context = ThemeResolveContext.current(ThemeEnvironment.getAutomaticBrightness());
        return Task.supplyAsync(Schedulers.io(), () -> loadBackground(themePack, theme, context))
                .thenAcceptAsync(FXExecutors.executor(), loadedBackground -> {
                    suppressBackgroundRefresh = true;
                    try {
                        ThemeApplication.apply(themePack, theme);
                        applyLoadedBackground(loadedBackground, ++backgroundLoadGeneration);
                    } finally {
                        suppressBackgroundRefresh = false;
                    }
                });
    }

    /// Starts JavaFX launcher background loading when the UI first requests it.
    private static void startBackgroundUpdates() {
        if (!backgroundUpdatesStarted) {
            backgroundUpdatesStarted = true;
            if (getBackgroundLoadPolicy() == BackgroundLoadPolicy.WAIT_FOR_BACKGROUND) {
                loadInitialBackground();
            } else {
                refreshBackground();
            }
        }
    }

    /// Returns the configured launcher background loading policy.
    private static BackgroundLoadPolicy getBackgroundLoadPolicy() {
        try {
            return ThemeApplication.resolveCurrentBackgroundLoadPolicy();
        } catch (RuntimeException e) {
            return BackgroundLoadPolicy.WAIT_FOR_BACKGROUND;
        }
    }

    /// Loads the initial JavaFX launcher background synchronously before the UI uses it.
    private static void loadInitialBackground() {
        final int currentGeneration = ++backgroundLoadGeneration;
        applyLoadedBackground(loadBackground(), currentGeneration);
    }

    /// Refreshes the current JavaFX launcher background asynchronously.
    public static void refreshBackground() {
        final int currentGeneration = ++backgroundLoadGeneration;
        if (getBackgroundLoadPolicy() == BackgroundLoadPolicy.SHOW_FALLBACK_WHILE_LOADING) {
            applyLoadedBackground(loadFallbackBackground(), currentGeneration);
        }
        Task.supplyAsync(Schedulers.io(), Themes::loadBackground)
                .setName("Update background")
                .whenCompleteAsync(FXExecutors.executor(), (newLoadedBackground, exception) -> {
                    if (exception == null) {
                        applyLoadedBackground(newLoadedBackground, currentGeneration);
                    } else {
                        LOG.warning("Failed to update background", exception);
                    }
                }).start();
    }

    /// Applies one loaded background when it is still the newest requested update.
    private static void applyLoadedBackground(LoadedBackground newLoadedBackground, int generation) {
        if (backgroundLoadGeneration != generation) {
            return;
        }

        loadedBackground = newLoadedBackground;
        background.set(newLoadedBackground.background());
        wallpaperThemeColor.set(newLoadedBackground.wallpaperThemeColor());
    }

    /// Loads the current JavaFX launcher background.
    private static LoadedBackground loadBackground() {
        @Nullable LoadedBackground loaded = tryLoadBackground();
        return loaded != null ? loaded : loadFallbackBackground();
    }

    /// Loads the background that will become effective after applying the given theme.
    private static LoadedBackground loadBackground(
            InstalledThemePack themePack,
            Theme theme,
            ThemeResolveContext context) {
        try {
            ResolvedBackground resolved = ThemeApplication.resolveBackgroundAfterApplyingTheme(
                    themePack,
                    theme,
                    context);
            @Nullable LoadedBackground loaded = tryCreateResolvedBackground(resolved, false);
            if (loaded != null) {
                return loaded;
            }
        } catch (IOException | RuntimeException e) {
            LOG.warning("Couldn't load theme background before applying theme", e);
        }
        return loadFallbackBackground(theme, context);
    }

    /// Attempts to load the configured JavaFX launcher background.
    private static @Nullable LoadedBackground tryLoadBackground() {
        try {
            return tryCreateResolvedBackground(
                    ThemeApplication.resolveCurrentBackground(Themes.currentResolveContext()),
                    false);
        } catch (IOException | RuntimeException e) {
            LOG.warning("Couldn't resolve background", e);
            return null;
        }
    }

    /// Creates a JavaFX launcher background from a resolved theme-pack background.
    private static @Nullable LoadedBackground tryCreateResolvedBackground(
            ResolvedBackground resolvedBackground,
            boolean fallbackBackground) {
        @Nullable Image image = null;
        @Nullable ThemeColor imageThemeColor = null;
        switch (resolvedBackground.type()) {
            case CUSTOM:
                @Nullable ThemePackResource imageResource = resolvedBackground.imageResource();
                if (imageResource != null) {
                    try {
                        image = ImageLoaders.DEFAULT.load(imageResource.openStream(), imageResource.name());
                    } catch (Exception e) {
                        LOG.warning("Couldn't load background image", e);
                    }
                } else if (resolvedBackground.imagePath() != null) {
                    Path imagePath = resolvedBackground.imagePath();
                    try {
                        image = Files.isDirectory(imagePath)
                                ? randomImageIn(imagePath)
                                : tryLoadImage(imagePath);
                    } catch (Exception e) {
                        LOG.warning("Couldn't load background image", e);
                    }
                }
                break;
            case NETWORK:
                @Nullable String networkBackgroundImageUrl = resolvedBackground.networkImageUrl();
                if (networkBackgroundImageUrl != null) {
                    try {
                        image = loadNetworkBackgroundImage(
                                networkBackgroundImageUrl,
                                resolvedBackground.networkImageCachePolicy());
                    } catch (Exception e) {
                        LOG.warning("Couldn't load background image", e);
                    }
                }
                break;
            case BUILTIN:
                BuiltinBackground builtinBackground =
                        BuiltinBackground.fromIdOrFallback(resolvedBackground.builtinBackgroundId());
                image = loadBuiltinBackgroundImage(builtinBackground.id());
                imageThemeColor = builtinBackground.themeColor();
                break;
            case PAINT:
                @Nullable Paint paint = ThemeColorValues.paint(resolvedBackground.paint(), null);
                return new LoadedBackground.Paint(
                        createPaintBackground(paint, resolvedBackground.opacity()),
                        paint,
                        paint instanceof Color color ? ThemeColorValues.fromColor(color) : null,
                        fallbackBackground);
            case THEME_COLOR:
                ResolvedTheme appearanceTheme = resolvedBackground.appearanceTheme();
                Paint themePaint = appearanceTheme == null
                        ? getColorScheme().getColor(ColorRole.SURFACE_CONTAINER)
                        : ThemeColorValues.toColorScheme(appearanceTheme).getColor(ColorRole.SURFACE_CONTAINER);
                return new LoadedBackground.ThemeColorFill(
                        createPaintBackground(themePaint, resolvedBackground.opacity()),
                        fallbackBackground);
            case DEFAULT:
                image = loadLocalDefaultBackgroundImage();
                if (image == null) {
                    image = loadBuiltinBackgroundImage(BuiltinBackground.FALLBACK.id());
                    imageThemeColor = BuiltinBackground.FALLBACK.themeColor();
                }
                break;
        }
        if (image == null) {
            return null;
        }
        return new LoadedBackground.Image(
                createBackgroundWithOpacity(image, resolvedBackground.opacity()),
                image,
                imageThemeColor != null ? imageThemeColor : extractWallpaperThemeColor(image),
                fallbackBackground);
    }

    /// Loads the deterministic fallback background configured by launcher settings.
    private static LoadedBackground loadFallbackBackground() {
        try {
            @Nullable LoadedBackground loaded = tryCreateResolvedBackground(
                    ThemeApplication.resolveCurrentBackgroundFallback(Themes.currentResolveContext()),
                    true);
            if (loaded != null) {
                return loaded;
            }
        } catch (IOException | RuntimeException e) {
            LOG.warning("Couldn't resolve fallback background", e);
        }

        Image image = loadBuiltinBackgroundImage(BuiltinBackground.FALLBACK.id());
        return new LoadedBackground.Image(
                createBackgroundWithOpacity(image, getLoadedBackgroundOpacity(true)),
                image,
                BuiltinBackground.FALLBACK.themeColor(),
                true);
    }

    /// Loads the fallback background used while applying a not-yet-selected theme.
    private static LoadedBackground loadFallbackBackground(Theme theme, ThemeResolveContext context) {
        double opacity = 1.0;
        ThemeAppearance appearance = theme.resolve(context);
        @Nullable ThemeBackgroundSettings background = appearance.background();
        if (background != null && background.opacity() != null) {
            opacity = background.opacity();
        }

        BackgroundType fallbackType = Objects.requireNonNullElse(
                settings().backgroundFallbackTypeProperty().get(),
                BackgroundType.BUILTIN);
        ResolvedBackground resolvedBackground = switch (fallbackType) {
            case PAINT -> new ResolvedBackground(
                    BackgroundType.PAINT,
                    null,
                    null,
                    null,
                    null,
                    null,
                    LauncherSettingValues.paintText(settings().backgroundFallbackPaintProperty().get()),
                    null,
                    opacity);
            case THEME_COLOR -> new ResolvedBackground(
                    BackgroundType.THEME_COLOR,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    appearance.toResolvedTheme(context),
                    opacity);
            case DEFAULT, BUILTIN, CUSTOM, NETWORK -> new ResolvedBackground(
                    BackgroundType.BUILTIN,
                    BuiltinBackground.FALLBACK.id(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    opacity);
        };
        @Nullable LoadedBackground loaded = tryCreateResolvedBackground(resolvedBackground, true);
        if (loaded != null) {
            return loaded;
        }

        Image image = loadBuiltinBackgroundImage(BuiltinBackground.FALLBACK.id());
        return new LoadedBackground.Image(
                createBackgroundWithOpacity(image, opacity),
                image,
                BuiltinBackground.FALLBACK.themeColor(),
                true);
    }

    /// Updates the background paint when the background explicitly follows the current color scheme.
    private static void refreshThemeColorBackground() {
        if (!backgroundUpdatesStarted) {
            return;
        }
        @Nullable LoadedBackground loaded = loadedBackground;
        if (loaded instanceof LoadedBackground.ThemeColorFill themeColorFill) {
            LauncherBackground newBackground =
                    createThemeColorBackground(getLoadedBackgroundOpacity(loaded.fallbackBackground()));
            loadedBackground = new LoadedBackground.ThemeColorFill(newBackground, themeColorFill.fallbackBackground());
            background.set(newBackground);
        }
    }

    /// Rebuilds the current fallback background after fallback settings change.
    private static void refreshFallbackBackground() {
        if (!backgroundUpdatesStarted) {
            return;
        }
        @Nullable LoadedBackground loaded = loadedBackground;
        if (loaded != null && loaded.fallbackBackground()) {
            LoadedBackground fallback = loadFallbackBackground();
            loadedBackground = fallback;
            background.set(fallback.background());
            wallpaperThemeColor.set(fallback.wallpaperThemeColor());
        }
    }

    /// Rebuilds the current JavaFX background after opacity changes without reloading its source.
    private static void refreshBackgroundOpacity() {
        if (!backgroundUpdatesStarted) {
            return;
        }
        @Nullable LoadedBackground loaded = loadedBackground;
        if (loaded == null) {
            return;
        }

        double opacity = getLoadedBackgroundOpacity(loaded.fallbackBackground());
        LoadedBackground refreshed;
        if (loaded instanceof LoadedBackground.Image imageBackground) {
            refreshed = new LoadedBackground.Image(
                    new LauncherBackground(
                            imageBackground.background().background(),
                            MathUtils.clamp(opacity, 0., 1.)),
                    imageBackground.image(),
                    imageBackground.wallpaperThemeColor(),
                    imageBackground.fallbackBackground());
        } else if (loaded instanceof LoadedBackground.ThemeColorFill themeColorFill) {
            refreshed = new LoadedBackground.ThemeColorFill(
                    new LauncherBackground(
                            themeColorFill.background().background(),
                            MathUtils.clamp(opacity, 0., 1.)),
                    themeColorFill.fallbackBackground());
        } else if (loaded instanceof LoadedBackground.Paint paintBackground) {
            refreshed = new LoadedBackground.Paint(
                    new LauncherBackground(
                            paintBackground.background().background(),
                            MathUtils.clamp(opacity, 0., 1.)),
                    paintBackground.paint(),
                    paintBackground.wallpaperThemeColor(),
                    paintBackground.fallbackBackground());
        } else {
            return;
        }

        loadedBackground = refreshed;
        background.set(refreshed.background());
    }

    /// Resolves the opacity for the currently loaded primary or fallback background.
    private static double getLoadedBackgroundOpacity(boolean fallbackBackground) {
        try {
            return fallbackBackground
                    ? ThemeApplication.resolveCurrentBackgroundFallback(Themes.currentResolveContext()).opacity()
                    : ThemeApplication.resolveCurrentBackground(Themes.currentResolveContext()).opacity();
        } catch (IOException | RuntimeException e) {
            double configured = settings().backgroundOpacityProperty().get();
            return settings().getThemeAppearanceOverrides().contains(LauncherSettings.THEME_APPEARANCE_BACKGROUND_OPACITY) && Double.isFinite(configured)
                    ? MathUtils.clamp(configured, 0., 1.)
                    : 1.0;
        }
    }

    /// Extracts a seed color from a loaded wallpaper image.
    private static @Nullable ThemeColor extractWallpaperThemeColor(Image image) {
        try {
            ThemeColor fallback = !settings().getThemeAppearanceOverrides().contains(LauncherSettings.THEME_APPEARANCE_COLOR)
                    ? ThemeColor.DEFAULT
                    : Objects.requireNonNullElse(settings().customThemeColorProperty().get(), ThemeColor.DEFAULT);
            return WallpaperColorExtractor.extract(image, fallback);
        } catch (RuntimeException e) {
            LOG.warning("Couldn't extract theme color from background image", e);
            return null;
        }
    }

    /// Loads one remote background image using the requested cache policy.
    private static Image loadNetworkBackgroundImage(
            String url,
            @Nullable NetworkBackgroundImageCachePolicy cachePolicy) throws Exception {
        if (cachePolicy == NetworkBackgroundImageCachePolicy.DISABLED) {
            return ImageLoaders.DEFAULT.load(WebURL.parseBrowserInput(url));
        }
        return ImageLoaders.DEFAULT.load(new CacheFileTask(url).run());
    }

    /// Creates a JavaFX paint background with a separately stored node opacity.
    private static LauncherBackground createPaintBackground(@Nullable Paint paint, double opacity) {
        return new LauncherBackground(
                new Background(new BackgroundFill(
                        Objects.requireNonNullElse(paint, Color.WHITE),
                        CornerRadii.EMPTY,
                        Insets.EMPTY)),
                MathUtils.clamp(opacity, 0., 1.));
    }

    /// Creates a JavaFX background from the current theme color scheme surface container.
    private static LauncherBackground createThemeColorBackground(double opacity) {
        return createPaintBackground(getColorScheme().getColor(ColorRole.SURFACE_CONTAINER), opacity);
    }

    /// Creates a JavaFX image background with a separately stored node opacity.
    private static LauncherBackground createBackgroundWithOpacity(Image image, double opacity) {
        Background imageBackground = new Background(new BackgroundImage(
                image,
                BackgroundRepeat.NO_REPEAT,
                BackgroundRepeat.NO_REPEAT,
                BackgroundPosition.DEFAULT,
                new BackgroundSize(
                        BackgroundSize.AUTO,
                        BackgroundSize.AUTO,
                        false,
                        false,
                        false,
                        true)
        ));
        return new LauncherBackground(imageBackground, MathUtils.clamp(opacity, 0., 1.));
    }

    /// Loads a default launcher background image from local workspace files.
    private static @Nullable Image loadLocalDefaultBackgroundImage() {
        @Nullable Image image = randomImageIn(Metadata.HMCL_LOCAL_HOME.resolve("background"));
        if (image != null) {
            return image;
        }

        for (String extension : FXUtils.IMAGE_EXTENSIONS) {
            image = tryLoadImage(Metadata.HMCL_LOCAL_HOME.resolve("background." + extension));
            if (image != null) {
                return image;
            }
        }

        image = randomImageIn(Metadata.CURRENT_DIRECTORY.resolve("bg"));
        if (image != null) {
            return image;
        }

        for (String extension : FXUtils.IMAGE_EXTENSIONS) {
            image = tryLoadImage(Metadata.CURRENT_DIRECTORY.resolve("background." + extension));
            if (image != null) {
                return image;
            }
        }

        return null;
    }

    /// Loads one built-in launcher wallpaper by ID.
    private static Image loadBuiltinBackgroundImage(@Nullable String id) {
        String wallpaperId = BuiltinBackground.fromIdOrFallback(id).id();
        return newBuiltinImage("/assets/img/wallpapers/" + wallpaperId + ".jpg");
    }

    /// Loads a random readable image from a directory.
    private static @Nullable Image randomImageIn(Path imageDir) {
        if (!Files.isDirectory(imageDir)) {
            return null;
        }

        ArrayList<Path> candidates;
        try (Stream<Path> stream = Files.list(imageDir)) {
            candidates = stream
                    .filter(it -> FXUtils.IMAGE_EXTENSIONS.contains(getExtension(it).toLowerCase(Locale.ROOT)))
                    .filter(Files::isReadable)
                    .collect(Collectors.toCollection(ArrayList::new));
        } catch (IOException e) {
            LOG.warning("Failed to list files in " + imageDir, e);
            return null;
        }

        Random random = new Random();
        while (!candidates.isEmpty()) {
            int selected = random.nextInt(candidates.size());
            @Nullable Image loaded = tryLoadImage(candidates.get(selected));
            if (loaded != null) {
                return loaded;
            } else {
                candidates.remove(selected);
            }
        }
        return null;
    }

    /// Loads a readable image file.
    private static @Nullable Image tryLoadImage(Path path) {
        if (!Files.isReadable(path)) {
            return null;
        }

        try {
            return ImageLoaders.DEFAULT.load(path);
        } catch (Exception e) {
            LOG.warning("Couldn't load background image", e);
            return null;
        }
    }

    /// Whether the title area should be transparent after applying launcher and theme settings.
    private static final BooleanBinding titleBarTransparent = Bindings.createBooleanBinding(
            () -> {
                if (settings().getThemeAppearanceOverrides().contains(LauncherSettings.THEME_APPEARANCE_TITLE_BAR_TRANSPARENT)) {
                    return settings().titleBarTransparentProperty().get();
                }
                try {
                    return Objects.requireNonNullElse(
                            ThemeApplication.resolveCurrentTitleBarTransparent(Themes.currentResolveContext()),
                            false);
                } catch (IOException | RuntimeException e) {
                    return false;
                }
            },
            settings().titleBarTransparentProperty(),
            settings().getThemeAppearanceOverrides(),
            settings().selectedThemeProperty(),
            settings().themeBrightnessModeProperty(),
            FXUtils.DARK_MODE != null ? FXUtils.DARK_MODE : settings().themeBrightnessModeProperty()
    );

    /// Whether the launcher window should be transparent after applying launcher and theme settings.
    private static final BooleanBinding windowTransparent = Bindings.createBooleanBinding(
            () -> {
                if (settings().getThemeAppearanceOverrides().contains(LauncherSettings.THEME_APPEARANCE_WINDOW_TRANSPARENT)) {
                    return settings().windowTransparentProperty().get();
                }
                try {
                    return Objects.requireNonNullElse(
                            ThemeApplication.resolveCurrentWindowTransparent(Themes.currentResolveContext()),
                            false);
                } catch (IOException | RuntimeException e) {
                    return false;
                }
            },
            settings().windowTransparentProperty(),
            settings().getThemeAppearanceOverrides(),
            settings().selectedThemeProperty(),
            settings().themeBrightnessModeProperty(),
            FXUtils.DARK_MODE != null ? FXUtils.DARK_MODE : settings().themeBrightnessModeProperty()
    );

    /// Returns whether the title area should be transparent after applying launcher and theme settings.
    public static BooleanBinding titleBarTransparentProperty() {
        return titleBarTransparent;
    }

    /// Returns whether the launcher window should be transparent after applying launcher and theme settings.
    public static BooleanBinding windowTransparentProperty() {
        return windowTransparent;
    }

    /// Returns whether the current color scheme uses dark brightness.
    public static BooleanBinding darkModeProperty() {
        return darkMode;
    }

    /// Returns whether the current color scheme brightness is inherited from system.
    public static ReadOnlyBooleanProperty autoBrightnessProperty() {
        return autoBrightness.getReadOnlyProperty();
    }

    /// Registers native dark-mode integration once per stage where the platform supports it.
    ///
    /// Windows updates the stage's native frame; macOS updates the application appearance. The stage retains
    /// its listener, which observes theme changes weakly. Repeated calls for an already registered stage do
    /// nothing, including after hiding the stage or replacing its scene.
    ///
    /// @param stage the stage retaining the registration, accessed on the JavaFX application thread
    public static void applyNativeDarkMode(Stage stage) {
        if (stage.getProperties().containsKey(NATIVE_DARK_MODE_LISTENER)) {
            return;
        }
        if (SystemInfo.SYSTEM_VERSION.isAtLeast(OSVersion.WINDOWS_11) && NativeUtils.USE_JNA && Dwmapi.INSTANCE != null) {
            ChangeListener<Boolean> listener = FXUtils.onWeakChange(Themes.darkModeProperty(), darkMode -> {
                if (stage.isShowing()) {
                    WindowsNativeUtils.getWindowHandle(stage).ifPresent(handle -> {
                        if (handle == WinTypes.HANDLE.INVALID_VALUE)
                            return;

                        Dwmapi.INSTANCE.DwmSetWindowAttribute(
                                new WinTypes.HANDLE(Pointer.createConstant(handle)),
                                WinConstants.DWMWA_USE_IMMERSIVE_DARK_MODE,
                                new WinTypes.BOOLByReference(new WinTypes.BOOL(darkMode)),
                                WinTypes.BOOL.SIZE
                        );
                    });
                }
            });
            stage.getProperties().put(NATIVE_DARK_MODE_LISTENER, listener);

            if (stage.isShowing()) {
                listener.changed(null, false, Themes.darkModeProperty().get());
            } else {
                stage.addEventFilter(WindowEvent.WINDOW_SHOWN, new EventHandler<>() {
                    @Override
                    public void handle(WindowEvent event) {
                        stage.removeEventFilter(WindowEvent.WINDOW_SHOWN, this);
                        listener.changed(null, false, Themes.darkModeProperty().get());
                    }
                });
            }
        } else if (SystemInfo.CURRENT_OS == OperatingSystem.MACOS && MacOSNativeUtils.isSupported()) {
            MacOSNativeUtils.setAppearance(darkModeProperty().get());

            ChangeListener<Boolean> listener = FXUtils.onWeakChange(Themes.darkModeProperty(), MacOSNativeUtils::setAppearance);
            stage.getProperties().put(NATIVE_DARK_MODE_LISTENER, listener);
        }
    }

    /// Prevents instantiation.
    private Themes() {
    }
}
