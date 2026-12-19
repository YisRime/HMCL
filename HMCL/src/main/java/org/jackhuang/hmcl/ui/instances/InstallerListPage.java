// SPDX-FileCopyrightText: Copyright (C) 2020 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.instances;

import org.jackhuang.hmcl.application.InstanceReference;

import javafx.beans.value.ObservableValue;
import javafx.geometry.Insets;
import javafx.scene.control.ListView;
import javafx.stage.FileChooser;
import org.jackhuang.hmcl.application.InstanceApplication;
import org.jackhuang.hmcl.game.GameComponentType;
import org.jackhuang.hmcl.application.ManagedGameInstance;
import org.jackhuang.hmcl.application.ManagedGameRepository;

import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.*;
import org.jackhuang.hmcl.ui.download.UpdateInstallerWizardProvider;
import org.jackhuang.hmcl.ui.construct.TaskCancellationAction;
import org.jackhuang.hmcl.util.io.FileUtils;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.*;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

public class InstallerListPage extends ListPaneBase<InstallerItem> {
    private final WeakListenerHolder listenerHolder = new WeakListenerHolder();
    private @Nullable ManagedGameInstance gameInstance;

    /// Creates an installer list that reloads when `instanceContext` changes.
    ///
    /// @param instanceContext the parent page's instance property
    public InstallerListPage(ObservableValue<? extends InstanceReference> instanceContext) {
        getListView().setPadding(Insets.EMPTY);
        Objects.requireNonNull(instanceContext, "instanceContext");
        FXUtils.applyDragListener(this, it -> Set.of("jar", "exe").contains(FileUtils.getExtension(it)), mods -> {
            if (!mods.isEmpty())
                doInstallOffline(mods.get(0));
        });

        listenerHolder.add(FXUtils.onWeakChangeAndOperate(instanceContext, current -> {
            if (current != null) {
                loadInstance(current);
            }
        }));

        setToolbarButtons(Collections.singletonList(
                createToolbarButton(i18n("install.installer.install_offline"), SVG.ADD, this::installOffline)
        ));
    }

    /// Styles the cell surface and forwards single clicks to the current installer item.
    @Override
    protected ItemCell<InstallerItem> createItemCell(ListView<InstallerItem> listView) {
        var cell = ItemCell.forNode(listView);
        var feedback = cell.getFeedbackContainer();
        feedback.getStyleClass().add("installer-item-wrapper");
        feedback.setOnMouseClicked(event -> {
            @Nullable InstallerItem item = cell.getItem();
            if (item != null)
                item.handleInstallClick(event);
        });
        return cell;
    }

    /// Rebuilds the component controls for the selected instance, or clears them if none is selected.
    /// Minecraft editing follows the stored manifest's modifiability; other installed components
    /// require a recognized patch to expose editing controls.
    public void loadInstance(InstanceReference instance) {
        @Nullable ManagedGameInstance gameInstance = instance.instance();
        this.gameInstance = gameInstance;
        if (gameInstance == null) {
            getItems().clear();
            return;
        }

        ManagedGameRepository repository = gameInstance.getRepository();

        getItems().clear();
        InstallerItem.InstallerItemGroup group = new InstallerItem.InstallerItemGroup(gameInstance.getVersion(), InstallerItem.Style.LIST_ITEM);

        // Conventional libraries: game, fabric, legacyfabric, forge, cleanroom, neoforge, liteloader, optifine
        for (InstallerItem component : group.getComponents()) {

            // Skip fabric-api and quilt-api and legacyfabric-api
            if (component.getComponentType().getPatchId().endsWith("-api")) {
                continue;
            }

            @Nullable String libraryVersion = gameInstance.getComponentVersion(component.getComponentType());

            if (libraryVersion != null) {
                component.versionProperty().set(new InstallerItem.InstalledState(
                        libraryVersion,
                        component.getComponentType() == GameComponentType.GAME
                                ? !gameInstance.getManifest().isModifiable()
                                : !InstanceApplication.isComponentClear(gameInstance, component.getComponentType()),
                        false
                ));
            } else {
                component.versionProperty().set(null);
            }

            component.setOnInstall(() -> {
                Controllers.getDecorator().startWizard(new UpdateInstallerWizardProvider(gameInstance, component.getComponentType(), libraryVersion));
            });

            component.setOnRemove(() -> InstanceApplication.removeComponent(gameInstance, component.getComponentType())
                    .whenCompleteAsync(FXExecutors.executor(), (ignored, failure) -> reloadCurrentInstance())
                    .start());

            getItems().add(component);
        }

        var currentItems = getItems().stream().map(InstallerItem::getComponentType).toList();
        // other third-party libraries which are unable to manage.
        for (InstanceApplication.ComponentMark mark : InstanceApplication.getComponentMarks(gameInstance)) {
            if (currentItems.contains(mark.componentType())) continue;

            // we have done this library above.

            InstallerItem installerItem = new InstallerItem(mark.componentType(), InstallerItem.Style.LIST_ITEM);
            installerItem.versionProperty().set(new InstallerItem.InstalledState(mark.version(), false, false));
            installerItem.setOnRemove(() -> InstanceApplication.removeComponent(gameInstance, mark.componentType())
                    .whenCompleteAsync(FXExecutors.executor(), (ignored, failure) -> reloadCurrentInstance())
                    .start());

            getItems().add(installerItem);
        }
    }

    private void reloadCurrentInstance() {
        if (gameInstance != null) {
            loadInstance(InstanceReference.of(gameInstance.getRepository(), gameInstance.getId()));
        }
    }

    public void installOffline() {
        FileChooser chooser = new FileChooser();
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(i18n("extension.modloader.installer"), "*.jar", "*.exe"));
        Path file = Controllers.showOpenDialog(chooser);
        if (file != null) doInstallOffline(file);
    }

    /// Runs a local component installer for the current modifiable instance and displays its result.
    private void doInstallOffline(Path file) {
        if (gameInstance == null || !gameInstance.getManifest().isModifiable()) {
            return;
        }

        Task<?> task = InstanceApplication.installComponentLocal(gameInstance, file);
        task.setName(i18n("install.installer.install_offline"));
        Controllers.taskDialog(task.whenCompleteAsync(FXExecutors.executor(), (ignored, exception) -> {
            if (exception == null) {
                reloadCurrentInstance();
                Controllers.dialog(i18n("install.success"));
            } else {
                UpdateInstallerWizardProvider.alertFailureMessage(exception, null);
            }
        }), i18n("install.installer.install_offline"), TaskCancellationAction.NO_CANCEL);
    }

}
