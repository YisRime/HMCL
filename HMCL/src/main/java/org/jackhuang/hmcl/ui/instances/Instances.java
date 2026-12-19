// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.instances;

import org.jackhuang.hmcl.application.ManagedGameInstance;
import org.jackhuang.hmcl.application.ManagedGameRepository;

import org.jackhuang.hmcl.application.GameDirectoryManager;
import com.jfoenix.controls.JFXButton;
import javafx.application.Platform;
import javafx.stage.FileChooser;
import org.jackhuang.hmcl.addon.RemoteAddon;
import org.jackhuang.hmcl.application.GameLaunchApplication;
import org.jackhuang.hmcl.application.GameLaunchApplication.Options;
import org.jackhuang.hmcl.application.InstanceApplication;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorServer;
import org.jackhuang.hmcl.download.DownloadSource;
import org.jackhuang.hmcl.game.*;
import org.jackhuang.hmcl.application.AccountApplication;
import org.jackhuang.hmcl.application.DownloadApplication;
import org.jackhuang.hmcl.application.SettingsApplication;
import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.task.TaskExecutor;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.JavaFXLaunchInteraction;
import org.jackhuang.hmcl.ui.account.CreateAccountPane;
import org.jackhuang.hmcl.ui.construct.DialogCloseEvent;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jackhuang.hmcl.ui.construct.PromptDialogPane;
import org.jackhuang.hmcl.ui.construct.TaskDialogPane;
import org.jackhuang.hmcl.ui.construct.Validator;
import org.jackhuang.hmcl.ui.download.ModpackInstallWizardProvider;
import org.jackhuang.hmcl.ui.export.ExportWizardProvider;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.ui.construct.TaskCancellationAction;
import org.jackhuang.hmcl.util.i18n.I18n;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jackhuang.hmcl.util.platform.OperatingSystem;
import org.jackhuang.hmcl.util.platform.SystemInfo;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

public final class Instances {
    private Instances() {
    }

    public static void addNewGame() {
        Controllers.getDownloadPage().showGameDownloads();
        Controllers.navigate(Controllers.getDownloadPage());
    }

    public static void importModpack() {
        ManagedGameRepository repository = GameDirectoryManager.getSelectedRepository();
        if (repository.isLoaded()) {
            Controllers.getDecorator().startWizard(new ModpackInstallWizardProvider(repository), i18n("install.modpack"));
        }
    }

    /// Downloads a modpack and opens its installation wizard for the supplied repository.
    /// Downloads completed in the background retain an installation action in the task list.
    ///
    /// @param downloadProvider the provider used to download the archive
    /// @param repository the installation target, retained if the selected directory changes
    /// @param instanceId the instance to update, or `null` to install a new instance
    /// @param mod the modpack metadata
    /// @param file the archive version to download
    public static void downloadModpackImpl(DownloadSource downloadProvider, ManagedGameRepository repository, @Nullable GameInstanceID instanceId, RemoteAddon mod, RemoteAddon.Version file) {
        Path modpack;
        DownloadApplication.ModpackDownload download;
        try {
            download = DownloadApplication.createModpackDownload(downloadProvider, file);
            modpack = download.file();
        } catch (IOException | IllegalArgumentException e) {
            Controllers.dialog(
                    i18n("install.failed.downloading.detail", file.file().url()) + "\n" + StringUtils.getStackTrace(e),
                    i18n("download.failed.no_code"), MessageDialogPane.MessageType.ERROR);
            return;
        }
        TaskDialogPane pane = new TaskDialogPane(TaskCancellationAction.NORMAL);
        pane.setTitle(i18n("modpack.download.title", file.file().filename()));
        TaskExecutor executor = DownloadApplication.downloadFile(download.candidates(), file.name(), modpack)
                .whenCompleteAsync(FXExecutors.executor(), (ignored, e) -> {
                    if (e == null) {
                        ModpackInstallWizardProvider installWizardProvider;
                        if (instanceId != null)
                            installWizardProvider = new ModpackInstallWizardProvider(repository, modpack, instanceId);
                        else
                            installWizardProvider = new ModpackInstallWizardProvider(repository, modpack);
                        if (StringUtils.isNotBlank(mod.iconUrl()))
                            installWizardProvider.setIconUrl(mod.iconUrl());
                        if (!pane.runOrDeferCompletionAction(i18n("button.install"), i18n("modpack.install.ready"),
                                () -> Controllers.getDecorator().startWizard(installWizardProvider))) {
                            Controllers.showToast(i18n("modpack.download.completed"));
                        }
                    } else if (!(e instanceof CancellationException)) {
                        Controllers.dialog(
                                i18n("install.failed.downloading.detail", file.file().url()) + "\n" + StringUtils.getStackTrace(e),
                                i18n("download.failed.no_code"), MessageDialogPane.MessageType.ERROR);
                    }
                }).executor();
        pane.setExecutor(executor);
        Controllers.dialog(pane);
        pane.startExecutor();
    }

    public static void deleteInstance(ManagedGameInstance gameInstance) {
        ManagedGameRepository repository = gameInstance.getRepository();
        GameInstanceID instanceId = gameInstance.getId();
        boolean isIndependent = gameInstance.getRunDirectory().toAbsolutePath().normalize()
                .equals(gameInstance.getInstanceRoot().toAbsolutePath().normalize());
        String message = isIndependent ? i18n("instance.manage.remove.confirm.independent", instanceId) :
                i18n("instance.manage.remove.confirm.trash", instanceId, instanceId + "_removed");

        JFXButton deleteButton = new JFXButton(i18n("button.delete"));
        deleteButton.getStyleClass().add("dialog-error");
        deleteButton.setOnAction(e -> {
            InstanceApplication.deleteInstance(gameInstance)
                    .whenCompleteAsync(FXExecutors.executor(), (result, exception) -> {
                        if (exception != null || !Boolean.TRUE.equals(result)) {
                            Controllers.dialog(i18n("instance.manage.remove.failed"), i18n("message.error"), MessageDialogPane.MessageType.ERROR);
                        }
                    }).start();
        });

        Controllers.confirmAction(message, i18n("message.warning"), MessageDialogPane.MessageType.WARNING, deleteButton);
    }

    public static CompletableFuture<String> renameInstance(ManagedGameInstance gameInstance) {
        ManagedGameRepository repository = gameInstance.getRepository();
        GameInstanceID instanceId = gameInstance.getId();
        return Controllers.prompt(i18n("instance.manage.rename.message"), (newName, handler) -> {
            if (newName.equals(instanceId.toString())) {
                handler.resolve();
                return;
            }
            GameInstanceID oldInstanceId = instanceId;
            GameInstanceID newInstanceId = new GameInstanceID(newName);
            if (InstanceApplication.renameInstance(gameInstance, newInstanceId)) {
                handler.resolve();
            } else {
                handler.reject(i18n("instance.manage.rename.fail"));
            }
        }, instanceId.toString(),
            new Validator(i18n("install.new_game.malformed"), InstanceApplication::isValidInstanceId),
            new Validator(i18n("install.new_game.already_exists"), newVersionName -> !InstanceApplication.instanceIdConflicts(repository, newVersionName) || newVersionName.equals(instanceId.toString())));
    }

    public static void exportInstance(ManagedGameInstance gameInstance) {
        Controllers.getDecorator().startWizard(new ExportWizardProvider(gameInstance), i18n("modpack.wizard"));
    }

    public static void openFolder(ManagedGameInstance gameInstance) {
        FXUtils.openFolder(gameInstance.getRunDirectory());
    }

    public static void installFromJson(ManagedGameRepository repository, Path file) {
        GameInstanceManifest manifest;
        try {
            manifest = InstanceApplication.readInstallManifest(file);
        } catch (Exception e) {
            LOG.warning("Failed to read game manifest from " + file, e);
            Controllers.dialog(i18n("install.new_game.malformed_json"), i18n("message.error"), MessageDialogPane.MessageType.ERROR);
            return;
        }

        Controllers.prompt(i18n("instance.manage.duplicate.prompt"), (result, handler) -> {
            handler.resolve();

            GameInstanceID instanceId = new GameInstanceID(result);

            Controllers.taskDialog(
                    InstanceApplication.installFromJson(repository, manifest, instanceId)
                            .whenCompleteAsync(FXExecutors.executor(), (ignored, exception) -> {
                                if (exception != null) {
                                    Controllers.dialog(
                                            I18n.localizeErrorMessage(exception), i18n("install.failed"), MessageDialogPane.MessageType.ERROR);
                                }
                            }), i18n("install.new_game"), TaskCancellationAction.NORMAL);
        }, FileUtils.getNameWithoutExtension(file), new Validator(i18n("install.new_game.malformed"), InstanceApplication::isValidInstanceId), new Validator(i18n("install.new_game.already_exists"), newVersionName -> !InstanceApplication.instanceIdConflicts(repository, newVersionName)));
    }

    public static void duplicateInstance(ManagedGameInstance gameInstance) {
        ManagedGameRepository repository = gameInstance.getRepository();
        GameInstanceID instanceId = gameInstance.getId();
        Controllers.prompt(
                new PromptDialogPane.Builder(i18n("instance.manage.duplicate.prompt"), (res, handler) -> {
                    String newInstanceName = ((PromptDialogPane.Builder.StringQuestion) res.get(1)).getValue();
                    GameInstanceID newInstanceId = new GameInstanceID(newInstanceName);
                    boolean copySaves = ((PromptDialogPane.Builder.BooleanQuestion) res.get(2)).getValue();
                    InstanceApplication.duplicateInstance(gameInstance, newInstanceId, copySaves)
                            .whenCompleteAsync(FXExecutors.executor(), (result, exception) -> {
                                if (exception == null) {
                                    handler.resolve();
                                } else {
                                    handler.reject(StringUtils.getStackTrace(exception));
                                }
                            }).start();
                })
                        .addQuestion(new PromptDialogPane.Builder.HintQuestion(i18n("instance.manage.duplicate.confirm")))
                        .addQuestion(new PromptDialogPane.Builder.StringQuestion(null, instanceId.toString(),
                                new Validator(i18n("install.new_game.malformed"), InstanceApplication::isValidInstanceId),
                                new Validator(i18n("install.new_game.already_exists"), newVersionName -> !InstanceApplication.instanceIdConflicts(repository, newVersionName))))
                        .addQuestion(new PromptDialogPane.Builder.BooleanQuestion(i18n("instance.manage.duplicate.duplicate_save"), false)));
    }

    public static void updateInstance(ManagedGameInstance gameInstance) {
        Controllers.getDecorator().startWizard(new ModpackInstallWizardProvider(gameInstance.getRepository(), gameInstance.getId()));
    }

    /// Queues an asset check with a fresh asset index for the supplied instance.
    /// The progress dialog does not permit cancellation.
    public static void updateGameAssets(ManagedGameInstance gameInstance) {
        Controllers.taskDialog(InstanceApplication.updateGameAssets(gameInstance),
                i18n("instance.manage.redownload_assets_index"), TaskCancellationAction.NO_CANCEL);
    }

    public static void cleanInstance(ManagedGameInstance gameInstance) {
        InstanceApplication.cleanInstance(gameInstance);
    }

    /// Prompts for a script destination and invokes the launch application with the supplied options.
    @SafeVarargs
    public static void generateLaunchScript(ManagedGameInstance gameInstance, Consumer<Options>... injecters) {
        ensureSelectedAccount(account -> {
            Path runDirectory = gameInstance.getRunDirectory();
            FileChooser chooser = new FileChooser();
            if (Files.isDirectory(runDirectory))
                chooser.setInitialDirectory(runDirectory.toFile());
            chooser.setTitle(i18n("instance.launch_script.save"));
            if (SystemInfo.CURRENT_OS == OperatingSystem.MACOS) {
                chooser.getExtensionFilters().add(
                        new FileChooser.ExtensionFilter(i18n("extension.command"), "*.command")
                );
            }
            chooser.getExtensionFilters().add(SystemInfo.CURRENT_OS == OperatingSystem.WINDOWS
                    ? new FileChooser.ExtensionFilter(i18n("extension.bat"), "*.bat")
                    : new FileChooser.ExtensionFilter(i18n("extension.sh"), "*.sh"));
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(i18n("extension.ps1"), "*.ps1"));
            @Nullable Path file = Controllers.showSaveDialog(chooser);
            if (file != null) {
                if (!GameLaunchApplication.isValidScriptExtension(FileUtils.getExtension(file))) {
                    String defaultExt = GameLaunchApplication.getDefaultScriptExtension();
                    file = file.resolveSibling(file.getFileName().toString() + "." + defaultExt);
                }

                Options options = new Options();
                for (Consumer<Options> injecter : injecters) {
                    injecter.accept(options);
                }
                GameLaunchApplication.makeLaunchScript(gameInstance, account, file, options, new JavaFXLaunchInteraction());
            }
        });
    }

    /// Launches the given instance after ensuring that an account is selected.
    ///
    /// If `gameInstance` is `null`, an error dialog is shown and no account selection or launch is
    /// attempted.
    ///
    /// @param gameInstance the instance to launch, or `null` when no instance is available
    /// @param injecters callbacks that configure application options before launch
    @SafeVarargs
    public static void launch(@Nullable ManagedGameInstance gameInstance, Consumer<Options>... injecters) {
        if (gameInstance == null) {
            JFXButton gotoDownload = new JFXButton(i18n("instance.empty.launch.goto_download"));
            gotoDownload.getStyleClass().add("dialog-accept");
            gotoDownload.setOnAction(e -> Controllers.navigate(Controllers.getDownloadPage()));

            Controllers.confirmAction(i18n("instance.empty.launch"), i18n("launch.failed"),
                    MessageDialogPane.MessageType.ERROR,
                    gotoDownload,
                    null);
            return;
        }

        ensureSelectedAccount(account -> {
            Options options = new Options();
            for (Consumer<Options> injecter : injecters) {
                injecter.accept(options);
            }
            GameLaunchApplication.launch(gameInstance, account, options, new JavaFXLaunchInteraction());
        });
    }

    /// Starts a launch with live logs and the launcher kept visible.
    public static void testGame(ManagedGameInstance gameInstance) {
        launch(gameInstance, Options::setTestMode);
    }

    public static void launchAndEnterWorld(ManagedGameInstance gameInstance, String worldFolderName) {
        launch(gameInstance, launcherHelper ->
                launcherHelper.setQuickPlayOption(new QuickPlayOption.SinglePlayer(worldFolderName)));
    }

    public static void launchAndEnterServer(@Nullable ManagedGameInstance gameInstance, @Nullable String ip) {
        launch(gameInstance, launcherHelper ->
                launcherHelper.setQuickPlayOption(new QuickPlayOption.MultiPlayer(ip)));
    }

    public static void generateLaunchScriptForQuickEnterWorld(ManagedGameInstance gameInstance, String worldFolderName) {
        generateLaunchScript(gameInstance, launcherHelper ->
                launcherHelper.setQuickPlayOption(new QuickPlayOption.SinglePlayer(worldFolderName)));
    }

    public static void generateLaunchScriptForQuickConnectServer(ManagedGameInstance gameInstance, String ip) {
        generateLaunchScript(gameInstance, launcherHelper ->
                launcherHelper.setQuickPlayOption(new QuickPlayOption.MultiPlayer(ip)));
    }

    private static void ensureSelectedAccount(Consumer<Account> action) {
        Account account = AccountApplication.getSelectedAccount();
        Set<AuthlibInjectorServer> authlibInjectorServers = AccountApplication.getAuthlibInjectorServers();
        AuthlibInjectorServer accountServer = AccountApplication.getAuthlibInjectorServer(account);
        if (SettingsApplication.isNewlyCreated() && !authlibInjectorServers.isEmpty() &&
                (accountServer == null || !authlibInjectorServers.contains(accountServer))) {
            CreateAccountPane dialog = new CreateAccountPane(authlibInjectorServers.iterator().next());
            dialog.addEventHandler(DialogCloseEvent.CLOSE, e -> {
                Account newAccount = AccountApplication.getSelectedAccount();
                if (newAccount == null) {
                    // user cancelled operation
                } else {
                    Platform.runLater(() -> action.accept(newAccount));
                }
            });
            Controllers.dialog(dialog);
        } else if (account == null) {
            CreateAccountPane dialog = new CreateAccountPane();
            dialog.addEventHandler(DialogCloseEvent.CLOSE, e -> {
                Account newAccount = AccountApplication.getSelectedAccount();
                if (newAccount == null) {
                    // user cancelled operation
                } else {
                    Platform.runLater(() -> action.accept(newAccount));
                }
            });
            Controllers.dialog(dialog);
        } else {
            action.accept(account);
        }
    }

    public static void modifyGlobalSettings(ManagedGameRepository repository) {
        Controllers.getSettingsPage().showGameSettings(repository);
        Controllers.navigate(Controllers.getSettingsPage());
    }

    public static void modifyGameSettings(ManagedGameInstance gameInstance) {
        Controllers.getGameInstancePage().setInstance(gameInstance.getId(), gameInstance.getRepository());
        Controllers.getGameInstancePage().showInstanceSettings();
        // VersionPage.loadVersion will be invoked after navigation
        Controllers.navigate(Controllers.getGameInstancePage());
    }

}
