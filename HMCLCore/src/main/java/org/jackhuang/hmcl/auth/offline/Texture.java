// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth.offline;

import org.jackhuang.hmcl.image.RasterImage;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/// Immutable offline texture pixels indexed by the established width, height and column-major pixel hash.
///
/// @param hash SHA-256 identity used by the local authentication server
/// @param image immutable pixels shared with presentation adapters and PNG responses
@NotNullByDefault
public record Texture(String hash, RasterImage image) {
    /// Retains decoded textures by content hash for local authentication responses.
    private static final Map<String, Texture> textures = new ConcurrentHashMap<>();

    /// Validates texture identity and pixels without exposing any toolkit image type.
    public Texture {
        Objects.requireNonNull(hash);
        Objects.requireNonNull(image);
    }

    /// Returns whether a content hash has already been loaded.
    public static boolean hasTexture(String hash) {
        return textures.containsKey(hash);
    }

    /// Returns a loaded texture, or null for an unknown hash.
    public static @Nullable Texture getTexture(String hash) {
        return textures.get(hash);
    }

    /// Hashes dimensions and ARGB pixels in the same order as the existing texture protocol.
    private static String computeTextureHash(RasterImage image) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
        byte[] buffer = new byte[4096];
        putInt(buffer, 0, image.width());
        putInt(buffer, 4, image.height());
        int position = 8;
        for (int x = 0; x < image.width(); x++) {
            for (int y = 0; y < image.height(); y++) {
                int pixel = image.argb(x, y);
                // Fully transparent RGB channels do not contribute to texture identity.
                putInt(buffer, position, pixel >>> 24 == 0 ? 0 : pixel);
                position += 4;
                if (position == buffer.length) {
                    digest.update(buffer);
                    position = 0;
                }
            }
        }
        if (position > 0)
            digest.update(buffer, 0, position);
        return HexFormat.of().formatHex(digest.digest());
    }

    /// Writes a big-endian integer for the texture-hash input.
    private static void putInt(byte[] array, int offset, int value) {
        array[offset] = (byte) (value >>> 24);
        array[offset + 1] = (byte) (value >>> 16);
        array[offset + 2] = (byte) (value >>> 8);
        array[offset + 3] = (byte) value;
    }

    /// Decodes and closes an optional stream; null inputs represent an absent skin or cape.
    public static @Nullable Texture loadTexture(@Nullable InputStream input) throws IOException {
        return input == null ? null : loadTexture(RasterImage.read(input));
    }

    /// Deduplicates immutable texture pixels by content hash without any UI runtime.
    public static @Nullable Texture loadTexture(@Nullable RasterImage image) {
        if (image == null)
            return null;
        String hash = computeTextureHash(image);
        return textures.computeIfAbsent(hash, key -> new Texture(key, image));
    }
}
