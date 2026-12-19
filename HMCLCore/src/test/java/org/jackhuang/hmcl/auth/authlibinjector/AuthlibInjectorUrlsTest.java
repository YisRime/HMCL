// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth.authlibinjector;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Verifies configuration URLs independently of dragboards or an initialized presentation toolkit.
@NotNullByDefault
final class AuthlibInjectorUrlsTest {
    /// Decodes reserved characters in a supported launcher configuration URL.
    @Test
    void decodesServerConfiguration() {
        assertEquals(Optional.of("https://example.test/api/yggdrasil?name=hello world"),
                AuthlibInjectorUrls.parseServer("authlib-injector:yggdrasil-server:https%3A%2F%2Fexample.test%2Fapi%2Fyggdrasil%3Fname%3Dhello+world"));
    }

    /// Rejects absent text, foreign schemes, foreign commands and malformed component counts.
    @Test
    void rejectsUnsupportedInput() {
        assertTrue(AuthlibInjectorUrls.parseServer(null).isEmpty());
        assertTrue(AuthlibInjectorUrls.parseServer("").isEmpty());
        assertTrue(AuthlibInjectorUrls.parseServer("https://example.test").isEmpty());
        assertTrue(AuthlibInjectorUrls.parseServer("foreign:yggdrasil-server:example").isEmpty());
        assertTrue(AuthlibInjectorUrls.parseServer("authlib-injector:foreign:example").isEmpty());
        assertTrue(AuthlibInjectorUrls.parseServer("authlib-injector:yggdrasil-server:https://example.test").isEmpty());
    }
}
