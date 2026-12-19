// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.server.Server;
import org.jackhuang.hmcl.server.ServersDatFile;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.UnaryOperator;

/// Application commands for reading and mutating a Minecraft `servers.dat` file.
@NotNullByDefault
public final class ServerApplication {
    /// Prevents instantiation.
    private ServerApplication() {
    }

    /// Raised when the underlying `servers.dat` changed outside this process.
    public static final class FileModifiedExternalException extends IOException {
        /// Creates the exception.
        public FileModifiedExternalException() {
        }
    }

    /// Raised when an entry no longer belongs to its loaded `servers.dat` snapshot.
    public static final class EntryStateException extends IllegalStateException {
        /// Creates the exception.
        public EntryStateException() {
        }
    }

    /// Loads a `servers.dat` file.
    public static ServersFile load(Path file) throws IOException {
        return new ServersFile(new ServersDatFile(file));
    }

    /// Application handle for one loaded `servers.dat` file.
    public static final class ServersFile {
        /// Backing business model.
        private final ServersDatFile file;

        /// Creates a handle.
        private ServersFile(ServersDatFile file) {
            this.file = file;
        }

        /// Returns the file path.
        public Path getFile() {
            return file.getFile();
        }

        /// Returns the visible and hidden server entries in file order.
        public @Unmodifiable List<ServerEntry> getEntries() {
            return file.getEntries().stream().map(ServerEntry::new).toList();
        }

        /// Appends a server and persists the file.
        public ServerEntry addServer(Server server) throws IOException {
            try {
                return new ServerEntry(file.addServer(server));
            } catch (ServersDatFile.FileModifiedExternalException e) {
                throw new FileModifiedExternalException();
            } catch (IllegalStateException e) {
                throw new EntryStateException();
            }
        }
    }

    /// Application handle for one entry inside a loaded `servers.dat` file.
    public static final class ServerEntry {
        /// Backing business entry.
        private final ServersDatFile.ServerEntry entry;

        /// Creates a handle.
        private ServerEntry(ServersDatFile.ServerEntry entry) {
            this.entry = entry;
        }

        /// Returns the immutable server value.
        public Server getServer() {
            return entry.getServer();
        }

        /// Returns the path of the owning `servers.dat` file.
        public Path getFile() {
            return entry.getServersDatFile().getFile();
        }

        /// Removes this entry and persists the file.
        public void delete() throws IOException {
            try {
                entry.delete();
            } catch (ServersDatFile.FileModifiedExternalException e) {
                throw new FileModifiedExternalException();
            } catch (IllegalStateException e) {
                throw new EntryStateException();
            }
        }

        /// Replaces this entry's server value and persists the file.
        public Server modify(UnaryOperator<Server> operator) throws IOException {
            try {
                entry.modify(operator);
                return entry.getServer();
            } catch (ServersDatFile.FileModifiedExternalException e) {
                throw new FileModifiedExternalException();
            } catch (IllegalStateException e) {
                throw new EntryStateException();
            }
        }
    }
}
