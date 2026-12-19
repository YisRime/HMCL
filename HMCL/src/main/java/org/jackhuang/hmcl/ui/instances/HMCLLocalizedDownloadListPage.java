// SPDX-FileCopyrightText: Copyright (C) 2021 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui.instances;

import org.jackhuang.hmcl.addon.RemoteAddon;
import org.jackhuang.hmcl.application.AddonApplication;
import org.jackhuang.hmcl.util.i18n.I18n;

import java.util.List;
import java.util.MissingResourceException;

import static org.jackhuang.hmcl.ui.binding.LauncherSettingsBindings.settings;
import static org.jackhuang.hmcl.util.i18n.I18n.i18n;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

public final class HMCLLocalizedDownloadListPage extends DownloadListPage {
    public static DownloadListPage ofMod(DownloadPage.DownloadCallback callback, boolean instanceSelection) {
        return new HMCLLocalizedDownloadListPage(callback, instanceSelection, RemoteAddon.Type.MOD, true, true);
    }

    public static DownloadListPage ofModrinthMod(DownloadPage.DownloadCallback callback, boolean instanceSelection) {
        return new HMCLLocalizedDownloadListPage(callback, instanceSelection, RemoteAddon.Type.MOD, false, true);
    }

    public static DownloadListPage ofModPack(DownloadPage.DownloadCallback callback, boolean instanceSelection) {
        return new HMCLLocalizedDownloadListPage(callback, instanceSelection, RemoteAddon.Type.MODPACK, true, true);
    }

    public static DownloadListPage ofResourcePack(DownloadPage.DownloadCallback callback, boolean instanceSelection) {
        return new HMCLLocalizedDownloadListPage(callback, instanceSelection, RemoteAddon.Type.RESOURCE_PACK, true, true);
    }

    public static DownloadListPage ofShaderPack(DownloadPage.DownloadCallback callback, boolean instanceSelection) {
        var page = new HMCLLocalizedDownloadListPage(callback, instanceSelection, RemoteAddon.Type.SHADER_PACK, true, true);
        page.supportChinese.set(false);
        return page;
    }

    private HMCLLocalizedDownloadListPage(DownloadPage.DownloadCallback callback, boolean instanceSelection, RemoteAddon.Type type, boolean curseForge, boolean modrinth) {
        super(type, AddonApplication.createSelectableSource(), callback, instanceSelection);

        supportChinese.set(true);

        List<String> sources = AddonApplication.getAvailableSources(curseForge, modrinth);
        downloadSources.setAll(sources.stream().map(HMCLLocalizedDownloadListPage::uiKey).toList());
        String selected = AddonApplication.selectInitialSource(sources, settings().defaultAddonSourceProperty().get(), modrinth);
        downloadSource.addListener((observable, oldValue, newValue) ->
                AddonApplication.selectSource(repository, sourceId(newValue)));
        AddonApplication.selectSource(repository, selected);
        downloadSource.set(uiKey(selected));
    }

    /// Converts a source identifier to its localization key.
    private static String uiKey(String sourceId) {
        return AddonApplication.SOURCE_CURSEFORGE.equals(sourceId) ? "addon.curseforge" : "addon.modrinth";
    }

    /// Converts a localization key to a stable source identifier.
    private static String sourceId(String key) {
        return "addon.curseforge".equals(key) ? AddonApplication.SOURCE_CURSEFORGE : AddonApplication.SOURCE_MODRINTH;
    }

    @Override
    protected String getLocalizedCategory(String category, Object self) {
        if (category.isEmpty()) {
            return "";
        }

        String key = ("addon.modrinth".equals(downloadSource.get()) ? "modrinth" : "curse") + ".category." + category;
        try {
            return I18n.getResourceBundle().getString(key);
        } catch (MissingResourceException e) {
            LOG.warning("Cannot find key " + key + " in resource bundle");
            if (self instanceof AddonApplication.Category categoryObject) {
                return categoryObject.displayName();
            }
            return category;
        }
    }

    @Override
    protected String getLocalizedOfficialPage() {
        if ("addon.modrinth".equals(downloadSource.get())) {
            return i18n("addon.modrinth");
        } else {
            return i18n("addon.curseforge");
        }
    }
}
