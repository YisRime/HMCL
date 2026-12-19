// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.game.GameInstanceID;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/// Optional reference to a managed game instance bound to a repository.
///
/// The reference can be refreshed against the repository's current snapshot while preserving the
/// repository context, replacing the former UI-only nested optional type.
@NotNullByDefault
public final class InstanceReference {
    /// Repository that owns the referenced instance.
    private final ManagedGameRepository repository;

    /// Referenced instance snapshot member, or `null` when empty.
    private final @Nullable ManagedGameInstance instance;

    /// Creates an empty reference bound only to a repository.
    public InstanceReference(ManagedGameRepository repository) {
        this.repository = Objects.requireNonNull(repository);
        this.instance = null;
    }

    /// Creates a reference holding the given instance.
    public InstanceReference(ManagedGameInstance instance) {
        this.repository = instance.getRepository();
        this.instance = instance;
    }

    /// Creates a reference by resolving an id from the repository's current snapshot.
    public static InstanceReference of(ManagedGameRepository repository, @Nullable GameInstanceID instanceId) {
        if (instanceId == null) {
            return new InstanceReference(repository);
        }
        ManagedGameInstance instance = repository.findInstance(instanceId);
        return instance != null ? new InstanceReference(instance) : new InstanceReference(repository);
    }

    /// Creates a reference holding the given instance.
    public static InstanceReference of(ManagedGameInstance instance) {
        return new InstanceReference(instance);
    }

    /// Creates an empty reference bound only to a repository.
    public static InstanceReference empty(ManagedGameRepository repository) {
        return new InstanceReference(repository);
    }

    /// Returns the repository associated with this reference.
    public ManagedGameRepository repository() {
        return repository;
    }

    /// Returns the held instance, if any.
    @Contract(pure = true)
    public @Nullable ManagedGameInstance instance() {
        return instance;
    }

    /// Returns the held instance id, if any.
    @Contract(pure = true)
    public @Nullable GameInstanceID instanceId() {
        return instance != null ? instance.getId() : null;
    }

    /// Returns whether an instance is present.
    public boolean isPresent() {
        return instance != null;
    }

    /// Returns whether no instance is present.
    public boolean isEmpty() {
        return instance == null;
    }

    /// Re-resolves the reference from the repository's current snapshot while preserving context.
    public InstanceReference refreshed() {
        return instance != null ? of(repository, instance.getId()) : this;
    }
}
