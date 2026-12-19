// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth.offline;

import com.google.gson.JsonObject;
import org.jackhuang.hmcl.auth.yggdrasil.TextureModel;
import org.jackhuang.hmcl.image.RasterImage;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises offline texture loading and real local authentication responses without JavaFX or JFoenix.
@NotNullByDefault
final class TextureRuntimeTest {
    /// Isolated files for the local-skin loading path.
    @TempDir
    Path directory;

    /// Immutable pixel ownership, transparent-pixel canonicalization and established hash input remain compatible.
    @Test
    void preservesTextureHashAndImmutablePixels() {
        int[] pixels = {0xff010203, 0x00010203, 0x7f102030, 0xff556677};
        RasterImage image = new RasterImage(2, 2, pixels);
        Texture texture = Objects.requireNonNull(Texture.loadTexture(image));
        assertEquals("36568218f917ee3b93bfe45c31093f44e9f5591ac53b2563d4dcadbeacd2b4b2", texture.hash());
        pixels[0] = 0;
        int[] copied = image.copyPixels();
        copied[0] = 0;
        assertEquals(0xff010203, image.argb(0, 0));
        assertEquals(0x7f102030, image.argb(0, 1));
        assertSame(texture, Texture.getTexture(texture.hash()));
        assertTrue(Texture.hasTexture(texture.hash()));
        assertSame(texture, Texture.loadTexture(new RasterImage(2, 2,
                new int[]{0xff010203, 0x00000000, 0x7f102030, 0xff556677})));
        assertThrows(IndexOutOfBoundsException.class, () -> image.argb(2, 0));
    }

    /// PNG encoding preserves ARGB data, and decoding releases its stream even for unsupported input.
    @Test
    void codecsRoundTripAndCloseInputs() throws Exception {
        RasterImage original = new RasterImage(2, 1, new int[]{0xff102030, 0x7f304050});
        ClosingInputStream valid = new ClosingInputStream(original.toPng());
        RasterImage decoded = RasterImage.read(valid);
        assertTrue(valid.closed);
        assertArrayEquals(original.copyPixels(), decoded.copyPixels());
        ClosingInputStream invalid = new ClosingInputStream(new byte[]{1, 2, 3});
        assertThrows(IOException.class, () -> RasterImage.read(invalid));
        assertTrue(invalid.closed);
    }

    /// Built-in and local selections load through the real task pipeline and retain their persisted format.
    @Test
    void loadsBuiltInAndLocalSkinTasks() throws Exception {
        Skin builtIn = new Skin(Skin.Type.ALEX, null, null, null, null);
        Skin.LoadedSkin loaded = Objects.requireNonNull(builtIn.load("player").run());
        assertEquals(TextureModel.SLIM, loaded.model());
        assertNotNull(loaded.skin());
        assertNull(loaded.cape());
        Path file = directory.resolve("skin.png");
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/assets/img/skin/slim/alex.png"))) {
            Files.copy(input, file);
        }
        Skin local = new Skin(Skin.Type.LOCAL_FILE, null, TextureModel.SLIM, file.toString(), null);
        Skin.LoadedSkin localLoaded = Objects.requireNonNull(local.load("player").run());
        assertSame(loaded.skin(), localLoaded.skin());
        JsonObject storage = new JsonObject();
        local.writeStorage(storage);
        assertEquals(local, Skin.fromStorage(storage));
        assertEquals("local_file", storage.get("type").getAsString());
        assertEquals("slim", storage.get("textureModel").getAsString());
        assertNull(new Skin(Skin.Type.DEFAULT, null, null, null, null).load("player").run());
    }

    /// The local authentication server serves the same profile and PNG data without a presentation encoder.
    @Test
    void servesProfileAndPngOverLoopback() throws Exception {
        Texture texture = Objects.requireNonNull(Texture.loadTexture(new RasterImage(1, 1, new int[]{0xff123456})));
        UUID uuid = UUID.randomUUID();
        YggdrasilServer server = new YggdrasilServer(0);
        server.addCharacter(new YggdrasilServer.Character(uuid, "player",
                new Skin.LoadedSkin(TextureModel.SLIM, texture, null)));
        server.start();
        try {
            HttpURLConnection connection = connect(server.getRootUrl() + "/textures/" + texture.hash());
            try {
                assertEquals(200, connection.getResponseCode());
                assertEquals("image/png", connection.getContentType());
                assertEquals('"' + texture.hash() + '"', connection.getHeaderField("Etag"));
                assertEquals("max-age=2592000, public", connection.getHeaderField("Cache-Control"));
                RasterImage response = RasterImage.read(connection.getInputStream());
                assertEquals(0xff123456, response.argb(0, 0));
            } finally {
                connection.disconnect();
            }
            HttpURLConnection profile = connect(server.getRootUrl() + "/sessionserver/session/minecraft/profile/"
                    + uuid.toString().replace("-", ""));
            try (var input = profile.getInputStream()) {
                JsonObject response = JsonUtils.fromNonNullJsonFully(input, JsonObject.class);
                assertEquals("player", response.get("name").getAsString());
                assertTrue(response.getAsJsonArray("properties").get(0).getAsJsonObject().has("signature"));
            } finally {
                profile.disconnect();
            }
        } finally {
            server.stop();
        }
    }

    /// Opens a bounded loopback request without using launcher network configuration or credentials.
    private static HttpURLConnection connect(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        return connection;
    }

    /// Records whether decoding releases an input stream on all paths.
    @NotNullByDefault
    private static final class ClosingInputStream extends ByteArrayInputStream {
        /// Whether close has been invoked.
        private boolean closed;

        /// Supplies encoded bytes to a codec invocation.
        private ClosingInputStream(byte[] bytes) {
            super(bytes);
        }

        /// Records release before closing the byte-array stream.
        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
