// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.util.gson;

import com.google.gson.JsonElement;
import org.jackhuang.hmcl.util.state.WritableState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// A persisted state that retains unsupported JSON until a successful value edit replaces it.
@NotNullByDefault
public interface RawPreservingValue<T extends @Nullable Object> extends WritableState<T> {
    /// Installs unsupported JSON without changing the current usable value; null clears the preserved member.
    void setRawJson(@Nullable JsonElement value);

    /// Returns a caller-owned copy of unsupported JSON, or null when the current value can be serialized normally.
    @Nullable JsonElement getRawJson();
}
