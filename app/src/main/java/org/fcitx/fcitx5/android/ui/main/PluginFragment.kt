/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.data.DataManager
import org.fcitx.fcitx5.android.core.data.FileSource
import org.fcitx.fcitx5.android.core.data.PluginLoadFailed
import org.fcitx.fcitx5.android.daemon.FcitxDaemon
import org.fcitx.fcitx5.android.ui.compose.ComposeSettingsFragment
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup
import org.fcitx.fcitx5.android.ui.compose.SettingsPage
import org.fcitx.fcitx5.android.ui.compose.SettingsRow

class PluginFragment : ComposeSettingsFragment() {

    private var firstRun = true

    private var synced by mutableStateOf<DataManager.PluginSet?>(null)
    private var detected by mutableStateOf<DataManager.PluginSet?>(null)

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refreshWhenNeeded()
        }
    }

    private fun DataManager.whenSynced(block: () -> Unit) {
        lifecycleScope.launch {
            if (!synced) {
                suspendCancellableCoroutine {
                    if (synced) {
                        it.resumeWith(Result.success(Unit))
                    } else {
                        addOnNextSyncedCallback {
                            it.resumeWith(Result.success(Unit))
                        }
                    }
                }
            }
            block.invoke()
        }
    }

    private fun reload() {
        DataManager.whenSynced {
            synced = DataManager.getSyncedPluginSet()
            detected = DataManager.detectPlugins()
        }
    }

    private fun refreshWhenNeeded() {
        DataManager.whenSynced {
            val newDetected = DataManager.detectPlugins()
            if (detected != newDetected) {
                detected = newDetected
            }
        }
    }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        reload()
    }

    override fun onResume() {
        super.onResume()
        requireContext().registerReceiver(packageChangeReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        })
        // onResume is called right after creation; the first load is already in flight
        if (firstRun) {
            firstRun = false
            return
        }
        // try refresh plugin list when the user navigate back from other apps
        refreshWhenNeeded()
    }

    override fun onPause() {
        super.onPause()
        requireContext().unregisterReceiver(packageChangeReceiver)
    }

    @Composable
    override fun Content() {
        val current = synced
        SettingsPage {
            if (current == null) return@SettingsPage
            val needsReload = current != detected
            if (needsReload) {
                SettingsGroup {
                    action(stringResource(R.string.plugin_needs_reload)) {
                        DataManager.addOnNextSyncedCallback { reload() }
                        // DataManager.sync and restart fcitx
                        FcitxDaemon.restartFcitx()
                    }
                }
            }
            val (loaded, failed) = current
            if (loaded.isEmpty() && failed.isEmpty()) {
                SettingsGroup {
                    row { shape ->
                        SettingsRow(shape = shape, title = stringResource(R.string.no_plugins))
                    }
                }
                return@SettingsPage
            }
            if (loaded.isNotEmpty()) {
                SettingsGroup(stringResource(R.string.plugins_loaded)) {
                    loaded.forEach {
                        action(it.name, "${it.versionName}\n${it.description}") {
                            startPluginAboutActivity(it.packageName)
                        }
                    }
                }
            }
            if (failed.isNotEmpty()) {
                SettingsGroup(stringResource(R.string.plugins_failed)) {
                    failed.forEach { (packageName, reason) ->
                        val summary = when (reason) {
                            is PluginLoadFailed.DataDescriptorParseError ->
                                stringResource(R.string.invalid_data_descriptor)
                            is PluginLoadFailed.MissingDataDescriptor ->
                                stringResource(R.string.missing_data_descriptor)
                            PluginLoadFailed.MissingPluginDescriptor ->
                                stringResource(R.string.missing_plugin_descriptor)
                            is PluginLoadFailed.PathConflict -> {
                                val owner = when (reason.existingSrc) {
                                    FileSource.Main -> stringResource(R.string.main_program)
                                    is FileSource.Plugin -> reason.existingSrc.descriptor.name
                                }
                                stringResource(R.string.path_conflict, reason.path, owner)
                            }
                            is PluginLoadFailed.PluginAPIIncompatible ->
                                stringResource(R.string.incompatible_api, reason.api)
                            PluginLoadFailed.PluginDescriptorParseError ->
                                stringResource(R.string.invalid_plugin_descriptor)
                        }
                        action(packageName, summary) { startPluginAboutActivity(packageName) }
                    }
                }
            }
        }
    }

    private fun startPluginAboutActivity(pkg: String) {
        val ctx = requireContext()
        val pm = ctx.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                Intent(DataManager.PLUGIN_INTENT),
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            pm.queryIntentActivities(Intent(DataManager.PLUGIN_INTENT), PackageManager.MATCH_ALL)
        }.firstOrNull {
            it.activityInfo.packageName == pkg
        }?.also {
            ctx.startActivity(Intent().apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                component = ComponentName(it.activityInfo.packageName, it.activityInfo.name)
            })
        } ?: run {
            // fallback to settings app info page if activity not found
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                data = Uri.fromParts("package", pkg, null)
            })
        }
    }

}
