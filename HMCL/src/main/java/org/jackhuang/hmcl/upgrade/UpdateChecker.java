// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.upgrade;

import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.application.UpdateApplication;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.util.io.NetworkUtils;
import org.jackhuang.hmcl.util.versioning.VersionNumber;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Checks for launcher updates and publishes framework-independent status snapshots.
@NotNullByDefault
public final class UpdateChecker {
    /// Neutral state publisher used by this checker instance.
    private final Checker checker;

    /// Creates a checker using the launcher network executor and integrity policy.
    public UpdateChecker() {
        checker = new Checker(
                Schedulers.io(),
                UpdateChecker::checkUpdate,
                IntegrityChecker::getSelfVerified,
                !IntegrityChecker.DISABLE_SELF_INTEGRITY_CHECK
        );
    }

    /// Returns the current update status.
    public UpdateApplication.UpdateStatus getStatus() {
        return checker.getStatus();
    }

    /// Returns the observable framework-independent update status.
    public State<UpdateApplication.UpdateStatus> statusState() {
        return checker.statusState();
    }

    /// Requests an update check; duplicate requests are ignored until the active check finishes.
    public void requestCheckUpdate(UpdateChannel channel, boolean preview) {
        checker.requestCheckUpdate(channel, preview);
    }

    /// Fetches and validates the update metadata for one channel.
    private static RemoteVersion checkUpdate(UpdateChannel channel, boolean preview) throws IOException {
        if (!IntegrityChecker.DISABLE_SELF_INTEGRITY_CHECK && !IntegrityChecker.isSelfVerified()) {
            throw new SelfVerificationException();
        }

        var query = new LinkedHashMap<String, String>();
        query.put("version", Metadata.VERSION);
        query.put("channel", preview ? channel.channelName + "-preview" : channel.channelName);

        String url = NetworkUtils.withQuery(Metadata.HMCL_UPDATE_URL, query);
        return RemoteVersion.fetch(channel, preview, url);
    }

    /// Determines whether a fetched version should be presented as newer than this launcher.
    private static boolean isOutdated(RemoteVersion latest) {
        if (isDevelopmentVersion(Metadata.VERSION)) {
            return false;
        }
        if (latest.force()
                || Metadata.isNightly()
                || latest.channel() == UpdateChannel.NIGHTLY
                || latest.channel() != UpdateChannel.getChannel()) {
            return !latest.version().equals(Metadata.VERSION);
        }
        return VersionNumber.compare(Metadata.VERSION, latest.version()) < 0;
    }

    /// Recognizes development builds whose version cannot be ordered against release versions.
    private static boolean isDevelopmentVersion(String version) {
        return version.contains("@") || version.contains("SNAPSHOT");
    }

    /// Fetches update data on an injected executor and publishes changes through neutral state.
    @NotNullByDefault
    static final class Checker {
        /// Lock used to admit at most one active check for this checker instance.
        private final Object requestLock = new Object();
        /// Executor for network and integrity work.
        private final Executor executor;
        /// Update metadata query implementation.
        private final UpdateFetcher fetcher;
        /// Cached integrity result used to reject a known-unverified launcher before fetching.
        private final Supplier<@Nullable Boolean> cachedVerification;
        /// Whether self-integrity verification is enabled.
        private final boolean integrityCheckEnabled;
        /// Current immutable status.
        private final MutableState<UpdateApplication.UpdateStatus> status =
                new MutableState<>(new UpdateApplication.UpdateStatus(null, false, false, null));

        /// Creates a checker with replaceable network and verification seams for headless tests.
        Checker(Executor executor,
                UpdateFetcher fetcher,
                Supplier<@Nullable Boolean> cachedVerification,
                boolean integrityCheckEnabled) {
            this.executor = Objects.requireNonNull(executor);
            this.fetcher = Objects.requireNonNull(fetcher);
            this.cachedVerification = Objects.requireNonNull(cachedVerification);
            this.integrityCheckEnabled = integrityCheckEnabled;
        }

        /// Returns the latest status snapshot.
        UpdateApplication.UpdateStatus getStatus() {
            return status.get();
        }

        /// Returns a read-only state view of status snapshots.
        State<UpdateApplication.UpdateStatus> statusState() {
            return status.view();
        }

        /// Starts a single check while preserving any previously displayed result during progress.
        void requestCheckUpdate(UpdateChannel channel, boolean preview) {
            synchronized (requestLock) {
                UpdateApplication.UpdateStatus current = status.get();
                if (current.checking() || current.error() instanceof SelfVerificationException) {
                    return;
                }

                if (integrityCheckEnabled && Boolean.FALSE.equals(cachedVerification.get())) {
                    publish(new UpdateApplication.UpdateStatus(null, false, false, new SelfVerificationException()));
                    return;
                }

                publish(new UpdateApplication.UpdateStatus(current.latestVersion(), current.outdated(), true, current.error()));
            }

            try {
                executor.execute(() -> runCheck(channel, preview));
            } catch (RuntimeException exception) {
                LOG.warning("Failed to schedule update check", exception);
                publish(new UpdateApplication.UpdateStatus(null, false, false, exception));
            }
        }

        /// Performs network work and publishes either the fetched version or the failure.
        private void runCheck(UpdateChannel channel, boolean preview) {
            @Nullable RemoteVersion result = null;
            @Nullable Throwable failure = null;
            try {
                result = fetcher.fetch(channel, preview);
                if (result == null) {
                    throw new IllegalStateException("Update fetcher returned null");
                }
                LOG.info("Latest version (" + channel + ", preview=" + preview + ") is " + result);
            } catch (Throwable exception) {
                failure = exception;
                LOG.warning("Failed to check for update", exception);
            }

            if (failure != null) {
                publish(new UpdateApplication.UpdateStatus(null, false, false, failure));
            } else if (result == null) {
                publish(new UpdateApplication.UpdateStatus(null, false, false,
                        new IllegalStateException("Update fetcher returned null")));
            } else {
                publish(new UpdateApplication.UpdateStatus(result, isOutdated(result), false, null));
            }
        }

        /// Commits status before notifying observers and contains observer runtime failures.
        private void publish(UpdateApplication.UpdateStatus newStatus) {
            try {
                status.set(newStatus);
            } catch (RuntimeException exception) {
                LOG.warning("Update status listener failed after publication", exception);
            }
        }
    }

    /// Fetches one remote version and may report transport, parsing, or verification failures.
    @NotNullByDefault
    @FunctionalInterface
    interface UpdateFetcher {
        /// Retrieves update metadata.
        ///
        /// @param channel selected update channel
        /// @param preview whether preview builds should be requested
        /// @return fetched version metadata
        /// @throws IOException when the request or response is invalid
        RemoteVersion fetch(UpdateChannel channel, boolean preview) throws IOException;
    }
}
