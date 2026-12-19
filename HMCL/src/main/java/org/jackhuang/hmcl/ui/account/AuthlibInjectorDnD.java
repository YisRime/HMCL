// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account;

import javafx.event.EventHandler;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import org.jackhuang.hmcl.application.AccountApplication;
import org.jetbrains.annotations.NotNullByDefault;

import java.util.Optional;
import java.util.function.Consumer;

/// Adapts JavaFX drag events to the authlib-injector server configuration protocol.
@NotNullByDefault
public final class AuthlibInjectorDnD {
    /// Prevents construction of this JavaFX event adapter.
    private AuthlibInjectorDnD() {
    }

    /// Decodes a supported server configuration URL from the dragboard text.
    public static Optional<String> parseUrlFromDragboard(Dragboard dragboard) {
        return AccountApplication.parseAuthlibInjectorServer(dragboard.getString());
    }

    /// Accepts copy operations only when the dragboard contains a supported configuration URL.
    public static EventHandler<DragEvent> dragOverHandler() {
        return event -> parseUrlFromDragboard(event.getDragboard()).ifPresent(url -> {
            event.acceptTransferModes(TransferMode.COPY);
            event.consume();
        });
    }

    /// Completes a supported drop before passing its decoded server URL to the UI command.
    public static EventHandler<DragEvent> dragDroppedHandler(Consumer<String> onUrlTransfered) {
        return event -> parseUrlFromDragboard(event.getDragboard()).ifPresent(url -> {
            event.setDropCompleted(true);
            event.consume();
            onUrlTransfered.accept(url);
        });
    }
}
