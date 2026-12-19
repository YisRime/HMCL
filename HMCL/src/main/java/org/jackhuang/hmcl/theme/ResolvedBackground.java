// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.theme;

import org.jackhuang.hmcl.setting.BackgroundType;
import org.jackhuang.hmcl.util.MathUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.Objects;

/// A concrete launcher background resolved from either custom settings or a selected theme.
///
/// @param type                    the launcher background source type
/// @param builtinBackgroundId     the selected built-in wallpaper ID, or `null` when not using a built-in wallpaper
/// @param imagePath               the resolved local image file or directory, or `null` when not using a local image
/// @param imageResource           the resolved theme-pack image resource, or `null` when not using a theme-pack image
/// @param networkImageUrl         the remote image URL, or `null` when not using a network image
/// @param networkImageCachePolicy whether the remote image cache policy is explicitly overridden, or `null` for default behavior
/// @param paint                   the serialized background paint, or `null` when not using a paint background
/// @param appearanceTheme         resolved theme data for a theme-color background, or `null` to use the current theme
/// @param opacity                 the background opacity clamped to `[0, 1]`
@NotNullByDefault
public record ResolvedBackground(
        BackgroundType type,
        @Nullable String builtinBackgroundId,
        @Nullable Path imagePath,
        @Nullable ThemePackResource imageResource,
        @Nullable String networkImageUrl,
        @Nullable NetworkBackgroundImageCachePolicy networkImageCachePolicy,
        @Nullable String paint,
        @Nullable ResolvedTheme appearanceTheme,
        double opacity) {
    /// Creates a resolved launcher background without a built-in wallpaper ID.
    ///
    /// @param type                    the launcher background source type
    /// @param imagePath               the resolved local image file or directory, or `null` when not using a local image
    /// @param networkImageUrl         the remote image URL, or `null` when not using a network image
    /// @param networkImageCachePolicy whether the remote image cache policy is explicitly overridden, or `null` for default behavior
    /// @param paint                   the serialized background paint, or `null` when not using a paint background
    /// @param opacity                 the background opacity clamped to `[0, 1]`
    public ResolvedBackground(
            BackgroundType type,
            @Nullable Path imagePath,
            @Nullable String networkImageUrl,
            @Nullable NetworkBackgroundImageCachePolicy networkImageCachePolicy,
            @Nullable String paint,
            double opacity) {
        this(type, null, imagePath, null, networkImageUrl, networkImageCachePolicy, paint, null, opacity);
    }

    /// Creates a resolved launcher background with a theme-pack image resource.
    ///
    /// @param type          the launcher background source type
    /// @param imagePath     the resolved local image file, or `null` when the resource is not a direct file
    /// @param imageResource the resolved theme-pack image resource
    /// @param opacity       the background opacity clamped to `[0, 1]`
    public ResolvedBackground(
            BackgroundType type,
            @Nullable Path imagePath,
            ThemePackResource imageResource,
            double opacity) {
        this(type, null, imagePath, imageResource, null, null, null, null, opacity);
    }

    /// Creates a resolved launcher background without a theme-pack image resource.
    ///
    /// @param type                    the launcher background source type
    /// @param builtinBackgroundId     the selected built-in wallpaper ID, or `null` when not using a built-in wallpaper
    /// @param imagePath               the resolved local image file or directory, or `null` when not using a local image
    /// @param networkImageUrl         the remote image URL, or `null` when not using a network image
    /// @param networkImageCachePolicy whether the remote image cache policy is explicitly overridden, or `null` for default behavior
    /// @param paint                   the serialized background paint, or `null` when not using a paint background
    /// @param opacity                 the background opacity clamped to `[0, 1]`
    public ResolvedBackground(
            BackgroundType type,
            @Nullable String builtinBackgroundId,
            @Nullable Path imagePath,
            @Nullable String networkImageUrl,
            @Nullable NetworkBackgroundImageCachePolicy networkImageCachePolicy,
            @Nullable String paint,
            double opacity) {
        this(type, builtinBackgroundId, imagePath, null, networkImageUrl, networkImageCachePolicy, paint, null, opacity);
    }

    /// Creates a resolved launcher background using a theme-pack resource and optional resolved theme.
    ///
    /// @param type                    the launcher background source type
    /// @param builtinBackgroundId     the selected built-in wallpaper ID, or `null` when not using a built-in wallpaper
    /// @param imagePath               the resolved local image file or directory, or `null` when not using a local image
    /// @param imageResource           the resolved theme-pack image resource, or `null` when not using a theme-pack image
    /// @param networkImageUrl         the remote image URL, or `null` when not using a network image
    /// @param networkImageCachePolicy whether the remote image cache policy is explicitly overridden, or `null` for default behavior
    /// @param paint                   the serialized background paint, or `null` when not using a paint background
    /// @param appearanceTheme         resolved theme data for a theme-color background, or `null` to use the current theme
    /// @param opacity                 the background opacity clamped to `[0, 1]`
    public ResolvedBackground {
        Objects.requireNonNull(type);
        if (builtinBackgroundId != null) {
            builtinBackgroundId = builtinBackgroundId.trim();
            if (builtinBackgroundId.isEmpty()) {
                throw new IllegalArgumentException("Resolved background built-in wallpaper ID is blank");
            }
        }
        opacity = Double.isFinite(opacity)
                ? MathUtils.clamp(opacity, 0.0, 1.0)
                : 1.0;
    }

    /// Returns a copy with a different opacity.
    public ResolvedBackground withOpacity(double opacity) {
        return new ResolvedBackground(
                type,
                builtinBackgroundId,
                imagePath,
                imageResource,
                networkImageUrl,
                networkImageCachePolicy,
                paint,
                appearanceTheme,
                opacity);
    }

    /// Returns a copy with a different remote image cache policy.
    ///
    /// @param networkImageCachePolicy the new cache policy
    /// @return the copied background
    public ResolvedBackground withNetworkImageCachePolicy(
            @Nullable NetworkBackgroundImageCachePolicy networkImageCachePolicy) {
        return new ResolvedBackground(
                type,
                builtinBackgroundId,
                imagePath,
                imageResource,
                networkImageUrl,
                networkImageCachePolicy,
                paint,
                appearanceTheme,
                opacity);
    }
}
