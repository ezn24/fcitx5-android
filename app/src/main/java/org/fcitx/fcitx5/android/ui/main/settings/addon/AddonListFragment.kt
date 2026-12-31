/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.addon

import android.os.Bundle
import android.view.View
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.res.painterResource
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.AddonInfo
import org.fcitx.fcitx5.android.core.FcitxAPI
import org.fcitx.fcitx5.android.daemon.launchOnReady
import org.fcitx.fcitx5.android.ui.common.withLoadingDialog
import org.fcitx.fcitx5.android.ui.compose.ComposeSettingsFragment
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup
import org.fcitx.fcitx5.android.ui.compose.SettingsPage
import org.fcitx.fcitx5.android.ui.compose.SettingsRow
import org.fcitx.fcitx5.android.ui.main.MainViewModel
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.navigateWithAnim

class AddonListFragment : ComposeSettingsFragment() {

    private val viewModel: MainViewModel by activityViewModels()
    private val fcitx get() = viewModel.fcitx

    private val entries = mutableStateListOf<AddonInfo>()
    private var loaded = false

    private val addonDisplayNames = mutableMapOf<String, String>()

    private fun updateAddonState() {
        if (!loaded) return
        val ids = entries.map { it.uniqueName }.toTypedArray()
        val state = entries.map { it.enabled }.toBooleanArray()
        fcitx.launchOnReady {
            it.setAddonState(ids, state)
        }
    }

    private fun setEnabled(entry: AddonInfo, enabled: Boolean) {
        val idx = entries.indexOfFirst { it.uniqueName == entry.uniqueName }
        if (idx < 0) return
        entries[idx] = entries[idx].copy(enabled = enabled)
        updateAddonState()
    }

    private fun disableAddon(entry: AddonInfo) {
        val dependents = fcitx.runImmediately { getAddonReverseDependencies(entry.uniqueName) }
        if (dependents.isNotEmpty()) {
            fun f(depTy: FcitxAPI.AddonDep) =
                dependents.mapNotNull {
                    it.takeIf { x -> x.second == depTy }
                        ?.first
                        ?.let { u -> it.first to (addonDisplayNames[u] ?: u) }
                }

            fun mkStr(list: List<Pair<String, String>>, @StringRes template: Int) =
                list.takeIf { it.isNotEmpty() }
                    ?.joinToString(", ") { it.second }
                    ?.let { getString(template, it) }

            val dep = f(FcitxAPI.AddonDep.Required)
            val depU = dep.map { it.first }.toSet()
            val depStr = mkStr(dep, R.string.disable_addon_warn_dep)
            val optDepStr = mkStr(f(FcitxAPI.AddonDep.Optional), R.string.disable_addon_warn_optdep)

            if (depStr != null || optDepStr != null) {
                val msg = buildString {
                    appendLine(getString(R.string.disable_addon_warn_name, entry.displayName))
                    depStr?.let {
                        append("- ")
                        appendLine(it)
                    }
                    optDepStr?.let {
                        append("- ")
                        appendLine(it)
                    }
                    appendLine(getString(R.string.disable_addon_warn_confirm))
                }
                AlertDialog.Builder(requireContext())
                    .setTitle(getString(R.string.disable_addon_warn_title))
                    .setIconAttribute(android.R.attr.alertDialogIcon)
                    .setMessage(msg)
                    .setCancelable(false)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        entries.forEachIndexed { idx, addonInfo ->
                            // TODO: combine update addon states
                            if (addonInfo.uniqueName in depU) {
                                entries[idx] = addonInfo.copy(enabled = false)
                            }
                        }
                        setEnabled(entry, false)
                    }
                    .show()
            } else {
                setEnabled(entry, false)
            }
        } else {
            setEnabled(entry, false)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (loaded) return
        lifecycleScope.withLoadingDialog(requireContext()) {
            val list = fcitx.runOnReady {
                addons()
                    .sortedBy { it.uniqueName }
                    .onEach { addonDisplayNames[it.uniqueName] = it.displayName }
            }
            entries.clear()
            entries.addAll(list)
            loaded = true
        }
    }

    @Composable
    override fun Content() {
        // read the state here: rows collected inside SettingsGroup must not observe it themselves
        val items = entries.toList()
        // key: SettingsGroup collects its rows once per composition, so rebuild it when the list changes
        androidx.compose.runtime.key(items) { SettingsPage {
            SettingsGroup {
                items.forEach { entry ->
                    row { shape ->
                        SettingsRow(
                            shape = shape,
                            title = entry.displayName,
                            onClick = null,
                            trailing = {
                                Row {
                                    // clipboard addon config is hidden since we take over the control
                                    if (entry.isConfigurable && entry.enabled &&
                                        entry.uniqueName != "clipboard"
                                    ) {
                                        IconButton(onClick = {
                                            navigateWithAnim(
                                                SettingsRoute.AddonConfig(entry.displayName, entry.uniqueName)
                                            )
                                        }) {
                                            Icon(
                                                painterResource(R.drawable.ic_baseline_settings_24),
                                                contentDescription = null
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = entry.enabled,
                                        // our addon shouldn't be disabled
                                        enabled = entry.uniqueName != "androidfrontend",
                                        onCheckedChange = {
                                            if (it) setEnabled(entry, true) else disableAddon(entry)
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
            }
        } }
    }
}
