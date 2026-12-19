// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth;

import org.jackhuang.hmcl.auth.yggdrasil.GameProfile;
import org.jackhuang.hmcl.auth.yggdrasil.Texture;
import org.jackhuang.hmcl.auth.yggdrasil.TextureType;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/// Framework-independent choice presented to the user when a login exposes multiple characters.
@NotNullByDefault
public interface CharacterSelector {

    /// Selects one of the supplied characters to log in.
    ///
    /// @param choices available characters and their framework-independent texture metadata
    /// @return the selected character
    /// @throws NoSelectedCharacterException when the selection is cancelled
    GameProfile select(@Unmodifiable List<Choice> choices) throws NoSelectedCharacterException;

    /// One selectable character with its profile and texture state.
    @NotNullByDefault
    record Choice(GameProfile profile, State<Optional<Map<TextureType, Texture>>> texturesState) {
        /// Validates the required profile.
        public Choice {
            java.util.Objects.requireNonNull(profile);
            java.util.Objects.requireNonNull(texturesState);
        }
    }
}
