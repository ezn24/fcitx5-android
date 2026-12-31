/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.config.ConfigProviders
import org.fcitx.fcitx5.android.input.config.ConfigProvider
import org.fcitx.fcitx5.android.ui.main.settings.behavior.share.JsonFileQrShareManager
import org.fcitx.fcitx5.android.ui.main.settings.behavior.share.LayoutQrTransferCodec
import org.fcitx.fcitx5.android.ui.main.settings.behavior.share.QrChunkCollector
import org.fcitx.fcitx5.android.ui.main.settings.behavior.share.QrScanOptions
import org.fcitx.fcitx5.android.ui.main.settings.behavior.utils.LayoutJsonUtils
import splitties.dimensions.dp
import splitties.resources.styledColor
import splitties.views.backgroundColor
import splitties.views.dsl.core.add
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.wrapContent
import kotlinx.serialization.json.*
import java.io.File

import androidx.activity.compose.setContent
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold

class PopupEditorActivity : AppCompatActivity() {

    private val provider: ConfigProvider = ConfigProviders.provider

    private val popupFile: File? by lazy { provider.popupPresetFile() }

    private val entries: MutableMap<String, MutableList<String>> = linkedMapOf()
    private var originalEntries: Map<String, List<String>> = emptyMap()
    private var revision by androidx.compose.runtime.mutableIntStateOf(0)
    private val adapter: PopupAdapter = PopupAdapter()
    private val qrChunkCollector = QrChunkCollector()

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        importFromQrLongImage(uri)
    }

    private val cameraPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            cameraScanLauncher.launch(QrScanOptions.forPrompt(getString(R.string.text_keyboard_layout_qr_scan_prompt)))
        } else {
            showToast(getString(R.string.text_keyboard_layout_qr_camera_permission_denied))
        }
    }

    private val cameraScanLauncher = registerForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { result ->
        val content = result?.contents ?: return@registerForActivityResult
        addImportedChunkFromText(content)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        loadState()
        setContent { Screen() }
    }

    private fun loadState() {
        // try reading user-provided popup preset JSON; fallback to built-in PopupPreset
        val snapshot = ConfigProviders.readPopupPreset<Map<String, List<String>>>()
        val parsed: Map<String, List<String>> = snapshot?.value
            ?: readDefaultPresetFromPopupKt()
        parsed.toSortedMap().forEach { (k, v) ->
            entries[k] = v.toMutableList()
        }
        originalEntries = normalizedEntries()
    }

    private fun readDefaultPresetFromPopupKt(): Map<String, List<String>> = runCatching {
        val holderClass = Class.forName("org.fcitx.fcitx5.android.input.popup.PopupPresetKt")
        
        // Try method reflection first
        val getterValue = runCatching {
            holderClass.getDeclaredMethod("getPopupPreset").invoke(null)
        }.onFailure { e ->
            android.util.Log.w("PopupEditor", "Failed to invoke getPopupPreset method", e)
        }.getOrNull()
        
        // Fallback to field reflection
        val fieldValue = runCatching {
            holderClass.getDeclaredField("PopupPreset").apply { 
                isAccessible = true 
            }.get(null)
        }.onFailure { e ->
            android.util.Log.w("PopupEditor", "Failed to access PopupPreset field", e)
        }.getOrNull()

        val rawMap = (getterValue ?: fieldValue) as? Map<*, *> ?: run {
            android.util.Log.w("PopupEditor", "PopupPreset returned null or is not a Map")
            return@runCatching emptyMap()
        }
        
        rawMap.mapNotNull { (key, value) ->
            val mappedKey = key as? String ?: run {
                android.util.Log.w("PopupEditor", "Invalid key type: ${key?.javaClass?.simpleName}, skipping")
                return@mapNotNull null
            }
            val mappedValues = when (value) {
                is Array<*> -> value.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
                is List<*> -> value.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
                else -> {
                    android.util.Log.w("PopupEditor", "Invalid value type for key '$mappedKey': ${value?.javaClass?.simpleName}, expected Array or List")
                    emptyList()
                }
            }
            mappedKey to mappedValues
        }.toMap()
    }.onFailure { e ->
        android.util.Log.e("PopupEditor", "Failed to read default popup preset", e)
    }.getOrDefault(emptyMap())

    private fun openEditor(originalKey: String?) {
        val currentKey = originalKey.orEmpty()
        val values = entries[originalKey].orEmpty().toMutableList()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(12)
            setPadding(pad, pad, pad, pad)
        }

        val keyLabel = TextView(this).apply {
            text = getString(R.string.popup_editor_key)
            textSize = 13f
            setTextColor(styledColor(android.R.attr.textColorSecondary))
        }

        var currentKeyValue = currentKey

        val keyEdit = TextView(this@PopupEditorActivity).apply {
            text = currentKeyValue.ifEmpty { getString(R.string.popup_editor_key_input_hint) }
            textSize = 16f
            setPadding(dp(12), dp(8), dp(12), dp(8))
            gravity = android.view.Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(styledColor(android.R.attr.colorPrimary))
                setStroke(dp(1), styledColor(android.R.attr.colorControlNormal))
                cornerRadius = dp(4).toFloat()
            }
            setOnClickListener {
                val edit = EditText(this@PopupEditorActivity).apply {
                    setText(currentKeyValue)
                    setSelection(text.length)
                    hint = getString(R.string.popup_editor_key_input_hint)
                }
                AlertDialog.Builder(this@PopupEditorActivity)
                    .setTitle(R.string.popup_editor_key)
                    .setView(edit)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        val newKey = edit.text.toString().trim()
                        if (newKey.isNotEmpty()) {
                            currentKeyValue = newKey
                            text = newKey
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }

        container.addView(keyLabel)
        container.addView(keyEdit)

        val valueLabel = TextView(this).apply {
            text = "${getString(R.string.popup_editor_values)} (${getString(R.string.popup_editor_hint_click_edit_long_press_delete)})"
            textSize = 13f
            setPadding(0, dp(10), 0, 0)
            setTextColor(styledColor(android.R.attr.textColorSecondary))
        }
        container.addView(valueLabel)

        val candidatesFlow = DraggableFlowLayout(this)
        container.addView(candidatesFlow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(8)
        })

        // 构建候选词列表 - 只构建一次
        fun buildCandidates() {
            candidatesFlow.removeAllViews()
            values.forEachIndexed { index, value ->
                val candidateChip = TextView(this@PopupEditorActivity).apply {
                    text = value
                    textSize = 14f
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    gravity = android.view.Gravity.CENTER
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(styledColor(android.R.attr.colorButtonNormal))
                        setStroke(dp(1), styledColor(android.R.attr.colorControlNormal))
                        cornerRadius = dp(4).toFloat()
                    }
                    // 设置固定高度确保所有候选词高度一致
                    // dp(40) 能容纳大多数特殊字符（阿拉伯文、梵文等），gravity=CENTER 确保文字垂直居中
                    layoutParams = ViewGroup.MarginLayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        dp(40)
                    ).apply {
                        setMargins(dp(4), dp(4), dp(4), dp(4))
                    }
                    // 使用 tag 标记原始索引，用于拖拽结束后追踪
                    tag = index
                    setOnClickListener {
                        EditText(this@PopupEditorActivity).apply {
                            setText(value)
                            setSelection(text.length)
                        }.let { edit ->
                            AlertDialog.Builder(this@PopupEditorActivity)
                                .setTitle(R.string.edit)
                                .setView(edit)
                                .setPositiveButton(android.R.string.ok) { _, _ ->
                                    val newValue = edit.text.toString().trim()
                                    if (newValue.isNotEmpty()) {
                                        values[index] = newValue
                                        buildCandidates()
                                    }
                                }
                                .setNegativeButton(android.R.string.cancel, null)
                                .show()
                        }
                    }
                    setOnLongClickListener {
                        AlertDialog.Builder(this@PopupEditorActivity)
                            .setTitle(R.string.delete)
                            .setMessage(getString(R.string.popup_editor_delete_candidate_confirm, value))
                            .setPositiveButton(R.string.delete) { _, _ ->
                                values.removeAt(index)
                                buildCandidates()
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                        true
                    }
                }
                candidatesFlow.addView(candidateChip)
            }

            // 添加按钮 - 与候选词保持一致的高度和样式
            val addChip = TextView(this@PopupEditorActivity).apply {
                text = getString(R.string.popup_editor_add_candidate_button)
                textSize = 14f
                setPadding(dp(10), dp(5), dp(10), dp(5))  // 与候选词相同的 padding
                gravity = android.view.Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(styledColor(android.R.attr.colorPrimary))
                    setStroke(dp(1), styledColor(android.R.attr.colorControlNormal))
                    cornerRadius = dp(4).toFloat()
                }
                // 设置固定高度与候选词一致（dp(40) 能容纳特殊字符）
                layoutParams = ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(40)
                ).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
                setOnClickListener {
                    EditText(this@PopupEditorActivity).apply {
                        hint = getString(R.string.popup_editor_candidate_input_hint)
                    }.let { edit ->
                        AlertDialog.Builder(this@PopupEditorActivity)
                            .setTitle(R.string.popup_editor_add_candidate)
                            .setView(edit)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                val newValue = edit.text.toString().trim()
                                if (newValue.isNotEmpty()) {
                                    values.add(newValue)
                                    buildCandidates()
                                }
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    }
                }
            }
            candidatesFlow.addView(addChip)
        }

        buildCandidates()

        // 设置拖拽监听器
        candidatesFlow.onDragListener = object : DraggableFlowLayout.OnDragListener {
            override fun onDragStarted(view: View, position: Int) {}

            override fun onDragPositionChanged(from: Int, to: Int) {
                // 不在这里更新数据，只在 onDragEnded 时根据最终位置更新
            }

            override fun onDragMoved(view: View, rawX: Float, rawY: Float) {}

            override fun onDragEnded(view: View, position: Int) {
                // 等待 Drag 动画完成后重建 UI
                candidatesFlow.postDelayed({
                    // 根据 FlowLayout 中视图的最终顺序更新数据
                    val newOrder = mutableListOf<String>()
                    val addButtonText = getString(R.string.popup_editor_add_candidate_button)
                    for (i in 0 until candidatesFlow.childCount) {
                        val child = candidatesFlow.getChildAt(i)
                        if (child is TextView) {
                            val text = child.text.toString()
                            // 跳过添加按钮
                            if (text != addButtonText) {
                                newOrder.add(text)
                            }
                        }
                    }
                    // 验证：新列表长度应该等于原列表长度，且内容相同（顺序可能不同）
                    if (newOrder.size == values.size && 
                        newOrder.groupingBy { it }.eachCount() == values.groupingBy { it }.eachCount()) {
                        values.clear()
                        values.addAll(newOrder)
                        updateSaveButtonState()
                    }
                    buildCandidates()
                }, 300)
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (originalKey == null) R.string.add else R.string.edit)
            .setView(container)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newKey = currentKeyValue
                if (newKey.isEmpty() || newKey == getString(R.string.popup_editor_key_input_hint)) {
                    showToast(getString(R.string.popup_editor_key_empty))
                    return@setOnClickListener
                }
                if (newKey != currentKey && entries.containsKey(newKey)) {
                    showToast(getString(R.string.popup_editor_key_exists, newKey))
                    return@setOnClickListener
                }

                val positionChanged = originalKey != null && originalKey != newKey
                val oldPosition = if (positionChanged) {
                    entries.keys.indexOf(originalKey)
                } else {
                    entries.keys.indexOf(newKey)
                }

                if (positionChanged) {
                    entries.remove(originalKey)
                }
                entries[newKey] = values

                // 通知 adapter 数据变化
                adapter.let { adapter ->
                    if (positionChanged && oldPosition >= 0) {
                        // Key 改变：先删除旧位置，再插入新位置
                        adapter.notifyItemRemoved(oldPosition)
                        val newPosition = entries.keys.indexOf(newKey)
                        adapter.notifyItemInserted(newPosition)
                    } else if (originalKey == null) {
                        // 新增条目
                        val newPosition = entries.keys.indexOf(newKey)
                        adapter.notifyItemInserted(newPosition)
                    } else {
                        // 仅值改变
                        adapter.notifyItemChanged(oldPosition)
                    }
                }

                updateSaveButtonState()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun confirmDelete(key: String) {
        val position = entries.keys.indexOf(key)
        AlertDialog.Builder(this)
            .setTitle(R.string.delete)
            .setMessage(getString(R.string.popup_editor_delete_confirm, key))
            .setPositiveButton(R.string.delete) { _, _ ->
                entries.remove(key)
                adapter.notifyItemRemoved(position)
                updateSaveButtonState()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun savePopupPreset(): Boolean {
        val file = popupFile ?: run {
            showToast(getString(R.string.cannot_resolve_popup_preset))
            return false
        }
        if (!hasChanges() && file.exists() && file.length() > 0) {
            return true
        }
        file.parentFile?.mkdirs()

        val jsonElement = JsonObject(entries.toSortedMap().mapValues { (_, v) ->
            JsonArray(v.map { JsonPrimitive(it) })
        })

        file.writeText(LayoutJsonUtils.formatJsonCompact(jsonElement) + "\n")
        ConfigProviders.ensureWatching()
        showToast(getString(R.string.popup_preset_saved_at))
        originalEntries = normalizedEntries()
        updateSaveButtonState()
        return true
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun exportPopupAsQrLongImage() {
        lifecycleScope.launch {
            runCatching {
                if (!savePopupPreset()) {
                    throw IllegalStateException(getString(R.string.save_failed))
                }
                val file = popupFile ?: throw IllegalStateException(getString(R.string.cannot_resolve_popup_preset))
                withContext(Dispatchers.Default) {
                    JsonFileQrShareManager.encodeSavedJsonFileToLongImage(
                        file = file,
                        transferType = LayoutQrTransferCodec.TRANSFER_TYPE_POPUP,
                        typeLabel = getString(R.string.qr_payload_type_popup),
                        nameLabel = file.name
                    )
                }
            }.onSuccess { (longImage, _) ->
                val uri = JsonFileQrShareManager.saveLongImageToShareCache(this@PopupEditorActivity, longImage, "popup-preset-qr")
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(sendIntent, getString(R.string.text_keyboard_layout_qr_share_title)))
                showToast(getString(R.string.text_keyboard_layout_qr_exported))
            }.onFailure {
                showToast(getString(R.string.text_keyboard_layout_qr_export_failed, it.localizedMessage ?: ""))
            }
        }
    }

    private fun startCameraScanImport() {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) {
            cameraScanLauncher.launch(QrScanOptions.forPrompt(getString(R.string.text_keyboard_layout_qr_scan_prompt)))
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun importFromQrLongImage(uri: Uri) {
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.Default) { JsonFileQrShareManager.decodeQrChunksFromImage(this@PopupEditorActivity, uri) }
            }.onSuccess { chunks ->
                if (chunks.isEmpty()) {
                    showToast(getString(R.string.text_keyboard_layout_qr_import_no_chunk))
                    return@onSuccess
                }
                val firstChunk = runCatching { LayoutQrTransferCodec.parseChunk(chunks.first()) }.getOrNull()
                val detectedType = firstChunk?.let { LayoutQrTransferCodec.detectTransferType(it.transferId) }
                if (detectedType != null && detectedType != LayoutQrTransferCodec.TRANSFER_TYPE_POPUP) {
                    showToast(
                        getString(
                            R.string.text_keyboard_layout_qr_type_mismatch,
                            getString(R.string.qr_payload_type_popup),
                            when (detectedType) {
                                LayoutQrTransferCodec.TRANSFER_TYPE_THEME -> getString(R.string.qr_payload_type_theme)
                                LayoutQrTransferCodec.TRANSFER_TYPE_LAYOUT -> getString(R.string.qr_payload_type_layout)
                                LayoutQrTransferCodec.TRANSFER_TYPE_POPUP -> getString(R.string.qr_payload_type_popup)
                                else -> getString(R.string.qr_payload_type_unknown)
                            }
                        )
                    )
                    return@onSuccess
                }
                val json = JsonFileQrShareManager.decodeChunksToJson(chunks)
                applyImportedPopupJson(json)
            }.onFailure {
                showToast(getString(R.string.text_keyboard_layout_qr_import_failed, it.localizedMessage ?: ""))
            }
        }
    }

    private fun addImportedChunkFromText(raw: String) {
        val headerChunk = JsonFileQrShareManager.parseQrPayload(raw)
        val headerType = headerChunk?.let { LayoutQrTransferCodec.detectTransferType(it.transferId) }
        if (headerType != null && headerType != LayoutQrTransferCodec.TRANSFER_TYPE_POPUP) {
            showToast(
                getString(
                    R.string.text_keyboard_layout_qr_type_mismatch,
                    getString(R.string.qr_payload_type_popup),
                    when (headerType) {
                        LayoutQrTransferCodec.TRANSFER_TYPE_THEME -> getString(R.string.qr_payload_type_theme)
                        LayoutQrTransferCodec.TRANSFER_TYPE_LAYOUT -> getString(R.string.qr_payload_type_layout)
                        LayoutQrTransferCodec.TRANSFER_TYPE_POPUP -> getString(R.string.qr_payload_type_popup)
                        else -> getString(R.string.qr_payload_type_unknown)
                    }
                )
            )
            return
        }
        val progress = runCatching { qrChunkCollector.addAndMaybeAssemble(raw) }.getOrNull()
        if (progress == null) {
            showToast(getString(R.string.text_keyboard_layout_qr_invalid_payload))
            return
        }
        if (progress.duplicate) {
            showToast(getString(R.string.text_keyboard_layout_qr_duplicate_chunk))
        }
        showToast(getString(R.string.text_keyboard_layout_qr_scan_progress, progress.current, progress.total))
        progress.completedJson?.let {
            applyImportedPopupJson(it)
            return
        }
        cameraScanLauncher.launch(QrScanOptions.forPrompt(getString(R.string.text_keyboard_layout_qr_scan_prompt)))
    }

    private fun applyImportedPopupJson(json: String) {
        runCatching {
            val parsed = Json.parseToJsonElement(json).jsonObject.mapValues { (_, v) ->
                val arr = v.jsonArray
                val values = arr.map { it.jsonPrimitive.contentOrNull?.trim() }
                require(values.none { it == null }) { "Invalid popup entry payload" }
                values.filterNotNull().filter { it.isNotEmpty() }
            }
            if (parsed.isEmpty() || parsed.values.none { it.isNotEmpty() }) {
                throw IllegalArgumentException("No valid popup entries")
            }
            parsed
        }.onSuccess { parsed ->
            AlertDialog.Builder(this)
                .setTitle(R.string.text_keyboard_layout_qr_import_confirm_title)
                .setMessage(getString(R.string.text_keyboard_layout_qr_import_confirm_message, parsed.size))
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    entries.clear()
                    parsed.toSortedMap().forEach { (k, v) -> entries[k] = v.toMutableList() }
                    adapter.notifyDataSetChanged()
                    updateSaveButtonState()
                    showToast(getString(R.string.text_keyboard_layout_qr_import_success))
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }.onFailure {
            val message = it.message.orEmpty()
            if (message.startsWith("type_mismatch:")) {
                val type = message.removePrefix("type_mismatch:").firstOrNull()
                showToast(
                    getString(
                        R.string.text_keyboard_layout_qr_type_mismatch,
                        getString(R.string.qr_payload_type_popup),
                        when (type) {
                            LayoutQrTransferCodec.TRANSFER_TYPE_THEME -> getString(R.string.qr_payload_type_theme)
                            LayoutQrTransferCodec.TRANSFER_TYPE_LAYOUT -> getString(R.string.qr_payload_type_layout)
                            LayoutQrTransferCodec.TRANSFER_TYPE_POPUP -> getString(R.string.qr_payload_type_popup)
                            else -> getString(R.string.qr_payload_type_unknown)
                        }
                    )
                )
            } else {
                showToast(getString(R.string.text_keyboard_layout_qr_import_failed, it.localizedMessage ?: ""))
            }
        }
    }

    private fun normalizedEntries(): Map<String, List<String>> =
        entries.toSortedMap().mapValues { (_, value) -> value.toList() }

    private fun hasChanges(): Boolean = normalizedEntries() != originalEntries

    private fun updateSaveButtonState() {
        revision++
    }

    private inner class PopupAdapter {
        fun notifyItemRemoved(i: Int) { revision++ }
        fun notifyItemInserted(i: Int) { revision++ }
        fun notifyItemChanged(i: Int) { revision++ }
        fun notifyDataSetChanged() { revision++ }
    }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @androidx.compose.runtime.Composable
    private fun Screen() {
        val rev = revision
        var menuOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        val keys = androidx.compose.runtime.remember(rev) { entries.keys.toList() }
        val dirty = androidx.compose.runtime.remember(rev) { hasChanges() }
        SettingsScaffold(
            title = androidx.compose.ui.res.stringResource(R.string.edit_popup_preset),
            onBack = { finish() },
            actions = {
                TextButton(onClick = { savePopupPreset() }, enabled = dirty) {
                    Text(androidx.compose.ui.res.stringResource(R.string.save))
                }
                IconButton(onClick = { menuOpen = true }) { Text("⋮") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(getString(R.string.text_keyboard_layout_qr_export)) },
                        onClick = { menuOpen = false; exportPopupAsQrLongImage() })
                    DropdownMenuItem(
                        text = { Text(getString(R.string.text_keyboard_layout_qr_import_scan)) },
                        onClick = { menuOpen = false; startCameraScanImport() })
                    DropdownMenuItem(
                        text = { Text(getString(R.string.text_keyboard_layout_qr_import_image)) },
                        onClick = { menuOpen = false; pickImageLauncher.launch("image/*") })
                }
            }
        ) { padding ->
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(padding).fillMaxSize()
            ) {
                item {
                    androidx.compose.material3.FilledTonalButton(
                        onClick = { openEditor(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(androidx.compose.ui.res.stringResource(R.string.popup_editor_add_mapping)) }
                    Text(
                        androidx.compose.ui.res.stringResource(R.string.popup_editor_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
                items(keys.size, key = { keys[it] }) { index ->
                    val key = keys[index]
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { openEditor(key) },
                                onLongClick = { confirmDelete(key) }
                            )
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    key,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                            FlowRow(
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(start = 10.dp)
                            ) {
                                entries[key].orEmpty().forEach { v ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                                    ) {
                                        Text(
                                            v,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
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

    companion object {
    }
}
