// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.game.CrashReportAnalyzer;
import org.jackhuang.hmcl.game.GameDumpGenerator;
import org.jackhuang.hmcl.game.GameInstance;
import org.jackhuang.hmcl.game.LaunchOptions;
import org.jackhuang.hmcl.game.Log;
import org.jackhuang.hmcl.game.LogExporter;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.util.Lang;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.io.IOUtils;
import org.jackhuang.hmcl.util.logging.Logger;
import org.jackhuang.hmcl.util.platform.CommandBuilder;
import org.jackhuang.hmcl.util.platform.ManagedProcess;
import org.jetbrains.annotations.NotNullByDefault;
import org.tukaani.xz.XZInputStream;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Application commands for launcher and game-process diagnostics.
@NotNullByDefault
public final class LogApplication {
    /// Matches Fabric mod identifiers with an optional version suffix.
    private static final Pattern FABRIC_MOD_ID = Pattern.compile("\\{(?<modid>.*?) @ (?<version>.*?)\\}");

    /// Prevents instantiation.
    private LogApplication() {
    }

    /// Writes a JVM thread dump for a process to the supplied file.
    public static void writeDump(long pid, Path file) throws Exception {
        GameDumpGenerator.writeDumpTo(pid, file);
    }

    /// Writes the supplied game log lines to an export file in the current working directory.
    public static Path exportGameLogs(List<Log> logs) throws IOException {
        return exportGameLogs(Metadata.CURRENT_DIRECTORY, logs);
    }

    /// Writes redacted game log lines to an export file in the supplied directory.
    public static Path exportGameLogs(Path directory, List<Log> logs) throws IOException {
        String fileName = "minecraft-exported-logs-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss")) + ".log";
        Path logFile = directory.resolve(fileName).toAbsolutePath();
        Files.write(logFile, logs.stream().map(log -> Logger.filterForbiddenToken(log.getLog())).collect(Collectors.toList()));
        return logFile;
    }

    /// Creates and writes a JVM thread dump for a process in the current working directory.
    public static Path exportDump(long pid) throws Exception {
        return exportDump(Metadata.CURRENT_DIRECTORY, pid);
    }

    /// Creates and writes a JVM thread dump for a process in the supplied directory.
    public static Path exportDump(Path directory, long pid) throws Exception {
        String fileName = "minecraft-exported-jstack-dump-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss")) + ".log";
        Path dumpFile = directory.resolve(fileName).toAbsolutePath();
        writeDump(pid, dumpFile);
        return dumpFile;
    }

    /// Analyzes a crashed game's console and latest log in parallel.
    ///
    /// Results from the latest log overwrite matching rules from the console log; keywords are merged.
    public static CompletableFuture<CrashAnalysis> analyzeGameCrash(GameInstance gameInstance, List<Log> logs) {
        return analyzeGameCrash(gameInstance.getRunDirectory(), logs);
    }

    /// Analyzes crash output against the latest log in the supplied run directory.
    public static CompletableFuture<CrashAnalysis> analyzeGameCrash(Path runDirectory, List<Log> logs) {
        CompletableFuture<CrashAnalysis> console = CompletableFuture.supplyAsync(
                () -> analyzeConsoleLog(logs), Schedulers.io());
        CompletableFuture<CrashAnalysis> latest = CompletableFuture.supplyAsync(
                () -> analyzeLatestLog(runDirectory), Schedulers.io());
        return console.thenCombine(latest, CrashAnalysis::merge);
    }

    /// Exports crash diagnostics and the relevant game logs to a timestamped archive.
    public static CompletableFuture<Path> exportGameCrashInfo(ManagedProcess process, GameInstance gameInstance,
                                                               LaunchOptions options, List<Log> logs) {
        String fileName = "minecraft-exported-crash-info-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss")) + ".zip";
        Path logFile = Metadata.CURRENT_DIRECTORY.resolve(fileName).toAbsolutePath();

        return CompletableFuture.supplyAsync(() ->
                        logs.stream().map(Log::getLog).collect(Collectors.joining("\n")))
                .thenComposeAsync(logText -> {
                    long processStartTime = process.getProcess().info()
                            .startInstant()
                            .map(Instant::toEpochMilli).orElseGet(() -> {
                                try {
                                    return ManagementFactory.getRuntimeMXBean().getStartTime();
                                } catch (Throwable e) {
                                    LOG.warning("Failed to get process start time", e);
                                    return 0L;
                                }
                            });

                    return LogExporter.exportLogs(logFile, gameInstance, options, logText,
                            new CommandBuilder().addAll(process.getCommands()).toString(),
                            path -> {
                                try {
                                    FileTime lastModifiedTime = Files.getLastModifiedTime(path);
                                    return lastModifiedTime.toMillis() >= processStartTime;
                                } catch (Throwable e) {
                                    LOG.warning("Failed to read file attributes", e);
                                    return false;
                                }
                            });
                }).thenApply(ignored -> logFile);
    }

    /// Analyzes console output and the crash report it contains or references.
    private static CrashAnalysis analyzeConsoleLog(List<Log> logs) {
        String rawLog = logs.stream().map(Log::getLog).collect(Collectors.joining("\n"));

        String crashReport = null;
        try {
            crashReport = CrashReportAnalyzer.findCrashReport(rawLog);
        } catch (IOException e) {
            LOG.warning("Failed to read crash report", e);
        }
        if (crashReport == null) {
            crashReport = CrashReportAnalyzer.extractCrashReport(rawLog);
        }

        Set<String> keywords = crashReport != null
                ? CrashReportAnalyzer.findKeywordsFromCrashReport(crashReport)
                : new HashSet<>();
        return toCrashAnalysis(CrashReportAnalyzer.analyze(rawLog), keywords);
    }

    /// Analyzes the instance's latest.log when it is readable.
    private static CrashAnalysis analyzeLatestLog(Path runDirectory) {
        Path latestLog = runDirectory.resolve("logs/latest.log");
        if (!Files.isReadable(latestLog)) {
            return new CrashAnalysis(List.of(), Set.of());
        }

        try {
            String log = FileUtils.readTextMaybeNativeEncoding(latestLog);
            return toCrashAnalysis(CrashReportAnalyzer.analyze(log), CrashReportAnalyzer.findKeywordsFromCrashReport(log));
        } catch (IOException e) {
            LOG.warning("Failed to read logs/latest.log", e);
            return new CrashAnalysis(List.of(), Set.of());
        }
    }

    /// Converts analyzer results into presentation-neutral crash reasons.
    private static CrashAnalysis toCrashAnalysis(Set<CrashReportAnalyzer.Result> results, Set<String> keywords) {
        List<CrashReason> reasons = new ArrayList<>();
        for (CrashReportAnalyzer.Result result : results) {
            reasons.add(toCrashReason(result));
        }
        return new CrashAnalysis(reasons, keywords);
    }

    /// Builds the localized message key and arguments for one analyzer result.
    private static CrashReason toCrashReason(CrashReportAnalyzer.Result result) {
        CrashReportAnalyzer.Rule rule = result.rule();
        String messageKey;
        List<String> arguments;
        switch (rule) {
            case TOO_OLD_JAVA -> {
                messageKey = "game.crash.reason.too_old_java";
                arguments = List.of(String.valueOf(CrashReportAnalyzer.getJavaVersionFromMajorVersion(
                        Integer.parseInt(result.matcher().group("expected")))));
            }
            case MOD_RESOLUTION_CONFLICT, MOD_RESOLUTION_MISSING, MOD_RESOLUTION_COLLECTION -> {
                messageKey = "game.crash.reason." + rule.name().toLowerCase(Locale.ROOT);
                arguments = List.of(
                        translateFabricModId(result.matcher().group("sourcemod")),
                        parseFabricModId(result.matcher().group("destmod")),
                        parseFabricModId(result.matcher().group("destmod")));
            }
            case MOD_RESOLUTION_MISSING_MINECRAFT -> {
                messageKey = "game.crash.reason." + rule.name().toLowerCase(Locale.ROOT);
                arguments = List.of(
                        translateFabricModId(result.matcher().group("mod")),
                        result.matcher().group("version"));
            }
            case MOD_FOREST_OPTIFINE, TWILIGHT_FOREST_OPTIFINE, PERFORMANT_FOREST_OPTIFINE,
                    JADE_FOREST_OPTIFINE, NEOFORGE_FOREST_OPTIFINE -> {
                messageKey = "game.crash.reason.mod";
                arguments = List.of("OptiFine");
            }
            default -> {
                messageKey = "game.crash.reason." + rule.name().toLowerCase(Locale.ROOT);
                arguments = new ArrayList<>();
                for (String groupName : rule.getGroupNames()) {
                    arguments.add(result.matcher().group(groupName));
                }
            }
        }
        return new CrashReason(rule.name(), messageKey, List.copyOf(arguments));
    }

    /// Maps known Fabric loader identifiers to display names.
    private static String translateFabricModId(String modName) {
        return switch (modName) {
            case "fabricloader" -> "Fabric";
            case "fabric" -> "Fabric API";
            case "minecraft" -> "Minecraft";
            default -> modName;
        };
    }

    /// Formats a Fabric mod identifier with its version when present.
    private static String parseFabricModId(String modName) {
        Matcher matcher = FABRIC_MOD_ID.matcher(modName);
        if (matcher.find()) {
            String modid = matcher.group("modid");
            String version = matcher.group("version");
            if ("[*]".equals(version)) {
                return i18n("game.crash.reason.mod_resolution_mod_version.any", translateFabricModId(modid));
            }
            return i18n("game.crash.reason.mod_resolution_mod_version", translateFabricModId(modid), version);
        }
        return translateFabricModId(modName);
    }

    /// Exports recent launcher logs asynchronously to the current working directory.
    ///
    /// @return a future that completes with the exported log or archive path
    public static CompletableFuture<Path> exportLogs() {
        return CompletableFuture.supplyAsync(Lang.wrap(LogApplication::exportLogsNow), Schedulers.io());
    }

    /// Writes the latest logs to a single file or a compressed archive of recent logs.
    private static Path exportLogsNow() throws IOException {
        String nameBase = "hmcl-exported-logs-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss"));
        List<Path> recentLogFiles = LOG.findRecentLogFiles(5);

        Path outputFile;
        if (recentLogFiles.isEmpty()) {
            outputFile = Metadata.CURRENT_DIRECTORY.resolve(nameBase + ".log");

            LOG.info("Exporting latest logs to " + outputFile);
            try (OutputStream output = Files.newOutputStream(outputFile)) {
                LOG.exportLogs(output);
            }
        } else {
            outputFile = Metadata.CURRENT_DIRECTORY.resolve(nameBase + ".zip");

            LOG.info("Exporting latest logs to " + outputFile);

            byte[] buffer = new byte[IOUtils.DEFAULT_BUFFER_SIZE];
            try (var os = Files.newOutputStream(outputFile);
                 var zos = new ZipOutputStream(os)) {

                Set<String> entryNames = new HashSet<>();

                for (Path path : recentLogFiles) {
                    String fileName = FileUtils.getName(path);
                    String extension = StringUtils.substringAfterLast(fileName, '.');

                    if ("gz".equals(extension) || "xz".equals(extension)) {
                        // Decompress supported log archives; fall back to copying the compressed bytes
                        // into the zip when the archive cannot be opened.
                        InputStream input = null;
                        try {
                            input = Files.newInputStream(path);
                            input = "gz".equals(extension)
                                    ? new GZIPInputStream(input)
                                    : new XZInputStream(input);
                        } catch (Throwable ex) {
                            LOG.warning("Failed to open log file " + path, ex);
                            IOUtils.closeQuietly(input, ex);
                            input = null;
                        }

                        String entryName = getEntryName(entryNames, StringUtils.substringBeforeLast(fileName, "."));
                        if (input != null && exportLogFile(zos, path, entryName, input, buffer))
                            continue;
                    }

                    InputStream input;
                    try {
                        input = Files.newInputStream(path);
                    } catch (Throwable ex) {
                        LOG.warning("Failed to open log file " + path, ex);
                        continue;
                    }

                    exportLogFile(zos, path, getEntryName(entryNames, fileName), input, buffer);
                }

                zos.putNextEntry(new ZipEntry(getEntryName(entryNames, "hmcl-latest.log")));
                LOG.exportLogs(zos);
                zos.closeEntry();
            }
        }

        return outputFile;
    }

    /// Returns a unique archive entry name, adding a numeric suffix on collision.
    private static String getEntryName(Set<String> entryNames, String name) {
        if (entryNames.add(name)) {
            return name;
        }

        for (long i = 1; ; i++) {
            String newName = name + "." + i;
            if (entryNames.add(newName)) {
                return newName;
            }
        }
    }

    /// Copies one log stream into the current zip entry and always closes the input and entry.
    ///
    /// If no exception occurs, this method returns `true`;
    /// If an exception occurs while reading from `input`, this method returns `false`;
    /// If an exception occurs while writing to `output`, this method will throw it as is.
    private static boolean exportLogFile(ZipOutputStream output,
                                         Path file,
                                         String entryName,
                                         InputStream input,
                                         byte[] buffer) throws IOException {
        //noinspection TryFinallyCanBeTryWithResources
        try {
            output.putNextEntry(new ZipEntry(entryName));
            int read;
            while (true) {
                try {
                    read = input.read(buffer);
                    if (read <= 0)
                        return true;
                } catch (Throwable ex) {
                    LOG.warning("Failed to decompress log file " + file, ex);
                    return false;
                }

                output.write(buffer, 0, read);
            }
        } finally {
            try {
                input.close();
            } catch (Throwable ex) {
                LOG.warning("Failed to close log file " + file, ex);
            }
            output.closeEntry();
        }
    }

    /// One presentation-neutral crash reason with its localization key and arguments.
    @NotNullByDefault
    public record CrashReason(String ruleName, String messageKey, @org.jetbrains.annotations.Unmodifiable List<String> arguments) {
        /// Creates an immutable reason record.
        public CrashReason {
            arguments = List.copyOf(arguments);
        }
    }

    /// Merged crash analysis results and diagnostic keywords.
    @NotNullByDefault
    public record CrashAnalysis(@org.jetbrains.annotations.Unmodifiable List<CrashReason> reasons, @org.jetbrains.annotations.Unmodifiable Set<String> keywords) {
        /// Creates an immutable analysis snapshot.
        public CrashAnalysis {
            reasons = List.copyOf(reasons);
            keywords = Set.copyOf(keywords);
        }

        /// Merges two analyses, preferring the second analysis for duplicate rules.
        private static CrashAnalysis merge(CrashAnalysis first, CrashAnalysis second) {
            EnumMap<CrashReportAnalyzer.Rule, CrashReason> merged = new EnumMap<>(CrashReportAnalyzer.Rule.class);
            for (CrashReason reason : first.reasons) {
                merged.put(CrashReportAnalyzer.Rule.valueOf(reason.ruleName()), reason);
            }
            for (CrashReason reason : second.reasons) {
                merged.put(CrashReportAnalyzer.Rule.valueOf(reason.ruleName()), reason);
            }
            Set<String> keywords = new HashSet<>(first.keywords);
            keywords.addAll(second.keywords);
            return new CrashAnalysis(new ArrayList<>(merged.values()), keywords);
        }
    }
}
