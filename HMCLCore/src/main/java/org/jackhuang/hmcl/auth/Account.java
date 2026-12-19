// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.auth;

import com.google.gson.JsonObject;
import org.jackhuang.hmcl.auth.yggdrasil.Texture;
import org.jackhuang.hmcl.auth.yggdrasil.TextureType;
import org.jackhuang.hmcl.util.ToStringBuilder;
import org.jackhuang.hmcl.util.gson.JsonUtils;
import org.jackhuang.hmcl.util.state.ChangeSource;
import org.jackhuang.hmcl.util.state.ChangeSupport;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jackhuang.hmcl.util.state.Subscription;
import org.jetbrains.annotations.MustBeInvokedByOverriders;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/// Common account identity, authentication operations and framework-independent change notifications.
///
/// @author huangyuhui
@NotNullByDefault
public abstract class Account implements ChangeSource {
    /// The serialized account ID property name.
    public static final String PROPERTY_ACCOUNT_ID = "accountID";

    /// The stable ID of this account entry.
    private final AccountID accountID;

    /// Creates an account.
    ///
    /// @param accountID the stable account entry ID
    protected Account(AccountID accountID) {
        this.accountID = Objects.requireNonNull(accountID);
    }

    /// Returns the stable ID of this account entry.
    public AccountID getAccountID() {
        return accountID;
    }

    /**
     * @return the profile name
     */
    public abstract String getProfileName();

    /**
     * @return the profile ID
     */
    public abstract UUID getProfileID();

    /**
     * Login with stored credentials.
     *
     * @throws CredentialExpiredException when the stored credentials has expired, in which case a password login will be performed
     */
    public abstract AuthInfo logIn() throws AuthenticationException;

    /**
     * Play offline.
     *
     * @return the specific offline player's info.
     */
    public abstract AuthInfo playOffline() throws AuthenticationException;

    public boolean canUploadSkin() {
        return false;
    }

    public void uploadSkin(boolean isSlim, Path file) throws AuthenticationException, UnsupportedOperationException {
        throw new UnsupportedOperationException("Unsupported Operation");
    }

    /// Writes public account metadata into the target JSON object.
    ///
    /// Metadata is stored in `accounts.json` and must not contain credentials or cached private profile data.
    ///
    /// The target object is owned by the caller. Implementations may only mutate it during this method call and must
    /// not retain a reference to it.
    @MustBeInvokedByOverriders
    public void writeMetadata(JsonObject metadata) {
        metadata.addProperty(PROPERTY_ACCOUNT_ID, accountID.toString());
    }

    /// Writes private account data into the target JSON object.
    ///
    /// Private data is stored outside `accounts.json` and may contain credentials or cached profile data.
    ///
    /// The target object is owned by the caller. Implementations may only mutate it during this method call and must
    /// not retain a reference to it.
    @MustBeInvokedByOverriders
    public void writePrivateData(JsonObject privateData) {
    }

    public void clearCache() {
    }

    /// Whether this entry belongs to the current workspace rather than shared user storage.
    private final MutableState<Boolean> portable = new MutableState<>(false);

    /// Returns read-only storage-location state.
    public State<Boolean> portableState() {
        return portable.view();
    }

    /// Returns whether the entry belongs to the current workspace.
    public boolean isPortable() {
        return portable.get();
    }

    /// Changes the entry's storage location; the account owner persists the corresponding move.
    public void setPortable(boolean value) {
        this.portable.set(value);
    }

    /// Returns the stable account ID for the given serialized account record.
    ///
    /// @param storage the serialized account record
    /// @return the stable account ID, or `null` if the account record has no valid account ID
    public static @Nullable AccountID getAccountID(JsonObject storage) {
        @Nullable String accountID = JsonUtils.getString(storage, PROPERTY_ACCOUNT_ID);
        if (accountID == null) {
            return null;
        }

        try {
            return AccountID.parse(accountID);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /// Reads an account ID from serialized account storage.
    ///
    /// @param storage the account storage object
    /// @return the parsed account ID
    /// @throws IllegalArgumentException if the storage has no valid account ID
    public static AccountID readAccountID(JsonObject storage) {
        @Nullable String accountID = JsonUtils.getString(storage, PROPERTY_ACCOUNT_ID);
        if (accountID == null) {
            throw new IllegalArgumentException("accountID is missing");
        }

        return AccountID.parse(accountID);
    }

    /// Account-content revisions delivered on the publishing thread.
    private final ChangeSupport changes = new ChangeSupport();

    /// Registers for committed changes without prescribing a dispatch thread.
    @Override
    public Subscription onChange(Runnable listener) {
        return changes.onChange(listener);
    }

    /// Returns read-only content revisions for presentation adapters and derived state.
    public State<Long> revisionState() {
        return changes.revisionState();
    }

    /// Publishes a committed account update; observer failures cannot turn authentication success into failure.
    protected void invalidate() {
        try {
            changes.invalidate();
        } catch (RuntimeException | Error failure) {
            LOG.warning("Account listener failed after publication", failure);
        }
    }

    /// Observes shared profile state without letting a service cache retain an otherwise unreachable account.
    protected final void invalidateWhenChanged(State<?> source) {
        WeakReference<Account> owner = new WeakReference<>(this);
        AtomicReference<@Nullable Subscription> registration = new AtomicReference<>();
        Subscription subscription = source.subscribe((previous, current) -> {
            @Nullable Account account = owner.get();
            if (account != null) {
                account.invalidate();
            } else {
                @Nullable Subscription handle = registration.getAndSet(null);
                if (handle != null)
                    handle.close();
            }
        });
        registration.set(subscription);
    }

    /// Returns read-only texture metadata; accounts without online textures expose an empty constant state.
    public State<Optional<@Unmodifiable Map<TextureType, Texture>>> getTextures() {
        return State.constant(Optional.empty());
    }

    @Override
    public final int hashCode() {
        return Objects.hash(portable.get(), accountID);
    }

    @Override
    public final boolean equals(@Nullable Object obj) {
        if (this == obj)
            return true;
        if (!(obj instanceof Account))
            return false;

        Account another = (Account) obj;
        return isPortable() == another.isPortable() && accountID.equals(another.accountID);
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .append("accountID", accountID)
                .append("profileName", getProfileName())
                .append("profileID", getProfileID())
                .append("portable", isPortable())
                .toString();
    }
}
