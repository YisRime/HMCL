// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.game.GameInstanceID;
import org.jackhuang.hmcl.game.GameRepositorySnapshot;
import org.jackhuang.hmcl.game.NoSuchGameInstanceException;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;

/// Application contract for an immutable snapshot of a managed game repository.
@NotNullByDefault
public interface ManagedGameRepositorySnapshot extends GameRepositorySnapshot {
    /// Returns the owning managed repository.
    @Override
    ManagedGameRepository getRepository();

    /// Returns the indexed instance with the given id.
    @Override
    ManagedGameInstance getInstance(GameInstanceID instanceId) throws NoSuchGameInstanceException;

    /// Returns the indexed instance with the given id, or `null` when absent.
    @Override
    @Nullable ManagedGameInstance findInstance(GameInstanceID instanceId);

    /// Returns the registered instances in this snapshot.
    @Override
    Collection<? extends ManagedGameInstance> getInstances();
}
