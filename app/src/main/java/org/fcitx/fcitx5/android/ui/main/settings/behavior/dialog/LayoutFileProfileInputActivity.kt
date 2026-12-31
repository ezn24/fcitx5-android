/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior.dialog

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.config.UserConfigFiles
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold

class LayoutFileProfileInputActivity : AppCompatActivity() {
    data class ResultPayload(
        val action: String,
        val profile: String,
        val copyCurrent: Boolean
    )

    companion object {
        const val EXTRA_ACTION = "action"
        const val EXTRA_INITIAL_PROFILE = "initial_profile"
        const val EXTRA_SHOW_COPY_SWITCH = "show_copy_switch"
        const val EXTRA_COPY_CURRENT_DEFAULT = "copy_current_default"
        const val EXTRA_RESULT_PROFILE = "result_profile"
        const val EXTRA_RESULT_COPY_CURRENT = "result_copy_current"

        const val ACTION_CREATE = "create"
        const val ACTION_RENAME = "rename"
        private const val MENU_SAVE_ID = 9001
        @Volatile
        private var pendingResultPayload: ResultPayload? = null

        fun consumePendingResultPayload(): ResultPayload? {
            val payload = pendingResultPayload
            pendingResultPayload = null
            return payload
        }
    }

    private lateinit var action: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        action = intent.getStringExtra(EXTRA_ACTION) ?: ACTION_CREATE
        val title = getString(
            if (action == ACTION_RENAME) R.string.text_keyboard_layout_file_rename
            else R.string.text_keyboard_layout_file_create
        )
        val initial = intent.getStringExtra(EXTRA_INITIAL_PROFILE).orEmpty()
        val showCopy = intent.getBooleanExtra(EXTRA_SHOW_COPY_SWITCH, false)
        val copyDefault = intent.getBooleanExtra(EXTRA_COPY_CURRENT_DEFAULT, true)
        setContent {
            var profile by remember { mutableStateOf(initial) }
            var copyCurrent by remember { mutableStateOf(copyDefault) }
            SettingsScaffold(
                title = title,
                onBack = { finish() },
                actions = {
                    TextButton(onClick = { submitAndFinish(profile, if (showCopy) copyCurrent else true) }) {
                        Text(stringResource(R.string.save))
                    }
                }
            ) { padding ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .padding(padding)
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = profile,
                        onValueChange = { profile = it },
                        label = { Text(stringResource(R.string.text_keyboard_layout_file_name)) },
                        placeholder = { Text(stringResource(R.string.text_keyboard_layout_file_name_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (showCopy) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.text_keyboard_layout_file_copy_current),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(checked = copyCurrent, onCheckedChange = { copyCurrent = it })
                        }
                    }
                }
            }
        }
    }

    private fun submitAndFinish(raw: String, copyCurrent: Boolean) {
        val normalized = UserConfigFiles.normalizeTextKeyboardLayoutProfile(raw)
        if (normalized == null) {
            Toast.makeText(this, getString(R.string.text_keyboard_layout_file_name_invalid), Toast.LENGTH_SHORT).show()
            return
        }
        val data = Intent().apply {
            putExtra(EXTRA_ACTION, action)
            putExtra(EXTRA_RESULT_PROFILE, normalized)
            putExtra(EXTRA_RESULT_COPY_CURRENT, copyCurrent)
        }
        pendingResultPayload = ResultPayload(
            action = action,
            profile = normalized,
            copyCurrent = copyCurrent
        )
        setResult(RESULT_OK, data)
        finish()
    }
}
