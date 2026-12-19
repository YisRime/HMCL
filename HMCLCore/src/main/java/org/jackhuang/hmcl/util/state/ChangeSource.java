// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.state;

import org.jetbrains.annotations.NotNullByDefault;

/// A model that reports committed mutations without selecting a presentation thread.
@NotNullByDefault
public interface ChangeSource {
    /// Registers a callback for later changes until its returned handle is closed.
    Subscription onChange(Runnable listener);
}
