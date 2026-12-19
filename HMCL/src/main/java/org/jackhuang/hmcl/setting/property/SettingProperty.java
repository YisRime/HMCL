// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting.property;

import org.jackhuang.hmcl.setting.GameSettings;
import org.jackhuang.hmcl.util.gson.RawPreservingValue;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// A direct game-setting value with a stable persisted name, default and unsupported-JSON preservation.
/// The contract has no binding or thread-affinity behavior; presentation adapters own those concerns.
@NotNullByDefault
public interface SettingProperty<T extends @Nullable Object> extends RawPreservingValue<T> {
    /// Returns the settings object that owns this value.
    GameSettings getBean();

    /// Returns the stable field name used by instance override markers.
    String getName();

    /// Returns the fallback used when a direct setting value is absent.
    T defaultValue();
}
