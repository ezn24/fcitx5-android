/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.update

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold
import org.fcitx.fcitx5.android.utils.formatDateTime
import timber.log.Timber

class UpdateHostsSettingsActivity : AppCompatActivity() {

    private var source = ""
    private var enabled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        val config = UpdatePrefs.loadHostsConfig(this)
        source = config.sourceUrl
        enabled = config.enabled
        setContent {
            var sourceText by remember { mutableStateOf(config.sourceUrl) }
            var enabledState by remember { mutableStateOf(config.enabled) }
            var status by remember { mutableStateOf(statusText(config)) }
            SettingsScaffold(
                title = stringResource(R.string.update_hosts_settings_title),
                onBack = { finish() }
            ) { padding ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .padding(padding)
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            stringResource(R.string.update_hosts_enable_title),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = enabledState, onCheckedChange = {
                            enabledState = it
                            enabled = it
                            UpdateRepository.saveHostsEnabled(this@UpdateHostsSettingsActivity, it)
                        })
                    }
                    OutlinedTextField(
                        value = sourceText,
                        onValueChange = {
                            sourceText = it
                            source = it.trim()
                        },
                        label = { Text(stringResource(R.string.update_hosts_source_label)) },
                        placeholder = { Text(stringResource(R.string.update_hosts_source_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = {
                        val src = sourceText.trim()
                        if (src.isEmpty()) {
                            toast(R.string.update_hosts_source_required)
                            return@Button
                        }
                        if (!enabledState) {
                            toast(R.string.update_hosts_enable_required)
                            return@Button
                        }
                        UpdateRepository.saveHostsSource(this@UpdateHostsSettingsActivity, src)
                        lifecycleScope.launch {
                            try {
                                val count = UpdateRepository.updateHostsMapping(this@UpdateHostsSettingsActivity)
                                status = statusText(UpdatePrefs.loadHostsConfig(this@UpdateHostsSettingsActivity))
                                Toast.makeText(
                                    this@UpdateHostsSettingsActivity,
                                    getString(R.string.update_hosts_updated_count, count),
                                    Toast.LENGTH_SHORT
                                ).show()
                            } catch (t: Throwable) {
                                Timber.w(t, "Failed to update hosts mappings")
                                toast(R.string.update_hosts_update_failed)
                            }
                        }
                    }) {
                        Text(stringResource(R.string.update_hosts_update_button))
                    }
                    Text(
                        status,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    private fun toast(res: Int) = Toast.makeText(this, getString(res), Toast.LENGTH_SHORT).show()

    override fun onPause() {
        super.onPause()
        UpdateRepository.saveHostsEnabled(this, enabled)
        UpdateRepository.saveHostsSource(this, source)
    }

    private fun statusText(config: HostsConfig): String =
        if (config.updatedAt <= 0L) {
            getString(R.string.update_hosts_status_never)
        } else {
            getString(
                R.string.update_hosts_status_line,
                formatDateTime(config.updatedAt),
                config.mapping.size
            )
        }
}
