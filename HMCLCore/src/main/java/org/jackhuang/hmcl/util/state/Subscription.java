// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;

/// An idempotent registration handle; closing it stops future notifications.
@NotNullByDefault
@FunctionalInterface
public interface Subscription extends AutoCloseable {
    /// Removes the registration without throwing a checked exception.
    @Override
    void close();
}
