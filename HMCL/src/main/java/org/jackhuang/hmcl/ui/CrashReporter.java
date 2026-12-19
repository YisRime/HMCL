// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui;

import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import org.jackhuang.hmcl.countly.CrashReport;
import org.jackhuang.hmcl.util.Pair;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.SwingUtils;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;

import static org.jackhuang.hmcl.util.Pair.pair;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Presents fatal errors and opens the crash window after an uncaught exception.
///
/// Crash-report persistence shutdown is supplied by the application composition root.
@NotNullByDefault
public final class CrashReporter implements Thread.UncaughtExceptionHandler {

    /// Maps known startup failures to localized or explanatory messages.
    @NotNullByDefault
    private static final class Hole {
        /// Known failure signatures and their user-facing descriptions.
        private static final @Unmodifiable List<Pair<String, String>> SOURCE = List.of(
                pair("Location is not set", i18n("crash.NoClassDefFound")),
                pair("UnsatisfiedLinkError", i18n("crash.user_fault")),
                pair("java.time.zone.ZoneRulesException: Unable to load TZDB time-zone rules", i18n("crash.user_fault")),
                pair("java.lang.NoClassDefFoundError", i18n("crash.NoClassDefFound")),
                pair("org.jackhuang.hmcl.util.ResourceNotFoundError", i18n("crash.NoClassDefFound")),
                pair("java.lang.VerifyError", i18n("crash.NoClassDefFound")),
                pair("java.lang.NoSuchMethodError", i18n("crash.NoClassDefFound")),
                pair("java.lang.NoSuchFieldError", i18n("crash.NoClassDefFound")),
                pair("javax.imageio.IIOException", i18n("crash.NoClassDefFound")),
                pair("netscape.javascript.JSException", i18n("crash.NoClassDefFound")),
                pair("java.lang.IncompatibleClassChangeError", i18n("crash.NoClassDefFound")),
                pair("java.lang.ClassFormatError", i18n("crash.NoClassDefFound")),
                pair("com.sun.javafx.css.StyleManager.findMatchingStyles", i18n("launcher.update_java")),
                pair("NoSuchAlgorithmException", "Has your operating system been installed completely or is a ghost system?")
        );
    }

    /// Whether qualifying uncaught exceptions open the detailed crash window.
    private final boolean showCrashWindow;
    /// Shuts down application settings persistence after a fatal exception is handled.
    private final Runnable shutdown;

    /// Creates a fatal-error handler with application-owned shutdown behavior.
    ///
    /// @param showCrashWindow whether qualifying failures display the detailed crash window
    /// @param shutdown shuts down application persistence after the error is handled
    public CrashReporter(boolean showCrashWindow, Runnable shutdown) {
        this.showCrashWindow = showCrashWindow;
        this.shutdown = shutdown;
    }

    /// Checks whether the exception should be shown as an ordinary crash.
    /// Known missing-runtime and incompatible-class failures receive an informational message instead.
    ///
    /// @param exception the uncaught exception to inspect
    /// @return whether the detailed crash window may be shown
    private boolean checkThrowable(Throwable exception) {
        String stackTrace = StringUtils.getStackTrace(exception);
        for (Pair<String, String> entry : Hole.SOURCE) {
            if (stackTrace.contains(entry.getKey())) {
                if (StringUtils.isNotBlank(entry.getValue())) {
                    String info = entry.getValue();
                    LOG.error(info);
                    try {
                        Alert alert = new Alert(AlertType.INFORMATION, info);
                        alert.setTitle(i18n("message.info"));
                        alert.setHeaderText(i18n("message.info"));
                        alert.showAndWait();
                    } catch (Throwable displayFailure) {
                        try {
                            SwingUtils.showErrorDialog(info);
                        } catch (Throwable fallbackFailure) {
                            displayFailure.addSuppressed(fallbackFailure);
                        }
                        LOG.error("Unable to show message", displayFailure);
                    }
                }
                return false;
            }
        }
        return true;
    }

    /// Logs and presents an uncaught exception, then shuts down persistence and logging.
    ///
    /// @param thread the thread where the exception escaped
    /// @param exception the uncaught exception
    @Override
    public void uncaughtException(Thread thread, Throwable exception) {
        LOG.error("Uncaught exception in thread " + thread.getName(), exception);

        try {
            CrashReport report = new CrashReport(thread, exception);
            if (!report.shouldBeReport())
                return;

            LOG.error(report.getDisplayText());
            Platform.runLater(() -> {
                if (checkThrowable(exception) && showCrashWindow)
                    new CrashWindow(report).show();
            });
        } catch (Throwable handlingException) {
            LOG.error("Unable to handle uncaught exception", handlingException);
        }

        shutdown.run();
        LOG.shutdown();
    }
}
