// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertThrows;

/// Verifies that the dedicated launcher business test process cannot load presentation frameworks.
@NotNullByDefault
@EnabledIfSystemProperty(named = "hmcl.test.headless", matches = "true")
final class HeadlessBusinessRuntimeTest {
    /// Rejects accidental toolkit availability through either classpath jars or bundled JDK modules.
    @Test
    void displayFrameworksAreAbsent() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("javafx.application.Platform"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("javafx.beans.property.Property"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.jfoenix.controls.JFXButton"));
    }
}
