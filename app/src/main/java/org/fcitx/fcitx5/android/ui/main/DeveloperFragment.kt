/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main

import android.os.Bundle
import android.os.Debug
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.data.DataManager
import org.fcitx.fcitx5.android.daemon.FcitxDaemon
import org.fcitx.fcitx5.android.data.clipboard.ClipboardManager
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.utils.iso8601UTCDateTime
import org.fcitx.fcitx5.android.utils.setupForest
import org.fcitx.fcitx5.android.utils.startActivity
import org.fcitx.fcitx5.android.utils.toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import org.fcitx.fcitx5.android.ui.compose.ComposeSettingsFragment
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup
import org.fcitx.fcitx5.android.ui.compose.SettingsPage
import org.fcitx.fcitx5.android.ui.compose.SwitchRow
import timber.log.Timber
import java.io.File

class DeveloperFragment : ComposeSettingsFragment() {

    private lateinit var hprofFile: File
    private lateinit var launcher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launcher = registerForActivityResult(CreateDocument("application/octet-stream")) { uri ->
            if (uri == null) {
                hprofFile.delete()
                return@registerForActivityResult
            }
            val ctx = requireContext()
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        ctx.contentResolver.openOutputStream(uri)!!.use { o ->
                            hprofFile.inputStream().use { i -> i.copyTo(o) }
                        }
                    }
                } catch (e: Exception) {
                    ctx.toast(e)
                } finally {
                    withContext(NonCancellable) {
                        withContext(Dispatchers.IO) {
                            hprofFile.delete()
                        }
                    }
                }
            }
        }
    }

    private fun confirm(title: Int, message: Int, onOk: () -> Unit) {
        AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> onOk() }
            .show()
    }

    @Composable
    override fun Content() {
        val ctx = requireContext()
        val internal = AppPrefs.getInstance().internal
        var verbose by remember { mutableStateOf(internal.verboseLog.getValue()) }
        var inspector by remember { mutableStateOf(internal.editorInfoInspector.getValue()) }
        SettingsPage {
            SettingsGroup {
                action(stringResource(R.string.real_time_logs)) { startActivity<LogActivity>() }
                row { shape ->
                    SwitchRow(
                        shape = shape,
                        title = stringResource(R.string.verbose_log),
                        checked = verbose,
                        onCheckedChange = {
                            verbose = it
                            internal.verboseLog.setValue(it)
                            Timber.setupForest(it)
                            FcitxDaemon.getFirstConnectionOrNull()?.runIfReady { setLogRule(it) }
                        }
                    )
                }
                row { shape ->
                    SwitchRow(
                        shape = shape,
                        title = stringResource(R.string.editor_info_inspector),
                        checked = inspector,
                        onCheckedChange = {
                            inspector = it
                            internal.editorInfoInspector.setValue(it)
                        }
                    )
                }
                action(stringResource(R.string.restart_fcitx_instance)) {
                    confirm(R.string.restart_fcitx_instance, R.string.restart_fcitx_instance_confirm) {
                        lifecycleScope.launch {
                            FcitxDaemon.restartFcitx()
                            ctx.toast(R.string.done)
                        }
                    }
                }
                action(stringResource(R.string.delete_and_sync_data)) {
                    confirm(R.string.delete_and_sync_data, R.string.delete_and_sync_data_message) {
                        lifecycleScope.launch {
                            withContext(Dispatchers.IO) { DataManager.deleteAndSync() }
                            ctx.toast(R.string.synced)
                        }
                    }
                }
                action(stringResource(R.string.clear_clb_db)) {
                    confirm(R.string.clear_clb_db, R.string.clear_clp_db_confirm) {
                        lifecycleScope.launch {
                            withContext(Dispatchers.IO) { ClipboardManager.nukeTable() }
                            ctx.toast(R.string.done)
                        }
                    }
                }
                action(stringResource(R.string.capture_heap_dump)) {
                    val fileName = "${ctx.packageName}_${iso8601UTCDateTime()}.hprof"
                    hprofFile = ctx.cacheDir.resolve(fileName)
                    System.gc()
                    Debug.dumpHprofData(hprofFile.absolutePath)
                    launcher.launch(fileName)
                }
            }
        }
    }
}
