// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.game.Log;
import org.jackhuang.hmcl.util.Log4jLevel;
import org.jackhuang.hmcl.util.logging.Logger;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Verifies framework-independent launch diagnostics behavior.
@NotNullByDefault
public final class LaunchDiagnosticsTest {
    /// Exported game logs redact registered access tokens and close their file before returning.
    @Test
    public void exportGameLogsRedactsTokensAndReleasesFile(@TempDir Path tempDirectory) throws IOException {
        String token = "launch-secret-token-123456";
        Logger.registerAccessToken(token);

        Path exported = LogApplication.exportGameLogs(tempDirectory,
                List.of(new Log("Authorization: " + token, Log4jLevel.INFO)));

        assertEquals(List.of("Authorization: <access token>"),
                Files.readAllLines(exported, StandardCharsets.UTF_8));
        Files.delete(exported);
        assertFalse(Files.exists(exported));
    }

    /// Crash analysis combines console output with the instance's latest log.
    @Test
    public void analyzeGameCrashMergesConsoleAndLatestLog(@TempDir Path tempDirectory) throws Exception {
        Path logsDirectory = Files.createDirectories(tempDirectory.resolve("logs"));
        Files.writeString(logsDirectory.resolve("latest.log"), "Manually triggered debug crash", StandardCharsets.UTF_8);

        LogApplication.CrashAnalysis analysis = LogApplication.analyzeGameCrash(
                tempDirectory,
                List.of(new Log("java.lang.OutOfMemoryError: Java heap space", Log4jLevel.ERROR)))
                .get(10, TimeUnit.SECONDS);

        var rules = analysis.reasons().stream()
                .map(LogApplication.CrashReason::ruleName)
                .collect(Collectors.toSet());
        assertTrue(rules.contains("OUT_OF_MEMORY"));
        assertTrue(rules.contains("DEBUG_CRASH"));
    }
}
