// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.instances;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectPropertyBase;
import javafx.scene.image.Image;
import org.jackhuang.hmcl.game.GameInstanceIcon;
import org.jackhuang.hmcl.application.ManagedGameInstance;
import org.jackhuang.hmcl.setting.GameInstanceIconType;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.binding.FXStateBinding;
import org.jackhuang.hmcl.ui.image.ImageLoaders;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Owns JavaFX icon decoding and weak image caches for framework-independent instance descriptions.
@NotNullByDefault
public final class InstanceIcons {
    /// Neither cached keys nor property references keep an unused instance or its image alive.
    private static final Map<ManagedGameInstance, WeakReference<IconProperty>> properties = new WeakHashMap<>();

    /// Prevents instances of this presentation adapter.
    private InstanceIcons() {
    }

    /// Loads a bundled icon using the presentation resource cache.
    public static Image bundled(GameInstanceIconType type) {
        return FXUtils.newBuiltinImage(type.resourceUrl());
    }

    /// Returns an FX-thread property shared by views of the same instance wrapper.
    public static ReadOnlyObjectProperty<Image> imageProperty(ManagedGameInstance instance) {
        FXUtils.checkFxUserThread();
        @Nullable WeakReference<IconProperty> reference = properties.get(instance);
        @Nullable IconProperty property = reference == null ? null : reference.get();
        if (property == null) {
            property = new IconProperty(instance);
            properties.put(instance, new WeakReference<>(property));
        }
        return property;
    }

    /// Reads the current icon, retaining decoded custom images only while a view uses them.
    public static Image get(ManagedGameInstance instance) {
        return imageProperty(instance).get();
    }

    /// Marshals source invalidations to FX and retains decoded images through a weak reference.
    @NotNullByDefault
    private static final class IconProperty extends ReadOnlyObjectPropertyBase<Image> {
        /// Instance represented by this presentation property.
        private final ManagedGameInstance instance;
        /// Owned weakly registered bridge; the business state cannot retain this property.
        private final FXStateBinding<GameInstanceIcon> source;
        /// Last decoded image, collectible once controls stop displaying it.
        private @Nullable WeakReference<Image> cache;

        /// Installs the source listener without passing a JavaFX type into the model.
        private IconProperty(ManagedGameInstance instance) {
            this.instance = instance;
            source = new FXStateBinding<>(instance.iconState());
            source.addListener(ignored -> {
                cache = null;
                fireValueChangedEvent();
            });
            source.get();
        }

        /// Identifies the instance without placing this property in the instance itself.
        @Override
        public Object getBean() {
            return instance;
        }

        /// Retains the existing presentation property name.
        @Override
        public String getName() {
            return "iconImage";
        }

        /// Decodes custom files using the existing dimensions and falls back to the selected bundled icon.
        @Override
        public Image get() {
            GameInstanceIcon icon = source.get();
            @Nullable Image image = cache == null ? null : cache.get();
            if (image != null)
                return image;
            if (icon.file() != null) {
                try {
                    image = ImageLoaders.DEFAULT.load(icon.file(), 64, 64, true, true);
                } catch (Exception exception) {
                    LOG.warning("Failed to load instance icon for " + instance.getId(), exception);
                }
            }
            if (image == null)
                image = bundled(icon.fallback());
            cache = new WeakReference<>(image);
            return image;
        }
    }
}
