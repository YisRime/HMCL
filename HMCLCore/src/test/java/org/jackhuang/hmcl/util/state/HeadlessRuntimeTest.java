// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

/// Ensures the dedicated business test process cannot accidentally load a display toolkit.
@NotNullByDefault
@EnabledIfSystemProperty(named = "hmcl.test.headless", matches = "true")
final class HeadlessRuntimeTest {
    /// Both toolkit classes must be absent before a business state is constructed and updated.
    @Test
    void displayFrameworksAreAbsent() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("javafx.application.Platform"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("javafx.beans.property.Property"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.jfoenix.controls.JFXButton"));
        MutableState<Integer> state = new MutableState<>(0);
        state.set(1);
        assertEquals(1, state.view().get());
    }
}
