// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.game;

import org.jackhuang.hmcl.download.DefaultCacheRepository;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.Objects;

/// Tracks the configured common directory for the launcher's shared library and download cache.
@NotNullByDefault
public class HMCLCacheRepository extends DefaultCacheRepository {
    /// Explicitly configured directory, absent until settings initialization selects one.
    private final MutableState<@Nullable String> directory = new MutableState<>(null);

    /// Keeps the cache index synchronized before notifying later directory subscribers.
    public HMCLCacheRepository() {
        directory.subscribe((previous, current) -> {
            if (current != null)
                changeDirectory(Path.of(current));
        });
    }

    /// Returns the configured directory, or null before launcher settings are applied.
    public @Nullable String getDirectory() {
        return directory.get();
    }

    /// Observes configured directory changes without exposing a presentation binding.
    public State<@Nullable String> directoryState() {
        return directory.view();
    }

    /// Selects a common directory and reloads its cache index before delivering change notifications.
    public void setDirectory(String directory) {
        this.directory.set(Objects.requireNonNull(directory));
    }

    /// Launcher-lifetime shared cache repository.
    public static final HMCLCacheRepository REPOSITORY = new HMCLCacheRepository();
}
