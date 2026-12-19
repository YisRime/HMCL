// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.download;

import org.jackhuang.hmcl.game.GameComponentType;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/// Framework-independent contract for download URL selection and version listing.
///
/// Presentation code treats a source as an opaque handle passed to application
/// commands; concrete provider implementations remain behind the boundary.
@NotNullByDefault
public interface DownloadSource {
    /// Returns whether this source supplies the given game component type.
    boolean hasType(GameComponentType type);

    /// Returns available versions for a component type.
    @Unmodifiable Task<ComponentRemoteVersionList<?>> getVersionsAsync(
            GameComponentType type,
            @Nullable GameVersionNumber gameVersion,
            boolean refresh);

    /// Returns download candidates for a URL.
    DownloadCandidates getDownloadCandidates(String url);
}
