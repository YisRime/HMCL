// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.upgrade;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.application.UpdateApplication;
import org.jackhuang.hmcl.java.JavaRuntime;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.util.io.JarUtils;
import org.jackhuang.hmcl.util.platform.OSVersion;
import org.jackhuang.hmcl.util.platform.OperatingSystem;
import org.jackhuang.hmcl.util.platform.SystemInfo;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Performs framework-independent update download, verification, and process handoff operations.
public final class UpdateHandler {
    /// Pending-settings persistence barrier required before replacing the running launcher.
    private final UpdateApplication.SaveBarrier saveBarrier;

    /// Creates an update handler with no presentation dependencies.
    public UpdateHandler(UpdateApplication.SaveBarrier saveBarrier) {
        this.saveBarrier = Objects.requireNonNull(saveBarrier);
    }

    /// Evaluates update-related startup arguments without presenting UI.
    ///
    /// @param args launcher command-line arguments
    /// @param nestedApplication whether another application invoked the launcher entry point
    public UpdateApplication.StartupResult processArguments(String[] args, boolean nestedApplication) {
        breakForceUpdateFeature();

        if (nestedApplication) {
            try {
                performMigration();
                return new UpdateApplication.StartupResult(UpdateApplication.StartupAction.EXIT, null);
            } catch (IOException e) {
                LOG.warning("Failed to perform migration", e);
                return new UpdateApplication.StartupResult(UpdateApplication.StartupAction.MIGRATION_FAILED, e);
            }
        }

        if (args.length == 2 && args[0].equals("--apply-to")) {
            if (SystemInfo.CURRENT_OS == OperatingSystem.WINDOWS && !SystemInfo.SYSTEM_VERSION.isAtLeast(OSVersion.WINDOWS_7)) {
                return new UpdateApplication.StartupResult(UpdateApplication.StartupAction.UNSUPPORTED_PLATFORM, null);
            }

            try {
                applyUpdate(Paths.get(args[1]));
                return new UpdateApplication.StartupResult(UpdateApplication.StartupAction.EXIT, null);
            } catch (IOException e) {
                LOG.warning("Failed to apply update", e);
                return new UpdateApplication.StartupResult(UpdateApplication.StartupAction.APPLY_FAILED, e);
            }
        }

        if (isFirstLaunchAfterUpgrade()) {
            return new UpdateApplication.StartupResult(UpdateApplication.StartupAction.MANUAL_REBOOT_REQUIRED, null);
        }

        return new UpdateApplication.StartupResult(UpdateApplication.StartupAction.CONTINUE, null);
    }

    /// Creates the download and handoff task for an update file that was allocated by the UI.
    /// Settings and saved files are flushed before the new process starts.
    public Task<@Nullable Void> createUpdateTask(RemoteVersion version, Path downloaded) {
        return new HMCLDownloadTask(version, downloaded)
                .thenRunAsync(Schedulers.io(), () -> {
                    if (!IntegrityChecker.isSelfVerified() && !IntegrityChecker.DISABLE_SELF_INTEGRITY_CHECK) {
                        throw new IOException("Current JAR is not verified");
                    }

                    saveBarrier.flushBeforeUpdate();
                    requestUpdate(downloaded, getCurrentLocation());
                });
    }

    /// Identifies the update file, verifies the current launcher, and starts the handoff process.
    private static void applyUpdate(Path target) throws IOException {
        LOG.info("Applying update to " + target);

        Path self = getCurrentLocation();
        if (!IntegrityChecker.DISABLE_SELF_INTEGRITY_CHECK && !IntegrityChecker.isSelfVerified()) {
            throw new SelfVerificationException();
        }
        ExecutableHeaderHelper.copyWithHeader(self, target);

        Optional<Path> newFilename = tryRename(target, Metadata.VERSION);
        if (newFilename.isPresent()) {
            LOG.info("Move " + target + " to " + newFilename.get());
            try {
                Files.move(target, newFilename.get());
                target = newFilename.get();
            } catch (IOException e) {
                LOG.warning("Failed to move target", e);
            }
        }

        startJava(target);
    }

    /// Verifies the downloaded update and launches the helper process that replaces the current JAR.
    private static void requestUpdate(Path updateTo, Path self) throws IOException {
        if (!IntegrityChecker.DISABLE_SELF_INTEGRITY_CHECK) {
            IntegrityChecker.verifyJar(updateTo);
        }
        startJava(updateTo, "--apply-to", self.toString());
    }

    /// Starts a new Java process with the selected JAR and arguments while masking sensitive log values.
    public static void startJava(Path jar, String... appArgs) throws IOException {
        List<String> commandline = new ArrayList<>();
        commandline.add(JavaRuntime.getDefault().getBinary().toString());

        try {
            for (String inputArgument : ManagementFactory.getRuntimeMXBean().getInputArguments()) {
                if (inputArgument.startsWith("-D") || inputArgument.startsWith("-X")) {
                    commandline.add(inputArgument);
                }
            }
        } catch (Throwable ignored) {
            // ManagementFactory not available
            for (Map.Entry<Object, Object> entry : System.getProperties().entrySet()) {
                if (entry.getKey() instanceof String key && key.startsWith("hmcl.")) {
                    commandline.add("-D" + key + "=" + entry.getValue());
                }
            }
        }

        commandline.add("-jar");
        commandline.add(jar.toAbsolutePath().toString());
        commandline.addAll(Arrays.asList(appArgs));
        LOG.info("Starting process: " + maskCommandline(commandline));
        new ProcessBuilder(commandline)
                .directory(Paths.get("").toAbsolutePath().toFile())
                .inheritIO()
                .start();
    }

    /// Masks proxy and API-key system-property values before a process command is logged.
    private static String maskCommandline(List<String> commandline) {
        return commandline.stream().map(str -> {
            if (str.startsWith("-D")) {
                int eqIdx = str.indexOf('=');
                if (eqIdx != -1) {
                    String key = str.substring(2, eqIdx);
                    String value = str.substring(eqIdx + 1);
                    if (key.contains("http.proxy") ||
                            key.startsWith("https.proxy") ||
                            key.startsWith("socksProxy") ||
                            key.equals("hmcl.microsoft.auth.id") ||
                            key.equals("hmcl.curseforge.apikey")
                    ) {
                        return "-D" + key + "=" + (value.isEmpty() ? "" : value.charAt(0) + "*".repeat(value.length() - 1));
                    }
                }
            }

            return str;
        }).collect(Collectors.joining(" "));
    }

    /// Returns a versioned sibling filename when the target uses an HMCL versioned name.
    private static Optional<Path> tryRename(Path path, String newVersion) {
        String filename = path.getFileName().toString();
        Matcher matcher = Pattern.compile("^(?<prefix>[hH][mM][cC][lL][.-])(?<version>\\d+(?:\\.\\d+)*)(?<suffix>\\.[^.]+)$").matcher(filename);
        if (matcher.find()) {
            String newFilename = matcher.group("prefix") + newVersion + matcher.group("suffix");
            if (!newFilename.equals(filename)) {
                return Optional.of(path.resolveSibling(newFilename));
            }
        }
        return Optional.empty();
    }

    /// Resolves the current launcher JAR or reports that it cannot be located.
    private static Path getCurrentLocation() throws IOException {
        Path path = JarUtils.thisJarPath();
        if (path == null) {
            throw new IOException("Failed to find current HMCL location");
        }
        return path;
    }

    // ==== support for old versions ===
    /// Applies the current launcher JAR to the parent application's location during legacy migration.
    private static void performMigration() throws IOException {
        LOG.info("Migrating from old versions");

        Path location = getParentApplicationLocation()
                .orElseThrow(() -> new IOException("Failed to get parent application location"));

        requestUpdate(getCurrentLocation(), location);
    }

    /// Finds the parent application's launch path when running from an embedded launcher.
    private static Optional<Path> getParentApplicationLocation() {
        String command = System.getProperty("sun.java.command");
        if (command != null) {
            Path path = Paths.get(command);
            if (Files.isRegularFile(path)) {
                return Optional.of(path.toAbsolutePath());
            }
        }
        return Optional.empty();
    }

    /// Checks whether the launcher was renamed to its versioned upgrade filename.
    private static boolean isFirstLaunchAfterUpgrade() {
        Path currentPath = JarUtils.thisJarPath();
        if (currentPath != null) {
            Path updated = Metadata.HMCL_USER_HOME.resolve("HMCL-" + Metadata.VERSION + ".jar");
            if (currentPath.equals(updated.toAbsolutePath())) {
                return true;
            }
        }
        return false;
    }

    /// Removes the obsolete force-update marker created by HMCL 3.x installations.
    private static void breakForceUpdateFeature() {
        Path hmclVersionJson = Metadata.HMCL_USER_HOME.resolve("hmclver.json");
        if (Files.isRegularFile(hmclVersionJson)) {
            try {
                Map<?, ?> content = new Gson().fromJson(Files.readString(hmclVersionJson), Map.class);
                Object ver = content.get("ver");
                if (ver instanceof String && ((String) ver).startsWith("3.")) {
                    Files.delete(hmclVersionJson);
                    LOG.info("Successfully broke the force update feature");
                }
            } catch (IOException e) {
                LOG.warning("Failed to break the force update feature", e);
            } catch (JsonParseException e) {
                hmclVersionJson.toFile().delete();
            }
        }
    }
}
