// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.account;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Tooltip;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.ui.image.TexturesLoader;
import org.jackhuang.hmcl.application.AccountApplication;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.binding.AccountBindings;
import org.jackhuang.hmcl.ui.binding.FXStateBinding;
import org.jackhuang.hmcl.ui.construct.AdvancedListItem;
import org.jackhuang.hmcl.util.StringUtils;
import org.jetbrains.annotations.Nullable;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

public class AccountAdvancedListItem extends AdvancedListItem {
    private final Tooltip tooltip;
    private final Canvas canvas;
    private boolean tooltipInstalled;
    /// Current profile-name projection, released when the displayed account changes.
    private @Nullable FXStateBinding<String> profileNameBinding;
    /// Current endpoint-name projection, released when the displayed account changes.
    private @Nullable FXStateBinding<String> serverNameBinding;

    /// Nullable account selected for display.
    private final ObjectProperty<@Nullable Account> account = new SimpleObjectProperty<@Nullable Account>() {
        /// Replaces account-specific UI subscriptions before displaying the new selection.
        @Override
        protected void invalidated() {
            titleProperty().unbind();
            subtitleProperty().unbind();
            if (profileNameBinding != null) {
                profileNameBinding.dispose();
                profileNameBinding = null;
            }
            if (serverNameBinding != null) {
                serverNameBinding.dispose();
                serverNameBinding = null;
            }
            @Nullable Account account = get();
            if (account == null) {
                titleProperty().unbind();
                subtitleProperty().unbind();
                setTitle(i18n("account.missing"));
                setSubtitle(i18n("account.missing.add"));
                tooltip.setText(i18n("account.create"));
                installTooltip();

                TexturesLoader.unbindAvatar(canvas);
                TexturesLoader.drawAvatar(canvas, TexturesLoader.getDefaultSkinImage());

            } else {
                profileNameBinding = new FXStateBinding<>(account.revisionState().map(ignored -> {
                    String profileName = account.getProfileName();
                    return StringUtils.isBlank(profileName) ? account.getProfileID().toString() : profileName;
                }));
                titleProperty().bind(profileNameBinding);
                var server = AccountApplication.getAuthlibInjectorServer(account);
                if (server != null) {
                    serverNameBinding = new FXStateBinding<>(server.nameState());
                    subtitleProperty().bind(serverNameBinding);
                } else {
                    setSubtitle(AccountApplication.getLoginMethodForAccount(account).displayName());
                }
                uninstallTooltip();
                TexturesLoader.bindAvatar(canvas, account);
            }
        }
    };

    public AccountAdvancedListItem() {
        this(null);
    }

    /// Creates an account item; null enables scrolling through the configured accounts.
    public AccountAdvancedListItem(@Nullable Account account) {
        tooltip = new Tooltip();

        canvas = new Canvas(32, 32);
        canvas.setMouseTransparent(true);

        setLeftGraphic(canvas);

        if (account != null) {
            this.accountProperty().set(account);
        } else {
            FXUtils.onScroll(this, AccountBindings.getAccounts(),
                    accounts -> accounts.indexOf(accountProperty().get()),
                    AccountApplication::setSelectedAccount);
        }
    }

    /// Returns the presentation-owned account selection.
    public ObjectProperty<@Nullable Account> accountProperty() {
        return account;
    }

    private void installTooltip() {
        if (!tooltipInstalled) {
            FXUtils.installFastTooltip(this, tooltip);
            tooltipInstalled = true;
        }
    }

    private void uninstallTooltip() {
        if (tooltipInstalled) {
            Tooltip.uninstall(this, tooltip);
            tooltipInstalled = false;
        }
    }

}
