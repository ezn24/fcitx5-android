/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior.dialog

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold

class LayoutNameInputActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_LABEL = "label"
        const val EXTRA_HINT = "hint"
        const val EXTRA_INITIAL_VALUE = "initial_value"
        const val EXTRA_COPY_SOURCE_OPTIONS = "copy_source_options"
        const val EXTRA_COPY_SOURCE_DEFAULT = "copy_source_default"
        const val EXTRA_RESULT_LAYOUT_NAME = "result_layout_name"
        const val EXTRA_RESULT_COPY_SOURCE = "result_copy_source"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        val copySources = intent.getStringArrayListExtra(EXTRA_COPY_SOURCE_OPTIONS)?.toList().orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank {
            getString(R.string.text_keyboard_layout_add_layout)
        }
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank {
            getString(R.string.text_keyboard_layout_layout_name)
        }
        val hint = intent.getStringExtra(EXTRA_HINT).orEmpty().ifBlank {
            getString(R.string.text_keyboard_layout_layout_name_hint)
        }
        val initial = intent.getStringExtra(EXTRA_INITIAL_VALUE).orEmpty()
        val defaultSource = intent.getStringExtra(EXTRA_COPY_SOURCE_DEFAULT).orEmpty()
        setContent {
            var name by remember { mutableStateOf(initial) }
            var source by remember {
                mutableStateOf(copySources.firstOrNull { it == defaultSource } ?: copySources.firstOrNull())
            }
            var expanded by remember { mutableStateOf(false) }
            SettingsScaffold(
                title = title,
                onBack = { finish() },
                actions = {
                    TextButton(onClick = {
                        val trimmed = name.trim()
                        if (trimmed.isEmpty()) {
                            Toast.makeText(
                                this@LayoutNameInputActivity,
                                getString(R.string.text_keyboard_layout_name_empty),
                                Toast.LENGTH_SHORT
                            ).show()
                            return@TextButton
                        }
                        setResult(RESULT_OK, Intent().apply {
                            putExtra(EXTRA_RESULT_LAYOUT_NAME, trimmed)
                            source?.let { putExtra(EXTRA_RESULT_COPY_SOURCE, it) }
                        })
                        finish()
                    }) { Text(stringResource(R.string.save)) }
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
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(label) },
                        placeholder = { Text(hint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (copySources.isNotEmpty()) {
                        Box {
                            OutlinedTextField(
                                value = source.orEmpty(),
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(stringResource(R.string.text_keyboard_layout_copy_from)) },
                                trailingIcon = {
                                    Icon(
                                        painterResource(R.drawable.ic_baseline_arrow_drop_down_24),
                                        contentDescription = null
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            // transparent overlay: the read-only field itself does not forward clicks
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .clickable { expanded = true }
                            )
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                copySources.forEach {
                                    DropdownMenuItem(
                                        text = { Text(it) },
                                        onClick = {
                                            source = it
                                            expanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
