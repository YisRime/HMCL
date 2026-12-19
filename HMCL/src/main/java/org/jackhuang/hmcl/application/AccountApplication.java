// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.application;

import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.AccountFactory;
import org.jackhuang.hmcl.auth.ClassicAccount;
import org.jackhuang.hmcl.auth.AuthInfo;
import org.jackhuang.hmcl.auth.AuthenticationException;
import org.jackhuang.hmcl.auth.CharacterSelector;
import org.jackhuang.hmcl.auth.CredentialExpiredException;
import org.jackhuang.hmcl.auth.OAuthAccount;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorAccount;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorAccountFactory;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorUrls;
import org.jackhuang.hmcl.auth.authlibinjector.AuthlibInjectorServer;
import org.jackhuang.hmcl.auth.authlibinjector.BoundAuthlibInjectorAccountFactory;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftAccount;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftAccountFactory;
import org.jackhuang.hmcl.auth.offline.OfflineAccount;
import org.jackhuang.hmcl.auth.offline.OfflineAccountFactory;
import org.jackhuang.hmcl.auth.offline.Skin;
import org.jackhuang.hmcl.auth.yggdrasil.Texture;
import org.jackhuang.hmcl.auth.yggdrasil.TextureType;
import org.jackhuang.hmcl.auth.yggdrasil.YggdrasilAccount;
import org.jackhuang.hmcl.auth.yggdrasil.YggdrasilService;
import org.jackhuang.hmcl.game.OAuthServer;
import org.jackhuang.hmcl.image.RasterImage;
import org.jackhuang.hmcl.setting.Accounts;
import org.jackhuang.hmcl.setting.AuthlibInjectorServers;
import org.jackhuang.hmcl.util.skin.InvalidSkinException;
import org.jackhuang.hmcl.util.skin.NormalizedSkin;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Application entry point for account queries and account-management commands.
///
/// Presentation code uses this service instead of depending on the concrete account
/// registry and login factory implementation in the settings package.
@NotNullByDefault
public final class AccountApplication {
    /// Microsoft account factory used by application commands.
    private static final MicrosoftAccountFactory FACTORY_MICROSOFT = Accounts.FACTORY_MICROSOFT;
    /// OAuth callback used by Microsoft login commands.
    private static final OAuthServer.Factory OAUTH_CALLBACK = Accounts.OAUTH_CALLBACK;
    /// Official purchase page for the game.
    public static final String PURCHASE_URL = YggdrasilService.PURCHASE_URL;

    /// Framework-independent listener for Microsoft login progress events.
    public interface MicrosoftLoginEventListener {
        /// Called when browser authorization should be opened at the given URL.
        void onBrowserAuthorization(String url);

        /// Called when device-code login should display the user code and verification URI.
        void onDeviceCode(String userCode, String verificationUri);

        /// Called after device-code login has been completed by the user.
        void onDeviceCodeCompleted();
    }

    /// Strongly retains weak event adapters for one Microsoft login listener.
    ///
    /// Keeping this subscription alongside its owning presentation object keeps the
    /// weak event handlers alive until that object is released.
    public static final class MicrosoftLoginSubscription {
        /// Retained adapter objects registered with the OAuth callback event managers.
        private final List<Object> handlers = new ArrayList<>(3);

        /// Registers weak adapters that forward OAuth callback events to the listener.
        private MicrosoftLoginSubscription(MicrosoftLoginEventListener listener) {
            handlers.add(OAUTH_CALLBACK.onOpenBrowserAuthorizationCode.registerWeak(
                    event -> listener.onBrowserAuthorization(event.getUrl())));
            handlers.add(OAUTH_CALLBACK.onGrantDeviceCode.registerWeak(
                    event -> listener.onDeviceCode(event.getUserCode(), event.getVerificationUri())));
            handlers.add(OAUTH_CALLBACK.onLoginCompletedDeviceCode.registerWeak(
                    event -> listener.onDeviceCodeCompleted()));
        }
    }

    /// Returns whether Microsoft OAuth browser/device login has a configured client id.
    public static boolean isMicrosoftLoginConfigured() {
        return !OAUTH_CALLBACK.getClientId().isEmpty();
    }

    /// Subscribes to Microsoft login progress events for as long as the returned subscription is retained.
    public static MicrosoftLoginSubscription subscribeMicrosoftLoginEvents(MicrosoftLoginEventListener listener) {
        return new MicrosoftLoginSubscription(listener);
    }

    /// Prevents instantiation.
    private AccountApplication() {
    }

    /// Returns all supported login methods in display order.
    public static @Unmodifiable List<AccountLoginMethod> getLoginMethods() {
        return Accounts.FACTORIES.stream()
                .map(factory -> new AccountLoginMethod(factory,
                        Accounts.getLoginType(factory), Accounts.getLocalizedLoginTypeName(factory)))
                .toList();
    }

    /// Returns the login method selected by persisted preference, falling back to offline login.
    public static AccountLoginMethod getDefaultLoginMethod() {
        @Nullable String preferred = getPreferredLoginType();
        for (AccountLoginMethod method : getLoginMethods()) {
            if (method.id().equals(preferred)) {
                return method;
            }
        }
        return getOfflineLoginMethod();
    }

    /// Returns the offline login method.
    public static AccountLoginMethod getOfflineLoginMethod() {
        return new AccountLoginMethod(Accounts.FACTORY_OFFLINE, "offline",
                Accounts.getLocalizedLoginTypeName(Accounts.FACTORY_OFFLINE));
    }

    /// Returns the Microsoft login method.
    public static AccountLoginMethod getMicrosoftLoginMethod() {
        return new AccountLoginMethod(Accounts.FACTORY_MICROSOFT, "microsoft",
                Accounts.getLocalizedLoginTypeName(Accounts.FACTORY_MICROSOFT));
    }

    /// Returns a login method bound to an authlib-injector server.
    public static AccountLoginMethod getLoginMethodForServer(AuthlibInjectorServer server) {
        AccountFactory<?> factory = Accounts.getAccountFactoryByAuthlibInjectorServer(server);
        return new AccountLoginMethod(factory, Accounts.getLoginType(factory),
                Accounts.getLocalizedLoginTypeName(factory));
    }

    /// Returns the login method that owns the given account.
    public static AccountLoginMethod getLoginMethodForAccount(Account account) {
        AccountFactory<?> factory = Accounts.getAccountFactory(account);
        return new AccountLoginMethod(factory, Accounts.getLoginType(factory),
                Accounts.getLocalizedLoginTypeName(factory));
    }

    /// Returns the authlib-injector server associated with an account, or null for other account types.
    public static @Nullable AuthlibInjectorServer getAuthlibInjectorServer(Account account) {
        if (account instanceof AuthlibInjectorAccount injectorAccount) {
            return injectorAccount.getServer();
        }
        return null;
    }

    /// Returns whether the account uses the classic login-name flow.
    public static boolean isClassicAccount(Account account) {
        return account instanceof ClassicAccount;
    }

    /// Returns whether the account is an offline account.
    public static boolean isOfflineAccount(Account account) {
        return account instanceof OfflineAccount;
    }

    /// Returns whether the account is a Microsoft account.
    public static boolean isMicrosoftAccount(Account account) {
        return account instanceof MicrosoftAccount;
    }

    /// Returns whether the account is backed by an authlib-injector server.
    public static boolean isAuthlibInjectorAccount(Account account) {
        return account instanceof AuthlibInjectorAccount;
    }

    /// Returns whether the account requires interactive OAuth login.
    public static boolean isOAuthAccount(Account account) {
        return account instanceof OAuthAccount;
    }

    /// Returns the login name for a classic account, or null for other account types.
    public static @Nullable String getLoginName(Account account) {
        return account instanceof ClassicAccount classicAccount ? classicAccount.getLoginName() : null;
    }

    /// Returns whether the account exposes downloadable online textures.
    public static boolean supportsTextureBinding(Account account) {
        return account instanceof YggdrasilAccount || account instanceof MicrosoftAccount || account instanceof OfflineAccount;
    }

    /// Logs in a Microsoft account through the browser authorization-code flow.
    public static org.jackhuang.hmcl.task.Task<Account> loginMicrosoftWithBrowser() {
        return org.jackhuang.hmcl.task.Task.supplyAsync(() ->
                FACTORY_MICROSOFT.create(null, null, null, null, org.jackhuang.hmcl.auth.OAuth.GrantFlow.AUTHORIZATION_CODE));
    }

    /// Logs in a Microsoft account through the device-code flow.
    public static org.jackhuang.hmcl.task.Task<Account> loginMicrosoftWithDeviceCode() {
        return org.jackhuang.hmcl.task.Task.supplyAsync(() ->
                FACTORY_MICROSOFT.create(null, null, null, null, org.jackhuang.hmcl.auth.OAuth.GrantFlow.DEVICE));
    }

    /// Locates and validates an authlib-injector server endpoint.
    public static AuthlibInjectorServer locateAuthlibInjectorServer(String url) throws IOException {
        return AuthlibInjectorServer.locateServer(url);
    }

    /// Returns the persisted preferred login type, or null when none is selected.
    public static @Nullable String getPreferredLoginType() {
        return SettingsApplication.settings().preferredLoginTypeProperty().get();
    }

    /// Persists the preferred login type for account creation.
    public static void setPreferredLoginType(String loginType) {
        SettingsApplication.settings().preferredLoginTypeProperty().set(loginType);
    }

    /// Creates and authenticates an account through the selected login method.
    public static Account createAccount(AccountLoginMethod method, CharacterSelector selector,
                                        @Nullable String username, @Nullable String password,
                                        @Nullable AuthlibInjectorServer server,
                                        @Nullable UUID offlineUuid) throws AuthenticationException {
        AccountFactory<?> factory = method.factory();
        @Nullable Object additionalData;
        if (factory instanceof AuthlibInjectorAccountFactory) {
            additionalData = server;
        } else if (factory instanceof OfflineAccountFactory) {
            additionalData = new OfflineAccountFactory.AdditionalData(offlineUuid, null);
        } else {
            additionalData = null;
        }
        return factory.create(selector, username, password, null, additionalData);
    }

    /// Returns the deterministic offline account UUID for a username.
    public static UUID getOfflineUUID(String username) {
        return OfflineAccountFactory.getUUIDFromUserName(username);
    }

    /// Logs in an existing account and returns fresh authentication data.
    public static AuthInfo logIn(Account account) throws AuthenticationException {
        return account.logIn();
    }

    /// Logs in a classic account with the supplied password.
    public static AuthInfo logInWithPassword(Account account, String password) throws AuthenticationException {
        if (!(account instanceof ClassicAccount classicAccount)) {
            throw new IllegalArgumentException("Account does not support password login");
        }
        return classicAccount.logInWithPassword(password);
    }

    /// Returns whether the account can upload a skin or has an editable offline skin.
    public static boolean canUploadSkin(Account account) {
        return account instanceof OfflineAccount || account.canUploadSkin();
    }

    /// Returns framework-independent state describing whether skin upload is available.
    public static State<Boolean> canUploadSkinState(Account account) {
        if (account instanceof AuthlibInjectorAccount injectorAccount) {
            return uploadableTexturesState(injectorAccount)
                    .map(textures -> textures.map(uploadable -> uploadable.contains(TextureType.SKIN)).orElse(false));
        }
        return State.constant(canUploadSkin(account));
    }

    /// Validates a skin image file and uploads it through the account.
    ///
    /// @throws InvalidSkinException when the file is not a valid 64x32 or 64x64 skin
    public static void uploadSkin(Account account, Path file) throws IOException, AuthenticationException, InvalidSkinException {
        RasterImage skinImg = RasterImage.read(Files.newInputStream(file));
        if (skinImg.width() != 64 || (skinImg.height() != 32 && skinImg.height() != 64)) {
            throw new InvalidSkinException("Invalid skin size");
        }
        NormalizedSkin skin = new NormalizedSkin(skinImg);
        String model = skin.isSlim() ? "slim" : "";
        LOG.info("Uploading skin [" + file + "], model [" + model + "]");
        account.uploadSkin(skin.isSlim(), file);
    }

    /// Returns the selected skin for an offline account, or null for other account types or the default skin.
    public static @Nullable Skin getOfflineSkin(Account account) {
        return account instanceof OfflineAccount offlineAccount ? offlineAccount.getSkin() : null;
    }

    /// Saves the selected skin for an offline account.
    public static void setOfflineSkin(Account account, Skin skin) {
        if (!(account instanceof OfflineAccount offlineAccount)) {
            throw new IllegalArgumentException("Account is not an offline account");
        }
        offlineAccount.setSkin(skin);
    }

    /// Loads framework-independent skin and cape pixels for an offline skin selection.
    public static org.jackhuang.hmcl.task.Task<Skin.@Nullable LoadedSkin> loadOfflineSkin(Skin skin, String username) {
        return skin.load(username);
    }

    /// Refreshes stored credentials, prompting through the interaction port when they expire.
    public static org.jackhuang.hmcl.task.Task<@Nullable Void> refreshAccount(Account account, AccountInteraction interaction) {
        return org.jackhuang.hmcl.task.Task.runAsync(() -> {
            account.clearCache();
            try {
                account.logIn();
            } catch (CredentialExpiredException e) {
                try {
                    interaction.promptLogin(account);
                } catch (CancellationException ignored) {
                    // User cancelled the interactive login; keep the current account state.
                } catch (Exception e1) {
                    LOG.warning("Failed to refresh " + account + " with password", e1);
                    throw e1;
                }
            } catch (AuthenticationException e) {
                LOG.warning("Failed to refresh " + account + " with token", e);
                throw e;
            }
        });
    }

    /// Returns the current immutable account snapshot.
    public static @Unmodifiable List<Account> getAccounts() {
        return Accounts.getAccounts();
    }

    /// Returns framework-independent ordered account state.
    public static State<@Unmodifiable List<Account>> accountsState() {
        return Accounts.accountsState();
    }

    /// Returns the selected account, or null when no accounts exist.
    public static @Nullable Account getSelectedAccount() {
        return Accounts.getSelectedAccount();
    }

    /// Selects an account or falls back to the first available account.
    public static void setSelectedAccount(@Nullable Account account) {
        Accounts.setSelectedAccount(account);
    }

    /// Returns framework-independent account selection state.
    public static State<@Nullable Account> selectedAccountState() {
        return Accounts.selectedAccountState();
    }

    /// Adds or replaces authenticated credentials at the established account position.
    public static void completeLogin(Account account, @Nullable Account replaced) {
        Accounts.completeLogin(account, replaced);
    }

    /// Removes an account and selects a remaining account when needed.
    public static void removeAccount(Account account) {
        Accounts.removeAccount(account);
    }

    /// Moves an account between workspace and shared storage.
    public static void moveAccount(Account account) {
        Accounts.moveAccount(account);
    }

    /// Returns whether the files containing the given account are read-only.
    public static boolean isAccountFilesReadOnly(Account account) {
        return Accounts.isAccountFilesReadOnly(account);
    }

    /// Returns whether the given account may be removed.
    public static boolean canRemoveAccount(Account account) {
        return Accounts.canRemoveAccount(account);
    }

    /// Returns whether the given account may be moved.
    public static boolean canMoveAccount(Account account) {
        return Accounts.canMoveAccount(account);
    }

    /// Backs up and overwrites the files containing the given account.
    public static void forceOverwriteAccountFiles(Account account) throws IOException {
        Accounts.forceOverwriteAccountFiles(account);
    }

    /// Backs up and overwrites both local and shared account files.
    public static void forceOverwriteAccountFiles() throws IOException {
        Accounts.forceOverwriteAccountFiles();
    }

    /// Returns the stable login type identifier for an account factory.
    public static String getLoginType(AccountFactory<?> factory) {
        return Accounts.getLoginType(factory);
    }

    /// Resolves an account factory by login type identifier.
    public static AccountFactory<?> getAccountFactory(String loginType) {
        return Accounts.getAccountFactory(loginType);
    }

    /// Creates a factory bound to an authlib-injector server.
    public static BoundAuthlibInjectorAccountFactory getAccountFactoryByAuthlibInjectorServer(AuthlibInjectorServer server) {
        return Accounts.getAccountFactoryByAuthlibInjectorServer(server);
    }

    /// Returns the factory that owns the given account.
    public static AccountFactory<?> getAccountFactory(Account account) {
        return Accounts.getAccountFactory(account);
    }

    /// Returns the localized display name for an account factory.
    public static String getLocalizedLoginTypeName(AccountFactory<?> factory) {
        return Accounts.getLocalizedLoginTypeName(factory);
    }

    /// Returns a localized account error message, or the original message when no mapping exists.
    public static @Nullable String localizeErrorMessage(Throwable exception) {
        return Accounts.localizeErrorMessage(exception);
    }

    /// Parses an authlib-injector server URL from user input.
    public static Optional<String> parseAuthlibInjectorServer(@Nullable String text) {
        return AuthlibInjectorUrls.parseServer(text);
    }

    /// Returns all configured authlib-injector servers.
    public static Set<AuthlibInjectorServer> getAuthlibInjectorServers() {
        return AuthlibInjectorServers.getServers();
    }

    /// Returns the texture types this account is allowed to upload.
    public static State<Optional<Set<TextureType>>> uploadableTexturesState(Account account) {
        if (account instanceof AuthlibInjectorAccount injectorAccount) {
            return injectorAccount.getYggdrasilService().getProfileRepository().state(injectorAccount.getProfileID())
                    .map(profile -> profile.map(AuthlibInjectorAccount::getUploadableTextures));
        }
        return State.constant(Optional.empty());
    }

    /// Returns framework-independent texture metadata for a profile.
    public static State<Optional<Map<TextureType, Texture>>> texturesState(YggdrasilService service, UUID profileId) {
        return service.getProfileRepository().state(profileId)
                .map(profile -> profile.flatMap(it -> {
                    try {
                        return YggdrasilService.getTextures(it).map(Map::copyOf);
                    } catch (Exception e) {
                        return Optional.empty();
                    }
                }));
    }

    /// Returns framework-independent texture metadata for an account.
    public static State<Optional<Map<TextureType, Texture>>> texturesState(Account account) {
        return account.getTextures();
    }
}
