/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.theme

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Parcelable
import androidx.activity.result.contract.ActivityResultContract
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import kotlinx.parcelize.Parcelize
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.MonetThemeMapping
import org.fcitx.fcitx5.android.data.theme.SystemColorResourceId
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeMonet
import org.fcitx.fcitx5.android.utils.parcelable
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold

class MonetThemeEditorActivity : AppCompatActivity() {
    
    @Parcelize
    data class EditorResult(
        val themeName: String,
        val isDark: Boolean
    ) : Parcelable
    
    class Contract : ActivityResultContract<Theme.Monet, EditorResult?>() {
        override fun createIntent(context: Context, input: Theme.Monet): Intent =
            Intent(context, MonetThemeEditorActivity::class.java).apply {
                putExtra(EXTRA_THEME_NAME, input.name)
                putExtra(EXTRA_IS_DARK, input.isDark)
            }
        
        override fun parseResult(resultCode: Int, intent: Intent?): EditorResult? =
            intent?.parcelable(EXTRA_RESULT)
    }
    
    private lateinit var previewUi: KeyboardPreviewUi
    private var previewScale = 1f

    private lateinit var themeName: String
    private var isDark: Boolean = false
    private lateinit var mapping: MonetThemeMapping
    private lateinit var currentTheme: Theme.Monet
    private var waterRippleResource: SystemColorResourceId? = null

    // 颜色编辑项列表
    private val colorEditItems = listOf<ColorEditItem>(
        ColorEditItem("Background", { it.backgroundColor }, { m, c -> m.copy(backgroundColor = c) }),
        ColorEditItem("Bar", { it.barColor }, { m, c -> m.copy(barColor = c) }),
        ColorEditItem("Keyboard", { it.keyboardColor }, { m, c -> m.copy(keyboardColor = c) }),
        ColorEditItem("Key Background", { it.keyBackgroundColor }, { m, c -> m.copy(keyBackgroundColor = c) }),
        ColorEditItem("Key Text", { it.keyTextColor }, { m, c -> m.copy(keyTextColor = c) }),
        ColorEditItem("Candidate Text", { it.candidateTextColor }, { m, c -> m.copy(candidateTextColor = c) }),
        ColorEditItem("Candidate Label", { it.candidateLabelColor }, { m, c -> m.copy(candidateLabelColor = c) }),
        ColorEditItem("Candidate Comment", { it.candidateCommentColor }, { m, c -> m.copy(candidateCommentColor = c) }),
        ColorEditItem("Alt Key Background", { it.altKeyBackgroundColor }, { m, c -> m.copy(altKeyBackgroundColor = c) }),
        ColorEditItem("Alt Key Text", { it.altKeyTextColor }, { m, c -> m.copy(altKeyTextColor = c) }),
        ColorEditItem("Accent Key Background", { it.accentKeyBackgroundColor }, { m, c -> m.copy(accentKeyBackgroundColor = c) }),
        ColorEditItem("Accent Key Text", { it.accentKeyTextColor }, { m, c -> m.copy(accentKeyTextColor = c) }),
        ColorEditItem("Key Press Highlight", { it.keyPressHighlightColor }, { m, c -> m.copy(keyPressHighlightColor = c) }),
        ColorEditItem("Key Shadow", { it.keyShadowColor }, { m, c -> m.copy(keyShadowColor = c) }),
        ColorEditItem("Popup Background", { it.popupBackgroundColor }, { m, c -> m.copy(popupBackgroundColor = c) }),
        ColorEditItem("Popup Text", { it.popupTextColor }, { m, c -> m.copy(popupTextColor = c) }),
        ColorEditItem("Space Bar", { it.spaceBarColor }, { m, c -> m.copy(spaceBarColor = c) }),
        ColorEditItem("Divider", { it.dividerColor }, { m, c -> m.copy(dividerColor = c) }),
        ColorEditItem("Clipboard Entry", { it.clipboardEntryColor }, { m, c -> m.copy(clipboardEntryColor = c) }),
        ColorEditItem("Generic Active Background", { it.genericActiveBackgroundColor }, { m, c -> m.copy(genericActiveBackgroundColor = c) }),
        ColorEditItem("Generic Active Foreground", { it.genericActiveForegroundColor }, { m, c -> m.copy(genericActiveForegroundColor = c) })
    )
    
    private fun buildThemeFromMapping(): Theme.Monet {
        return ThemeMonet.createFromMapping(
            isDark = isDark,
            mapping = mapping,
            waterRippleResource = waterRippleResource,
            context = this
        )
    }

    private fun computeWaterRippleColor(theme: Theme.Monet): Int {
        val shadow = theme.keyShadowColor
        val background = ColorUtils.setAlphaComponent(theme.keyboardColor, 255)
        val contrast = ColorUtils.calculateContrast(shadow, background)
        return if (contrast < 1.35) {
            ColorUtils.blendARGB(shadow, theme.accentKeyBackgroundColor, 0.72f)
        } else {
            ColorUtils.blendARGB(shadow, theme.accentKeyBackgroundColor, 0.28f)
        }
    }
    
    private fun getColorForResource(resourceId: SystemColorResourceId): Int {
        return try {
            val colorResId = resources.getIdentifier(resourceId.resourceId, "color", "android")
            if (colorResId != 0) {
                getColor(colorResId)
            } else {
                Color.GRAY
            }
        } catch (e: Exception) {
            Color.GRAY
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ThemeMonet.supportsCustomMappingEditor(this)) {
            finish()
            return
        }
        WindowCompat.setDecorFitsSystemWindows(window, true)

        themeName = intent.getStringExtra(EXTRA_THEME_NAME) ?: "Monet"
        isDark = intent.getBooleanExtra(EXTRA_IS_DARK, false)
        mapping = MonetThemePrefs.getMapping(themeName) ?: MonetThemeMapping.createDefault(isDark)
        waterRippleResource = MonetThemePrefs.getWaterRippleResource(themeName)
        currentTheme = buildThemeFromMapping()
        previewUi = KeyboardPreviewUi(this, currentTheme.toCustom())

        setContent {
            // bump to redraw rows after the view-based picker dialog changes the mapping
            var revision by remember { mutableIntStateOf(0) }
            val screenHeightPx = LocalConfiguration.current.screenHeightDp *
                resources.displayMetrics.density
            SettingsScaffold(
                title = toThemeLabel(themeName),
                onBack = { finish() },
                actions = {
                    IconButton(onClick = { saveAndFinish() }) {
                        Icon(painterResource(R.drawable.ic_baseline_check_24), contentDescription = null)
                    }
                }
            ) { padding ->
                Column(Modifier.padding(padding).fillMaxSize()) {
                    AndroidView(
                        factory = { previewUi.root },
                        update = { view -> view.post { fitPreview(screenHeightPx) } },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 8.dp)
                    )
                    LazyColumn(
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Text(
                                stringResource(R.string.monet_editor_color_mapping_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                stringResource(R.string.monet_editor_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                            )
                        }
                        items(colorEditItems.size) { index ->
                            @Suppress("UNUSED_VARIABLE") val rev = revision
                            val item = colorEditItems[index]
                            val res = item.getter(mapping)
                            ColorRow(
                                name = item.name,
                                color = getColorForResource(res),
                                resourceName = formatResourceName(res)
                            ) {
                                showColorResourcePicker(item) { revision++ }
                            }
                        }
                        item {
                            @Suppress("UNUSED_VARIABLE") val rev = revision
                            val res = waterRippleResource
                            ColorRow(
                                name = "Water Ripple",
                                color = res?.let { getColorForResource(it) } ?: computeWaterRippleColor(currentTheme),
                                resourceName = res?.let { formatResourceName(it) } ?: "Auto"
                            ) {
                                SystemColorResourcePickerDialog.show(
                                    this@MonetThemeEditorActivity,
                                    waterRippleResource,
                                    allowClear = true,
                                    listener = object : SystemColorResourcePickerDialog.OnColorResourceSelectedListener {
                                        override fun onColorResourceSelected(resourceId: SystemColorResourceId?) {
                                            waterRippleResource = resourceId
                                            currentTheme = buildThemeFromMapping()
                                            previewUi.setTheme(currentTheme.toCustom())
                                            revision++
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun ColorRow(name: String, color: Int, resourceName: String, onClick: () -> Unit) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(androidx.compose.ui.graphics.Color(color))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                )
                Text(
                    name,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                )
                Text(
                    resourceName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    private fun fitPreview(screenHeightPx: Float) {
        val currentHeight = previewUi.intrinsicHeight
        if (currentHeight <= 0 || previewScale <= 0f) return
        val baseHeight = (currentHeight / previewScale).toInt().coerceAtLeast(1)
        val maxPreviewHeight = (screenHeightPx * 0.3f).coerceAtLeast(140f * resources.displayMetrics.density)
        val newScale = (maxPreviewHeight / baseHeight).coerceIn(0.35f, 1f)
        if (kotlin.math.abs(newScale - previewScale) < 0.01f) return
        previewScale = newScale
        previewUi.setSizeScale(previewScale)
    }

    private fun toThemeLabel(name: String): String {
        return if (name.length == 36 && name.count { it == '-' } == 4) name.take(8) else name
    }

    private fun showColorResourcePicker(item: ColorEditItem, onChanged: () -> Unit) {
        SystemColorResourcePickerDialog.show(
            this,
            item.getter(mapping),
            listener = object : SystemColorResourcePickerDialog.OnColorResourceSelectedListener {
                override fun onColorResourceSelected(resourceId: SystemColorResourceId?) {
                    resourceId ?: return
                    mapping = item.setter(mapping, resourceId)
                    currentTheme = buildThemeFromMapping()
                    previewUi.setTheme(currentTheme.toCustom())
                    onChanged()
                }
            }
        )
    }

    private fun saveAndFinish() {
        MonetThemePrefs.saveMapping(themeName, mapping)
        MonetThemePrefs.saveWaterRippleResource(themeName, waterRippleResource)
        setResult(RESULT_OK, Intent().apply { putExtra(EXTRA_RESULT, EditorResult(themeName, isDark)) })
        finish()
    }

    private fun formatResourceName(resourceId: SystemColorResourceId): String {
        return resourceId.resourceId.removePrefix("system_").replace("_", " ")
    }

    companion object {
        private const val EXTRA_THEME_NAME = "monet_editor_theme_name"
        private const val EXTRA_IS_DARK = "monet_editor_is_dark"
        private const val EXTRA_RESULT = "monet_editor_result"
    }
}

data class ColorEditItem(
    val name: String,
    val getter: (MonetThemeMapping) -> SystemColorResourceId,
    val setter: (MonetThemeMapping, SystemColorResourceId) -> MonetThemeMapping
)
