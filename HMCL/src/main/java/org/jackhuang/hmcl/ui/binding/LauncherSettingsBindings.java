// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.binding;

import org.jackhuang.hmcl.application.SettingsApplication;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableSet;
import javafx.collections.SetChangeListener;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import org.glavo.monetfx.ColorStyle;
import org.jackhuang.hmcl.auth.AccountID;
import org.jackhuang.hmcl.setting.*;
import org.jackhuang.hmcl.theme.BackgroundLoadPolicy;
import org.jackhuang.hmcl.theme.NetworkBackgroundImageCachePolicy;
import org.jackhuang.hmcl.theme.ThemeColor;
import org.jackhuang.hmcl.theme.ThemeReference;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.util.gson.JsonSchema;
import org.jackhuang.hmcl.util.i18n.SupportedLocale;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jackhuang.hmcl.util.state.WritableState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

/// Owns JavaFX properties, appearance conversion and UI defaults for one neutral launcher settings store.
/// All access, edits and disposal occur on FX; business publications are delivered through owned adapters.
@NotNullByDefault
public final class LauncherSettingsBindings implements AutoCloseable {
    /// Current launcher composition, replaced when startup or a test installs another settings store.
    private static @Nullable LauncherSettingsBindings current;
    /// Framework-independent settings whose commands are invoked by presentation edits.
    private final LauncherSettings source;
    /// Writable bridges retained and disposed with this adapter.
    private final List<FXStateProperty<?>> properties = new ArrayList<>();
    /// UI collection retaining existing per-key theme refresh events.
    private final ObservableSet<String> overrides = FXCollections.observableSet(new LinkedHashSet<>());
    /// Owns delivery of immutable override snapshots to the UI collection.
    private final FXStateBinding<@org.jetbrains.annotations.Unmodifiable Set<String>> overrideSource;
    /// Prevents incoming snapshots from being sent back as outgoing commands.
    private boolean refreshingOverrides;
    /// Whether the UI adapter has released its subscriptions and outgoing commands.
    private boolean closed;
    /// FX view of the persisted schema setting.
    private final ObjectProperty<JsonSchema> schema;
    /// FX view of the persisted language setting.
    private final ObjectProperty<@Nullable SupportedLocale> language;
    /// FX view of the persisted acceptPreviewUpdate setting.
    private final BooleanProperty acceptPreviewUpdate;
    /// FX view of the persisted disableAutoShowUpdateDialog setting.
    private final BooleanProperty disableAutoShowUpdateDialog;
    /// FX view of the persisted disableAprilFools setting.
    private final BooleanProperty disableAprilFools;
    /// FX view of the persisted commonDirectoryType setting.
    private final ObjectProperty<@Nullable EnumCommonDirectory> commonDirectoryType;
    /// FX view of the persisted commonDirectory setting.
    private final StringProperty commonDirectory;
    /// FX view of the persisted logLines setting.
    private final ObjectProperty<@Nullable Integer> logLines;
    /// FX view of the persisted selectedTheme setting.
    private final ObjectProperty<@Nullable ThemeReference> selectedTheme;
    /// FX view of the persisted uiStyle setting.
    private final ObjectProperty<@Nullable UiStyle> uiStyle;
    /// FX view of the persisted themeBrightnessMode setting.
    private final StringProperty themeBrightnessMode;
    /// FX view of the persisted customThemeColor setting.
    private final ObjectProperty<@Nullable ThemeColor> customThemeColor;
    /// FX view of the persisted themeColorType setting.
    private final ObjectProperty<@Nullable ThemeColorType> themeColorType;
    /// FX view of the persisted themeColorStyle setting.
    private final ObjectProperty<@Nullable ColorStyle> themeColorStyle;
    /// FX view of the persisted titleBarTransparent setting.
    private final BooleanProperty titleBarTransparent;
    /// FX view of the persisted windowTransparent setting.
    private final BooleanProperty windowTransparent;
    /// FX view of the persisted backgroundType setting.
    private final ObjectProperty<@Nullable BackgroundType> backgroundType;
    /// FX view of the persisted builtinBackgroundId setting.
    private final StringProperty builtinBackgroundId;
    /// FX view of the persisted customBackgroundImagePath setting.
    private final StringProperty customBackgroundImagePath;
    /// FX view of the persisted networkBackgroundImageUrl setting.
    private final StringProperty networkBackgroundImageUrl;
    /// FX view of the persisted customBackgroundPaint setting.
    private final ObjectProperty<@Nullable Paint> customBackgroundPaint;
    /// FX view of the persisted backgroundOpacity setting.
    private final DoubleProperty backgroundOpacity;
    /// FX view of the persisted networkBackgroundImageCachePolicy setting.
    private final ObjectProperty<@Nullable NetworkBackgroundImageCachePolicy> networkBackgroundImageCachePolicy;
    /// FX view of the persisted backgroundFallbackType setting.
    private final ObjectProperty<@Nullable BackgroundType> backgroundFallbackType;
    /// FX view of the persisted backgroundFallbackPaint setting.
    private final ObjectProperty<@Nullable Paint> backgroundFallbackPaint;
    /// FX view of the persisted backgroundLoadPolicy setting.
    private final ObjectProperty<@Nullable BackgroundLoadPolicy> backgroundLoadPolicy;
    /// FX view of the persisted logFontFamily setting.
    private final StringProperty logFontFamily;
    /// FX view of the persisted logFontSize setting.
    private final DoubleProperty logFontSize;
    /// FX view of the persisted launcherFontFamily setting.
    private final StringProperty launcherFontFamily;
    /// FX view of the persisted animationDisabled setting.
    private final ObjectProperty<@Nullable Boolean> animationDisabled;
    /// FX view of the persisted autoDownloadThreads setting.
    private final BooleanProperty autoDownloadThreads;
    /// FX view of the persisted downloadThreads setting.
    private final IntegerProperty downloadThreads;
    /// FX view of the persisted versionListSource setting.
    private final ObjectProperty<@Nullable DownloadSource> versionListSource;
    /// FX view of the persisted fileDownloadSource setting.
    private final ObjectProperty<@Nullable DownloadSource> fileDownloadSource;
    /// FX view of the persisted defaultAddonSource setting.
    private final StringProperty defaultAddonSource;
    /// FX view of the persisted hasProxyAuth setting.
    private final BooleanProperty hasProxyAuth;
    /// FX view of the persisted proxyType setting.
    private final ObjectProperty<@Nullable ProxyType> proxyType;
    /// FX view of the persisted proxyHost setting.
    private final StringProperty proxyHost;
    /// FX view of the persisted proxyPort setting.
    private final IntegerProperty proxyPort;
    /// FX view of the persisted proxyUser setting.
    private final StringProperty proxyUser;
    /// FX view of the persisted proxyPassword setting.
    private final StringProperty proxyPassword;
    /// FX view of the persisted selectedGameDirectory setting.
    private final ObjectProperty<@Nullable GameDirectoryID> selectedGameDirectory;
    /// FX view of the persisted defaultGameSettingsPreset setting.
    private final ObjectProperty<@Nullable GameSettingsPresetID> defaultGameSettingsPreset;
    /// FX view of the persisted preferredLoginType setting.
    private final StringProperty preferredLoginType;
    /// FX view of the persisted selectedAccount setting.
    private final ObjectProperty<@Nullable AccountID> selectedAccount;

    /// Returns the launcher-lifetime UI composition for the currently installed neutral settings store.
    public static LauncherSettingsBindings settings() {
        FXUtils.checkFxUserThread();
        LauncherSettings source = SettingsApplication.settings();
        if (current == null || current.source != source) {
            if (current != null)
                current.close();
            current = new LauncherSettingsBindings(source);
        }
        return current;
    }

    /// Creates an independently owned UI adapter without changing or normalizing persisted values.
    public LauncherSettingsBindings(LauncherSettings source) {
        FXUtils.checkFxUserThread();
        this.source = Objects.requireNonNull(source);
        schema = owned(source.schemaProperty());
        language = owned(source.languageProperty());
        acceptPreviewUpdate = BooleanProperty.booleanProperty(owned(source.acceptPreviewUpdateProperty()));
        disableAutoShowUpdateDialog = BooleanProperty.booleanProperty(owned(source.disableAutoShowUpdateDialogProperty()));
        disableAprilFools = BooleanProperty.booleanProperty(owned(source.disableAprilFoolsProperty()));
        commonDirectoryType = owned(source.commonDirectoryTypeProperty());
        commonDirectory = stringProperty(source.commonDirectoryProperty());
        logLines = owned(source.logLinesProperty());
        selectedTheme = owned(source.selectedThemeProperty());
        uiStyle = owned(source.uiStyleProperty());
        themeBrightnessMode = stringProperty(source.themeBrightnessModeProperty());
        customThemeColor = owned(convert(source.customThemeColorProperty(), LauncherSettingValues::themeColor, value -> value == null ? null : value.name()));
        themeColorType = owned(source.themeColorTypeProperty());
        themeColorStyle = owned(convert(source.themeColorStyleProperty(), LauncherSettingValues::colorStyle, value -> value == null ? null : value.name()));
        titleBarTransparent = BooleanProperty.booleanProperty(owned(source.titleBarTransparentProperty()));
        windowTransparent = BooleanProperty.booleanProperty(owned(source.windowTransparentProperty()));
        backgroundType = owned(source.backgroundTypeProperty());
        builtinBackgroundId = stringProperty(source.builtinBackgroundIdProperty());
        customBackgroundImagePath = stringProperty(source.customBackgroundImagePathProperty());
        networkBackgroundImageUrl = stringProperty(source.networkBackgroundImageUrlProperty());
        customBackgroundPaint = owned(convert(source.customBackgroundPaintProperty(), value -> LauncherSettingValues.paint(value, null), LauncherSettingValues::paintText));
        backgroundOpacity = DoubleProperty.doubleProperty(owned(source.backgroundOpacityProperty()));
        networkBackgroundImageCachePolicy = owned(source.networkBackgroundImageCachePolicyProperty());
        backgroundFallbackType = owned(source.backgroundFallbackTypeProperty());
        backgroundFallbackPaint = owned(convert(source.backgroundFallbackPaintProperty(), value -> LauncherSettingValues.paint(value, Color.WHITE), LauncherSettingValues::paintText));
        backgroundLoadPolicy = owned(source.backgroundLoadPolicyProperty());
        logFontFamily = stringProperty(source.logFontFamilyProperty());
        logFontSize = DoubleProperty.doubleProperty(owned(source.logFontSizeProperty()));
        launcherFontFamily = stringProperty(source.launcherFontFamilyProperty());
        animationDisabled = owned(source.animationDisabledProperty());
        autoDownloadThreads = BooleanProperty.booleanProperty(owned(source.autoDownloadThreadsProperty()));
        downloadThreads = IntegerProperty.integerProperty(owned(source.downloadThreadsProperty()));
        versionListSource = owned(source.versionListSourceProperty());
        fileDownloadSource = owned(source.fileDownloadSourceProperty());
        defaultAddonSource = stringProperty(source.defaultAddonSourceProperty());
        hasProxyAuth = BooleanProperty.booleanProperty(owned(source.hasProxyAuthProperty()));
        proxyType = owned(source.proxyTypeProperty());
        proxyHost = stringProperty(source.proxyHostProperty());
        proxyPort = IntegerProperty.integerProperty(owned(source.proxyPortProperty()));
        proxyUser = stringProperty(source.proxyUserProperty());
        proxyPassword = stringProperty(source.proxyPasswordProperty());
        selectedGameDirectory = owned(source.selectedGameDirectoryProperty());
        defaultGameSettingsPreset = owned(source.defaultGameSettingsPresetProperty());
        preferredLoginType = stringProperty(source.preferredLoginTypeProperty());
        selectedAccount = owned(source.selectedAccountProperty());
        overrideSource = new FXStateBinding<>(source.themeAppearanceOverridesState());
        overrideSource.addListener(observable -> refreshOverrides());
        overrides.addListener((SetChangeListener<String>) change -> {
            if (!refreshingOverrides && !closed) {
                if (change.wasAdded())
                    source.setThemeAppearanceOverridden(change.getElementAdded(), true);
                if (change.wasRemoved())
                    source.setThemeAppearanceOverridden(change.getElementRemoved(), false);
            }
        });
        refreshOverrides();
    }

    /// Applies a business snapshot while retaining normal JavaFX set-change notifications.
    private void refreshOverrides() {
        refreshingOverrides = true;
        try {
            Set<String> snapshot = overrideSource.get();
            overrides.removeIf(key -> !snapshot.contains(key));
            overrides.addAll(snapshot);
        } finally {
            refreshingOverrides = false;
        }
    }

    /// Owns a weakly subscribed writable bridge for the adapter lifetime.
    private <T extends @Nullable Object> FXStateProperty<T> owned(WritableState<T> state) {
        FXStateProperty<T> property = new FXStateProperty<>(state);
        properties.add(property);
        return property;
    }

    /// Retains nullable string semantics while presenting the state through JavaFX's specialized property API.
    private StringProperty stringProperty(WritableState<@Nullable String> state) {
        FXStateProperty<@Nullable String> bridge = owned(state);
        StringProperty property = new SimpleStringProperty(bridge.get());
        property.bindBidirectional(bridge);
        return property;
    }

    /// Converts appearance values on the presentation side of the state contract.
    private static <A extends @Nullable Object, B extends @Nullable Object> WritableState<B> convert(
            WritableState<A> source, Function<A, B> decode, Function<B, A> encode) {
        return new ConvertedState<>(source, decode, encode);
    }

    /// Returns the UI-owned schema binding; edits issue a neutral state command.
    public ObjectProperty<JsonSchema> schemaProperty() {
        return schema;
    }

    /// Returns the UI-owned language binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable SupportedLocale> languageProperty() {
        return language;
    }

    /// Returns the UI-owned acceptPreviewUpdate binding; edits issue a neutral state command.
    public BooleanProperty acceptPreviewUpdateProperty() {
        return acceptPreviewUpdate;
    }

    /// Returns the UI-owned disableAutoShowUpdateDialog binding; edits issue a neutral state command.
    public BooleanProperty disableAutoShowUpdateDialogProperty() {
        return disableAutoShowUpdateDialog;
    }

    /// Returns the UI-owned disableAprilFools binding; edits issue a neutral state command.
    public BooleanProperty disableAprilFoolsProperty() {
        return disableAprilFools;
    }

    /// Returns the UI-owned commonDirectoryType binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable EnumCommonDirectory> commonDirectoryTypeProperty() {
        return commonDirectoryType;
    }

    /// Returns the UI-owned commonDirectory binding; edits issue a neutral state command.
    public StringProperty commonDirectoryProperty() {
        return commonDirectory;
    }

    /// Returns the UI-owned logLines binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable Integer> logLinesProperty() {
        return logLines;
    }

    /// Returns the UI-owned selectedTheme binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable ThemeReference> selectedThemeProperty() {
        return selectedTheme;
    }

    /// Returns the UI-owned uiStyle binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable UiStyle> uiStyleProperty() {
        return uiStyle;
    }

    /// Returns the UI-owned themeBrightnessMode binding; edits issue a neutral state command.
    public StringProperty themeBrightnessModeProperty() {
        return themeBrightnessMode;
    }

    /// Returns the UI-owned customThemeColor binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable ThemeColor> customThemeColorProperty() {
        return customThemeColor;
    }

    /// Returns the UI-owned themeColorType binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable ThemeColorType> themeColorTypeProperty() {
        return themeColorType;
    }

    /// Returns the UI-owned themeColorStyle binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable ColorStyle> themeColorStyleProperty() {
        return themeColorStyle;
    }

    /// Returns the UI-owned titleBarTransparent binding; edits issue a neutral state command.
    public BooleanProperty titleBarTransparentProperty() {
        return titleBarTransparent;
    }

    /// Returns the UI-owned windowTransparent binding; edits issue a neutral state command.
    public BooleanProperty windowTransparentProperty() {
        return windowTransparent;
    }

    /// Returns the UI-owned backgroundType binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable BackgroundType> backgroundTypeProperty() {
        return backgroundType;
    }

    /// Returns the UI-owned builtinBackgroundId binding; edits issue a neutral state command.
    public StringProperty builtinBackgroundIdProperty() {
        return builtinBackgroundId;
    }

    /// Returns the UI-owned customBackgroundImagePath binding; edits issue a neutral state command.
    public StringProperty customBackgroundImagePathProperty() {
        return customBackgroundImagePath;
    }

    /// Returns the UI-owned networkBackgroundImageUrl binding; edits issue a neutral state command.
    public StringProperty networkBackgroundImageUrlProperty() {
        return networkBackgroundImageUrl;
    }

    /// Returns the UI-owned customBackgroundPaint binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable Paint> customBackgroundPaintProperty() {
        return customBackgroundPaint;
    }

    /// Returns the UI-owned backgroundOpacity binding; edits issue a neutral state command.
    public DoubleProperty backgroundOpacityProperty() {
        return backgroundOpacity;
    }

    /// Returns the UI-owned networkBackgroundImageCachePolicy binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable NetworkBackgroundImageCachePolicy> networkBackgroundImageCachePolicyProperty() {
        return networkBackgroundImageCachePolicy;
    }

    /// Returns the UI-owned backgroundFallbackType binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable BackgroundType> backgroundFallbackTypeProperty() {
        return backgroundFallbackType;
    }

    /// Returns the UI-owned backgroundFallbackPaint binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable Paint> backgroundFallbackPaintProperty() {
        return backgroundFallbackPaint;
    }

    /// Returns the UI-owned backgroundLoadPolicy binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable BackgroundLoadPolicy> backgroundLoadPolicyProperty() {
        return backgroundLoadPolicy;
    }

    /// Returns the UI-owned logFontFamily binding; edits issue a neutral state command.
    public StringProperty logFontFamilyProperty() {
        return logFontFamily;
    }

    /// Returns the UI-owned logFontSize binding; edits issue a neutral state command.
    public DoubleProperty logFontSizeProperty() {
        return logFontSize;
    }

    /// Returns the UI-owned launcherFontFamily binding; edits issue a neutral state command.
    public StringProperty launcherFontFamilyProperty() {
        return launcherFontFamily;
    }

    /// Returns the UI-owned animationDisabled binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable Boolean> animationDisabledProperty() {
        return animationDisabled;
    }

    /// Returns the UI-owned autoDownloadThreads binding; edits issue a neutral state command.
    public BooleanProperty autoDownloadThreadsProperty() {
        return autoDownloadThreads;
    }

    /// Returns the UI-owned downloadThreads binding; edits issue a neutral state command.
    public IntegerProperty downloadThreadsProperty() {
        return downloadThreads;
    }

    /// Returns the UI-owned versionListSource binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable DownloadSource> versionListSourceProperty() {
        return versionListSource;
    }

    /// Returns the UI-owned fileDownloadSource binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable DownloadSource> fileDownloadSourceProperty() {
        return fileDownloadSource;
    }

    /// Returns the UI-owned defaultAddonSource binding; edits issue a neutral state command.
    public StringProperty defaultAddonSourceProperty() {
        return defaultAddonSource;
    }

    /// Returns the UI-owned hasProxyAuth binding; edits issue a neutral state command.
    public BooleanProperty hasProxyAuthProperty() {
        return hasProxyAuth;
    }

    /// Returns the UI-owned proxyType binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable ProxyType> proxyTypeProperty() {
        return proxyType;
    }

    /// Returns the UI-owned proxyHost binding; edits issue a neutral state command.
    public StringProperty proxyHostProperty() {
        return proxyHost;
    }

    /// Returns the UI-owned proxyPort binding; edits issue a neutral state command.
    public IntegerProperty proxyPortProperty() {
        return proxyPort;
    }

    /// Returns the UI-owned proxyUser binding; edits issue a neutral state command.
    public StringProperty proxyUserProperty() {
        return proxyUser;
    }

    /// Returns the UI-owned proxyPassword binding; edits issue a neutral state command.
    public StringProperty proxyPasswordProperty() {
        return proxyPassword;
    }

    /// Returns the UI-owned selectedGameDirectory binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable GameDirectoryID> selectedGameDirectoryProperty() {
        return selectedGameDirectory;
    }

    /// Returns the UI-owned defaultGameSettingsPreset binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable GameSettingsPresetID> defaultGameSettingsPresetProperty() {
        return defaultGameSettingsPreset;
    }

    /// Returns the UI-owned preferredLoginType binding; edits issue a neutral state command.
    public StringProperty preferredLoginTypeProperty() {
        return preferredLoginType;
    }

    /// Returns the UI-owned selectedAccount binding; edits issue a neutral state command.
    public ObjectProperty<@Nullable AccountID> selectedAccountProperty() {
        return selectedAccount;
    }

    /// Returns the UI set whose edits issue explicit membership commands to the business store.
    public ObservableSet<String> getThemeAppearanceOverrides() {
        return overrides;
    }

    /// Resolves the selected theme identity without loading or decoding a theme pack.
    public ThemeReference getSelectedThemeOrDefault() {
        return source.getSelectedThemeOrDefault();
    }

    /// Resolves the selected interface style, falling back to the compact default style.
    public UiStyle getUiStyleOrDefault() {
        return source.getUiStyleOrDefault();
    }

    /// Resolves the configured common directory through the neutral settings query.
    public String getResolvedCommonDirectory() {
        return source.getResolvedCommonDirectory();
    }

    /// Combines the optional stored preference with runtime UI capabilities at the presentation boundary.
    public boolean isAnimationDisabled() {
        return LauncherSettingValues.animationDisabled(source);
    }

    /// Releases all business subscriptions and prevents further property edits from changing settings.
    @Override
    public void close() {
        FXUtils.checkFxUserThread();
        closed = true;
        properties.forEach(FXStateProperty::close);
        overrideSource.dispose();
    }

    /// Encodes and decodes values without exposing presentation types to the underlying business state.
    @NotNullByDefault
    private static final class ConvertedState<A extends @Nullable Object, B extends @Nullable Object> implements WritableState<B> {
        /// Source of persisted data and ordered notifications.
        private final WritableState<A> source;
        /// Presentation-side decoder, including any usable display fallback.
        private final Function<A, B> decode;
        /// Encoder invoked only for explicit presentation edits.
        private final Function<B, A> encode;

        /// Captures the neutral source and stateless conversion functions.
        private ConvertedState(WritableState<A> source, Function<A, B> decode, Function<B, A> encode) {
            this.source = source;
            this.decode = decode;
            this.encode = encode;
        }

        /// Decodes current data without writing a normalized value back to persistence.
        @Override
        public B get() {
            return decode.apply(source.get());
        }

        /// Persists an explicit UI edit using the existing serialized value format.
        @Override
        public void set(B value) {
            source.set(encode.apply(value));
        }

        /// Converts each committed source event without retaining a UI object in this conversion layer.
        @Override
        public Subscription subscribe(BiConsumer<? super B, ? super B> listener) {
            return source.subscribe((previous, value) -> listener.accept(decode.apply(previous), decode.apply(value)));
        }
    }
}
