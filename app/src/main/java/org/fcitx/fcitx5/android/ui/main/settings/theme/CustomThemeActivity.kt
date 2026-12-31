/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.theme

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.LinearLayout.LayoutParams
import android.widget.SeekBar.OnSeekBarChangeListener
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeFilesManager
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.data.theme.ThemePreset
import org.fcitx.fcitx5.android.ui.common.withLoadingDialog
import org.fcitx.fcitx5.android.ui.main.CropImageActivity.CropContract
import org.fcitx.fcitx5.android.ui.main.CropImageActivity.CropOption
import org.fcitx.fcitx5.android.ui.main.CropImageActivity.CropResult
import org.fcitx.fcitx5.android.utils.DarkenColorFilter
import org.fcitx.fcitx5.android.utils.DeviceUtil
import org.fcitx.fcitx5.android.utils.item
import org.fcitx.fcitx5.android.utils.parcelable
import org.fcitx.fcitx5.android.utils.toast
import splitties.dimensions.dp
import splitties.resources.color
import splitties.resources.resolveThemeAttribute
import splitties.resources.styledColor
import splitties.resources.styledDrawable
import splitties.views.backgroundColor
import splitties.views.bottomPadding
import splitties.views.dsl.appcompat.switch
import splitties.views.dsl.constraintlayout.above
import splitties.views.dsl.constraintlayout.before
import splitties.views.dsl.constraintlayout.below
import splitties.views.dsl.constraintlayout.bottomOfParent
import splitties.views.dsl.constraintlayout.centerHorizontally
import splitties.views.dsl.constraintlayout.constraintLayout
import splitties.views.dsl.constraintlayout.endOfParent
import splitties.views.dsl.constraintlayout.lParams
import splitties.views.dsl.constraintlayout.matchConstraints
import splitties.views.dsl.constraintlayout.packed
import splitties.views.dsl.constraintlayout.startOfParent
import splitties.views.dsl.constraintlayout.topOfParent
import splitties.views.dsl.constraintlayout.topToTopOf
import splitties.views.dsl.core.add
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.seekBar
import splitties.views.dsl.core.textView
import splitties.views.dsl.core.verticalLayout
import splitties.views.dsl.core.view
import splitties.views.dsl.core.wrapContent
import splitties.views.dsl.core.wrapInScrollView
import splitties.views.gravityVerticalCenter
import splitties.views.horizontalPadding
import splitties.views.textAppearance
import splitties.views.topPadding
import java.io.File

import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold

class CustomThemeActivity : AppCompatActivity() {
    sealed interface BackgroundResult : Parcelable {
        @Parcelize
        data class Updated(
            val oldName: String,
            val theme: Theme.Custom
        ) : BackgroundResult

        @Parcelize
        data class Created(val theme: Theme.Custom) : BackgroundResult

        @Parcelize
        data class Deleted(val name: String) : BackgroundResult
    }

    class Contract : ActivityResultContract<Theme.Custom?, BackgroundResult?>() {
        override fun createIntent(context: Context, input: Theme.Custom?): Intent =
            Intent(context, CustomThemeActivity::class.java).apply {
                putExtra(ORIGIN_THEME, input)
            }

        override fun parseResult(resultCode: Int, intent: Intent?): BackgroundResult? =
            intent?.parcelable(RESULT)
    }

    private lateinit var previewUi: KeyboardPreviewUi
    private var previewScale = 1f
    private val colorValues = androidx.compose.runtime.mutableStateMapOf<String, Int>()
    private val colorEditItems = listOf(
        ThemeColorEditItem("Background", { t: Theme.Custom -> t.backgroundColor }, { t: Theme.Custom, c: Int -> t.copy(backgroundColor = c) }),
        ThemeColorEditItem("Bar", { t: Theme.Custom -> t.barColor }, { t: Theme.Custom, c: Int -> t.copy(barColor = c) }),
        ThemeColorEditItem("Keyboard", { t: Theme.Custom -> t.keyboardColor }, { t: Theme.Custom, c: Int -> t.copy(keyboardColor = c) }),
        ThemeColorEditItem("Key Background", { t: Theme.Custom -> t.keyBackgroundColor }, { t: Theme.Custom, c: Int -> t.copy(keyBackgroundColor = c) }),
        ThemeColorEditItem("Key Text", { t: Theme.Custom -> t.keyTextColor }, { t: Theme.Custom, c: Int -> t.copy(keyTextColor = c) }),
        ThemeColorEditItem("Alt Key Background", { t: Theme.Custom -> t.altKeyBackgroundColor }, { t: Theme.Custom, c: Int -> t.copy(altKeyBackgroundColor = c) }),
        ThemeColorEditItem("Alt Key Text", { t: Theme.Custom -> t.altKeyTextColor }, { t: Theme.Custom, c: Int -> t.copy(altKeyTextColor = c) }),
        ThemeColorEditItem("Accent Key Background", { t: Theme.Custom -> t.accentKeyBackgroundColor }, { t: Theme.Custom, c: Int -> t.copy(accentKeyBackgroundColor = c) }),
        ThemeColorEditItem("Accent Key Text", { t: Theme.Custom -> t.accentKeyTextColor }, { t: Theme.Custom, c: Int -> t.copy(accentKeyTextColor = c) }),
        ThemeColorEditItem("Candidate Text", { t: Theme.Custom -> t.candidateTextColor }, { t: Theme.Custom, c: Int -> t.copy(candidateTextColor = c) }),
        ThemeColorEditItem("Candidate Label", { t: Theme.Custom -> t.candidateLabelColor }, { t: Theme.Custom, c: Int -> t.copy(candidateLabelColor = c) }),
        ThemeColorEditItem("Candidate Comment", { t: Theme.Custom -> t.candidateCommentColor }, { t: Theme.Custom, c: Int -> t.copy(candidateCommentColor = c) }),
        ThemeColorEditItem("Key Press Highlight", { t: Theme.Custom -> t.keyPressHighlightColor }, { t: Theme.Custom, c: Int -> t.copy(keyPressHighlightColor = c) }),
        ThemeColorEditItem("Key Shadow", { t: Theme.Custom -> t.keyShadowColor }, { t: Theme.Custom, c: Int -> t.copy(keyShadowColor = c) }),
        ThemeColorEditItem("Water Ripple", { t: Theme.Custom -> t.waterRippleColor ?: computeWaterRippleColor(t) }, { t: Theme.Custom, c: Int -> t.copy(waterRippleColor = c) }),
        ThemeColorEditItem("Popup Background", { t: Theme.Custom -> t.popupBackgroundColor }, { t: Theme.Custom, c: Int -> t.copy(popupBackgroundColor = c) }),
        ThemeColorEditItem("Popup Text", { t: Theme.Custom -> t.popupTextColor }, { t: Theme.Custom, c: Int -> t.copy(popupTextColor = c) }),
        ThemeColorEditItem("Space Bar", { t: Theme.Custom -> t.spaceBarColor }, { t: Theme.Custom, c: Int -> t.copy(spaceBarColor = c) }),
        ThemeColorEditItem("Divider", { t: Theme.Custom -> t.dividerColor }, { t: Theme.Custom, c: Int -> t.copy(dividerColor = c) }),
        ThemeColorEditItem("Clipboard Entry", { t: Theme.Custom -> t.clipboardEntryColor }, { t: Theme.Custom, c: Int -> t.copy(clipboardEntryColor = c) }),
        ThemeColorEditItem("Generic Active Background", { t: Theme.Custom -> t.genericActiveBackgroundColor }, { t: Theme.Custom, c: Int -> t.copy(genericActiveBackgroundColor = c) }),
        ThemeColorEditItem("Generic Active Foreground", { t: Theme.Custom -> t.genericActiveForegroundColor }, { t: Theme.Custom, c: Int -> t.copy(genericActiveForegroundColor = c) })
    )
    private val colorEditorLauncher =
        registerForActivityResult(ThemeColorEditorActivity.Contract()) { result ->
            result ?: return@registerForActivityResult
            val item = colorEditItems.firstOrNull { it.name == result.fieldName } ?: return@registerForActivityResult
            if (result.color == null) {
                if (item.name == "Water Ripple") {
                    theme = theme.copy(waterRippleColor = null)
                    colorValues[item.name] = computeWaterRippleColor(theme)
                    applyThemePreview(theme)
                    refreshSaveButtonState()
                }
                return@registerForActivityResult
            }
            val originalTheme = theme
            val originalColor = item.getter(originalTheme)
            if (result.color == originalColor) return@registerForActivityResult
            theme = item.setter(originalTheme, result.color)
            colorValues[item.name] = result.color
            applyThemePreview(theme)
            refreshSaveButtonState()
        }

    private fun computeWaterRippleColor(theme: Theme.Custom): Int {
        val shadow = theme.keyShadowColor
        val background = ColorUtils.setAlphaComponent(theme.keyboardColor, 255)
        val contrast = ColorUtils.calculateContrast(shadow, background)
        return if (contrast < 1.35) {
            ColorUtils.blendARGB(shadow, theme.accentKeyBackgroundColor, 0.72f)
        } else {
            ColorUtils.blendARGB(shadow, theme.accentKeyBackgroundColor, 0.28f)
        }
    }

    private fun createTextView(@StringRes string: Int? = null, ripple: Boolean = false) = textView {
        if (string != null) {
            setText(string)
        }
        gravity = gravityVerticalCenter
        textAppearance = resolveThemeAttribute(android.R.attr.textAppearanceListItem)
        horizontalPadding = dp(16)
        if (ripple) {
            background = styledDrawable(android.R.attr.selectableItemBackground)
        }
    }

    private fun promptRenameTheme() {
        val input = EditText(this).apply {
            setText(theme.name)
            setSelection(text.length)
            setSingleLine(true)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.theme_name)
            .setView(input)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newName = input.text?.toString()?.trim().orEmpty()
                if (newName.isEmpty()) {
                    toast(R.string.theme_name_empty)
                    return@setOnClickListener
                }
                if (newName == theme.name) {
                    dialog.dismiss()
                    return@setOnClickListener
                }
                val nameClashes = ThemeManager.getAllThemes().any { it.name == newName }
                if (nameClashes) {
                    toast(R.string.exception_theme_name_clash)
                    return@setOnClickListener
                }
                theme = theme.copy(name = newName)
                titleState = toThemeLabel(newName)
                applyThemePreview(theme)
                refreshSaveButtonState()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun toThemeLabel(name: String): String {
        return if (name.length == 36 && name.count { it == '-' } == 4) {
            name.take(8)
        } else {
            name
        }
    }

    private fun formatArgbHex(color: Int): String = String.format(
        "#%02X%02X%02X%02X",
        Color.alpha(color),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )

    private fun parseArgbHex(input: String): Int? {
        val normalized = input.trim().removePrefix("#")
        val hex = when (normalized.length) {
            6 -> "FF$normalized"
            8 -> normalized
            else -> return null
        }
        return try {
            java.lang.Long.parseLong(hex, 16).toInt()
        } catch (_: Exception) {
            null
        }
    }

    private fun GradientDrawable.previewColorOrNull(): Int? = color?.defaultColor

    private fun currentBackgroundDrawable(themeForBackground: Theme.Custom): BitmapDrawable? {
        return if (themeForBackground.backgroundImage != null)
            runCatching { backgroundStates.filteredDrawable }.getOrNull()
        else null
    }

    private lateinit var candidateTextPreview: TextView
    private lateinit var candidateLabelPreview: TextView
    private lateinit var candidateCommentPreview: TextView
    private lateinit var popupPreview: TextView
    private lateinit var dividerPreview: View
    private lateinit var clipboardPreview: TextView
    private lateinit var genericActivePreview: TextView

    private fun updateSupplementColorPreview(themeForPreview: Theme.Custom) {
        candidateTextPreview.setTextColor(themeForPreview.candidateTextColor)
        candidateLabelPreview.setTextColor(themeForPreview.candidateLabelColor)
        candidateCommentPreview.setTextColor(themeForPreview.candidateCommentColor)
        popupPreview.setTextColor(themeForPreview.popupTextColor)
        popupPreview.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(4f)
            setColor(themeForPreview.popupBackgroundColor)
        }
        dividerPreview.setBackgroundColor(themeForPreview.dividerColor)
        clipboardPreview.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(4f)
            setColor(themeForPreview.clipboardEntryColor)
        }
        genericActivePreview.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(4f)
            setColor(themeForPreview.genericActiveBackgroundColor)
        }
        genericActivePreview.setTextColor(themeForPreview.genericActiveForegroundColor)
    }

    private fun applyThemePreview(themeForPreview: Theme.Custom, background: BitmapDrawable? = currentBackgroundDrawable(themeForPreview)) {
        previewUi.setTheme(themeForPreview, background)
        updateSupplementColorPreview(themeForPreview)
    }

    private fun updatePreviewScale() {
        if (!::previewUi.isInitialized) return
        val contentHeight = contentHeightPx
        val currentHeight = previewUi.intrinsicHeight
        if (contentHeight <= 0 || currentHeight <= 0 || previewScale <= 0f) return
        val baseHeight = (currentHeight / previewScale).toInt().coerceAtLeast(1)
        val maxPreviewHeight = (contentHeight * 0.36f).toInt().coerceAtLeast(dp(140))
        val newScale = (maxPreviewHeight.toFloat() / baseHeight).coerceIn(0.35f, 1f)
        if (kotlin.math.abs(newScale - previewScale) < 0.01f) return
        previewScale = newScale
        previewUi.setSizeScale(previewScale)
    }

    private fun findInlineEditorIndex(parent: ViewGroup): Int {
        for (i in 0 until parent.childCount) {
            if (parent.getChildAt(i).tag == INLINE_COLOR_EDITOR_TAG) return i
        }
        return -1
    }

    private fun createCheckerboardDrawable(tileSize: Int): BitmapDrawable {
        val size = tileSize * 2
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint()
        paint.color = 0xFFCCCCCC.toInt()
        canvas.drawRect(0f, 0f, tileSize.toFloat(), tileSize.toFloat(), paint)
        canvas.drawRect(tileSize.toFloat(), tileSize.toFloat(), size.toFloat(), size.toFloat(), paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawRect(tileSize.toFloat(), 0f, size.toFloat(), tileSize.toFloat(), paint)
        canvas.drawRect(0f, tileSize.toFloat(), tileSize.toFloat(), size.toFloat(), paint)
        return BitmapDrawable(resources, bitmap).apply {
            setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
        }
    }

    private fun createInlineColorEditor(
        initialColor: Int,
        allowClear: Boolean = false,
        onPreview: (Int) -> Unit,
        onConfirm: (Int) -> Unit,
        onClear: (() -> Unit)? = null,
        onCancel: () -> Unit
    ): View {
        var editingColor = initialColor
        var currentHue = 0f
        var currentSaturation = 1f
        var currentValue = 1f
        
        // Initialize HSV values
        val hsv = FloatArray(3)
        Color.colorToHSV(initialColor, hsv)
        currentHue = hsv[0]
        currentSaturation = hsv[1]
        currentValue = hsv[2]
        
        // Local function to update color from HSV
        fun updateColor() {
            val color = Color.HSVToColor(Color.alpha(editingColor), floatArrayOf(currentHue, currentSaturation, currentValue))
            editingColor = color
        }
        
        // Forward references for cross-component access
        var svPickerRef: SaturationValuePickerView? = null
        var argbInputRef: EditText? = null
        var alphaPreviewRef: AlphaPreviewSlider? = null
        var hueSliderRef: HueSliderView? = null
        var internalTextUpdate = false

        fun syncColorWidgets(syncInputText: Boolean) {
            alphaPreviewRef?.setColor(editingColor)
            alphaPreviewRef?.setAlpha(Color.alpha(editingColor))
            if (syncInputText) {
                val text = formatArgbHex(editingColor)
                if (argbInputRef?.text?.toString() != text) {
                    internalTextUpdate = true
                    argbInputRef?.setText(text)
                    argbInputRef?.setSelection(text.length)
                    internalTextUpdate = false
                }
            }
        }
        
        lateinit var editorView: LinearLayout
        val removeEditorView = { (editorView.parent as? ViewGroup)?.removeView(editorView) }

        // Create the main editor view
        editorView = LinearLayout(this).apply {
            tag = INLINE_COLOR_EDITOR_TAG
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            backgroundColor = styledColor(android.R.attr.colorBackground)

            // ========== 1. Saturation/Value Picker + Hue Slider ==========
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER

                // Saturation/Value picker (square)
                val svPicker = SaturationValuePickerView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(180), dp(180))
                    setSaturation(currentSaturation)
                    setValue(currentValue)
                    setHue(currentHue)
                    onColorChanged = { s, v ->
                        currentSaturation = s
                        currentValue = v
                        updateColor()
                        syncColorWidgets(syncInputText = true)
                        onPreview(editingColor)
                    }
                }
                svPickerRef = svPicker
                addView(svPicker)

                val hueSlider = HueSliderView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(28), dp(180)).apply {
                        marginStart = dp(12)
                    }
                    setHue(currentHue)
                    onHueChanged = { hue ->
                        currentHue = hue
                        svPickerRef.setHue(currentHue)
                        updateColor()
                        syncColorWidgets(syncInputText = true)
                        onPreview(editingColor)
                    }
                }
                hueSliderRef = hueSlider
                addView(hueSlider)

                val alphaPreview = AlphaPreviewSlider(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(28), dp(180)).apply {
                        marginStart = dp(12)
                    }
                    orientation = AlphaPreviewSlider.Orientation.Vertical
                    setAlpha(Color.alpha(editingColor))
                    setColor(editingColor)
                    onAlphaChanged = { alpha ->
                        editingColor = Color.argb(
                            alpha,
                            Color.red(editingColor),
                            Color.green(editingColor),
                            Color.blue(editingColor)
                        )
                        syncColorWidgets(syncInputText = true)
                        onPreview(editingColor)
                    }
                }
                alphaPreviewRef = alphaPreview
                addView(alphaPreview)
            })

            // ========== 2. ARGB Input (single) ==========
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))

                addView(TextView(context).apply {
                    text = "ARGB:"
                    textSize = 14f
                    layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
                    setTextColor(styledColor(android.R.attr.textColorPrimary))
                })
                
                val argbInput = EditText(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                    isSingleLine = true
                    setText(formatArgbHex(editingColor))
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    inputType = android.text.InputType.TYPE_CLASS_TEXT
                    setTextColor(styledColor(android.R.attr.textColorPrimary))
                    setHintTextColor(styledColor(android.R.attr.textColorHint))
                    backgroundTintList = ColorStateList.valueOf(styledColor(android.R.attr.colorControlActivated))
                    addTextChangedListener(object : android.text.TextWatcher {
                        override fun afterTextChanged(s: android.text.Editable?) {
                            if (internalTextUpdate) return
                            parseArgbHex(s.toString())?.let { color ->
                                editingColor = color
                                val hsv = FloatArray(3)
                                Color.colorToHSV(editingColor, hsv)
                                currentHue = hsv[0]
                                currentSaturation = hsv[1]
                                currentValue = hsv[2]
                                svPickerRef?.setHue(currentHue)
                                hueSliderRef?.setHue(currentHue)
                                svPickerRef?.setSaturation(currentSaturation)
                                svPickerRef?.setValue(currentValue)
                                syncColorWidgets(syncInputText = false)
                                onPreview(editingColor)
                            }
                        }
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    })
                }
                argbInputRef = argbInput
                addView(argbInput)
            })

            // ========== 3. OK/Cancel Buttons ==========
            val buttonRow = LinearLayout(this@CustomThemeActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8), 0, 0)
                gravity = Gravity.CENTER

                addView(Button(this@CustomThemeActivity).apply {
                    text = getString(R.string.custom_theme_confirm)
                    layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        onConfirm(editingColor)
                        removeEditorView()
                    }
                })

                addView(View(this@CustomThemeActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(16), 1)
                })

                if (allowClear) {
                    addView(Button(this@CustomThemeActivity).apply {
                        text = getString(R.string.clear)
                        layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                        setOnClickListener {
                            onClear?.invoke()
                            removeEditorView()
                        }
                    })

                    addView(View(this@CustomThemeActivity).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(16), 1)
                    })
                }

                addView(Button(this@CustomThemeActivity).apply {
                    text = getString(R.string.custom_theme_cancel)
                    layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        onCancel()
                        removeEditorView()
                    }
                })
            }
            addView(buttonRow)
        }
        
        return editorView
    }

    private val supplementPreview by lazy {
        verticalLayout {
            val padH = dp(30)
            val padV = dp(4)
            setPadding(padH, padV, padH, padV)

            val oneLineRow = android.widget.LinearLayout(this@CustomThemeActivity).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL

                fun addGap(widthDp: Int = 10) {
                    addView(
                        View(this@CustomThemeActivity),
                        android.widget.LinearLayout.LayoutParams(dp(widthDp), 1)
                    )
                }

                candidateTextPreview = TextView(this@CustomThemeActivity).apply { text = getString(R.string.custom_theme_preview_candidate) }
                candidateLabelPreview = TextView(this@CustomThemeActivity).apply { text = getString(R.string.custom_theme_preview_label) }
                candidateCommentPreview = TextView(this@CustomThemeActivity).apply { text = getString(R.string.custom_theme_preview_comment) }
                popupPreview = TextView(this@CustomThemeActivity).apply {
                    text = getString(R.string.custom_theme_preview_popup)
                    val hp = dp(10)
                    val vp = dp(3)
                    setPadding(hp, vp, hp, vp)
                }
                dividerPreview = View(this@CustomThemeActivity)
                clipboardPreview = TextView(this@CustomThemeActivity).apply {
                    text = getString(R.string.custom_theme_preview_clipboard)
                    val hp = dp(8)
                    val vp = dp(3)
                    setPadding(hp, vp, hp, vp)
                }
                genericActivePreview = TextView(this@CustomThemeActivity).apply {
                    text = getString(R.string.custom_theme_preview_active)
                    val hp = dp(8)
                    val vp = dp(3)
                    setPadding(hp, vp, hp, vp)
                }

                addView(candidateTextPreview)
                addGap()
                addView(candidateLabelPreview)
                addGap()
                addView(candidateCommentPreview)
                addGap()
                addView(popupPreview)
                addGap(8)
                addView(dividerPreview, android.widget.LinearLayout.LayoutParams(dp(1), dp(18)))
                addGap(8)
                addView(clipboardPreview)
                addGap()
                addView(genericActivePreview)
            }

            val scroll = android.widget.HorizontalScrollView(this@CustomThemeActivity).apply {
                isHorizontalScrollBarEnabled = false
                addView(
                    oneLineRow,
                    android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
            addView(scroll, android.widget.LinearLayout.LayoutParams(matchParent, wrapContent))
        }
    }

    // ---------------- Compose controls ----------------
    private var hasBackground by androidx.compose.runtime.mutableStateOf(false)
    private var cropVisible by androidx.compose.runtime.mutableStateOf(false)
    private var brightness by androidx.compose.runtime.mutableIntStateOf(70)
    private var blur by androidx.compose.runtime.mutableIntStateOf(0)
    private var darkKeys by androidx.compose.runtime.mutableStateOf(false)
    private var expandedColor by androidx.compose.runtime.mutableStateOf<String?>(null)
    private var inlinePreviewDirty = false
    private var contentHeightPx = 0

    private val previewWrapper by lazy {
        FrameLayout(this).also {
            it.addView(previewUi.root, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = android.view.Gravity.CENTER })
        }
    }

    private fun onChooseImage() {
        if (theme.backgroundImage == null) {
            backgroundStates.launchCrop(
                previewUi.intrinsicWidth.coerceAtLeast(1),
                previewUi.intrinsicHeight.coerceAtLeast(1),
                pickNewSource = true
            )
        } else {
            AlertDialog.Builder(this)
                .setTitle(R.string.change_background_image)
                .setItems(
                    arrayOf(
                        getString(R.string.change_background_image),
                        getString(R.string.clear_background_image)
                    )
                ) { _, which ->
                    when (which) {
                        0 -> backgroundStates.launchCrop(
                            previewUi.intrinsicWidth.coerceAtLeast(1),
                            previewUi.intrinsicHeight.coerceAtLeast(1),
                            pickNewSource = true
                        )
                        1 -> clearBackgroundImage()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun onRecrop() {
        if (theme.backgroundImage == null) return
        backgroundStates.launchCrop(
            previewUi.intrinsicWidth.coerceAtLeast(1),
            previewUi.intrinsicHeight.coerceAtLeast(1),
            pickNewSource = false
        )
    }

    private fun closeColorEditor() {
        if (inlinePreviewDirty) {
            applyThemePreview(theme)
            inlinePreviewDirty = false
        }
        expandedColor = null
    }

    private fun onColorRowClick(item: ThemeColorEditItem) {
        val displayedColor = colorValues[item.name] ?: item.getter(theme)
        if (DeviceUtil.isHMOS) {
            colorEditorLauncher.launch(
                ThemeColorEditorActivity.EditorInput(
                    fieldName = item.name,
                    titleRes = R.string.edit_color,
                    initialColor = displayedColor,
                    allowClear = item.name == "Water Ripple"
                )
            )
            return
        }
        if (expandedColor == item.name) {
            closeColorEditor()
            return
        }
        closeColorEditor()
        expandedColor = item.name
    }

    private fun buildInlineEditor(item: ThemeColorEditItem): View {
        val originalTheme = theme
        val originalColor = colorValues[item.name] ?: item.getter(theme)
        return createInlineColorEditor(
            initialColor = originalColor,
            allowClear = item.name == "Water Ripple",
            onPreview = { c ->
                val changed = c != originalColor
                if (changed) {
                    inlinePreviewDirty = true
                    val tmpTheme = item.setter(originalTheme, c)
                    applyThemePreview(tmpTheme, currentBackgroundDrawable(originalTheme))
                } else if (inlinePreviewDirty) {
                    inlinePreviewDirty = false
                    applyThemePreview(theme)
                }
            },
            onConfirm = { c ->
                if (c != originalColor) {
                    theme = item.setter(originalTheme, c)
                    colorValues[item.name] = c
                    applyThemePreview(theme)
                    refreshSaveButtonState()
                }
                inlinePreviewDirty = false
                expandedColor = null
            },
            onClear = {
                theme = theme.copy(waterRippleColor = null)
                colorValues[item.name] = computeWaterRippleColor(theme)
                applyThemePreview(theme)
                refreshSaveButtonState()
                inlinePreviewDirty = false
                expandedColor = null
            },
            onCancel = {
                if (inlinePreviewDirty) {
                    applyThemePreview(theme)
                    inlinePreviewDirty = false
                }
                expandedColor = null
            }
        )
    }

    @androidx.compose.runtime.Composable
    private fun ThemeScreenContent(padding: androidx.compose.foundation.layout.PaddingValues) {
        androidx.compose.foundation.layout.Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .onSizeChanged { size ->
                    contentHeightPx = size.height
                    updatePreviewScale()
                }
        ) {
            AndroidView(
                factory = { previewWrapper },
                modifier = Modifier.fillMaxWidth()
            )
            AndroidView(
                factory = { supplementPreview },
                modifier = Modifier.fillMaxWidth()
            )
            androidx.compose.foundation.layout.Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(top = 8.dp, bottom = 24.dp)
            ) {
                ThemeControls()
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun ClickRow(text: String, onClick: () -> Unit, trailing: @androidx.compose.runtime.Composable () -> Unit = {}) {
        androidx.compose.foundation.layout.Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onClick),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            androidx.compose.material3.Text(text, modifier = Modifier.weight(1f))
            trailing()
        }
    }

    @androidx.compose.runtime.Composable
    private fun ThemeControls() {
        val stringRes = androidx.compose.ui.res.stringResource(
            if (hasBackground) R.string.change_background_image else R.string.add_background_image
        )
        ClickRow(stringRes, onClick = { onChooseImage() })
        if (hasBackground) {
            if (cropVisible) {
                ClickRow(
                    androidx.compose.ui.res.stringResource(R.string.recrop_image),
                    onClick = { onRecrop() }
                )
            }
            ClickRow(
                androidx.compose.ui.res.stringResource(R.string.dark_keys),
                onClick = {
                    darkKeys = !darkKeys
                    whenHasBackground { background -> setKeyVariant(background, darkKeys = darkKeys) }
                },
                trailing = {
                    androidx.compose.material3.Switch(
                        checked = darkKeys,
                        onCheckedChange = {
                            darkKeys = it
                            whenHasBackground { background -> setKeyVariant(background, darkKeys = it) }
                        }
                    )
                }
            )
            ClickRow(
                androidx.compose.ui.res.stringResource(R.string.brightness),
                onClick = {},
                trailing = { androidx.compose.material3.Text("$brightness%") }
            )
            androidx.compose.material3.Slider(
                value = brightness.toFloat(),
                onValueChange = {
                    val v = it.toInt()
                    if (v != brightness) {
                        brightness = v
                        if (theme.backgroundImage != null) {
                            backgroundStates.updateState()
                            refreshSaveButtonState()
                        }
                    }
                },
                valueRange = 0f..100f
            )
            ClickRow(
                androidx.compose.ui.res.stringResource(R.string.background_blur_radius),
                onClick = {},
                trailing = {
                    androidx.compose.material3.Text(
                        if (blur == 0) androidx.compose.ui.res.stringResource(R.string.no_blur) else "$blur"
                    )
                }
            )
            androidx.compose.material3.Slider(
                value = blur.toFloat(),
                onValueChange = {
                    val v = it.toInt()
                    if (v != blur) {
                        blur = v
                        if (theme.backgroundImage != null) {
                            backgroundStates.updateState()
                            refreshSaveButtonState()
                        }
                    }
                },
                valueRange = 0f..25f
            )
        }
        for (item in colorEditItems) {
            androidx.compose.runtime.key(item.name) {
                val color = colorValues[item.name] ?: item.getter(theme)
                ClickRow(
                    item.name,
                    onClick = { onColorRowClick(item) },
                    trailing = {
                        androidx.compose.foundation.layout.Box(
                            Modifier
                                .size(28.dp)
                                .background(androidx.compose.ui.graphics.Color(color), androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                        )
                    }
                )
                if (expandedColor == item.name) {
                    AndroidView(
                        factory = { buildInlineEditor(item) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    private var newCreated = true

    private lateinit var theme: Theme.Custom
    private lateinit var initialThemeSnapshot: Theme.Custom
    private var originalThemeName: String? = null
    private var backgroundControlsBound = false
    private var saveEnabled by androidx.compose.runtime.mutableStateOf(false)
    private var titleState by androidx.compose.runtime.mutableStateOf("")

    private fun effectiveThemeForDirtyCheck(): Theme.Custom {
        val bg = theme.backgroundImage ?: return theme
        return theme.copy(
            backgroundImage = bg.copy(
                brightness = brightness,
                blurRadius = blur.toFloat(),
                cropRect = backgroundStates.cropRect,
                cropRotation = backgroundStates.cropRotation
            )
        )
    }

    private fun hasUnsavedChanges(): Boolean {
        if (newCreated) return true
        if (!::initialThemeSnapshot.isInitialized) return false
        if (backgroundStates.srcImageDirty || backgroundStates.pendingSrcUri != null) return true
        return effectiveThemeForDirtyCheck() != initialThemeSnapshot
    }

    private fun refreshSaveButtonState() {
        val enabled = hasUnsavedChanges()
        saveEnabled = enabled
    }

    private class BackgroundStates {
        lateinit var launcher: ActivityResultLauncher<CropOption>
        var srcImageExtension: String? = null
        var srcImageDirty: Boolean = false
        var pendingSrcUri: Uri? = null
        var pendingSrcFile: File? = null
        var cropRect: Rect? = null
        var cropRotation: Int = 0
        lateinit var croppedBitmap: Bitmap
        lateinit var filteredDrawable: BitmapDrawable
        lateinit var srcImageFile: File
        lateinit var croppedImageFile: File

        fun hasStorageFiles(): Boolean =
            this::srcImageFile.isInitialized && this::croppedImageFile.isInitialized
    }

    private val backgroundStates by lazy { BackgroundStates() }

    private inline fun whenHasBackground(
        block: BackgroundStates.(Theme.Custom.CustomBackground) -> Unit,
    ) {
        if (theme.backgroundImage != null)
            block(backgroundStates, theme.backgroundImage!!)
    }

    private fun BackgroundStates.setKeyVariant(
        background: Theme.Custom.CustomBackground,
        darkKeys: Boolean
    ) {
        val template = if (darkKeys) ThemePreset.TransparentLight else ThemePreset.TransparentDark
        theme = template.deriveCustomBackground(
            theme.name,
            background.croppedFilePath,
            background.srcFilePath,
            brightness,
            background.cropRect,
            background.cropRotation
        )
        applyThemePreview(theme, filteredDrawable)
        refreshSaveButtonState()
    }

    /**
     * Resolve background file path, handling both absolute and relative paths.
     */
    private fun resolveBackgroundFile(filePath: String): File {
        val file = File(filePath)
        if (file.exists()) {
            return file
        }
        // Try relative to theme directory
        val appFilesDir = getExternalFilesDir(null)
        if (appFilesDir != null) {
            val themeDir = File(appFilesDir, "theme")
            val relativeFile = File(themeDir, filePath)
            if (relativeFile.exists()) {
                return relativeFile
            }
        }
        return file
    }

    private fun updateBackgroundEditorVisibility() {
        hasBackground = theme.backgroundImage != null
        cropVisible = hasBackground
    }

    private fun ensureBackgroundStorageFiles() {
        if (backgroundStates.hasStorageFiles()) return
        val (cropped, src) = ThemeFilesManager.newBackgroundImagesForTheme(theme.name)
        backgroundStates.croppedImageFile = cropped
        backgroundStates.srcImageFile = src
    }

    private fun bindBackgroundControls() {
        if (backgroundControlsBound) return
        backgroundControlsBound = true
        backgroundStates.launcher = registerForActivityResult(CropContract()) { result ->
            when (result) {
                CropResult.Fail -> {
                    if (newCreated) cancel()
                }
                is CropResult.Success -> {
                    ensureBackgroundStorageFiles()
                    val sourceUri = result.srcUri
                    val contentType = contentResolver.getType(sourceUri)
                    val sourceExtension = MimeTypeMap.getSingleton()
                        .getExtensionFromMimeType(contentType)
                        ?: MimeTypeMap.getFileExtensionFromUrl(sourceUri.toString())
                            .takeIf { it.isNotBlank() }
                    backgroundStates.srcImageExtension = sourceExtension
                    backgroundStates.srcImageDirty = true
                    backgroundStates.pendingSrcUri = sourceUri
                    backgroundStates.pendingSrcFile = result.srcFile
                    backgroundStates.cropRect = result.rect
                    backgroundStates.cropRotation = result.rotation
                    backgroundStates.croppedBitmap = result.bitmap
                    backgroundStates.filteredDrawable = BitmapDrawable(resources, backgroundStates.croppedBitmap)

                    if (theme.backgroundImage == null) {
                        theme = theme.copy(
                            backgroundImage = Theme.Custom.CustomBackground(
                                croppedFilePath = backgroundStates.croppedImageFile.absolutePath,
                                srcFilePath = backgroundStates.srcImageFile.absolutePath,
                                brightness = 70,
                                cropRect = backgroundStates.cropRect,
                                cropRotation = backgroundStates.cropRotation,
                                blurRadius = 10f
                            )
                        )
                        brightness = 70
                        blur = 10
                        darkKeys = !theme.isDark
                    }
                    updateBackgroundEditorVisibility()
                    backgroundStates.updateState()
                    refreshSaveButtonState()
                }
            }
        }
    }

    private fun clearBackgroundImage() {
        if (theme.backgroundImage == null) return
        theme = theme.copy(backgroundImage = null)
        backgroundStates.srcImageExtension = null
        backgroundStates.srcImageDirty = false
        backgroundStates.pendingSrcUri = null
        backgroundStates.pendingSrcFile?.delete()
        backgroundStates.pendingSrcFile = null
        applyThemePreview(theme)
        updateBackgroundEditorVisibility()
        refreshSaveButtonState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // recover from bundle
        val originTheme = intent?.parcelable<Theme.Custom>(ORIGIN_THEME)?.also { t ->
            theme = t
            originalThemeName = t.name
            whenHasBackground {
                // Resolve relative path to absolute path
                val croppedFile = resolveBackgroundFile(it.croppedFilePath)
                croppedImageFile = croppedFile
                srcImageFile = resolveBackgroundFile(it.srcFilePath)
                cropRect = it.cropRect
                cropRotation = it.cropRotation
                croppedBitmap = BitmapFactory.decodeFile(croppedFile.absolutePath)
                filteredDrawable = BitmapDrawable(resources, croppedBitmap)
            }
            newCreated = false
        }
        // create new
        if (originTheme == null) {
            val (n, c, s) = ThemeFilesManager.newCustomBackgroundImages()
            backgroundStates.apply {
                croppedImageFile = c
                srcImageFile = s
            }
            // Use dark keys by default
            theme = ThemePreset.TransparentDark.deriveCustomBackground(n, c.path, s.path)
        }
        previewUi = KeyboardPreviewUi(this, theme)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        supplementPreview.hashCode() // build the preview views eagerly (lateinit preview TextViews)
        colorEditItems.forEach { colorValues[it.name] = it.getter(theme) }
        titleState = toThemeLabel(theme.name)
        setContent {
            SettingsScaffold(
                title = titleState,
                onBack = { cancel() },
                actions = {
                    if (!newCreated) {
                        IconButton(onClick = { promptDelete() }) {
                            Icon(painterResource(R.drawable.ic_baseline_delete_24), null, tint = androidx.compose.ui.graphics.Color(color(R.color.red_400)))
                        }
                    }
                    IconButton(onClick = { promptRenameTheme() }) {
                        Icon(painterResource(R.drawable.ic_baseline_edit_24), null)
                    }
                    IconButton(onClick = { done() }, enabled = saveEnabled) {
                        Icon(painterResource(R.drawable.ic_baseline_check_24), null)
                    }
                }
            ) { padding ->
                ThemeScreenContent(padding)
            }
        }
        bindBackgroundControls()
        applyThemePreview(theme)
        whenHasBackground { background ->
            brightness = background.brightness
            blur = background.blurRadius.toInt()
            darkKeys = !theme.isDark
        }
        updateBackgroundEditorVisibility()

        if (newCreated) {
            cropVisible = false
            previewUi.onSizeMeasured = { w, h ->
                backgroundStates.launchCrop(w, h, pickNewSource = true)
            }
        } else {
            whenHasBackground {
                updateState()
            }
        }

        onBackPressedDispatcher.addCallback {
            cancel()
        }

        initialThemeSnapshot = effectiveThemeForDirtyCheck()
        refreshSaveButtonState()
    }

    private fun BackgroundStates.launchCrop(w: Int, h: Int, pickNewSource: Boolean) {
        val editSourceUri = pendingSrcUri
            ?: if (hasStorageFiles() && srcImageFile.exists()) Uri.fromFile(srcImageFile) else null
        if (pickNewSource || editSourceUri == null) {
            launcher.launch(CropOption.New(w, h))
        } else {
            launcher.launch(
                CropOption.Edit(
                    width = w,
                    height = h,
                    sourceUri = editSourceUri,
                    initialRect = cropRect,
                    initialRotation = cropRotation
                )
            )
        }
    }

    @SuppressLint("SetTextI18n")
    private fun BackgroundStates.updateState() {
        val progress = brightness
        filteredDrawable.colorFilter = DarkenColorFilter(100 - progress)
        val blurRadius = blur.toFloat()
        previewUi.setBackgroundWithBlur(filteredDrawable, croppedBitmap, blurRadius, progress)
    }

    private fun cancel() {
        setResult(
            RESULT_CANCELED,
            Intent().apply { putExtra(RESULT, null as BackgroundResult?) }
        )
        finish()
    }

    private fun done() {
        if (!hasUnsavedChanges()) {
            cancel()
            return
        }
        lifecycleScope.withLoadingDialog(this) {
            try {
                var outputTheme = theme
                whenHasBackground {
                    withContext(Dispatchers.IO) {
                        if (srcImageDirty && pendingSrcUri != null) {
                            srcImageExtension?.takeIf { ext -> ext.isNotBlank() }?.let { ext ->
                                val parent = srcImageFile.parentFile
                                val stem = srcImageFile.name.substringBeforeLast('.', srcImageFile.name)
                                srcImageFile = File(parent, "$stem.$ext")
                            }
                            theme = theme.copy(
                                backgroundImage = it.copy(
                                    srcFilePath = srcImageFile.absolutePath
                                )
                            )
                            srcImageFile.parentFile?.mkdirs()
                            srcImageFile.delete()
                            var copied = false
                            runCatching {
                                val input = pendingSrcFile?.takeIf { it.exists() && it.length() > 0L }?.inputStream()
                                    ?: run {
                                        val srcUri = pendingSrcUri!!
                                        contentResolver.openInputStream(srcUri)
                                            ?: if (srcUri.scheme == "file") {
                                                val srcPath = srcUri.path
                                                    ?: throw IllegalStateException(getString(R.string.exception_theme_src_image))
                                                File(srcPath).inputStream()
                                            } else {
                                                throw IllegalStateException(getString(R.string.exception_theme_src_image))
                                            }
                                    }
                                input.use { stream ->
                                    srcImageFile.outputStream().use { output -> stream.copyTo(output) }
                                }
                                copied = true
                            }.getOrNull()

                            if (!copied) {
                                srcImageFile.outputStream().use {
                                    croppedBitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                                }
                            }
                            if (!srcImageFile.exists() || srcImageFile.length() == 0L) {
                                srcImageFile = croppedImageFile
                                theme = theme.copy(
                                    backgroundImage = it.copy(
                                        srcFilePath = croppedImageFile.absolutePath
                                    )
                                )
                            }
                            srcImageDirty = false
                            pendingSrcUri = null
                            pendingSrcFile?.delete()
                            pendingSrcFile = null
                        }

                        croppedImageFile.delete()
                        croppedImageFile.outputStream().use {
                            croppedBitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                    }
                }
                outputTheme = theme
                whenHasBackground {
                    outputTheme = outputTheme.copy(
                        backgroundImage = it.copy(
                            brightness = brightness,
                            blurRadius = blur.toFloat(),
                            cropRect = cropRect,
                            cropRotation = cropRotation
                        )
                    )
                }
                outputTheme = withContext(Dispatchers.IO) {
                    ThemeFilesManager.alignBackgroundAssetsWithThemeName(outputTheme)
                }
                setResult(
                    RESULT_OK,
                    Intent().apply {
                        putExtra(
                            RESULT,
                            if (newCreated)
                                BackgroundResult.Created(outputTheme)
                            else
                                BackgroundResult.Updated(
                                    oldName = originalThemeName ?: outputTheme.name,
                                    theme = outputTheme
                                )
                        )
                    })
                finish()
            } catch (e: Exception) {
                timber.log.Timber.e("Exception when saving custom theme: ${e.stackTraceToString()}")
                toast(e)
                return@withLoadingDialog
            }
        }
    }

    private fun delete() {
        setResult(
            RESULT_OK,
            Intent().apply {
                putExtra(RESULT, BackgroundResult.Deleted(theme.name))
            }
        )
        finish()
    }

    private fun promptDelete() {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_theme)
            .setMessage(getString(R.string.delete_theme_msg, theme.name))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                delete()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    companion object {
        private const val INLINE_COLOR_EDITOR_TAG = "inline_color_editor"
        const val RESULT = "result"
        const val ORIGIN_THEME = "origin_theme"
    }
}

data class ThemeColorEditItem(
    val name: String,
    val getter: (Theme.Custom) -> Int,
    val setter: (Theme.Custom, Int) -> Theme.Custom
)
