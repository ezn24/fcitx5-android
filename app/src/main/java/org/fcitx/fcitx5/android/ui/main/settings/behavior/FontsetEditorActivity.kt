/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior

import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily as ComposeFontFamily
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import java.io.File
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.daemon.FcitxDaemon
import org.fcitx.fcitx5.android.input.font.FontProviders
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold
import org.fcitx.fcitx5.android.utils.toast

class FontsetEditorActivity : AppCompatActivity() {

    private data class FontEntry(
        val key: String,
        @StringRes val titleRes: Int,
        val sample: String,
        val defaultFontSize: Float = 20f
    )

    private val fontsetFile by lazy {
        org.fcitx.fcitx5.android.input.config.ConfigProviders.provider.fontsetFile()
            ?: File(File(filesDir, "fonts"), "fontset.json")
    }
    private val fontsDir by lazy {
        fontsetFile.parentFile ?: File(filesDir, "fonts")
    }

    private val entries by lazy {
        listOf(
            FontEntry("font", R.string.fontset_entry_font, getString(R.string.fontset_sample_main), 20f),
            FontEntry("key_main_font", R.string.fontset_entry_key_main, getString(R.string.fontset_sample_main), 23f),
            FontEntry("key_alt_font", R.string.fontset_entry_key_alt, getString(R.string.fontset_sample_alt), 10.67f),
            FontEntry("cand_font", R.string.fontset_entry_candidate, getString(R.string.fontset_sample_candidate), 20f),
            FontEntry("popup_key_font", R.string.fontset_entry_popup_key, getString(R.string.fontset_sample_popup), 18f),
            FontEntry("preedit_font", R.string.fontset_entry_preedit, getString(R.string.fontset_sample_preedit), 18f)
        )
    }

    private val selectedFonts: MutableMap<String, MutableList<String>> = mutableMapOf()
    private val selectedFontSizes: MutableMap<String, Float> = mutableMapOf()
    private var availableFonts: List<String> = emptyList()
    private var revision by mutableIntStateOf(0)

    private lateinit var initialFonts: Map<String, List<String>>
    private lateinit var initialSizes: Map<String, Float>

    private fun hasChanges() = entries.any { e ->
        selectedFonts[e.key] != initialFonts[e.key] || selectedFontSizes[e.key] != initialSizes[e.key]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        loadState()
        setContent {
            var pickerEntry by remember { mutableStateOf<FontEntry?>(null) }
            var sizeEntry by remember { mutableStateOf<FontEntry?>(null) }
            val rev = revision
            SettingsScaffold(
                title = stringResource(R.string.edit_fontset),
                onBack = { finish() },
                actions = {
                    TextButton(onClick = { saveFontset() }, enabled = rev >= 0 && hasChanges()) {
                        Text(stringResource(R.string.save))
                    }
                }
            ) { padding ->
                Column(
                    Modifier
                        .padding(padding)
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.fontset_editor_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    entries.forEach { entry ->
                        val selected = selectedFonts[entry.key].orEmpty()
                        val size = selectedFontSizes[entry.key] ?: entry.defaultFontSize
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openPicker(entry) { pickerEntry = it } }
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        stringResource(entry.titleRes),
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { sizeEntry = entry }) {
                                        Text(stringResource(R.string.font_size_value, size.toInt()))
                                    }
                                }
                                Text(
                                    entry.sample,
                                    fontSize = 20.sp,
                                    fontFamily = buildTypeface(selected)?.let { androidx.compose.ui.text.font.FontFamily(it) },
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                                if (selected.isNotEmpty()) {
                                    Text(
                                        selected.joinToString(", "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            pickerEntry?.let { entry ->
                FontPickerDialog(entry, onDismiss = { pickerEntry = null }) {
                    selectedFonts[entry.key] = it.toMutableList()
                    revision++
                    pickerEntry = null
                }
            }
            sizeEntry?.let { entry ->
                FontSizeDialog(entry, onDismiss = { sizeEntry = null }) {
                    selectedFontSizes[entry.key] = it
                    revision++
                    sizeEntry = null
                }
            }
        }
    }

    private fun openPicker(entry: FontEntry, show: (FontEntry) -> Unit) {
        if (availableFonts.isEmpty()) {
            toast(getString(R.string.no_fonts_found))
            return
        }
        show(entry)
    }

    @Composable
    private fun FontPickerDialog(entry: FontEntry, onDismiss: () -> Unit, onOk: (List<String>) -> Unit) {
        val order = remember {
            val current = selectedFonts[entry.key].orEmpty().filter { it in availableFonts }
            mutableStateListOf<String>().apply { addAll(current + availableFonts.filter { it !in current }) }
        }
        val checked = remember {
            mutableStateListOf<String>().apply { addAll(selectedFonts[entry.key].orEmpty().filter { it in availableFonts }) }
        }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(entry.titleRes)) },
            text = {
                LazyColumn {
                    itemsIndexed(order, key = { _, n -> n }) { index, name ->
                        val on = name in checked
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = on, onCheckedChange = { v ->
                                if (v) checked.add(name) else checked.remove(name)
                            })
                            Text(
                                name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (on) {
                                val i = checked.indexOf(name)
                                IconButton(
                                    enabled = i > 0,
                                    onClick = {
                                        val prev = checked[i - 1]
                                        checked[i - 1] = name; checked[i] = prev
                                    }
                                ) { Text("↑") }
                                IconButton(
                                    enabled = i < checked.size - 1,
                                    onClick = {
                                        val next = checked[i + 1]
                                        checked[i + 1] = name; checked[i] = next
                                    }
                                ) { Text("↓") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onOk(checked.toList()) }) { Text(stringResource(android.R.string.ok)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } }
        )
    }

    @Composable
    private fun FontSizeDialog(entry: FontEntry, onDismiss: () -> Unit, onOk: (Float) -> Unit) {
        var size by remember { mutableFloatStateOf(selectedFontSizes[entry.key] ?: entry.defaultFontSize) }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.font_size_editor_title, stringResource(entry.titleRes))) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Slider(value = size, onValueChange = { size = it.toInt().toFloat() }, valueRange = 8f..72f)
                    Text(stringResource(R.string.font_size_value, size.toInt()), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        entry.sample,
                        fontSize = size.sp,
                        textAlign = TextAlign.Center,
                        fontFamily = buildTypeface(selectedFonts[entry.key].orEmpty())?.let { androidx.compose.ui.text.font.FontFamily(it) },
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                    Text(
                        stringResource(R.string.font_size_editor_hint, 8, 72),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { TextButton(onClick = { onOk(size.coerceIn(8f, 72f)) }) { Text(stringResource(android.R.string.ok)) } },
            dismissButton = {
                Row {
                    TextButton(onClick = { onOk(entry.defaultFontSize) }) { Text(stringResource(R.string.reset)) }
                    TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
                }
            }
        )
    }

    private fun loadState() {
        if (!fontsDir.exists()) fontsDir.mkdirs()
        availableFonts = fontsDir.listFiles()
            ?.filter { it.isFile }
            ?.map { it.name }
            ?.filter {
                val l = it.lowercase()
                l.endsWith(".ttf") || l.endsWith(".otf") || l.endsWith(".ttc") || l.endsWith(".otc")
            }
            ?.sorted()
            .orEmpty()

        val parsed = org.fcitx.fcitx5.android.input.config.ConfigProviders
            .readFontsetPathMapSnapshot()
            .fold(
                onSuccess = { it?.value ?: emptyMap() },
                onFailure = {
                    toast(it)
                    emptyMap()
                }
            )
        entries.forEach { entry ->
            selectedFonts[entry.key] = parsed[entry.key]?.toMutableList() ?: mutableListOf()
            // Load font size if exists (independent from font path)
            val sizeKey = "${entry.key}_size"
            selectedFontSizes[entry.key] = parsed[sizeKey]?.firstOrNull()?.toFloatOrNull()
                ?.coerceIn(8f, 72f) ?: entry.defaultFontSize
        }
        initialFonts = selectedFonts.mapValues { it.value.toList() }
        initialSizes = selectedFontSizes.toMap()
    }

    private fun saveFontset() {
        // Build font size map (save all font sizes, not just when fonts are set)
        val fontSizeMap = entries
            .associate { entry ->
                "${entry.key}_size" to mutableListOf(
                    (selectedFontSizes[entry.key] ?: entry.defaultFontSize).toString()
                )
            }
            .filterValues { it.isNotEmpty() && it.firstOrNull()?.toFloatOrNull() != null }

        val nonEmptyMap = entries
            .associate { entry -> entry.key to selectedFonts[entry.key].orEmpty() }
            .filterValues { it.isNotEmpty() }

        // Merge font paths and font sizes
        // Font sizes are saved independently from font paths
        val mergedMap = nonEmptyMap + fontSizeMap

        // allow saving empty fontset (means use system default fonts)
        org.fcitx.fcitx5.android.input.config.ConfigProviders.provider.writeFontsetPathMap(mergedMap)
            .onSuccess { file ->
                FontProviders.markNeedsRefresh()
                val fcitxConnection = FcitxDaemon.getFirstConnectionOrNull()
                if (fcitxConnection != null) {
                    runCatching {
                        fcitxConnection.runIfReady { reloadConfig() }
                    }.onFailure { e ->
                        android.util.Log.w("FontsetEditor", "Failed to reload Fcitx config after saving fontset", e)
                    }
                } else {
                    android.util.Log.w("FontsetEditor", "Fcitx connection not available, config reload skipped")
                }
                toast(getString(R.string.fontset_saved_at))
                initialFonts = selectedFonts.mapValues { it.value.toList() }
                initialSizes = selectedFontSizes.toMap()
                revision++
            }.onFailure { e ->
                val errorMsg = when (e) {
                    is java.io.IOException -> getString(R.string.fontset_save_failed_io_error)
                    is SecurityException -> getString(R.string.fontset_save_failed_permission_error)
                    else -> getString(R.string.fontset_save_failed_unknown_error, e.message.orEmpty())
                }
                toast(errorMsg)
                android.util.Log.e("FontsetEditor", "Failed to save fontset", e)
            }
    }

    private fun buildTypeface(fontNames: List<String>): Typeface? {
        val files = fontNames.map { File(fontsDir, it) }.filter { it.exists() }
        if (files.isEmpty()) return null

        return runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val firstFont = Font.Builder(files.first()).build()
                var builder = Typeface.CustomFallbackBuilder(
                    FontFamily.Builder(firstFont).build()
                )
                files.drop(1).forEach { file ->
                    val family = FontFamily.Builder(Font.Builder(file).build()).build()
                    builder = builder.addCustomFallback(family)
                }
                builder.build()
            } else {
                Typeface.createFromFile(files.first())
            }
        }.getOrNull()
    }
}
