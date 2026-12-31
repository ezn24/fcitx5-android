/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.update

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import org.fcitx.fcitx5.android.R
import java.util.regex.PatternSyntaxException

class UpdateMirrorEditActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_MIRROR_ID = "mirror_id"
    }

    private var editingId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        editingId = intent.getStringExtra(EXTRA_MIRROR_ID)
        val item = editingId?.let { id -> UpdatePrefs.loadMirrorRules(this).firstOrNull { it.id == id } }
        setContent {
            var name by remember { mutableStateOf(item?.name.orEmpty()) }
            var pattern by remember { mutableStateOf(item?.pattern.orEmpty()) }
            var replacement by remember { mutableStateOf(item?.replacement.orEmpty()) }
            SettingsScaffold(
                title = stringResource(R.string.update_mirror_edit_title),
                onBack = { finish() },
                actions = {
                    if (editingId != null) {
                        IconButton(onClick = { deleteMirror() }) {
                            Icon(painterResource(R.drawable.ic_baseline_delete_24), contentDescription = null)
                        }
                    }
                    IconButton(onClick = { saveMirror(name, pattern, replacement) }) {
                        Icon(painterResource(R.drawable.ic_baseline_save_24), contentDescription = null)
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
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.update_mirror_name_label)) },
                        placeholder = { Text(stringResource(R.string.update_mirror_name_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it },
                        label = { Text(stringResource(R.string.update_mirror_pattern_label)) },
                        placeholder = { Text(stringResource(R.string.update_mirror_pattern_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = replacement,
                        onValueChange = { replacement = it },
                        label = { Text(stringResource(R.string.update_mirror_replace_label)) },
                        placeholder = { Text(stringResource(R.string.update_mirror_replace_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    private fun saveMirror(rawName: String, rawPattern: String, rawReplacement: String) {
        val name = rawName.trim()
        val pattern = rawPattern.trim()
        val replacement = rawReplacement.trim()
        if (name.isEmpty() || pattern.isEmpty() || replacement.isEmpty()) {
            Toast.makeText(this, getString(R.string.update_mirror_fields_required), Toast.LENGTH_SHORT).show()
            return
        }
        try {
            Regex(pattern)
        } catch (_: PatternSyntaxException) {
            Toast.makeText(this, getString(R.string.update_mirror_pattern_invalid), Toast.LENGTH_SHORT).show()
            return
        }
        val list = UpdatePrefs.loadMirrorRules(this).toMutableList()
        val id = editingId
        if (id == null) {
            list += UpdatePrefs.newMirrorRule(name, pattern, replacement)
        } else {
            val idx = list.indexOfFirst { it.id == id }
            if (idx >= 0) {
                list[idx] = MirrorRule(id, name, pattern, replacement)
            } else {
                list += MirrorRule(id, name, pattern, replacement)
            }
        }
        UpdatePrefs.saveMirrorRules(this, list)
        setResult(RESULT_OK)
        finish()
    }

    private fun deleteMirror() {
        val id = editingId ?: return
        val list = UpdatePrefs.loadMirrorRules(this).toMutableList()
        val changed = list.removeAll { it.id == id }
        if (changed) {
            UpdatePrefs.saveMirrorRules(this, list)
            val selected = UpdatePrefs.loadSelectedMirrorId(this)
            if (selected == id) {
                UpdatePrefs.saveSelectedMirrorId(this, null)
            }
        }
        setResult(RESULT_OK)
        finish()
    }
}
