// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.terracotta;

import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.task.TaskListener;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/// Verifies the headless preparation-state contract used by Terracotta download and installation.
@NotNullByDefault
public final class TerracottaStateTest {
    /// A preparation accepts progress only from its selected task and publishes on the reporting thread.
    @Test
    public void selectedDownloadProgressIsPublishedOnTheReportingThread() {
        TerracottaState.Preparing preparing = new TerracottaState.Preparing(true);
        State<Double> progress = preparing.progressState();
        List<Double> changes = new ArrayList<>();
        AtomicReference<@Nullable Thread> notificationThread = new AtomicReference<>();
        Subscription subscription = progress.subscribe((previous, current) -> {
            changes.add(current);
            notificationThread.set(Thread.currentThread());
        });
        try {
            Task<String> selected = Task.completed("selected");
            Task<String> obsolete = Task.completed("obsolete");
            preparing.trackDownload(selected);
            TaskListener listener = preparing.progressListener();

            listener.onTaskProgress(obsolete, 0.5);
            assertEquals(-1.0, progress.get());
            assertTrue(changes.isEmpty());

            Thread reportingThread = Thread.currentThread();
            listener.onTaskProgress(selected, 0.25);
            assertEquals(0.25, progress.get());
            assertEquals(List.of(0.25), changes);
            assertSame(reportingThread, notificationThread.get());

            listener.onTaskProgress(selected, 1.0);
            assertEquals(1.0, progress.get());
            assertEquals(List.of(0.25, 1.0), changes);
            assertSame(reportingThread, notificationThread.get());
        } finally {
            subscription.close();
        }
    }

    /// Changing the selected download causes later progress from the earlier task to be ignored.
    @Test
    public void selectingReplacementDownloadRejectsPreviousTaskProgress() {
        TerracottaState.Preparing preparing = new TerracottaState.Preparing(true);
        TaskListener listener = preparing.progressListener();
        Task<String> first = Task.completed("first");
        Task<String> replacement = Task.completed("replacement");
        preparing.trackDownload(first);
        listener.onTaskProgress(first, 0.25);
        assertEquals(0.25, preparing.progressState().get());

        preparing.trackDownload(replacement);
        listener.onTaskProgress(first, 1.0);
        assertEquals(0.25, preparing.progressState().get());
        listener.onTaskProgress(replacement, 1.0);
        assertEquals(1.0, preparing.progressState().get());
    }

    /// Claiming the install fence cancels the previous download exactly once.
    @Test
    public void localInstallationTakeoverCancelsPendingDownload() {
        TerracottaState.Preparing preparing = new TerracottaState.Preparing(true);
        assertDoesNotThrow(preparing::checkCancellation);
        assertTrue(preparing.requestInstallFence());
        assertFalse(preparing.requestInstallFence());
        CancellationException exception = assertThrows(CancellationException.class, preparing::checkCancellation);
        assertEquals("User has installed terracotta from local archives.", exception.getMessage());
    }
}
