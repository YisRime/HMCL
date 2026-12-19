// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.terracotta.TerracottaManager;
import org.jackhuang.hmcl.terracotta.TerracottaMetadata;
import org.jackhuang.hmcl.terracotta.TerracottaState;
import org.jackhuang.hmcl.util.i18n.LocalizedText;
import org.jackhuang.hmcl.util.io.Zipper;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Application entry point for Terracotta session state and commands.
@NotNullByDefault
public final class TerracottaApplication {
    /// Prevents instantiation.
    private TerracottaApplication() {
    }

    /// Public package download link metadata.
    ///
    /// @param description localized link description
    /// @param link target URL
    public record PackageLink(LocalizedText description, String link) {
    }

    /// Returns whether Terracotta is available on this platform.
    public static boolean isAvailable() {
        return TerracottaMetadata.PROVIDER != null;
    }

    /// Returns the Terracotta package file name, or `null` when unavailable.
    public static @Nullable String getPackageName() {
        return TerracottaMetadata.PACKAGE_NAME;
    }

    /// Returns the feedback page URL.
    public static String getFeedbackLink() {
        return TerracottaMetadata.FEEDBACK_LINK;
    }

    /// Returns public package download links.
    public static @Unmodifiable List<PackageLink> getPackageLinks() {
        List<TerracottaMetadata.Link> links = TerracottaMetadata.PACKAGE_LINKS;
        if (links == null) {
            return List.of();
        }
        return links.stream().map(link -> new PackageLink(link.description(), link.link())).toList();
    }

    /// Returns framework-independent Terracotta state.
    public static State<TerracottaState> stateState() {
        return TerracottaManager.stateState();
    }

    /// Enables or disables the background Terracotta daemon.
    public static void switchDaemon(boolean active) {
        TerracottaManager.switchDaemon(active);
    }

    /// Returns whether the bundle file is invalid.
    public static boolean isInvalidBundle(Path file) {
        return TerracottaManager.isInvalidBundle(file);
    }

    /// Downloads the Terracotta bundle.
    public static TerracottaState.@Nullable Preparing download() {
        return TerracottaManager.download();
    }

    /// Installs Terracotta from the supplied bundle.
    public static TerracottaState.@Nullable Preparing install(Path bundle) {
        return TerracottaManager.install(bundle);
    }

    /// Creates a recovery task for recoverable failures.
    public static Task<@Nullable TerracottaState> recover() {
        return TerracottaManager.recover();
    }

    /// Creates a task that exports Terracotta logs.
    public static Task<String> exportLogs() {
        return TerracottaManager.exportLogs();
    }

    /// Creates a task that writes Terracotta and launcher logs into a zip archive.
    ///
    /// @return a task completing with the archive path, or `null` when no Terracotta log data is available
    public static Task<@Nullable Path> exportLogArchive() {
        return exportLogs().thenApplyAsync(Schedulers.io(), data -> {
            if (data == null || data.isEmpty()) {
                return null;
            }

            Path path = Path.of("terracotta-log-" + LocalDateTime.now().format(
                    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss")
            ) + ".zip").toAbsolutePath();
            try (Zipper zipper = new Zipper(path)) {
                zipper.putTextFile(data, StandardCharsets.UTF_8, "terracotta.log");
                try (OutputStream os = zipper.putStream("hmcl-latest.log")) {
                    LOG.exportLogs(os);
                }
            }
            return path;
        });
    }

    /// Switches to the waiting state.
    public static TerracottaState.Waiting setWaiting() {
        return TerracottaManager.setWaiting();
    }

    /// Switches to the host-scanning state.
    public static TerracottaState.HostScanning setScanning() {
        return TerracottaManager.setScanning();
    }

    /// Joins a room as guest.
    public static Task<TerracottaState.GuestConnecting> setGuesting(String room) {
        return TerracottaManager.setGuesting(room);
    }
}
