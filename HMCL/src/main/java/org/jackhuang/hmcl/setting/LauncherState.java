// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.setting;

import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import org.jackhuang.hmcl.util.gson.JsonSchema;
import org.jackhuang.hmcl.util.gson.JsonSerializable;
import org.jackhuang.hmcl.util.gson.JsonSetting;
import org.jackhuang.hmcl.util.state.MutableState;
import org.jackhuang.hmcl.util.state.State;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/// Stores per-workspace launcher runtime state independently from the main settings file.
///
/// The JSON representation is saved as `state/launcher-state.json` under the current HMCL directory.
///
/// @author Glavo
@JsonAdapter(LauncherState.Adapter.class)
@NotNullByDefault
@JsonSerializable
public final class LauncherState extends JsonSetting implements JsonSchemaSetting {
    /// The JSON schema supported by this launcher state store.
    public static final JsonSchema CURRENT_SCHEMA =
            new JsonSchema("launcher-state", new JsonSchema.Version(1, 0, 0));

    /// Creates an empty launcher state store.
    public LauncherState() {
        tracker.markDirty(schema);
        registerStates();
    }

    /// Returns whether the changed field should trigger automatic persistence immediately.
    @Override
    public boolean shouldSaveImmediately(Object field) {
        return field != x
                && field != y
                && field != width
                && field != height;
    }

    /// The schema used by this launcher state file.
    @SerializedName(JsonSchema.PROPERTY_SCHEMA)
    private final MutableState<JsonSchema> schema = new MutableState<>(CURRENT_SCHEMA);

    /// Returns read-only state for the persisted schema.
    public State<JsonSchema> schemaState() {
        return schema.view();
    }

    /// Returns the schema used by this launcher state file.
    public JsonSchema getSchema() {
        return schema.get();
    }

    /// Sets the schema used by this launcher state file.
    public void setSchema(JsonSchema schema) {
        this.schema.set(Objects.requireNonNull(schema));
    }

    /// Whether this launcher state may be saved back to `state/launcher-state.json`.
    private transient boolean savable = true;

    /// Whether the next successful save should back up the current `state/launcher-state.json` first.
    private transient boolean backupOnNextSave;

    /// Returns whether this launcher state may be saved back to `state/launcher-state.json`.
    @Override
    public boolean isSavable() {
        return savable;
    }

    /// Sets whether this launcher state may be saved back to `state/launcher-state.json`.
    @Override
    public void setSavable(boolean savable) {
        this.savable = savable;
    }

    /// Returns whether the next successful save should back up the current `state/launcher-state.json` first.
    @Override
    public boolean isBackupOnNextSave() {
        return backupOnNextSave;
    }

    /// Sets whether the next successful save should back up the current `state/launcher-state.json` first.
    @Override
    public void setBackupOnNextSave(boolean backupOnNextSave) {
        this.backupOnNextSave = backupOnNextSave;
    }

    /// The normalized launcher window content X position.
    @SerializedName("x")
    private final MutableState<Double> x = new MutableState<>(0.0);

    /// Returns read-only normalized window X position state.
    public State<Double> xState() {
        return x.view();
    }

    /// Returns the normalized launcher window content X position.
    public double getX() {
        return x.get();
    }

    /// Sets the normalized launcher window content X position.
    public void setX(double x) {
        this.x.set(x);
    }

    /// The normalized launcher window content Y position.
    @SerializedName("y")
    private final MutableState<Double> y = new MutableState<>(0.0);

    /// Returns read-only normalized window Y position state.
    public State<Double> yState() {
        return y.view();
    }

    /// Returns the normalized launcher window content Y position.
    public double getY() {
        return y.get();
    }

    /// Sets the normalized launcher window content Y position.
    public void setY(double y) {
        this.y.set(y);
    }

    /// The launcher window content width.
    @SerializedName("width")
    private final MutableState<Double> width = new MutableState<>(0.0);

    /// Returns read-only window content width state.
    public State<Double> widthState() {
        return width.view();
    }

    /// Returns the launcher window content width.
    public double getWidth() {
        return width.get();
    }

    /// Sets the launcher window content width.
    public void setWidth(double width) {
        this.width.set(width);
    }

    /// The launcher window content height.
    @SerializedName("height")
    private final MutableState<Double> height = new MutableState<>(0.0);

    /// Returns read-only window content height state.
    public State<Double> heightState() {
        return height.view();
    }

    /// Returns the launcher window content height.
    public double getHeight() {
        return height.get();
    }

    /// Sets the launcher window content height.
    public void setHeight(double height) {
        this.height.set(height);
    }

    /// The latest update version that has already prompted the user.
    @SerializedName("promptedVersion")
    private final MutableState<@Nullable String> promptedVersion = new MutableState<>(null);

    /// Returns the latest prompted update version.
    public @Nullable String getPromptedVersion() {
        return promptedVersion.get();
    }

    /// Returns read-only state for the latest prompted update version.
    public State<@Nullable String> promptedVersionState() {
        return promptedVersion.view();
    }

    /// Sets the latest prompted update version.
    public void setPromptedVersion(@Nullable String promptedVersion) {
        this.promptedVersion.set(promptedVersion);
    }

    /// Tip markers that prevent repeated prompts.
    @SerializedName("shownTips")
    private final MutableState<@Unmodifiable Map<String, @Nullable Object>> shownTips = new MutableState<>(Map.of());

    /// Returns an immutable snapshot of markers that prevent repeated prompts.
    public @Unmodifiable Map<String, @Nullable Object> getShownTips() {
        return shownTips.get();
    }

    /// Returns read-only state for immutable tip-marker snapshots.
    public State<@Unmodifiable Map<String, @Nullable Object>> shownTipsState() {
        return shownTips.view();
    }

    /// Stores a marker without exposing a mutable map; null markers retain their existing JSON meaning.
    public void setShownTip(String key, @Nullable Object value) {
        Objects.requireNonNull(key);
        shownTips.update(current -> {
            Map<String, @Nullable Object> updated = new LinkedHashMap<>(current);
            updated.put(key, value);
            return Collections.unmodifiableMap(updated);
        });
    }

    /// JSON adapter for [LauncherState].
    public static final class Adapter extends JsonSetting.Adapter<LauncherState> {
        /// Creates an empty launcher state store for deserialization.
        @Override
        protected LauncherState createInstance() {
            return new LauncherState();
        }
    }
}
