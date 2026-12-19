// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.addon.datapack;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/// Exercises real data-pack filesystem operations and state publication without a display toolkit.
@NotNullByDefault
final class DataPackStateTest {
    /// Minimal metadata understood by the existing parser.
    private static final String METADATA = "{\"pack\":{\"pack_format\":4,\"description\":\"test pack\"}}";

    /// Scans publish a sorted immutable snapshot before returning, independently of the FX thread.
    @Test
    void discoversDirectoryAndDisabledArchive(@TempDir Path root) throws IOException {
        writeArchive(root.resolve("alpha.zip.disabled"));
        writeDirectory(root.resolve("Zulu"));
        DataPack dataPack = new DataPack(root);
        AtomicInteger changes = new AtomicInteger();
        dataPack.packsState().subscribe((previous, current) -> changes.incrementAndGet());
        dataPack.loadFromDir();
        assertEquals(List.of("alpha", "Zulu"), dataPack.getPacks().stream().map(DataPack.Pack::getId).toList());
        assertFalse(dataPack.getPacks().get(0).isActive());
        assertTrue(dataPack.getPacks().get(1).isActive());
        assertThrows(UnsupportedOperationException.class, () -> dataPack.getPacks().clear());
        assertSame(dataPack.getPacks(), dataPack.packsState().get());
        assertEquals(1, changes.get());
    }

    /// Enabled-state callbacks observe the completed status-file rename.
    @Test
    void togglesDirectoryAfterMovingMetadata(@TempDir Path root) throws IOException {
        Path directory = root.resolve("pack");
        writeDirectory(directory);
        DataPack dataPack = new DataPack(root);
        dataPack.loadFromDir();
        DataPack.Pack pack = dataPack.getPacks().get(0);
        List<Boolean> changes = new ArrayList<>();
        pack.activeState().subscribe((previous, current) -> {
            assertTrue(Files.exists(directory.resolve(current ? "pack.mcmeta" : "pack.mcmeta.disabled")));
            assertFalse(Files.exists(directory.resolve(current ? "pack.mcmeta.disabled" : "pack.mcmeta")));
            changes.add(current);
        });
        pack.setActive(false);
        pack.setActive(false);
        pack.setActive(true);
        assertEquals(List.of(false, true), changes);
        assertEquals(directory, pack.getPath());
    }

    /// Disabling an archive updates its path; deletion then publishes a replacement list.
    @Test
    void deletesDisabledArchiveBeforePublishing(@TempDir Path root) throws IOException {
        Path archive = root.resolve("pack.zip");
        writeArchive(archive);
        DataPack dataPack = new DataPack(root);
        dataPack.loadFromDir();
        @Unmodifiable List<DataPack.Pack> previous = dataPack.getPacks();
        DataPack.Pack pack = previous.get(0);
        pack.setActive(false);
        assertEquals(root.resolve("pack.zip.disabled"), pack.getPath());
        assertFalse(Files.exists(archive));
        AtomicInteger removed = new AtomicInteger();
        dataPack.packsState().subscribe((oldValue, current) -> {
            assertFalse(Files.exists(pack.getPath()));
            assertTrue(current.isEmpty());
            removed.incrementAndGet();
        });
        dataPack.deletePack(pack);
        assertEquals(1, previous.size());
        assertTrue(dataPack.getPacks().isEmpty());
        assertEquals(1, removed.get());
    }

    /// Failed filesystem changes retain the enabled flag, original path and notification count.
    @Test
    void failedToggleDoesNotPublishState(@TempDir Path root) throws IOException {
        Path directory = root.resolve("pack");
        writeDirectory(directory);
        DataPack dataPack = new DataPack(root);
        dataPack.loadFromDir();
        DataPack.Pack pack = dataPack.getPacks().get(0);
        Files.createDirectories(directory.resolve("pack.mcmeta.disabled"));
        AtomicInteger changes = new AtomicInteger();
        pack.activeState().subscribe((previous, current) -> changes.incrementAndGet());
        assertThrows(IOException.class, () -> pack.setActive(false));
        assertTrue(pack.isActive());
        assertEquals(directory, pack.getPath());
        assertTrue(Files.exists(directory.resolve("pack.mcmeta")));
        assertEquals(0, changes.get());
    }

    /// Installing a single archive refreshes discovery synchronously without initializing JavaFX.
    @Test
    void installationPublishesDiscoveredPack(@TempDir Path root) throws IOException {
        Path source = root.resolve("source.zip");
        writeArchive(source);
        Path target = Files.createDirectories(root.resolve("world/datapacks"));
        DataPack dataPack = new DataPack(target);
        dataPack.installPack(source, org.jackhuang.hmcl.util.versioning.GameVersionNumber.asGameVersion("1.20.1"));
        assertEquals(List.of("source"), dataPack.getPacks().stream().map(DataPack.Pack::getId).toList());
        assertTrue(Files.isRegularFile(target.resolve("source.zip")));
    }

    /// Writes metadata for a directory pack.
    private static void writeDirectory(Path directory) throws IOException {
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("pack.mcmeta"), METADATA);
    }

    /// Writes a minimal valid zip pack at an enabled or disabled path.
    private static void writeArchive(Path file) throws IOException {
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(file))) {
            output.putNextEntry(new ZipEntry("pack.mcmeta"));
            output.write(METADATA.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
    }
}
