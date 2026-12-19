// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.instances;

import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.scene.image.Image;
import org.jackhuang.hmcl.game.World;
import org.jackhuang.hmcl.ui.image.ImageLoaders;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Owns asynchronous JavaFX decoding and caching for the encoded icons of loaded worlds.
///
/// All cache and target registrations are accessed on FX. Weak keys let disposed pages and worlds
/// be collected; an in-flight decoder retains its world only until decoding completes.
@NotNullByDefault
final class WorldIcons {
    /// One decode per live world, shared across the list, backups and details pages.
    private static final Map<World, CompletableFuture<@Nullable Image>> cache = new WeakHashMap<>();
    /// Latest request token for each target, used to reject obsolete decode completions.
    private static final Map<ObjectProperty<@Nullable Image>, Object> requests = new WeakHashMap<>();

    /// Prevents construction of this UI-owned cache.
    private WorldIcons() {
    }

    /// Shows a placeholder and asynchronously attaches the world's icon to an FX image property.
    static void attach(World world, ObjectProperty<@Nullable Image> target) {
        FXUtils.checkFxUserThread();
        Object token = new Object();
        requests.put(target, token);
        CompletableFuture<@Nullable Image> future = cache.computeIfAbsent(world,
                key -> CompletableFuture.supplyAsync(() -> decode(key), Schedulers.io()));
        if (future.isDone() && !future.isCompletedExceptionally()) {
            requests.remove(target);
            target.set(orPlaceholder(future.getNow(null)));
            return;
        }
        target.set(orPlaceholder(null));
        WeakReference<ObjectProperty<@Nullable Image>> reference = new WeakReference<>(target);
        future.whenComplete((@Nullable Image image, @Nullable Throwable exception) -> Platform.runLater(() -> {
            @Nullable ObjectProperty<@Nullable Image> current = reference.get();
            if (current == null || requests.get(current) != token)
                return;
            requests.remove(current);
            if (exception != null)
                LOG.warning("Failed to decode world icon", exception);
            current.set(orPlaceholder(image));
        }));
    }

    /// Cancels pending presentation updates before a row is cleared or an icon is edited manually.
    static void detach(ObjectProperty<@Nullable Image> target) {
        FXUtils.checkFxUserThread();
        requests.remove(target);
    }

    /// Decodes off FX and treats absent or malformed icons as a missing image.
    private static @Nullable Image decode(World world) {
        @Nullable Image image = world.loadIcon(ImageLoaders.DEFAULT);
        return FXUtils.isValidIcon(image) ? image : null;
    }

    /// Applies the existing fallback for absent or invalid world icons.
    private static Image orPlaceholder(@Nullable Image image) {
        return image != null ? image : FXUtils.newBuiltinImage("/assets/img/unknown_server.png");
    }
}
