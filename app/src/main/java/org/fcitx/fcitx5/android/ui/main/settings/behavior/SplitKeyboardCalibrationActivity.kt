/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior

import android.content.res.Configuration
import android.os.Bundle
import android.view.MenuItem
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.view.WindowCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceProvider
import org.fcitx.fcitx5.android.data.prefs.SplitKeyboardStateManager
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.keyboard.TextKeyboard
import org.fcitx.fcitx5.android.ui.main.settings.behavior.preview.PreviewKeyBlurMaskView
import org.fcitx.fcitx5.android.ui.main.settings.preview.PreviewInputMethodEntry
import org.fcitx.fcitx5.android.utils.DeviceInfoCollector
import org.fcitx.fcitx5.android.utils.DeviceType
import splitties.dimensions.dp
import splitties.resources.styledColor
import splitties.views.backgroundColor

/**
 * Split keyboard calibration activity.
 *
 * Features:
 * 1. Real TextKeyboard preview for split effect
 * 2. Real-time threshold and gap adjustment
 * 3. Automatic recommended values
 * 4. Support for foldable devices with multiple DPI
 */
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold

class SplitKeyboardCalibrationActivity : AppCompatActivity() {
    private val previewIme = PreviewInputMethodEntry.create()

    private val previewKeyboardContainer by lazy { FrameLayout(this) }
    private var previewKeyboard: TextKeyboard? = null
    private val previewBlurMask by lazy { PreviewKeyBlurMaskView(this) }

    private var deviceInfoString by androidx.compose.runtime.mutableStateOf("")

    private val splitKeyboardManager by lazy { SplitKeyboardStateManager.getInstance() }
    private val prefs by lazy { AppPrefs.getInstance() }
    private val keyboardPrefs by lazy { prefs.keyboard }

    private var currentThreshold by androidx.compose.runtime.mutableIntStateOf(470)
    private var currentGap by androidx.compose.runtime.mutableIntStateOf(20)
    private var currentKeyboardWidth: Int = 0

    private var deviceInfo: DeviceInfoCollector.DeviceInfo? = null
    private var shouldEnforceLowercaseAfterRotation: Boolean = false
    private var lastOrientation: Int = Configuration.ORIENTATION_UNDEFINED

    private val onKeyboardSizeChangeListener = ManagedPreferenceProvider.OnChangeListener { key ->
        // Refresh preview when keyboard size settings change
        if (key == keyboardPrefs.keyboardHeightPercent.key ||
            key == keyboardPrefs.keyboardHeightPercentLandscape.key ||
            key == keyboardPrefs.keyboardSidePadding.key ||
            key == keyboardPrefs.keyboardSidePaddingLandscape.key ||
            key == keyboardPrefs.splitKeyboardThreshold.key ||
            key == keyboardPrefs.splitKeyboardGapPercent.key) {
            updatePreview()
            updateDeviceInfo()
        }
    }

    companion object {
        private const val DEFAULT_THRESHOLD = 470
        private const val DEFAULT_GAP = 20
        private const val THRESHOLD_MIN = 300
        private const val THRESHOLD_MAX = 700
        private const val GAP_MIN = 5
        private const val GAP_MAX = 60
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        deviceInfo = DeviceInfoCollector.collect(this)
        // Read values via SplitKeyboardStateManager (which reads from SharedPreferences directly)
        currentThreshold = splitKeyboardManager.getSplitKeyboardThreshold()
        currentGap = (splitKeyboardManager.getSplitGapPercent() * 100).toInt()
        lastOrientation = resources.configuration.orientation
        refreshCurrentKeyboardWidth()

        setContent { Screen() }
        previewKeyboardContainer.post { updatePreview() }
        updateDeviceInfo()

        // Listen to keyboard height/size changes to update preview in real-time
        keyboardPrefs.registerOnChangeListener(onKeyboardSizeChangeListener)
    }

    override fun onDestroy() {
        super.onDestroy()
        previewKeyboard?.onDetach()
        previewKeyboard = null
        previewBlurMask.bindKeyboard(null)
        keyboardPrefs.unregisterOnChangeListener(onKeyboardSizeChangeListener)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val orientation = newConfig.orientation
        if (orientation == Configuration.ORIENTATION_PORTRAIT || orientation == Configuration.ORIENTATION_LANDSCAPE) {
            if (orientation != lastOrientation) {
                shouldEnforceLowercaseAfterRotation = true
                lastOrientation = orientation
            }
            // Refresh device info cache for foldable inner/outer screen switch
            splitKeyboardManager.refreshDeviceInfo()
            refreshCurrentKeyboardWidth()
            updatePreview()
            updateDeviceInfo()
        }
    }

    @androidx.compose.runtime.Composable
    private fun Screen() {
        SettingsScaffold(
            title = androidx.compose.ui.res.stringResource(R.string.split_keyboard_calibration_title),
            onBack = { finish() }
        ) { padding ->
            androidx.compose.foundation.layout.Column(
                androidx.compose.ui.Modifier
                    .padding(padding)
                    .padding(16.dp)
                    .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
            ) {
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer,
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth()
                ) {
                    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(16.dp)) {
                        androidx.compose.material3.Text(
                            androidx.compose.ui.res.stringResource(R.string.split_keyboard_device_info),
                            style = androidx.compose.material3.MaterialTheme.typography.titleSmall
                        )
                        androidx.compose.material3.Text(
                            deviceInfoString,
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = androidx.compose.ui.Modifier.padding(top = 4.dp)
                        )
                    }
                }
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { previewKeyboardContainer },
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth()
                )
                SliderRow(
                    androidx.compose.ui.res.stringResource(R.string.split_keyboard_threshold_label),
                    currentThreshold, THRESHOLD_MIN, THRESHOLD_MAX, "dp"
                ) { value ->
                    currentThreshold = value
                    splitKeyboardManager.setSplitKeyboardThreshold(value)
                    previewKeyboard?.refreshStyle()
                    previewBlurMask.refreshMask(hierarchyChanged = true)
                    updateDeviceInfo()
                }
                SliderRow(
                    androidx.compose.ui.res.stringResource(R.string.split_keyboard_gap_label),
                    currentGap, GAP_MIN, GAP_MAX, "%"
                ) { value ->
                    currentGap = value
                    splitKeyboardManager.setSplitGapPercent(value)
                    previewKeyboard?.refreshStyle()
                    previewBlurMask.refreshMask(hierarchyChanged = true)
                    updateDeviceInfo()
                }
                androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    androidx.compose.material3.FilledTonalButton(
                        onClick = { autoCalibrate() },
                        modifier = androidx.compose.ui.Modifier.weight(1f)
                    ) { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.split_keyboard_auto_calibrate)) }
                    androidx.compose.material3.OutlinedButton(
                        onClick = { resetToDefaults() },
                        modifier = androidx.compose.ui.Modifier.weight(1f)
                    ) { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.split_keyboard_reset)) }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun SliderRow(title: String, value: Int, min: Int, max: Int, unit: String, onChange: (Int) -> Unit) {
        androidx.compose.foundation.layout.Column {
            androidx.compose.foundation.layout.Row {
                androidx.compose.material3.Text(title, modifier = androidx.compose.ui.Modifier.weight(1f))
                androidx.compose.material3.Text(
                    "$value $unit",
                    color = androidx.compose.material3.MaterialTheme.colorScheme.primary
                )
            }
            androidx.compose.material3.Slider(
                value = value.toFloat(),
                onValueChange = { onChange(it.toInt()) },
                valueRange = min.toFloat()..max.toFloat()
            )
        }
    }

    private fun updatePreview() {
        previewKeyboardContainer.removeAllViews()
        previewKeyboard?.onDetach()
        previewKeyboard = null
        previewBlurMask.bindKeyboard(null)
        refreshCurrentKeyboardWidth()
        TextKeyboard.cachedLayoutJsonMap = null

        try {
            val theme = ThemeManager.activeTheme
            val keyBorder = ThemeManager.prefs.keyBorder.getValue()
            // Match InputView behavior, including custom background images.
            previewKeyboardContainer.background = theme.backgroundDrawable(keyBorder)
            previewKeyboardContainer.addView(
                previewBlurMask,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            val displayMetrics = resources.displayMetrics
            val screenHeight = displayMetrics.heightPixels

            val heightPercent = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE ->
                    keyboardPrefs.keyboardHeightPercentLandscape.getValue()
                else -> keyboardPrefs.keyboardHeightPercent.getValue()
            }
            val keyboardHeight = screenHeight * heightPercent / 100

            val sidePaddingDp = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE ->
                    keyboardPrefs.keyboardSidePaddingLandscape.getValue()
                else -> keyboardPrefs.keyboardSidePadding.getValue()
            }
            val sidePaddingPx = (sidePaddingDp * displayMetrics.density).toInt()

            previewKeyboard = TextKeyboard(this, theme).apply {
                val layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    keyboardHeight
                )
                layoutParams.setMargins(sidePaddingPx, 0, sidePaddingPx, 0)

                previewKeyboardContainer.addView(this, layoutParams)
                onAttach()
                setTextScale(1.0f)
                setHorizontalGapScale(currentGap / 100f)
                onInputMethodUpdate(previewIme)
                updateSplitState()
                previewBlurMask.applyTheme(theme, keyBorder)
                previewBlurMask.bindKeyboard(this)
                post { previewBlurMask.refreshMask(hierarchyChanged = true) }

                if (shouldEnforceLowercaseAfterRotation) {
                    enforcePreviewLowercase()
                    shouldEnforceLowercaseAfterRotation = false
                }
            }

            // Update container height to match keyboard height, avoiding wasted vertical space
            previewKeyboardContainer.updateLayoutParams {
                height = keyboardHeight
            }
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.split_keyboard_preview_load_failed, e.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateSplitState() {
        previewKeyboard?.let { keyboard ->
            val displayMetrics = resources.displayMetrics
            val screenWidthPx = displayMetrics.widthPixels
            val shouldSplitByCalibration = currentKeyboardWidth >= currentThreshold
            val targetWidthDp = if (shouldSplitByCalibration) {
                maxOf(currentKeyboardWidth, currentThreshold + 10)
            } else {
                minOf(currentKeyboardWidth, currentThreshold - 10)
            }.coerceAtLeast(1)

            val simulatedKeyboardWidthPx = (targetWidthDp * displayMetrics.density).toInt()
            val simulatedSidePaddingPx = (screenWidthPx - simulatedKeyboardWidthPx) / 2

            // Update container padding instead of keyboard margins to avoid triggering onSizeChanged
            // This simulates split effect without affecting keyboard's internal state
            previewKeyboardContainer.setPadding(simulatedSidePaddingPx, 0, simulatedSidePaddingPx, 0)
            previewBlurMask.refreshMask()
        }
    }

    private fun enforcePreviewLowercase() {
        previewKeyboard?.let { keyboard ->
            keyboard.post {
                if (previewKeyboard === keyboard) {
                    keyboard.onAttach()
                    keyboard.onInputMethodUpdate(previewIme)
                }
            }
        }
    }

    private fun refreshCurrentKeyboardWidth() {
        val keyboardPrefs = prefs.keyboard
        currentKeyboardWidth = DeviceInfoCollector.calculateKeyboardWidthDp(
            this,
            keyboardPrefs.keyboardSidePadding.getValue(),
            keyboardPrefs.keyboardSidePaddingLandscape.getValue()
        )
    }

    private fun updateDeviceInfo() {
        val info = deviceInfo ?: return
        refreshCurrentKeyboardWidth()
        val orientation = when (resources.configuration.orientation) {
            Configuration.ORIENTATION_LANDSCAPE -> getString(R.string.split_keyboard_orientation_landscape)
            else -> getString(R.string.split_keyboard_orientation_portrait)
        }
        val splitEnabled = keyboardPrefs.splitKeyboardEnabled.getValue()
        val willSplit = splitEnabled && currentKeyboardWidth >= currentThreshold
        val (recommendedThreshold, reason) = calculateRecommendedThreshold(info)

        val infoText = buildString {
            appendLine("${getString(R.string.split_keyboard_info_type)}: ${info.deviceType.getLocalizedName()}  ${getString(R.string.split_keyboard_info_orientation)}: $orientation  ${getString(R.string.split_keyboard_info_min_width)}: ${info.smallestWidthDp}dp")
            appendLine("${getString(R.string.split_keyboard_info_keyboard_width)}: ${currentKeyboardWidth}dp  ${getString(R.string.split_keyboard_info_split)}: ${if (willSplit) getString(R.string.split_keyboard_split_yes) else getString(R.string.split_keyboard_split_no)}")
            appendLine("${getString(R.string.split_keyboard_info_threshold)}: ${currentThreshold}dp  ${getString(R.string.split_keyboard_info_gap)}: ${currentGap}%")
            append("${getString(R.string.split_keyboard_info_recommended)}: ${recommendedThreshold}dp ($reason)")
            if (info.hasMultipleScreens) {
                append("  ${getString(R.string.split_keyboard_info_multi_screen)}: ${info.screenConfigs.size}")
            }
        }

        deviceInfoString = infoText
    }

    private fun calculateRecommendedThreshold(info: DeviceInfoCollector.DeviceInfo): Pair<Int, String> {
        return when (info.deviceType) {
            DeviceType.TABLET -> 420 to getString(R.string.split_keyboard_recommend_reason_tablet)
            DeviceType.FOLDABLE -> {
                if (info.hasMultipleScreens) {
                    val minSmallestWidth = info.screenConfigs.minOfOrNull { it.smallestWidthDp } ?: 440
                    440 to getString(R.string.split_keyboard_recommend_reason_foldable_multi, minSmallestWidth)
                } else {
                    440 to getString(R.string.split_keyboard_recommend_reason_foldable)
                }
            }
            DeviceType.LARGE_PHONE -> 520 to getString(R.string.split_keyboard_recommend_reason_large_phone)
            DeviceType.SMALL_PHONE -> 500 to getString(R.string.split_keyboard_recommend_reason_small_phone)
            DeviceType.PHONE -> 470 to getString(R.string.split_keyboard_recommend_reason_phone)
        }
    }

    private fun DeviceType.getLocalizedName(): String {
        return when (this) {
            DeviceType.TABLET -> getString(R.string.split_keyboard_device_type_tablet)
            DeviceType.FOLDABLE -> getString(R.string.split_keyboard_device_type_foldable)
            DeviceType.LARGE_PHONE -> getString(R.string.split_keyboard_device_type_large_phone)
            DeviceType.SMALL_PHONE -> getString(R.string.split_keyboard_device_type_small_phone)
            DeviceType.PHONE -> getString(R.string.split_keyboard_device_type_phone)
        }
    }

    private fun autoCalibrate() {
        val info = deviceInfo ?: return

        val (recommended, reason) = calculateRecommendedThreshold(info)

        currentThreshold = recommended

        val recommendedGap = when (info.deviceType) {
            DeviceType.TABLET -> 25
            DeviceType.FOLDABLE -> 20
            else -> 18
        }
        currentGap = recommendedGap

        
        // Save settings to trigger external keyboard refresh
        splitKeyboardManager.setSplitKeyboardThreshold(recommended)
        splitKeyboardManager.setSplitGapPercent(recommendedGap)
        
        updatePreview()
        updateDeviceInfo()

        Toast.makeText(this, getString(R.string.split_keyboard_auto_calibrate_toast, recommended, recommendedGap, reason), Toast.LENGTH_SHORT).show()
    }

    private fun resetToDefaults() {
        currentThreshold = DEFAULT_THRESHOLD
        currentGap = DEFAULT_GAP
        refreshCurrentKeyboardWidth()


        
        // Save settings to trigger external keyboard refresh
        splitKeyboardManager.setSplitKeyboardThreshold(DEFAULT_THRESHOLD)
        splitKeyboardManager.setSplitGapPercent(DEFAULT_GAP)
        
        updatePreview()
        updateDeviceInfo()

        Toast.makeText(this, R.string.split_keyboard_reset_toast, Toast.LENGTH_SHORT).show()
    }
}
