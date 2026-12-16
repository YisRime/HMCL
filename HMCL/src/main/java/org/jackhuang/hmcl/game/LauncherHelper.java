// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.game;

import org.jackhuang.hmcl.application.LaunchInteraction;
import org.jackhuang.hmcl.application.LaunchInteraction.MessageType;
import org.jackhuang.hmcl.auth.*;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorDownloadException;
import org.jackhuang.hmcl.auth.offline.OfflineAccount;
import org.jackhuang.hmcl.download.DefaultDependencyManager;
import org.jackhuang.hmcl.download.DownloadProvider;
import org.jackhuang.hmcl.download.InstallStage;
import org.jackhuang.hmcl.download.game.*;
import org.jackhuang.hmcl.java.JavaManager;
import org.jackhuang.hmcl.java.JavaRuntime;
import org.jackhuang.hmcl.launch.*;
import org.jackhuang.hmcl.modpack.ModpackCompletionException;
import org.jackhuang.hmcl.modpack.ModpackConfiguration;
import org.jackhuang.hmcl.modpack.ModpackProvider;
import org.jackhuang.hmcl.setting.GameSettings;
import org.jackhuang.hmcl.setting.JavaVersionType;
import org.jackhuang.hmcl.setting.LauncherVisibility;
import org.jackhuang.hmcl.task.*;
import org.jackhuang.hmcl.util.*;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.io.ResponseCodeException;
import org.jackhuang.hmcl.util.platform.*;
import org.jackhuang.hmcl.util.platform.windows.WinReg;
import org.jackhuang.hmcl.util.platform.windows.WinRegRoot;
import org.jackhuang.hmcl.util.versioning.GameVersionNumber;
import org.jackhuang.hmcl.util.versioning.VersionNumber;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.net.SocketTimeoutException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

import static org.jackhuang.hmcl.setting.SettingsManager.state;
import static org.jackhuang.hmcl.util.DataSizeUnit.MEGABYTES;
import static org.jackhuang.hmcl.util.Lang.resolveException;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;
import static org.jackhuang.hmcl.util.logging.Logger.TIME_FORMATTER;
import static org.jackhuang.hmcl.util.platform.SystemInfo.SYSTEM_PLATFORM;

/// Coordinates game launch tasks through an injected UI interaction port.
@NotNullByDefault
public final class LauncherHelper {

    /// Identifies the native memory agent advice shown at most once.
    private static final String LWJGL_3_4_1_TIP = "lwjgl3.4.1-ffm";

    /// The game instance captured for this launch.
    private final HMCLGameInstance gameInstance;
    /// The account used for authentication.
    private Account account;
    /// The output script, or null when starting a process.
    private @Nullable Path scriptFile;
    /// The instance settings captured for this launch.
    private final GameSettings.Effective setting;
    /// The launcher visibility after startup.
    private LauncherVisibility launcherVisibility;
    /// Whether the process output is shown live.
    private boolean showLogs;
    /// The optional quick-play target.
    private @Nullable QuickPlayOption quickPlayOption;
    /// Whether offline skin loading is disabled.
    private boolean disableOfflineSkin = false;
    /// The presentation and interaction implementation supplied by the caller.
    private final LaunchInteraction interaction;

    /// Captures launch settings and creates a progress handle through the interaction port.
    public LauncherHelper(HMCLGameInstance gameInstance, Account account, LaunchInteraction interaction) {
        this.gameInstance = Objects.requireNonNull(gameInstance);
        this.account = Objects.requireNonNull(account);
        this.setting = gameInstance.getEffectiveSettings();
        this.launcherVisibility = setting.getInheritable(GameSettings::launcherVisibilityProperty);
        this.showLogs = setting.getInheritable(GameSettings::showLogsProperty);
        this.interaction = Objects.requireNonNull(interaction);
        this.launchingStepsPane = interaction.createProgress(i18n("instance.launch.title", this.gameInstance.id.id()));
    }

    /// Returns the instance captured for this launch.
    public HMCLGameInstance getGameInstance() {
        return gameInstance;
    }

    /// Returns the captured instance's repository.
    private HMCLGameRepository repository() {
        return gameInstance.getRepository();
    }

    /// The progress handle owned by this launch.
    private final LaunchInteraction.Progress launchingStepsPane;

    /// Returns the account used for authentication.
    public Account getAccount() {
        return account;
    }

    /// Changes the account used for authentication before launch.
    public void setAccount(Account account) {
        this.account = account;
    }

    /// Keeps the launcher visible and shows live process logs.
    public void setTestMode() {
        launcherVisibility = LauncherVisibility.KEEP;
        showLogs = true;
    }

    /// Keeps the launcher visible after startup.
    public void setKeep() {
        launcherVisibility = LauncherVisibility.KEEP;
    }

    /// Sets the quick-play target for this launch.
    public void setQuickPlayOption(QuickPlayOption quickPlayOption) {
        this.quickPlayOption = quickPlayOption;
    }

    /// Disables offline skin loading for this launch.
    public void setDisableOfflineSkin() {
        disableOfflineSkin = true;
    }

    /// Shows progress and starts the launch pipeline on the interaction's UI thread.
    public void launch() {
        interaction.checkUiThread();

        LOG.info("Launching game instance: " + gameInstance.getId());

        interaction.showProgress(launchingStepsPane);
        launch0();
    }

    /// Runs the launch pipeline to produce a script instead of starting a process.
    public void makeLaunchScript(Path scriptFile) {
        this.scriptFile = Objects.requireNonNull(scriptFile);
        launch();
    }

    /// Builds and executes the launch pipeline for the captured game instance.
    @SuppressWarnings("NonAtomicOperationOnVolatileField")
    private void launch0() {
        // https://github.com/HMCL-dev/HMCL/pull/4121
        PROCESSES.removeIf(it -> it.get() == null);

        final var context = new Object() {
            /// Manifest repaired before dependency checks and process creation.
            volatile @Nullable GameInstanceManifest launchManifest;
            /// Runtime selected by the initial launch check.
            volatile @Nullable JavaRuntime javaRuntime;
            /// Executable selected after runtime resolution.
            volatile @Nullable Path javaExecutable;
        };

        HMCLGameRepository repository = repository();
        DefaultDependencyManager dependencyManager = repository.getDependency();
        boolean integrityCheck = gameInstance.unmarkLaunchedAbnormally();
        CountDownLatch launchingLatch = new CountDownLatch(1);
        List<String> javaAgents = new ArrayList<>(0);
        List<String> javaArguments = new ArrayList<>(0);

        // Resolve already deduplicated libraries; apply loader-specific argument repairs for this launch.
        context.launchManifest = LaunchManifestNormalizer.repairForLaunch(gameInstance.getResolvedManifest());

        TaskExecutor executor = checkGameState(gameInstance, setting, context.launchManifest)
                .thenComposeAsync(java -> {
                    context.javaRuntime = Objects.requireNonNull(java);
                    context.javaExecutable = java.getBinary();
                    if (java.getPlatform().os() == OperatingSystem.WINDOWS
                            && scriptFile == null
                            && !setting.getInheritable(GameSettings::notUseJavawProperty)
                            && FileUtils.getName(java.getBinary()).equalsIgnoreCase("java.exe")) {
                        Path javawBinary = java.getBinary().resolveSibling("javaw.exe");
                        if (Files.isRegularFile(javawBinary)) {
                            context.javaExecutable = javawBinary;
                        }
                    }

                    context.launchManifest = NativePatcher.patchNative(gameInstance, context.launchManifest, java, setting, javaArguments);
                    if (setting.getInheritable(GameSettings::notCheckGameProperty))
                        return Task.allOf().withStage(LaunchStage.DEPENDENCIES);
                    return Task.allOf(
                            dependencyManager.checkGameCompletionAsync(gameInstance, context.launchManifest, integrityCheck),
                            Task.composeOptionalAsync(() -> {
                                try {
                                    @Nullable ModpackConfiguration<?> configuration =
                                            gameInstance.readModpackConfiguration();
                                    if (configuration == null) return null;
                                    @Nullable ModpackProvider provider =
                                            ModpackHelper.getProviderByType(configuration.getType());
                                    if (provider == null) return null;
                                    else return provider.createCompletionTask(
                                            dependencyManager,
                                            gameInstance);
                                } catch (IOException e) {
                                    return null;
                                }
                            }),
                            Task.composeOptionalAsync(() -> {
                                if (SystemInfo.CURRENT_OS != OperatingSystem.WINDOWS
                                        || !(setting.getRenderer(gameInstance.getVersion()) instanceof Renderer.Driver renderer)
                                        || renderer.mesaDriverName() == null)
                                    return null;

                                @Nullable Library lib = NativePatcher.getWindowsMesaLoader(java, renderer, SystemInfo.SYSTEM_VERSION);
                                if (lib == null)
                                    return null;
                                Path file = gameInstance.getLayout().getLibraryFile(gameInstance.getId(), lib);
                                if (file.toAbsolutePath().toString().indexOf('=') >= 0) {
                                    LOG.warning("Invalid character '=' in the libraries directory path, unable to attach software renderer loader");
                                    return null;
                                }

                                String agent = FileUtils.getAbsolutePath(file) + "=" + renderer.mesaDriverName();

                                if (GameLibrariesTask.shouldDownloadLibrary(repository, context.launchManifest, lib, integrityCheck)) {
                                    return new LibraryDownloadTask(dependencyManager, file, lib)
                                            .thenRunAsync(() -> javaAgents.add(agent));
                                } else {
                                    javaAgents.add(agent);
                                    return null;
                                }
                            })
                    ).withStage(LaunchStage.DEPENDENCIES);
                })
                .thenComposeAsync(() -> new GameVerificationFixTask(gameInstance, gameInstance.getVersion(), context.launchManifest))
                .thenComposeAsync(() -> {
                    if (setting.getInheritable(GameSettings::allowAutoAgentProperty)
                            || setting.getInheritable(GameSettings::noJVMOptionsProperty)
                            || setting.getInheritable(GameSettings::noOptimizingJVMOptionsProperty)
                            || Boolean.TRUE.equals(state().getShownTips().get(LWJGL_3_4_1_TIP))
                            || !NativePatcher.needPatchMemoryUtil(context.launchManifest, context.javaRuntime.getParsedVersion())) {
                        return Task.completed(null);
                    } else {
                        CompletableFuture<Void> future = new CompletableFuture<>();
                        interaction.runInUi(() -> {
                            interaction.confirm(i18n("launch.advice.lwjgl_3_4_1"), i18n("launch.advice.lwjgl_3_4_1.title"), MessageType.QUESTION, () -> {
                                state().getShownTips().put(LWJGL_3_4_1_TIP, true);
                                enableAutoAgentForCurrentSetting();
                                future.complete(null);
                            }, () -> {
                                state().getShownTips().put(LWJGL_3_4_1_TIP, true);
                                future.complete(null);
                            });
                        });
                        return Task.fromCompletableFuture(future);
                    }
                })
                .thenComposeAsync(() -> logIn(account).withStage(LaunchStage.LOGIN))
                .thenComposeAsync(authInfo -> Task.supplyAsync(() -> {
                    LaunchOptions.Builder launchOptionsBuilder = gameInstance.getLaunchOptions(
                            context.javaRuntime,
                            context.javaExecutable,
                            repository.getBaseDirectory(),
                            javaAgents,
                            javaArguments,
                            scriptFile != null);
                    if (disableOfflineSkin) {
                        launchOptionsBuilder.setDaemon(false);
                    }
                    if (quickPlayOption != null) {
                        launchOptionsBuilder.setQuickPlayOption(quickPlayOption);
                    }

                    if (SystemInfo.CURRENT_OS == OperatingSystem.WINDOWS && setting.getInheritable(GameSettings::highPerformanceProperty)) {
                        @Nullable String javaPathGpuReg = FileUtils.getAbsolutePath(context.javaExecutable);
                        try {
                            @Nullable WinReg reg = WinReg.INSTANCE;
                            if (reg != null) {
                                @Nullable Object current = reg.queryValue(
                                        WinRegRoot.HKEY_CURRENT_USER,
                                        "Software\\Microsoft\\DirectX\\UserGpuPreferences",
                                        javaPathGpuReg
                                );
                                if (current == null) {
                                    boolean result = reg.setValue(
                                            WinRegRoot.HKEY_CURRENT_USER,
                                            "Software\\Microsoft\\DirectX\\UserGpuPreferences",
                                            javaPathGpuReg,
                                            "GpuPreference=2;"
                                    );
                                    if (result)
                                        LOG.info("Successfully applied high performance GPU preference for java: " + javaPathGpuReg);
                                    else
                                        LOG.warning("Failed to apply high performance GPU preference for java: " + javaPathGpuReg);
                                } else {
                                    LOG.info("GPU preference for %s already exists: %s".formatted(javaPathGpuReg, current));
                                }
                            }
                        } catch (Exception e) {
                            LOG.warning("Failed to apply high performance GPU preference", e);
                        }
                    }

                    LaunchOptions launchOptions = launchOptionsBuilder.create();

                    LOG.info("Here's the structure of game mod directory:\n" + FileUtils.printFileStructure(gameInstance.getModsDirectory(), 10));

                    return new HMCLGameLauncher(
                            gameInstance,
                            context.launchManifest,
                            authInfo,
                            launchOptions,
                            launcherVisibility == LauncherVisibility.CLOSE
                                    ? null // Unnecessary to start listening to game process output when close launcher immediately after game launched.
                                    : new HMCLProcessListener(authInfo, launchOptions, launchingLatch, gameInstance.getVersion().compareTo(GameVersionNumber.unknown()) != 0)
                    );
                }).thenComposeAsync(launcher -> { // launcher is prev task's result
                    if (scriptFile == null) {
                        return Task.supplyAsync(launcher::launch);
                    } else {
                        return Task.supplyAsync(() -> {
                            launcher.makeLaunchScript(scriptFile);
                            launchingLatch.countDown();
                            return null;
                        });
                    }
                }).thenAcceptAsync(process -> { // process is LaunchTask's result
                    if (scriptFile == null) {
                        PROCESSES.add(new WeakReference<>(process));
                        if (launcherVisibility == LauncherVisibility.CLOSE)
                            interaction.stopApplication();
                        else
                            launchingStepsPane.setCancel(() -> {
                                process.stop();
                                launchingStepsPane.close();
                            });
                    } else {
                        interaction.runLater(() -> {
                            launchingStepsPane.close();
                            interaction.showMessage(i18n("instance.launch_script.success", FileUtils.getAbsolutePath(scriptFile)), null, MessageType.INFO, null);
                        });
                    }
                }).withFakeProgress(
                        new TaskName.Simple(i18n("message.doing")),
                        () -> launchingLatch.getCount() == 0, 6.95
                ).withStage(LaunchStage.LAUNCH))
                .withStageHints(
                        new TaskStage.Hint(LaunchStage.JAVA),
                        new TaskStage.Hint(LaunchStage.DEPENDENCIES,
                                List.of(InstallStage.ASSETS, InstallStage.LIBRARIES, InstallStage.MODPACK_DOWNLOAD)),
                        new TaskStage.Hint(LaunchStage.LOGIN),
                        new TaskStage.Hint(LaunchStage.LAUNCH))
                .executor();
        launchingStepsPane.setExecutor(executor, false);
        executor.addTaskListener(new TaskListener() {

            /// Closes launch progress and presents non-cancellation failures on the UI thread.
            @Override
            public void onStop(boolean success, TaskExecutor executor) {
                interaction.runLater(() -> {
                    // Check if the application has stopped
                    // because onStop will be invoked if tasks fail when the executor service shut down.
                    if (!interaction.isApplicationStopped()) {
                        launchingStepsPane.close();
                        if (!success) {
                            @Nullable Exception ex = executor.getException();
                            if (ex != null && !(ex instanceof CancellationException)) {
                                String message;
                                if (ex instanceof ModpackCompletionException) {
                                    if (ex.getCause() instanceof FileNotFoundException)
                                        message = i18n("modpack.type.curse.not_found");
                                    else
                                        message = i18n("modpack.type.curse.error");
                                } else if (ex instanceof PermissionException) {
                                    message = i18n("launch.failed.executable_permission");
                                } else if (ex instanceof ProcessCreationException) {
                                    message = i18n("launch.failed.creating_process") + "\n" + ex.getLocalizedMessage();
                                } else if (ex instanceof NotDecompressingNativesException) {
                                    message = i18n("launch.failed.decompressing_natives") + "\n" + ex.getLocalizedMessage();
                                } else if (ex instanceof LibraryDownloadException) {
                                    message = i18n("launch.failed.download_library", ((LibraryDownloadException) ex).getLibrary().name()) + "\n";
                                    if (ex.getCause() instanceof ResponseCodeException rce) {
                                        int responseCode = rce.getResponseCode();
                                        String url = rce.getUrl();
                                        if (responseCode == 404)
                                            message += i18n("download.code.404", url);
                                        else
                                            message += i18n("download.failed", url, responseCode);
                                    } else {
                                        message += StringUtils.getStackTrace(ex.getCause());
                                    }
                                } else if (ex instanceof DownloadException de) {
                                    String url = de.getUrl();
                                    if (ex.getCause() instanceof SocketTimeoutException) {
                                        message = i18n("install.failed.downloading.timeout", url);
                                    } else if (ex.getCause() instanceof ResponseCodeException responseCodeException) {
                                        if (I18n.hasKey("download.code." + responseCodeException.getResponseCode())) {
                                            message = i18n("download.code." + responseCodeException.getResponseCode(), url);
                                        } else {
                                            message = i18n("install.failed.downloading.detail", url) + "\n" + StringUtils.getStackTrace(ex.getCause());
                                        }
                                    } else {
                                        message = i18n("install.failed.downloading.detail", url) + "\n" + StringUtils.getStackTrace(ex.getCause());
                                    }
                                } else if (ex instanceof GameAssetIndexDownloadTask.GameAssetIndexMalformedException) {
                                    message = i18n("assets.index.malformed");
                                } else if (ex instanceof AuthlibInjectorDownloadException) {
                                    message = i18n("account.failed.injector_download_failure");
                                } else if (ex instanceof CharacterDeletedException) {
                                    message = i18n("account.failed.character_deleted");
                                } else if (ex instanceof ResponseCodeException rce) {
                                    int responseCode = rce.getResponseCode();
                                    String url = rce.getUrl();
                                    if (responseCode == 404)
                                        message = i18n("download.code.404", url);
                                    else
                                        message = i18n("download.failed", url, responseCode);
                                } else if (ex instanceof CommandTooLongException) {
                                    message = i18n("launch.failed.command_too_long");
                                } else if (ex instanceof ExecutionPolicyLimitException) {
                                    interaction.promptExecutionPolicy(i18n("launch.failed.execution_policy"),
                                            i18n("launch.failed.execution_policy.hint"), handler -> {
                                                if (CommandBuilder.setExecutionPolicy()) {
                                                    LOG.info("Set the ExecutionPolicy for the scope 'CurrentUser' to 'RemoteSigned'");
                                                    handler.resolve();
                                                } else {
                                                    LOG.warning("Failed to set ExecutionPolicy");
                                                    handler.reject(i18n("launch.failed.execution_policy.failed_to_set"));
                                                }
                                            });

                                    return;
                                } else if (ex instanceof AccessDeniedException) {
                                    message = i18n("exception.access_denied", ((AccessDeniedException) ex).getFile());
                                } else {
                                    message = StringUtils.getStackTrace(ex);
                                }
                                interaction.showMessage(message,
                                        scriptFile == null ? i18n("launch.failed") : i18n("instance.launch_script.failed"),
                                        MessageType.ERROR, null);
                            }
                        }
                    }
                    launchingStepsPane.setExecutor(null, false);
                });
            }
        });

        launchingStepsPane.startExecutor();
    }

    /// Checks launch requirements, allowing required Java downloads to share this launch's execution slot.
    private Task<JavaRuntime> checkGameState(HMCLGameInstance gameInstance, GameSettings.Effective setting, GameInstanceManifest manifest) {
        GameComponentAnalyzer analyzer = GameComponentAnalyzer.analyze(manifest, gameInstance.getVersion());
        GameVersionNumber gameVersion = gameInstance.getVersion();

        Task<@Nullable JavaRuntime> getJavaTask = Task.supplyAsync(() -> {
            try {
                return setting.getJava(gameVersion, manifest);
            } catch (InterruptedException e) {
                throw new CancellationException();
            }
        });
        Task<JavaRuntime> task;
        JavaVersionType javaVersionType = setting.getInheritable(GameSettings::javaTypeProperty);
        if (setting.getInheritable(GameSettings::notCheckJVMProperty)) {
            task = getJavaTask.thenApplyAsync(java -> Lang.requireNonNullElse(java, JavaRuntime.getDefault()));
        } else if (javaVersionType == JavaVersionType.AUTO || javaVersionType == JavaVersionType.VERSION) {
            task = getJavaTask.thenComposeAsync(interaction.uiExecutor(), java -> {
                if (java != null) {
                    return Task.completed(java);
                }

                // Reset invalid java version
                CompletableFuture<JavaRuntime> future = new CompletableFuture<>();
                Task<JavaRuntime> result = Task.fromCompletableFuture(future);
                Runnable breakAction = () -> future.completeExceptionally(new CancellationException("No accepted java"));
                List<GameJavaVersion> supportedVersions = GameJavaVersion.getSupportedVersions(SYSTEM_PLATFORM);

                @Nullable GameJavaVersion targetJavaVersion = null;
                if (javaVersionType == JavaVersionType.VERSION) {
                    try {
                        int targetJavaVersionMajor = Integer.parseInt(setting.getInheritable(GameSettings::customJavaVersionProperty));
                        @Nullable GameJavaVersion minimumJavaVersion = null;
                        if (gameVersion.compareTo("1.12.2") == 0) {
                            @Nullable String cleanroomVersion = analyzer.getVersion(GameComponentType.CLEANROOM);
                            if (cleanroomVersion != null) {
                                minimumJavaVersion = GameJavaVersion.getCleanroomJavaVersion(cleanroomVersion);
                            }
                        }

                        if (minimumJavaVersion == null)
                            minimumJavaVersion = GameJavaVersion.getMinimumJavaVersion(gameVersion);

                        if (minimumJavaVersion != null && targetJavaVersionMajor < minimumJavaVersion.majorVersion()) {
                            interaction.showMessage(
                                    i18n("launch.failed.java_version_too_low"),
                                    i18n("message.error"),
                                    MessageType.ERROR,
                                    breakAction
                            );
                            return result;
                        }

                        targetJavaVersion = GameJavaVersion.get(targetJavaVersionMajor);
                    } catch (NumberFormatException ignored) {
                    }
                } else {
                    if (gameVersion.compareTo("1.12.2") == 0) {
                        @Nullable String cleanroomVersion = analyzer.getVersion(GameComponentType.CLEANROOM);
                        if (cleanroomVersion != null) {
                            targetJavaVersion = GameJavaVersion.getCleanroomJavaVersion(cleanroomVersion);
                        }
                    }

                    if (targetJavaVersion == null)
                        targetJavaVersion = manifest.javaVersion();
                }

                if (targetJavaVersion != null && supportedVersions.contains(targetJavaVersion)) {
                    downloadJava(targetJavaVersion, gameInstance.getRepository())
                            .whenCompleteAsync((downloadedJava, exception) -> {
                                if (exception == null) {
                                    future.complete(downloadedJava);
                                } else {
                                    LOG.warning("Failed to download java", exception);
                                    interaction.confirm(i18n("launch.failed.no_accepted_java"), i18n("message.warning"), MessageType.WARNING,
                                            () -> future.complete(JavaRuntime.getDefault()),
                                            breakAction);
                                }
                            }, interaction.uiExecutor());
                } else {
                    interaction.confirm(i18n("launch.failed.no_accepted_java"), i18n("message.warning"), MessageType.WARNING,
                            () -> future.complete(JavaRuntime.getDefault()),
                            breakAction);
                }

                return result;
            });
        } else {
            task = getJavaTask.thenComposeAsync(java -> {
                Set<JavaVersionConstraint> violatedMandatoryConstraints = EnumSet.noneOf(JavaVersionConstraint.class);
                Set<JavaVersionConstraint> violatedSuggestedConstraints = EnumSet.noneOf(JavaVersionConstraint.class);

                if (java != null) {
                    for (JavaVersionConstraint constraint : JavaVersionConstraint.ALL) {
                        if (constraint.appliesToVersion(gameVersion, manifest, java, analyzer)) {
                            if (!constraint.checkJava(gameVersion, manifest, java, analyzer)) {
                                if (constraint.isMandatory()) {
                                    violatedMandatoryConstraints.add(constraint);
                                } else {
                                    violatedSuggestedConstraints.add(constraint);
                                }
                            }
                        }
                    }
                }

                CompletableFuture<JavaRuntime> future = new CompletableFuture<>();
                Task<JavaRuntime> result = Task.fromCompletableFuture(future);
                Runnable breakAction = () -> future.completeExceptionally(new CancellationException("Launch operation was cancelled by user"));

                if (java == null || !violatedMandatoryConstraints.isEmpty()) {
                    @Nullable JavaRuntime suggestedJava = JavaManager.findSuitableJava(gameVersion, manifest);
                    if (suggestedJava != null) {
                        interaction.runInUi(() -> {
                            interaction.confirm(i18n("launch.advice.java.auto"), i18n("message.warning"), MessageType.QUESTION, () -> {
                                setting.setJavaAutoSelected();
                                future.complete(suggestedJava);
                            }, breakAction);
                        });
                        return result;
                    } else if (java == null) {
                        interaction.runInUi(() -> interaction.showMessage(
                                i18n("launch.invalid_java"),
                                i18n("message.error"),
                                MessageType.ERROR,
                                breakAction
                        ));
                        return result;
                    } else {
                        @Nullable GameJavaVersion gameJavaVersion;
                        if (violatedMandatoryConstraints.contains(JavaVersionConstraint.CLEANROOM)) {
                            @Nullable String cleanroomVersion = analyzer.getVersion(GameComponentType.CLEANROOM);

                            gameJavaVersion = cleanroomVersion != null
                                    ? GameJavaVersion.getCleanroomJavaVersion(cleanroomVersion)
                                    : GameJavaVersion.JAVA_21;
                        } else if (violatedMandatoryConstraints.contains(JavaVersionConstraint.GAME_JSON))
                            gameJavaVersion = manifest.javaVersion();
                        else if (violatedMandatoryConstraints.contains(JavaVersionConstraint.VANILLA))
                            gameJavaVersion = GameJavaVersion.getMinimumJavaVersion(gameVersion);
                        else
                            gameJavaVersion = null;

                        if (gameJavaVersion != null) {
                            interaction.runInUi(() -> downloadJava(gameJavaVersion, gameInstance.getRepository()).whenCompleteAsync((downloadedJava, throwable) -> {
                                if (throwable == null) {
                                    setting.setJavaAutoSelected();
                                    future.complete(downloadedJava);
                                } else {
                                    LOG.warning("Failed to download java", throwable);
                                    breakAction.run();
                                }
                            }, interaction.uiExecutor()));
                            return result;
                        }

                        if (violatedMandatoryConstraints.contains(JavaVersionConstraint.VANILLA_LINUX_JAVA_8)) {
                            if (!setting.getInheritable(GameSettings::useCustomNativesProperty)) {
                                interaction.runInUi(() -> interaction.showMessage(i18n("launch.advice.vanilla_linux_java_8"), i18n("message.error"), MessageType.ERROR, breakAction));
                                return result;
                            } else {
                                violatedMandatoryConstraints.remove(JavaVersionConstraint.VANILLA_LINUX_JAVA_8);
                            }
                        }

                        if (violatedMandatoryConstraints.contains(JavaVersionConstraint.LAUNCH_WRAPPER)) {
                            interaction.runInUi(() -> interaction.showMessage(
                                    i18n("launch.advice.java9") + "\n" + i18n("launch.advice.uncorrected"),
                                    i18n("message.error"),
                                    MessageType.ERROR,
                                    breakAction
                            ));
                            return result;
                        }

                        if (!violatedMandatoryConstraints.isEmpty()) {
                            interaction.runInUi(() -> interaction.showMessage(
                                    i18n("launch.advice.unknown") + "\n" + violatedMandatoryConstraints,
                                    i18n("message.error"),
                                    MessageType.ERROR,
                                    breakAction
                            ));
                            return result;
                        }
                    }
                }

                List<String> suggestions = new ArrayList<>();

                if (SystemInfo.SYSTEM_ARCH == Architecture.X86_64 && java.getPlatform().arch() == Architecture.X86) {
                    suggestions.add(i18n("launch.advice.different_platform"));
                }

                // 32-bit JVM cannot make use of too much memory.
                if (java.getBits() == Bits.BIT_32 && !setting.getInheritable(GameSettings::autoMemoryProperty) && setting.getMaxMemory() > 1.5 * 1024) {
                    // 1.5 * 1024 is an inaccurate number.
                    // Actual memory limit depends on operating system and memory.
                    suggestions.add(i18n("launch.advice.too_large_memory_for_32bit"));
                }

                for (JavaVersionConstraint violatedSuggestedConstraint : violatedSuggestedConstraints) {
                    switch (violatedSuggestedConstraint) {
                        case MODDED_JAVA_7:
                            suggestions.add(i18n("launch.advice.java.modded_java_7"));
                            break;
                        case MODDED_JAVA_8:
                            // Minecraft>=1.7.10+Forge accepts Java 8
                            if (java.getParsedVersion() < 8)
                                suggestions.add(i18n("launch.advice.newer_java"));
                            else
                                suggestions.add(i18n("launch.advice.modded_java", 8, gameVersion));
                            break;
                        case MODDED_JAVA_16:
                            // Minecraft<=1.17.1+Forge[37.0.0,37.0.60) not compatible with Java 17
                            @Nullable String forgePatchVersion = analyzer.getVersion(GameComponentType.FORGE);
                            if (forgePatchVersion != null && VersionNumber.compare(forgePatchVersion, "37.0.60") < 0)
                                suggestions.add(i18n("launch.advice.forge37_0_60"));
                            else
                                suggestions.add(i18n("launch.advice.modded_java", 16, gameVersion));
                            break;
                        case MODDED_JAVA_17:
                            suggestions.add(i18n("launch.advice.modded_java", 17, gameVersion));
                            break;
                        case MODDED_JAVA_21:
                            suggestions.add(i18n("launch.advice.modded_java", 21, gameVersion));
                            break;
                        case CLEANROOM: {
                            @Nullable String cleanroomVersion = analyzer.getVersion(GameComponentType.CLEANROOM);
                            if (cleanroomVersion != null)
                                suggestions.add(i18n("launch.advice.cleanroom", GameJavaVersion.getCleanroomJavaVersion(cleanroomVersion).majorVersion(), cleanroomVersion));
                            else
                                suggestions.add(i18n("launch.advice.cleanroom", 21, ""));
                            break;
                        }
                        case VANILLA_JAVA_8_51:
                            suggestions.add(i18n("launch.advice.java8_51_1_13"));
                            break;
                        case MODLAUNCHER_8:
                            suggestions.add(i18n("launch.advice.modlauncher8"));
                            break;
                        case VANILLA_X86:
                            if (!setting.getInheritable(GameSettings::useCustomNativesProperty)
                                    && SystemInfo.isSupportedTranslationX86_64()) {
                                suggestions.add(i18n("launch.advice.vanilla_x86.translation"));
                            }
                            break;
                        default:
                            suggestions.add(violatedSuggestedConstraint.name());
                    }
                }

                // Cannot allocate too much memory exceeding free space.
                long totalMemorySizeMB = (long) MEGABYTES.convertFromBytes(SystemInfo.getTotalMemorySize());
                if (totalMemorySizeMB > 0 && !setting.getInheritable(GameSettings::autoMemoryProperty) && totalMemorySizeMB < setting.getMaxMemory()) {
                    suggestions.add(i18n("launch.advice.not_enough_space", totalMemorySizeMB));
                }

                @Nullable VersionNumber forgeVersion = Optional.ofNullable(analyzer.getVersion(GameComponentType.FORGE))
                        .map(VersionNumber::asVersion)
                        .orElse(null);

                // Forge 2760~2773 will crash game with LiteLoader.
                boolean hasForge2760 = forgeVersion != null && (forgeVersion.compareTo("1.12.2-14.23.5.2760") >= 0) && (forgeVersion.compareTo("1.12.2-14.23.5.2773") < 0);
                boolean hasLiteLoader = manifest.getLibraries().stream().anyMatch(it -> it.is("com.mumfrey", "liteloader"));
                if (hasForge2760 && hasLiteLoader && gameVersion.compareTo("1.12.2") == 0) {
                    suggestions.add(i18n("launch.advice.forge2760_liteloader"));
                }

                // OptiFine 1.14.4 is not compatible with Forge 28.2.2 and later versions.
                boolean hasForge28_2_2 = forgeVersion != null && (forgeVersion.compareTo("1.14.4-28.2.2") >= 0);
                boolean hasOptiFine = manifest.getLibraries().stream().anyMatch(it -> it.is("optifine", "OptiFine"));
                if (hasForge28_2_2 && hasOptiFine && gameVersion.compareTo("1.14.4") == 0) {
                    suggestions.add(i18n("launch.advice.forge28_2_2_optifine"));
                }

                if (suggestions.isEmpty()) {
                    if (!future.isDone()) {
                        future.complete(java);
                    }
                } else {
                    String message;
                    if (suggestions.size() == 1) {
                        message = i18n("launch.advice", suggestions.get(0));
                    } else {
                        message = i18n("launch.advice.multi", suggestions.stream().map(it -> "→ " + it).collect(Collectors.joining("\n")));
                    }

                    interaction.runInUi(() -> interaction.confirm(
                            message,
                            i18n("message.warning"),
                            MessageType.WARNING,
                            () -> future.complete(java),
                            breakAction));
                }

                return result;
            });
        }

        return task.withStage(LaunchStage.JAVA);
    }

    /// Prompts for and downloads Java as a required child of this launch operation.
    private CompletableFuture<JavaRuntime> downloadJava(GameJavaVersion javaVersion, HMCLGameRepository repository) {
        CompletableFuture<JavaRuntime> future = new CompletableFuture<>();
        interaction.confirm(i18n("launch.advice.require_newer_java_version", javaVersion.majorVersion()),
                i18n("message.warning"), MessageType.QUESTION, () -> {
                    if (!launchingStepsPane.canStartChild()) {
                        future.completeExceptionally(new CancellationException());
                        return;
                    }
                    DownloadProvider downloadProvider = repository.getDependency().getDownloadProvider();
                    interaction.showTask(JavaManager.getDownloadJavaTask(downloadProvider, SYSTEM_PLATFORM, javaVersion)
                            .whenCompleteAsync(interaction.uiExecutor(), (result, exception) -> {
                                if (exception == null) {
                                    future.complete(result);
                                } else {
                                    Throwable resolvedException = resolveException(exception);
                                    LOG.warning("Failed to download java", exception);
                                    if (!(resolvedException instanceof CancellationException)) {
                                        interaction.showMessage(I18n.localizeErrorMessage(resolvedException), i18n("install.failed"), MessageType.INFO, null);
                                    }
                                    future.completeExceptionally(new CancellationException());
                                }
                            }), i18n("download.java"), launchingStepsPane, () -> future.completeExceptionally(new CancellationException()));
                }, () -> future.completeExceptionally(new CancellationException()));

        return future;
    }

    /// Authenticates the account, requesting UI recovery for expired credentials or network failures.
    private Task<AuthInfo> logIn(Account account) {
        return Task.composeAsync(() -> {
            try {
                if (disableOfflineSkin && account instanceof OfflineAccount offlineAccount)
                    return Task.completed(offlineAccount.logInWithoutSkin());
                else
                    return Task.completed(account.logIn());
            } catch (CredentialExpiredException e) {
                LOG.info("Credential has expired", e);

                return Task.completed(interaction.promptLogin(account));
            } catch (AuthenticationException e) {
                LOG.warning("Authentication failed, try skipping refresh", e);

                CompletableFuture<Task<AuthInfo>> future = new CompletableFuture<>();
                interaction.runInUi(() -> {
                    interaction.promptAuthenticationFailure(() -> {
                        try {
                            future.complete(Task.completed(account.playOffline()));
                        } catch (AuthenticationException e2) {
                            future.completeExceptionally(e2);
                        }
                    }, () -> future.complete(logIn(account)),
                            () -> future.completeExceptionally(new CancellationException()));
                });
                return Task.fromCompletableFuture(future).thenComposeAsync(task -> task);
            }
        });
    }

    /// Applies the configured launcher visibility after the game exits.
    private void checkExit() {
        interaction.onGameExit(launcherVisibility);
    }

    /// Enables the automatic agent on the instance override or the inherited preset.
    private void enableAutoAgentForCurrentSetting() {
        @Nullable GameSettings.Instance instance = setting.getInstance();
        if (instance != null
                && instance.getOverrideProperties().contains(GameSettings.PROPERTY_ALLOW_AUTO_AGENT)) {
            instance.allowAutoAgentProperty().setValue(true);
        } else {
            setting.getPreset().allowAutoAgentProperty().setValue(true);
        }
    }

    /// The managed process listener.
    /// Guarantee that one Java [Process], one [HMCLProcessListener].
    /// Because every time we launched a game, we generates a new [HMCLProcessListener]
    private final class HMCLProcessListener implements ProcessListener {

        /// Serializes log-buffer updates and game-ready detection.
        private final ReentrantLock lock = new ReentrantLock();
        /// Launch options used to diagnose crashes.
        private final LaunchOptions launchOptions;
        /// Process assigned by the launcher before output is delivered.
        private @Nullable ManagedProcess process;
        /// Whether game startup has been detected from process output.
        private volatile boolean lwjgl;
        /// The UI-owned log handle, created when live logs are enabled.
        private @Nullable LaunchInteraction.LogWindow logWindow;
        /// Whether startup requires a game-window marker in the logs.
        private final boolean detectWindow;
        /// Bounded log history shared with the log and crash views.
        private final CircularArrayList<Log> logs;
        /// Releases the launch task when startup or process exit is detected.
        private final CountDownLatch launchingLatch;
        /// Access token removed from displayed and retained log messages.
        private final @Nullable String forbiddenAccessToken;
        /// Batches live logs for the UI; absent when live logs are disabled.
        private @Nullable Thread submitLogThread;
        /// Buffers live logs before UI submission; absent when live logs are disabled.
        private @Nullable LinkedBlockingQueue<Log> logBuffer;

        /// Captures process diagnostics and creates the bounded log history.
        public HMCLProcessListener(@Nullable AuthInfo authInfo, LaunchOptions launchOptions, CountDownLatch launchingLatch, boolean detectWindow) {
            this.launchOptions = launchOptions;
            this.launchingLatch = launchingLatch;
            this.detectWindow = detectWindow;
            this.forbiddenAccessToken = authInfo != null ? authInfo.getAccessToken() : null;
            this.logs = new CircularArrayList<>(Log.getLogLines() + 1);
        }

        /// Opens a live log view and starts batched delivery when logs are enabled.
        @Override
        public void setProcess(ManagedProcess process) {
            this.process = process;

            String command = new CommandBuilder().addAll(process.getCommands()).toString();

            LOG.info("Launched process: " + command);

            @Nullable String classpath = process.getClasspath();
            if (classpath != null) {
                LOG.info("Process ClassPath: " + classpath);
            }

            if (showLogs) {
                CountDownLatch logWindowLatch = new CountDownLatch(1);
                interaction.runLater(() -> {
                    logWindow = interaction.createLogWindow(process, logs);
                    logWindow.show();
                    logWindowLatch.countDown();
                });

                logBuffer = new LinkedBlockingQueue<>();
                submitLogThread = Lang.thread(new Runnable() {
                    /// Reuses a batch until the UI has consumed its contents.
                    private final ArrayList<Log> currentLogs = new ArrayList<>();
                    /// Prevents the batch from being cleared before UI consumption.
                    private final Semaphore semaphore = new Semaphore(0);

                    /// Delivers one batch while preserving ordering with the UI thread.
                    private void submitLogs() {
                        if (currentLogs.size() == 1) {
                            Log log = currentLogs.get(0);
                            interaction.runLater(() -> logWindow.logLine(log));
                        } else {
                            interaction.runLater(() -> {
                                logWindow.logLines(currentLogs);
                                semaphore.release();
                            });
                            semaphore.acquireUninterruptibly();
                        }
                        currentLogs.clear();
                    }

                    /// Coalesces live output and flushes the final batch when interrupted.
                    @Override
                    public void run() {
                        while (true) {
                            try {
                                currentLogs.add(logBuffer.take());
                                //noinspection BusyWait
                                Thread.sleep(200); // Wait for more logs
                            } catch (InterruptedException e) {
                                break;
                            }

                            logBuffer.drainTo(currentLogs);
                            submitLogs();
                        }

                        do {
                            submitLogs();
                        } while (logBuffer.drainTo(currentLogs) > 0);
                    }
                }, "Game Log Submitter", true);

                try {
                    logWindowLatch.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        /// Applies startup visibility behavior and releases the launch latch through the UI port.
        private void finishLaunch() {
            interaction.onGameProcessReady(launcherVisibility, launchingLatch);
        }

        /// Redacts account tokens, buffers log output, and detects game startup.
        @Override
        public void onLog(String log, boolean isErrorStream) {
            if (isErrorStream)
                System.err.println(log);
            else
                System.out.println(log);

            log = StringUtils.parseEscapeSequence(log);
            if (forbiddenAccessToken != null)
                log = log.replace(forbiddenAccessToken, "<access token>");

            @Nullable Log4jLevel level = isErrorStream && !log.startsWith("[authlib-injector]") ? Log4jLevel.ERROR : null;
            if (showLogs) {
                if (level == null)
                    level = Objects.requireNonNullElse(Log4jLevel.guessLevel(log), Log4jLevel.INFO);
                logBuffer.add(new Log(log, level));
            } else {
                lock.lock();
                try {
                    logs.addLast(new Log(log, level));
                    if (logs.size() > Log.getLogLines())
                        logs.removeFirst();
                } finally {
                    lock.unlock();
                }
            }

            if (!lwjgl) {
                String lowerCaseLog = log.toLowerCase(Locale.ROOT);
                if (!detectWindow || lowerCaseLog.contains("lwjgl version") || lowerCaseLog.contains("lwjgl openal")) {
                    lock.lock();
                    try {
                        if (!lwjgl) {
                            lwjgl = true;
                            finishLaunch();
                        }
                    } finally {
                        lock.unlock();
                    }
                }
            }
        }

        /// Flushes live logs and requests crash and visibility presentation on process exit.
        @Override
        public void onExit(int exitCode, ExitType exitType) {
            if (showLogs) {
                logBuffer.add(new Log(String.format("[%s] [HMCL ProcessListener] Minecraft exit with code %d(0x%x), type is %s.", TIME_FORMATTER.format(Instant.now()), exitCode, exitCode, exitType), Log4jLevel.INFO));
                submitLogThread.interrupt();
                try {
                    submitLogThread.join();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            launchingLatch.countDown();

            if (exitType == ExitType.INTERRUPTED)
                return;

            // Game crashed before opening the game window.
            if (!lwjgl) {
                lock.lock();
                try {
                    if (!lwjgl)
                        finishLaunch();
                } finally {
                    lock.unlock();
                }
            }

            if (exitType != ExitType.NORMAL) {
                gameInstance.markLaunchedAbnormally();
                interaction.runLater(() -> interaction.showGameCrash(Objects.requireNonNull(process), exitType, gameInstance, launchOptions, logs));
            }

            checkExit();
        }

    }

    /// Weak references to launched processes used for shutdown and process counting.
    private static final Queue<WeakReference<ManagedProcess>> PROCESSES = new ConcurrentLinkedQueue<>();

    /// Removes ended processes and returns the remaining managed process count.
    public static int countMangedProcesses() {
        PROCESSES.removeIf(it -> {
            @Nullable ManagedProcess process = it.get();
            return process == null || !process.isRunning();
        });
        return PROCESSES.size();
    }

    /// Stops and removes all currently tracked game processes.
    public static void stopManagedProcesses() {
        while (!PROCESSES.isEmpty())
            Optional.ofNullable(PROCESSES.poll()).map(WeakReference::get).ifPresent(ManagedProcess::stop);
    }
}
