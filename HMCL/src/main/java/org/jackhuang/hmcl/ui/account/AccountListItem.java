// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account;

import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.beans.value.ObservableBooleanValue;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Skin;
import javafx.stage.FileChooser;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorServer;
import org.jackhuang.hmcl.application.AccountApplication;

import org.jackhuang.hmcl.ui.binding.FXExecutors;
import org.jackhuang.hmcl.task.Task;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.JavaFXAccountInteraction;
import org.jackhuang.hmcl.ui.binding.FXStateBinding;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane.MessageType;
import org.jackhuang.hmcl.util.StringUtils;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

import static javafx.beans.binding.Bindings.createBooleanBinding;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

public class AccountListItem extends RadioButton {

    private final Account account;
    private final StringProperty title = new SimpleStringProperty();
    private final StringProperty subtitle = new SimpleStringProperty();

    public AccountListItem(Account account) {
        this.account = account;
        getStyleClass().clear();
        setUserData(account);

        String loginTypeName = AccountApplication.getLoginMethodForAccount(account).displayName();
        String portableSuffix = account.isPortable() ? ", " + i18n("account.portable") : "";
        AuthlibInjectorServer server = AccountApplication.getAuthlibInjectorServer(account);
        if (server != null) {
            subtitle.bind(Bindings.concat(
                    loginTypeName, ", ", i18n("account.injector.server"), ": ",
                    new FXStateBinding<>(server.nameState()), portableSuffix));
        } else {
            subtitle.set(loginTypeName + portableSuffix);
        }

        FXStateBinding<String> profileName = new FXStateBinding<>(account.revisionState().map(ignored -> {
            String name = account.getProfileName();
            return StringUtils.isBlank(name) ? account.getProfileID().toString() : name;
        }));
        String loginName = AccountApplication.getLoginName(account);
        if (loginName != null) {
            title.bind(Bindings.concat(profileName, " - ", loginName));
        } else {
            title.bind(profileName);
        }
    }

    @Override
    protected Skin<?> createDefaultSkin() {
        return new AccountListItemSkin(this);
    }

    public Task<?> refreshAsync() {
        return AccountApplication.refreshAccount(account, new JavaFXAccountInteraction());
    }

    public ObservableBooleanValue canUploadSkin() {
        FXStateBinding<Boolean> uploadable = new FXStateBinding<>(AccountApplication.canUploadSkinState(account));
        return createBooleanBinding(() -> Boolean.TRUE.equals(uploadable.get()), uploadable);
    }

    /**
     * @return the skin upload task, null if no file is selected
     */
    /// Selects a skin file, validates it asynchronously and uploads it through the account.
    @Nullable
    public Task<?> uploadSkin() {
        if (AccountApplication.isOfflineAccount(account)) {
            Controllers.dialog(new OfflineAccountSkinPane(account));
            return null;
        }
        if (!AccountApplication.canUploadSkin(account)) {
            return null;
        }

        FileChooser chooser = new FileChooser();
        chooser.setTitle(i18n("account.skin.upload"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(i18n("account.skin.file"), "*.png"));
        Path selectedFile = Controllers.showOpenDialog(chooser);
        if (selectedFile == null) {
            return null;
        }

        return refreshAsync()
                .thenRunAsync(() -> AccountApplication.uploadSkin(account, selectedFile))
                .thenCompose(refreshAsync())
                .whenCompleteAsync(FXExecutors.executor(), (ignored, e) -> {
                    if (e != null) {
                        Controllers.dialog(AccountApplication.localizeErrorMessage(e), i18n("account.skin.upload.failed"), MessageType.ERROR);
                    }
                });
    }

    /// Requests writable storage when necessary, then removes the account through the business command.
    public void remove() {
        if (!AccountApplication.canRemoveAccount(account)) {
            Controllers.confirmBackupAndOverwrite(i18n("account.storage.read_only"), () -> {
                AccountApplication.forceOverwriteAccountFiles(account);
                AccountApplication.removeAccount(account);
            });
            return;
        }

        AccountApplication.removeAccount(account);
    }

    public Account getAccount() {
        return account;
    }

    public String getTitle() {
        return title.get();
    }

    public void setTitle(String title) {
        this.title.set(title);
    }

    public StringProperty titleProperty() {
        return title;
    }

    public String getSubtitle() {
        return subtitle.get();
    }

    public void setSubtitle(String subtitle) {
        this.subtitle.set(subtitle);
    }

    public StringProperty subtitleProperty() {
        return subtitle;
    }
}
