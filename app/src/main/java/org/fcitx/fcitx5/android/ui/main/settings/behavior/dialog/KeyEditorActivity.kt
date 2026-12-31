/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior.dialog

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.text.Editable
import android.text.TextWatcher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import kotlinx.serialization.json.JsonObject
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.SystemColorResourceId
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.data.theme.ThemeMonet
import org.fcitx.fcitx5.android.ui.main.settings.behavior.utils.LayoutJsonUtils
import org.fcitx.fcitx5.android.ui.main.settings.theme.SystemColorResourcePickerDialog
import org.fcitx.fcitx5.android.ui.main.settings.theme.ThemeColorEditorActivity
import org.fcitx.fcitx5.android.utils.DeviceUtil
import org.fcitx.fcitx5.android.utils.serializable
import splitties.dimensions.dp
import splitties.resources.styledColor
import splitties.views.backgroundColor
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.wrapContent
import java.io.Serializable
import java.util.Arrays
import java.util.LinkedHashMap

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class KeyEditorActivity : AppCompatActivity() {

    private data class ThemeColorToken(
        val token: String,
        val resolver: (org.fcitx.fcitx5.android.data.theme.Theme) -> Int
    ) {
        val displayName: String
            get() = token.replace(Regex("([a-z])([A-Z])"), "$1 $2")
    }

    private data class EditableColorField(
        val customKey: String,
        val monetKey: String,
        val labelRes: Int,
        val themeColorGetter: (org.fcitx.fcitx5.android.data.theme.Theme) -> Int,
        val supportedTypes: Set<String>? = null
    )

    private var rowIndex: Int = -1
    private var keyIndex: Int? = null
    private var isEditingSubModeLayout: Boolean = false
    private var currentSubModeLabel: String? = null
    private var hasMultiSubmodeSupport: Boolean = false
    private var lockTypeSelection: Boolean = false
    private var disableWeightEditing: Boolean = false
    private var composeOverrideEditorMode: Boolean = false
    private var hasInitialComposeOverride: Boolean = false
    private var availableLayoutTargets: List<String> = emptyList()
    private var independentColor by androidx.compose.runtime.mutableStateOf(false)
    private var keyData: MutableMap<String, Any?> = mutableMapOf()
    private var keyColorOverrides: LinkedHashMap<String, Any?> = LinkedHashMap()
    private var inheritedBaseKeyColorData: MutableMap<String, Any?> = mutableMapOf()
    private var composeOverrideData: MutableMap<String, Any?>? = null

    private var selectedType by androidx.compose.runtime.mutableStateOf("AlphabetKey")
    private var form by androidx.compose.runtime.mutableStateOf(KeyFormState())
    private var rebuildTick by androidx.compose.runtime.mutableIntStateOf(0)

    private var macroTapStepsData: List<Any> = emptyList()
    private var macroSwipeStepsData: List<Any> = emptyList()
    private var macroLongPressStepsData: List<Any> = emptyList()
    private var nonMacroSwipeStepsData: List<Any> = emptyList()
    private var macroEditCallback: ((List<Any>) -> Unit)? = null
    private var saveEnabled by androidx.compose.runtime.mutableStateOf(false)
    private var titleState by androidx.compose.runtime.mutableStateOf("")
    private var subtitleState by androidx.compose.runtime.mutableStateOf("")
    private var baselineKeySnapshot: String = ""
    private val editableColorFields = listOf(
        EditableColorField(
            customKey = "textColor",
            monetKey = "textColorMonet",
            labelRes = R.string.text_keyboard_layout_key_text_color,
            themeColorGetter = { it.keyTextColor }
        ),
        EditableColorField(
            customKey = "altTextColor",
            monetKey = "altTextColorMonet",
            labelRes = R.string.text_keyboard_layout_key_alt_text_color,
            themeColorGetter = { it.altKeyTextColor },
            supportedTypes = setOf("AlphabetKey", "MacroKey")
        ),
        EditableColorField(
            customKey = "backgroundColor",
            monetKey = "backgroundColorMonet",
            labelRes = R.string.text_keyboard_layout_key_background_color,
            themeColorGetter = { it.keyBackgroundColor }
        ),
        EditableColorField(
            customKey = "shadowColor",
            monetKey = "shadowColorMonet",
            labelRes = R.string.text_keyboard_layout_key_shadow_color,
            themeColorGetter = { it.keyShadowColor }
        )
    )

    private val themeColorTokens = listOf(
        ThemeColorToken("backgroundColor") { it.backgroundColor },
        ThemeColorToken("barColor") { it.barColor },
        ThemeColorToken("keyboardColor") { it.keyboardColor },
        ThemeColorToken("keyBackgroundColor") { it.keyBackgroundColor },
        ThemeColorToken("keyTextColor") { it.keyTextColor },
        ThemeColorToken("candidateTextColor") { it.candidateTextColor },
        ThemeColorToken("candidateLabelColor") { it.candidateLabelColor },
        ThemeColorToken("candidateCommentColor") { it.candidateCommentColor },
        ThemeColorToken("altKeyBackgroundColor") { it.altKeyBackgroundColor },
        ThemeColorToken("altKeyTextColor") { it.altKeyTextColor },
        ThemeColorToken("accentKeyBackgroundColor") { it.accentKeyBackgroundColor },
        ThemeColorToken("accentKeyTextColor") { it.accentKeyTextColor },
        ThemeColorToken("keyPressHighlightColor") { it.keyPressHighlightColor },
        ThemeColorToken("keyShadowColor") { it.keyShadowColor },
        ThemeColorToken("popupBackgroundColor") { it.popupBackgroundColor },
        ThemeColorToken("popupTextColor") { it.popupTextColor },
        ThemeColorToken("spaceBarColor") { it.spaceBarColor },
        ThemeColorToken("dividerColor") { it.dividerColor },
        ThemeColorToken("clipboardEntryColor") { it.clipboardEntryColor },
        ThemeColorToken("genericActiveBackgroundColor") { it.genericActiveBackgroundColor },
        ThemeColorToken("genericActiveForegroundColor") { it.genericActiveForegroundColor }
    )

    private val macroEditorLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data ?: return@registerForActivityResult
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val steps = data.serializable<ArrayList<Map<*, *>>>(MacroEditorActivity.EXTRA_MACRO_RESULT) ?: return@registerForActivityResult
            macroEditCallback?.invoke(steps.map { it as Any })
        }

    private val colorEditorLauncher =
        registerForActivityResult(ThemeColorEditorActivity.Contract()) { result ->
            result ?: return@registerForActivityResult
            val field = editableColorFields.firstOrNull { it.customKey == result.fieldName } ?: return@registerForActivityResult
            persistCurrentDraft()
            setColorOverride(field, result.color, null)
            rebuildFields()
            updateActionButtonState()
        }

    private val composeOverrideEditorLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data ?: return@registerForActivityResult
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val colorOverrides = LinkedHashMap(keyColorOverrides)
            persistCurrentDraft()
            restoreColorOverrides(colorOverrides)
            when (data.getStringExtra(EXTRA_RESULT_ACTION)) {
                RESULT_ACTION_SAVE -> {
                    val returned = serializableExtraCompat<HashMap<String, Any?>>(data, EXTRA_RESULT_KEY_DATA)
                        ?.toMutableMap() ?: return@registerForActivityResult
                    returned.remove("weight")
                    composeOverrideData = returned
                }
                RESULT_ACTION_DELETE -> {
                    composeOverrideData = null
                }
            }
            rebuildFields()
            updateActionButtonState()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        readIntentExtras()
        baselineKeySnapshot = snapshotOf(keyData)

        rebuildFields()
        setContent {
            SettingsScaffold(
                title = titleState,
                subtitle = subtitleState,
                onBack = { finish() },
                actions = {
                    if (keyIndex != null || (composeOverrideEditorMode && hasInitialComposeOverride)) {
                        IconButton(onClick = { confirmDelete() }) {
                            Icon(painterResource(R.drawable.ic_baseline_delete_24), null)
                        }
                    }
                    TextButton(onClick = { saveAndFinish() }, enabled = saveEnabled) {
                        Text(stringResource(R.string.save))
                    }
                }
            ) { padding ->
                KeyFormScreen(padding)
            }
        }
    }

    private fun readIntentExtras() {
        rowIndex = intent.getIntExtra(EXTRA_ROW_INDEX, -1)
        keyIndex = intent.takeIf { it.hasExtra(EXTRA_KEY_INDEX) }?.getIntExtra(EXTRA_KEY_INDEX, -1)?.takeIf { it >= 0 }
        isEditingSubModeLayout = intent.getBooleanExtra(EXTRA_IS_EDITING_SUBMODE_LAYOUT, false)
        currentSubModeLabel = intent.getStringExtra(EXTRA_CURRENT_SUBMODE_LABEL)
        hasMultiSubmodeSupport = intent.getBooleanExtra(EXTRA_HAS_MULTI_SUBMODE_SUPPORT, false)
        availableLayoutTargets = intent.getStringArrayListExtra(EXTRA_AVAILABLE_LAYOUT_TARGETS)?.toList() ?: emptyList()
        lockTypeSelection = intent.getBooleanExtra(EXTRA_LOCK_TYPE_SELECTION, false)
        disableWeightEditing = intent.getBooleanExtra(EXTRA_DISABLE_WEIGHT_EDITING, false)
        composeOverrideEditorMode = intent.getBooleanExtra(EXTRA_COMPOSE_OVERRIDE_EDITOR_MODE, false)
        hasInitialComposeOverride = intent.getBooleanExtra(EXTRA_HAS_INITIAL_COMPOSE_OVERRIDE, false)

        val received = serializableExtraCompat<HashMap<String, Any?>>(intent, EXTRA_KEY_DATA)
        keyData = received?.toMutableMap() ?: mutableMapOf()
        keyColorOverrides = extractColorOverrides(keyData)
        inheritedBaseKeyColorData = serializableExtraCompat<HashMap<String, Any?>>(intent, EXTRA_BASE_KEY_COLOR_DATA)
            ?.toMutableMap()
            ?: mutableMapOf()
        selectedType = intent.getStringExtra(EXTRA_FIXED_TYPE)
            ?: keyData["type"] as? String
            ?: "AlphabetKey"
        keyData["type"] = selectedType
        composeOverrideData = (keyData["composeOverride"] as? Map<*, *>)?.let { map ->
            map.entries.associate { (k, v) -> k.toString() to v }.toMutableMap()
        }
        if (composeOverrideEditorMode) {
            composeOverrideData = null
            keyData.remove("composeOverride")
            independentColor = keyData["independentColor"] as? Boolean ?: false
        }

        val titleRes = if (keyIndex != null) R.string.edit else R.string.text_keyboard_layout_add_key
        val customTitle = intent.getStringExtra(EXTRA_TITLE_OVERRIDE)
        titleState = if (customTitle.isNullOrBlank()) getString(titleRes) else customTitle
        subtitleState = currentSubModeLabel?.takeIf { isEditingSubModeLayout }.orEmpty()
    }

    // ------------------------------------------------------------------ form state

    private fun weightText(): String = (keyData["weight"] as? Number)?.toString() ?: ""

    private fun macroStepsOf(action: Any?): List<Any> =
        ((action as? Map<*, *>)?.get("macro") as? List<*>)?.filterNotNull() ?: emptyList()

    private fun displayTextStateFromKeyData(): DisplayTextState {
        var state = DisplayTextState()
        initDisplayText(keyData, isEditingSubModeLayout, currentSubModeLabel) { modeSpecific, simpleValue, items ->
            state = DisplayTextState(modeSpecific, simpleValue, items.map { it.mode to it.value })
        }
        return state
    }

    /** Re-initializes every field from [keyData] (the old View code rebuilt its widgets here). */
    private fun rebuildFields() {
        val options = KeyboardEditorUiBuilder.NUMPAD_OPTIONS
        val currentSym = when (val s = keyData["sym"]) {
            is Number -> s.toInt()
            is String -> LayoutJsonUtils.resolveKeysym(s) ?: 0
            else -> 0
        }
        val npIdx = options.indexOfFirst { it.sym == currentSym }.coerceAtLeast(0)
        var npLabel = keyData["label"] as? String ?: "0"
        // Keep the label in sync with the symbol unless the user typed a custom label.
        if (npLabel.isEmpty() || options.any { it.label == npLabel }) npLabel = options[npIdx].label

        nonMacroSwipeStepsData = when (selectedType) {
            "LayoutSwitchKey", "SymbolKey", "CapsKey", "ReturnKey", "BackspaceKey" ->
                macroStepsOf(keyData["swipe"])
            else -> emptyList()
        }
        if (selectedType == "MacroKey") {
            macroTapStepsData = macroStepsOf(keyData["tap"])
            macroSwipeStepsData = macroStepsOf(keyData["swipe"])
            macroLongPressStepsData = macroStepsOf(keyData["longPress"])
        }

        form = KeyFormState().also { f ->
            f.rowHeight = (keyData["rowHeightPercent"] as? Number)?.toString()
                ?: (keyData["rowHeightPercent"] as? String).orEmpty()
            f.aMain = keyData["main"] as? String ?: ""
            f.aAlt = keyData["alt"] as? String ?: ""
            f.aWeight = weightText()
            f.aDisplay = displayTextStateFromKeyData()
            f.lsLabel = keyData["label"] as? String ?: "?123"
            f.lsTargetIdx = KeyboardEditorUiBuilder.SWITCH_TARGET_OPTIONS
                .indexOfFirst { it.value == (keyData["subLabel"] as? String ?: "") }.coerceAtLeast(0)
            f.lsWeight = weightText()
            f.symLabel = keyData["label"] as? String ?: "."
            f.symWeight = weightText()
            f.mLabel = keyData["label"] as? String ?: ""
            f.mAlt = keyData["altLabel"] as? String ?: ""
            f.mLongPress = keyData["longPressLabel"] as? String ?: ""
            f.mWeight = weightText()
            f.mDisplay = displayTextStateFromKeyData()
            f.npLabel = npLabel
            f.npIdx = npIdx
            f.simpleWeight = weightText()
            f.swipeLabel = keyData["swipeLabel"] as? String ?: ""
        }
        rebuildTick++
        updateActionButtonState()
    }

    private fun onNumPadSymSelected(index: Int) {
        val options = KeyboardEditorUiBuilder.NUMPAD_OPTIONS
        val option = options.getOrNull(index) ?: return
        val f = form
        f.npIdx = index
        val current = f.npLabel
        if (current.isEmpty() || options.any { it.label == current }) f.npLabel = option.label
    }

    private fun editSwipeMacro(isMacroKey: Boolean) {
        val title = getString(R.string.text_keyboard_layout_macro_swipe_event)
        val initial = if (isMacroKey) macroSwipeStepsData else nonMacroSwipeStepsData
        openMacroEditor(initial, title) { newSteps ->
            val draft = buildDraftKeyData()
            if (isMacroKey) {
                macroSwipeStepsData = newSteps
                draft["swipe"] = mapOf("macro" to newSteps)
            } else {
                nonMacroSwipeStepsData = newSteps
                if (newSteps.isNotEmpty()) draft["swipe"] = mapOf("macro" to newSteps) else draft.remove("swipe")
            }
            keyData = draft
            rebuildFields()
        }
    }

    private fun editTapMacro() {
        openMacroEditor(macroTapStepsData, getString(R.string.text_keyboard_layout_macro_tap_event)) { newSteps ->
            val draft = buildDraftKeyData()
            macroTapStepsData = newSteps
            draft["tap"] = mapOf("macro" to newSteps)
            keyData = draft
            rebuildFields()
        }
    }

    private fun editLongPressMacro() {
        openMacroEditor(macroLongPressStepsData, getString(R.string.text_keyboard_layout_macro_longpress_event)) { newSteps ->
            val draft = buildDraftKeyData()
            macroLongPressStepsData = newSteps
            draft["longPress"] = mapOf("macro" to newSteps)
            keyData = draft
            rebuildFields()
        }
    }

    // ------------------------------------------------------------------ Compose form

    @androidx.compose.runtime.Composable
    private fun KeyFormScreen(padding: PaddingValues) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            androidx.compose.runtime.snapshotFlow {
                rebuildTick
                snapshotOf(buildDraftKeyData()) != baselineKeySnapshot
            }.collect { saveEnabled = it }
        }
        val tick = rebuildTick
        val f = form
        val types = KeyboardEditorUiBuilder.KEY_TYPES.toList()
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)
        ) {
            FormDropdown(
                label = stringResource(R.string.text_keyboard_layout_key_type),
                options = types,
                selected = types.indexOf(selectedType),
                enabled = !lockTypeSelection
            ) { index ->
                selectedType = types[index]
                rebuildFields()
            }
            Spacer(Modifier.height(8.dp))
            if (!composeOverrideEditorMode) {
                FormTextField(stringResource(R.string.text_keyboard_layout_key_row_height_percent), f.rowHeight) {
                    f.rowHeight = it
                }
            }
            when (selectedType) {
                "AlphabetKey" -> {
                    FormTextField(stringResource(R.string.text_keyboard_layout_key_main), f.aMain) { f.aMain = it }
                    FormTextField(stringResource(R.string.text_keyboard_layout_key_alt), f.aAlt) { f.aAlt = it }
                    if (!disableWeightEditing) WeightField(f.aWeight) { f.aWeight = it }
                    DisplayTextEditor(f.aDisplay, !isEditingSubModeLayout && hasMultiSubmodeSupport)
                }
                "LayoutSwitchKey" -> {
                    FormTextField(stringResource(R.string.text_keyboard_layout_key_label), f.lsLabel) { f.lsLabel = it }
                    FormDropdown(
                        label = stringResource(R.string.text_keyboard_layout_switch_target),
                        options = KeyboardEditorUiBuilder.SWITCH_TARGET_OPTIONS.map { stringResource(it.labelRes) },
                        selected = f.lsTargetIdx
                    ) { f.lsTargetIdx = it }
                    if (!disableWeightEditing) WeightField(f.lsWeight) { f.lsWeight = it }
                    SwipeFields(f, isMacroKey = false, tick = tick)
                }
                "SymbolKey" -> {
                    FormTextField(stringResource(R.string.text_keyboard_layout_key_label), f.symLabel) { f.symLabel = it }
                    if (!disableWeightEditing) WeightField(f.symWeight) { f.symWeight = it }
                    SwipeFields(f, isMacroKey = false, tick = tick)
                }
                "MacroKey" -> {
                    FormTextField(stringResource(R.string.text_keyboard_layout_key_label), f.mLabel) { f.mLabel = it }
                    FormTextField(stringResource(R.string.text_keyboard_layout_alt_label), f.mAlt) { f.mAlt = it }
                    FormTextField(
                        stringResource(R.string.text_keyboard_layout_longpress_label),
                        f.mLongPress,
                        hint = stringResource(R.string.text_keyboard_layout_longpress_label_fallback_hint)
                    ) { f.mLongPress = it }
                    if (!disableWeightEditing) WeightField(f.mWeight) { f.mWeight = it }
                    DisplayTextEditor(f.mDisplay, !isEditingSubModeLayout)
                    MacroButton(
                        stringResource(R.string.text_keyboard_layout_macro_tap_event),
                        buildMacroPreview(macroTapStepsData, tick)
                    ) { editTapMacro() }
                    MacroButton(
                        stringResource(R.string.text_keyboard_layout_macro_swipe_event),
                        buildMacroPreview(macroSwipeStepsData, tick)
                    ) { editSwipeMacro(isMacroKey = true) }
                    MacroButton(
                        stringResource(R.string.text_keyboard_layout_macro_longpress_event),
                        buildMacroPreview(macroLongPressStepsData, tick)
                    ) { editLongPressMacro() }
                }
                "CapsKey", "ReturnKey", "BackspaceKey" -> {
                    if (!disableWeightEditing) WeightField(f.simpleWeight) { f.simpleWeight = it }
                    SwipeFields(f, isMacroKey = false, tick = tick)
                }
                "CommaKey", "LanguageKey", "SpaceKey", "MiniSpaceKey" -> {
                    if (!disableWeightEditing) WeightField(f.simpleWeight) { f.simpleWeight = it }
                }
                "NumPadKey" -> {
                    FormTextField(stringResource(R.string.text_keyboard_layout_key_label), f.npLabel) { f.npLabel = it }
                    FormDropdown(
                        label = stringResource(R.string.text_keyboard_layout_numpad_symbol),
                        options = KeyboardEditorUiBuilder.NUMPAD_OPTIONS.map { it.label },
                        selected = f.npIdx
                    ) { onNumPadSymSelected(it) }
                    if (!disableWeightEditing) WeightField(f.simpleWeight) { f.simpleWeight = it }
                }
            }
            if (!composeOverrideEditorMode) ComposeOverrideEntry(tick) else FollowBaseColorsToggle()
            ColorRows(tick)
        }
    }

    @androidx.compose.runtime.Composable
    private fun WeightField(value: String, onChange: (String) -> Unit) =
        FormTextField(stringResource(R.string.text_keyboard_layout_key_weight), value, onChange = onChange)

    @androidx.compose.runtime.Composable
    private fun SwipeFields(f: KeyFormState, isMacroKey: Boolean, tick: Int) {
        FormTextField(stringResource(R.string.text_keyboard_layout_swipe_label), f.swipeLabel) { f.swipeLabel = it }
        MacroButton(
            stringResource(R.string.text_keyboard_layout_macro_swipe_event),
            buildMacroPreview(nonMacroSwipeStepsData, tick)
        ) { editSwipeMacro(isMacroKey) }
    }

    @androidx.compose.runtime.Composable
    private fun FormTextField(
        label: String,
        value: String,
        hint: String? = null,
        onChange: (String) -> Unit
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                modifier = Modifier.width(96.dp).padding(end = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                placeholder = hint?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } }
            )
        }
    }

    @androidx.compose.runtime.Composable
    private fun FormDropdown(
        label: String,
        options: List<String>,
        selected: Int,
        enabled: Boolean = true,
        onSelect: (Int) -> Unit
    ) {
        var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp).alpha(if (enabled) 1f else 0.6f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                modifier = Modifier.width(96.dp).padding(end = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { open = true },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(options.getOrNull(selected).orEmpty() + " ▾", maxLines = 1)
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    options.forEachIndexed { index, text ->
                        DropdownMenuItem(
                            text = { Text(text) },
                            onClick = { open = false; onSelect(index) }
                        )
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun MacroButton(title: String, preview: String, onClick: () -> Unit) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            OutlinedButton(onClick = onClick) { Text(title, fontWeight = FontWeight.Bold) }
            Text(
                preview,
                modifier = Modifier.padding(8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    @androidx.compose.runtime.Composable
    private fun DisplayTextEditor(state: DisplayTextState, canAddMode: Boolean) {
        var lastToast by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(0L) }
        val label = stringResource(R.string.text_keyboard_layout_key_display_text)
        if (!state.modeSpecific) {
            FormTextField(label, state.simple) { state.simple = it }
            if (canAddMode) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    OutlinedButton(onClick = {
                        val current = state.simple
                        state.rows.clear()
                        state.rows.add(DisplayRowState("", current))
                        state.modeSpecific = true
                    }) { Text(stringResource(R.string.text_keyboard_layout_add_mode), fontWeight = FontWeight.Bold) }
                }
            }
            return
        }
        Text(
            label,
            modifier = Modifier.padding(vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.rows.toList().forEach { row ->
            androidx.compose.runtime.key(row) {
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = row.mode,
                        onValueChange = { row.mode = it },
                        modifier = Modifier.weight(1f).padding(end = 4.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        placeholder = { Text(stringResource(R.string.text_keyboard_layout_mode_name_hint), style = MaterialTheme.typography.bodySmall) }
                    )
                    OutlinedTextField(
                        value = row.value,
                        onValueChange = { row.value = it },
                        modifier = Modifier.weight(1f).padding(end = 4.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        placeholder = { Text(stringResource(R.string.text_keyboard_layout_display_value_hint), style = MaterialTheme.typography.bodySmall) }
                    )
                    IconButton(onClick = {
                        state.rows.remove(row)
                        if (state.rows.isEmpty()) {
                            state.simple = row.value
                            state.modeSpecific = false
                        }
                    }) { Text("🗑") }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
            OutlinedButton(onClick = {
                val invalid = state.rows.indexOfFirst { it.mode.trim().isEmpty() || it.value.trim().isEmpty() }
                if (invalid >= 0) {
                    val now = System.currentTimeMillis()
                    if (now - lastToast > 2000) {
                        Toast.makeText(
                            this@KeyEditorActivity,
                            getString(R.string.text_keyboard_layout_display_text_mode_invalid, invalid + 1),
                            Toast.LENGTH_SHORT
                        ).show()
                        lastToast = now
                    }
                    return@OutlinedButton
                }
                val duplicates = state.rows.map { it.mode.trim() }.groupingBy { it }.eachCount().filter { it.value > 1 }
                if (duplicates.isNotEmpty()) {
                    Toast.makeText(
                        this@KeyEditorActivity,
                        getString(R.string.text_keyboard_layout_display_text_mode_duplicate, duplicates.keys.first()),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@OutlinedButton
                }
                state.rows.add(DisplayRowState("", ""))
            }) { Text(stringResource(R.string.text_keyboard_layout_add_mode), fontWeight = FontWeight.Bold) }
        }
    }

    @androidx.compose.runtime.Composable
    private fun ComposeOverrideEntry(tick: Int) {
        Column(
            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OutlinedButton(onClick = { openComposeOverrideEditor() }) {
                Text(stringResource(R.string.text_keyboard_layout_compose_override_edit_button), fontWeight = FontWeight.Bold)
            }
            Text(
                stringResource(
                    if (composeOverrideData == null) R.string.text_keyboard_layout_compose_override_not_configured
                    else R.string.text_keyboard_layout_compose_override_configured
                ),
                modifier = Modifier.padding(8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    @androidx.compose.runtime.Composable
    private fun FollowBaseColorsToggle() {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.text_keyboard_layout_compose_override_follow_base_key_colors),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Switch(checked = independentColor, onCheckedChange = {
                persistCurrentDraft()
                independentColor = it
                rebuildFields()
            })
        }
    }

    @androidx.compose.runtime.Composable
    private fun ColorRows(tick: Int) {
        val theme = ThemeManager.activeTheme
        val colorEditorEnabled = !composeOverrideEditorMode || independentColor
        availableColorFields().forEach { field ->
            val colorSource = if (colorEditorEnabled) keyColorOverrides else inheritedBaseKeyColorData
            val customColor = parseColorInt(colorSource[field.customKey])
            val colorRef = colorSource[field.monetKey] as? String
            val modeText = when {
                colorRef != null -> formatColorReferenceName(colorRef)
                customColor != null -> formatAndroidColorCode(customColor)
                else -> stringResource(R.string.text_keyboard_layout_key_color_mode_theme)
            }
            val resolved = resolveColorReference(theme, colorRef) ?: customColor ?: field.themeColorGetter(theme)
            Row(
                Modifier.fillMaxWidth()
                    .alpha(if (colorEditorEnabled) 1f else 0.55f)
                    .clickable(enabled = colorEditorEnabled) { showColorFieldOptions(field) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(field.labelRes),
                    modifier = Modifier.width(96.dp).padding(end = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    Text(modeText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(end = 8.dp))
                    Box(
                        Modifier.size(20.dp)
                            .background(Color(resolved), RoundedCornerShape(4.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    }
    private fun openComposeOverrideEditor() {
        persistCurrentDraft()
        val hasOverride = composeOverrideData != null
        val editorData = (composeOverrideData ?: mutableMapOf()).toMutableMap()
        if (editorData["type"] == null) {
            editorData["type"] = selectedType
        }
        if (editorData["independentColor"] !is Boolean) {
            editorData["independentColor"] = false
        }
        val intent = Intent(this, KeyEditorActivity::class.java).apply {
            putExtra(EXTRA_KEY_DATA, toSerializableMap(editorData))
            putExtra(EXTRA_BASE_KEY_COLOR_DATA, toSerializableMap(keyColorOverrides))
            putExtra(EXTRA_ROW_INDEX, -1)
            putExtra(EXTRA_DISABLE_WEIGHT_EDITING, true)
            putExtra(EXTRA_COMPOSE_OVERRIDE_EDITOR_MODE, true)
            putExtra(EXTRA_HAS_INITIAL_COMPOSE_OVERRIDE, hasOverride)
            putExtra(EXTRA_TITLE_OVERRIDE, getString(R.string.text_keyboard_layout_compose_override_editor_title))
        }
        composeOverrideEditorLauncher.launch(intent)
    }

    private fun persistCurrentDraft() {
        keyData.clear()
        keyData.putAll(buildDraftKeyData())
    }

    private fun showColorFieldOptions(field: EditableColorField) {
        if (composeOverrideEditorMode && !independentColor) return
        val supportsMonet = ThemeMonet.supportsCustomMappingEditor(this)
        val options = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()

        options += getString(R.string.text_keyboard_layout_key_color_mode_theme)
        actions += {
            persistCurrentDraft()
            setColorOverride(field, null, null)
            rebuildFields()
            updateActionButtonState()
        }

        options += getString(R.string.text_keyboard_layout_key_color_mode_custom)
        actions += { openCustomColorEditor(field) }

        options += getString(R.string.text_keyboard_layout_key_color_mode_theme_key_pick)
        actions += { openThemeColorTokenPicker(field) }

        if (supportsMonet) {
            options += getString(R.string.text_keyboard_layout_key_color_mode_monet_pick)
            actions += { openMonetColorPicker(field) }
        }
        AlertDialog.Builder(this)
            .setTitle(field.labelRes)
            .setItems(options.toTypedArray()) { _, which ->
                actions.getOrNull(which)?.invoke()
            }
            .show()
    }

    private fun openThemeColorTokenPicker(field: EditableColorField) {
        val availableTokens = availableThemeTokensForField(field)
        if (availableTokens.isEmpty()) return

        val theme = ThemeManager.activeTheme
        val currentToken = (keyColorOverrides[field.monetKey] as? String)
            ?.takeIf { it.startsWith(THEME_COLOR_REF_PREFIX) }
            ?.removePrefix(THEME_COLOR_REF_PREFIX)
        val checkedIndex = availableTokens.indexOfFirst { it.token == currentToken }

        AlertDialog.Builder(this)
            .setTitle(R.string.text_keyboard_layout_key_color_mode_theme_key_pick)
            .setSingleChoiceItems(
                ThemeColorTokenPreviewAdapter(this, availableTokens, theme),
                checkedIndex
            ) { dialog, which ->
                val token = availableTokens.getOrNull(which)?.token ?: return@setSingleChoiceItems
                persistCurrentDraft()
                setColorOverride(field, null, "$THEME_COLOR_REF_PREFIX$token")
                dialog.dismiss()
                rebuildFields()
                updateActionButtonState()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openCustomColorEditor(field: EditableColorField) {
        persistCurrentDraft()
        val theme = ThemeManager.activeTheme
        val current = parseColorInt(keyColorOverrides[field.customKey])
            ?: resolveColorReference(theme, keyColorOverrides[field.monetKey] as? String)
            ?: resolveColorReference(theme, inheritedBaseKeyColorData[field.monetKey] as? String)
            ?: parseColorInt(inheritedBaseKeyColorData[field.customKey])
            ?: field.themeColorGetter(theme)
        if (DeviceUtil.isHMOS) {
            colorEditorLauncher.launch(
                ThemeColorEditorActivity.EditorInput(
                    fieldName = field.customKey,
                    titleRes = field.labelRes,
                    initialColor = current
                )
            )
            return
        }
        colorEditorLauncher.launch(
            ThemeColorEditorActivity.EditorInput(
                fieldName = field.customKey,
                titleRes = field.labelRes,
                initialColor = current
            )
        )
    }

    private fun openMonetColorPicker(field: EditableColorField) {
        if (!ThemeMonet.supportsCustomMappingEditor(this)) {
            Toast.makeText(this, R.string.text_keyboard_layout_key_color_monet_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        val available = SystemColorResourceId.getAvailableForSdk(Build.VERSION.SDK_INT)
        val current = (keyColorOverrides[field.monetKey] as? String)
            ?.takeUnless { it.startsWith(THEME_COLOR_REF_PREFIX) }
            ?.let(SystemColorResourceId::fromResourceName)
            ?: available.firstOrNull()
            ?: return
        SystemColorResourcePickerDialog.show(
            this,
            current,
            listener = object : SystemColorResourcePickerDialog.OnColorResourceSelectedListener {
                override fun onColorResourceSelected(resourceId: SystemColorResourceId?) {
                    resourceId ?: return
                    persistCurrentDraft()
                    setColorOverride(field, null, resourceId.resourceId)
                    rebuildFields()
                    updateActionButtonState()
                }
            }
        )
    }

    private fun resolveMonetColor(resourceName: String?): Int? {
        val name = resourceName?.takeIf { it.isNotBlank() } ?: return null
        val colorResId = resources.getIdentifier(name, "color", "android")
        if (colorResId == 0) return null
        return runCatching { getColor(colorResId) }.getOrNull()
    }

    private fun resolveThemeTokenColor(theme: org.fcitx.fcitx5.android.data.theme.Theme, token: String?): Int? {
        val value = token?.takeIf { it.isNotBlank() } ?: return null
        return themeColorTokens.firstOrNull { it.token == value }?.resolver?.invoke(theme)
    }

    private fun resolveColorReference(theme: org.fcitx.fcitx5.android.data.theme.Theme, ref: String?): Int? {
        val value = ref?.takeIf { it.isNotBlank() } ?: return null
        return if (value.startsWith(THEME_COLOR_REF_PREFIX)) {
            resolveThemeTokenColor(theme, value.removePrefix(THEME_COLOR_REF_PREFIX))
        } else {
            resolveMonetColor(value)
        }
    }

    private fun formatColorReferenceName(ref: String): String {
        return if (ref.startsWith(THEME_COLOR_REF_PREFIX)) {
            val token = ref.removePrefix(THEME_COLOR_REF_PREFIX)
            getString(R.string.text_keyboard_layout_key_color_mode_theme_ref, formatThemeColorTokenName(token))
        } else {
            formatMonetResourceName(ref)
        }
    }

    private fun availableThemeTokensForField(field: EditableColorField): List<ThemeColorToken> {
        return themeColorTokens
    }

    private fun formatThemeColorTokenName(token: String): String {
        return themeColorTokens.firstOrNull { it.token == token }?.displayName
            ?: token.replace(Regex("([a-z])([A-Z])"), "$1 $2")
    }

    private class ThemeColorTokenPreviewAdapter(
        private val context: android.content.Context,
        private val tokens: List<ThemeColorToken>,
        private val theme: org.fcitx.fcitx5.android.data.theme.Theme
    ) : BaseAdapter() {
        override fun getCount(): Int = tokens.size
        override fun getItem(position: Int): Any = tokens[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
                val colorPreview = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(context.dp(20), context.dp(20))
                }
                val nameText = TextView(context).apply {
                    setTextColor(context.styledColor(android.R.attr.textColorPrimary))
                    textSize = 14f
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginStart = context.dp(12)
                    }
                }
                addView(colorPreview)
                addView(nameText)
                tag = ThemeColorTokenRowHolder(colorPreview, nameText)
            }
            val holder = row.tag as ThemeColorTokenRowHolder
            val token = tokens[position]
            holder.colorPreview.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = context.dp(4).toFloat()
                setColor(token.resolver(theme))
            }
            holder.nameText.text = token.displayName
            return row
        }
    }

    private data class ThemeColorTokenRowHolder(
        val colorPreview: View,
        val nameText: TextView
    )

    private fun formatMonetResourceName(resourceName: String): String {
        return resourceName.removePrefix("system_").replace("_", " ")
    }

    private fun formatAndroidColorCode(color: Int): String {
        return String.format("#%08X", color)
    }

    private fun parseColorInt(value: Any?): Int? {
        return when (value) {
            is Int -> value
            is Number -> value.toInt()
            is String -> {
                val raw = value.trim()
                when {
                    raw.startsWith("#") -> raw.removePrefix("#").toLongOrNull(16)?.toInt()
                    raw.startsWith("0x", ignoreCase = true) -> raw.removePrefix("0x").toLongOrNull(16)?.toInt()
                    else -> raw.toLongOrNull()?.toInt()
                }
            }
            else -> null
        }
    }

    private fun updateActionButtonState() {
        val changed = hasChanges()
        saveEnabled = changed
    }

    private fun hasChanges(): Boolean {
        return snapshotOf(buildDraftKeyData()) != baselineKeySnapshot
    }

    /** Reads the current form state into the Android-free [KeyEditorForm]. */
    private fun collectForm(): KeyEditorForm {
        val f = form
        return KeyEditorForm(
            type = selectedType,
            disableWeightEditing = disableWeightEditing,
            composeOverrideEditorMode = composeOverrideEditorMode,
            independentColor = independentColor,
            composeOverride = composeOverrideData?.let { toSerializableMap(it) },
            rowHeightPercent = if (composeOverrideEditorMode) null else f.rowHeight,
            alphabetMain = f.aMain,
            alphabetAlt = f.aAlt,
            alphabetWeight = f.aWeight,
            alphabetDisplayText = f.aDisplay.toForm(),
            layoutSwitchLabel = f.lsLabel,
            layoutSwitchTarget = KeyboardEditorUiBuilder.SWITCH_TARGET_OPTIONS.getOrNull(f.lsTargetIdx)?.value,
            layoutSwitchWeight = f.lsWeight,
            symbolLabel = f.symLabel,
            symbolWeight = f.symWeight,
            macroLabel = f.mLabel,
            macroDisplayText = f.mDisplay.toForm(),
            macroAltLabel = f.mAlt,
            macroLongPressLabel = f.mLongPress,
            macroWeight = f.mWeight,
            macroTapSteps = macroTapStepsData,
            macroSwipeSteps = macroSwipeStepsData,
            macroLongPressSteps = macroLongPressStepsData,
            numPadLabel = f.npLabel,
            numPadSym = KeyboardEditorUiBuilder.NUMPAD_OPTIONS.getOrNull(f.npIdx)?.sym,
            simpleWeight = f.simpleWeight,
            nonMacroSwipeLabel = f.swipeLabel,
            nonMacroSwipeSteps = nonMacroSwipeStepsData
        )
    }

    private fun buildDraftKeyData(): MutableMap<String, Any?> {
        val draft = KeyEditorLogic.buildDraft(collectForm())
        appendColorOverrides(draft)
        return draft
    }

    private fun snapshotOf(value: Any?): String {
        val normalized = normalizeForSnapshot(value)
        return normalized.toString()
    }

    private fun normalizeForSnapshot(value: Any?): Any? {
        return when (value) {
            is Map<*, *> -> {
                val keys = value.keys.mapNotNull { it?.toString() }.sorted()
                keys.joinToString(prefix = "{", postfix = "}") { key ->
                    "$key=${normalizeForSnapshot(value[key])}"
                }
            }
            is List<*> -> value.map { normalizeForSnapshot(it) }
            is Float -> String.format(java.util.Locale.US, "%.6f", value)
            is Double -> String.format(java.util.Locale.US, "%.6f", value)
            is Array<*> -> Arrays.toString(value)
            else -> value
        }
    }

    private fun openMacroEditor(
        initialSteps: List<*>,
        eventType: String,
        callback: (List<Any>) -> Unit
    ) {
        persistCurrentDraft()
        val intent = Intent(this, MacroEditorActivity::class.java)
        if (initialSteps.isNotEmpty()) {
            val serializableSteps = ArrayList<Map<*, *>>()
            initialSteps.forEach { step ->
                (step as? Map<*, *>)?.let { serializableSteps.add(it) }
            }
            if (serializableSteps.isNotEmpty()) {
                intent.putExtra(MacroEditorActivity.EXTRA_MACRO_STEPS, serializableSteps)
            }
        }
        intent.putExtra(MacroEditorActivity.EXTRA_EVENT_TYPE, eventType)
        intent.putStringArrayListExtra(
            MacroEditorActivity.EXTRA_LAYOUT_TARGETS,
            ArrayList(availableLayoutTargets)
        )
        macroEditCallback = callback
        macroEditorLauncher.launch(intent)
    }

    private fun buildMacroPreview(macroSteps: List<*>?, @Suppress("UNUSED_PARAMETER") tick: Int = 0): String {
        if (macroSteps == null || macroSteps.isEmpty()) {
            return getString(R.string.text_keyboard_layout_macro_no_event)
        }

        val stepTexts = macroSteps.mapNotNull { step ->
            val stepMap = step as? Map<*, *>
            val type = stepMap?.get("type") as? String ?: return@mapNotNull null
            when (type) {
                "tap", "down", "up" -> {
                    val keys = stepMap["keys"] as? List<*>
                    val keysStr = keys?.mapNotNull { key ->
                        (key as? Map<*, *>)?.let {
                            it["fcitx"] as? String ?: it["android"] as? String
                        }
                    }?.joinToString(", ")
                    if (keysStr.isNullOrBlank()) null else "$type:[$keysStr]"
                }
                "edit" -> {
                    val action = stepMap["action"] as? String ?: return@mapNotNull null
                    "$type:$action"
                }
                "app" -> {
                    val id = stepMap["id"] as? String ?: return@mapNotNull null
                    "$type:$id"
                }
                "shortcut" -> {
                    val modifiers = (stepMap["modifiers"] as? List<*>)?.mapNotNull {
                        (it as? Map<*, *>)?.let { m ->
                            m["fcitx"] as? String ?: m["android"] as? String
                        }
                    } ?: emptyList()
                    val key = (stepMap["key"] as? Map<*, *>)?.let {
                        it["fcitx"] as? String ?: it["android"] as? String
                    } ?: return@mapNotNull null
                    "$type:${modifiers.joinToString("+")}+$key"
                }
                "text" -> {
                    val text = stepMap["text"] as? String ?: return@mapNotNull null
                    val displayText = if (text.length > 10) "${text.take(10)}..." else text
                    "$type:\"$displayText\""
                }
                "layer" -> {
                    val target = stepMap["target"] as? String ?: ""
                    val mode = (stepMap["mode"] as? String)?.uppercase() ?: "TO"
                    if (target.isBlank()) "layer($mode)" else "layer($mode):$target"
                }
                else -> type
            }
        }

        return if (stepTexts.size <= 3) {
            stepTexts.joinToString(" -> ")
        } else {
            getString(R.string.text_keyboard_layout_macro_event_preview, stepTexts.take(2).joinToString(" -> "), stepTexts.size)
        }
    }

    private fun saveAndFinish() {
        val form = collectForm()
        val validation = KeyEditorLogic.validate(form)
        if (validation.longPressLabelNotice) {
            Toast.makeText(this, R.string.text_keyboard_layout_longpress_label_fallback_notice, Toast.LENGTH_SHORT).show()
        }
        validation.error?.let { error ->
            val res = when (error) {
                KeyEditorError.ALPHABET_MAIN_REQUIRED -> R.string.text_keyboard_layout_alphabet_key_main_required
                KeyEditorError.ALPHABET_ALT_REQUIRED -> R.string.text_keyboard_layout_alphabet_key_alt_required
                KeyEditorError.ALPHABET_MAIN_LENGTH_INVALID -> R.string.text_keyboard_layout_alphabet_key_main_length_invalid
                KeyEditorError.ALPHABET_ALT_LENGTH_INVALID -> R.string.text_keyboard_layout_alphabet_key_alt_length_invalid
                KeyEditorError.MACRO_LABEL_REQUIRED -> R.string.text_keyboard_layout_macro_key_label_required
                KeyEditorError.ROW_HEIGHT_INVALID -> R.string.text_keyboard_layout_row_height_percent_invalid
            }
            Toast.makeText(this, res, Toast.LENGTH_SHORT).show()
            return
        }
        val result = KeyEditorLogic.buildSaved(form)
        appendColorOverrides(result)

        val data = Intent().apply {
            putExtra(EXTRA_RESULT_ACTION, RESULT_ACTION_SAVE)
            putExtra(EXTRA_RESULT_KEY_DATA, toSerializableMap(result))
            putExtra(EXTRA_ROW_INDEX, rowIndex)
            keyIndex?.let { putExtra(EXTRA_KEY_INDEX, it) }
        }
        setResult(RESULT_OK, data)
        finish()
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete)
            .setMessage(R.string.text_keyboard_layout_delete_key_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                val data = Intent().apply {
                    putExtra(EXTRA_RESULT_ACTION, RESULT_ACTION_DELETE)
                    putExtra(EXTRA_ROW_INDEX, rowIndex)
                    keyIndex?.let { putExtra(EXTRA_KEY_INDEX, it) }
                }
                setResult(RESULT_OK, data)
                finish()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun initDisplayText(
        keyData: Map<String, Any?>,
        isEditingSubModeLayout: Boolean,
        currentSubModeLabel: String?,
        labelTextKey: String = "displayText",
        callback: (Boolean, String, MutableList<KeyboardEditorUiBuilder.DisplayTextItem>) -> Unit
    ) {
        val displayTextData = keyData[labelTextKey]
        val displayTextMap = when (displayTextData) {
            is JsonObject -> displayTextData.mapValues { entry ->
                LayoutJsonUtils.toAny(entry.value)
            }
            is Map<*, *> -> displayTextData
            else -> null
        }

        if (displayTextMap != null && displayTextMap.isNotEmpty()) {
            if (isEditingSubModeLayout && currentSubModeLabel != null) {
                val specificValue = displayTextMap[currentSubModeLabel]?.toString()
                val defaultValue = displayTextMap["default"]?.toString()
                    ?: displayTextMap[""]?.toString()
                callback(false, specificValue ?: defaultValue ?: "", mutableListOf())
            } else {
                val items = mutableListOf<KeyboardEditorUiBuilder.DisplayTextItem>()
                displayTextMap.forEach { (k, v) ->
                    items.add(KeyboardEditorUiBuilder.DisplayTextItem(k?.toString().orEmpty(), v?.toString().orEmpty()))
                }
                callback(true, "", items)
            }
        } else {
            val labelTextSimple = keyData[labelTextKey] as? String
            if (!labelTextSimple.isNullOrBlank()) {
                callback(false, labelTextSimple, mutableListOf())
            } else {
                callback(false, "", mutableListOf())
            }
        }
    }

    private fun appendColorOverrides(target: MutableMap<String, Any?>) {
        if (composeOverrideEditorMode && !independentColor) return
        availableColorFields().forEach { field ->
            val monet = (keyColorOverrides[field.monetKey] as? String)?.takeIf { it.isNotBlank() }
            if (monet != null) {
                target[field.monetKey] = monet
            } else {
                parseColorInt(keyColorOverrides[field.customKey])?.let { target[field.customKey] = it }
            }
        }
    }

    private fun setColorOverride(field: EditableColorField, customColor: Int?, colorRef: String?) {
        keyColorOverrides.remove(field.customKey)
        keyColorOverrides.remove(field.monetKey)
        keyData.remove(field.customKey)
        keyData.remove(field.monetKey)
        when {
            colorRef != null -> {
                keyColorOverrides[field.monetKey] = colorRef
                keyData[field.monetKey] = colorRef
            }
            customColor != null -> {
                keyColorOverrides[field.customKey] = customColor
                keyData[field.customKey] = customColor
            }
        }
    }

    private fun extractColorOverrides(source: Map<String, Any?>): LinkedHashMap<String, Any?> {
        val colors = LinkedHashMap<String, Any?>()
        editableColorFields.forEach { field ->
            source[field.customKey]?.let { colors[field.customKey] = it }
            source[field.monetKey]?.let { colors[field.monetKey] = it }
        }
        return colors
    }

    private fun restoreColorOverrides(colors: Map<String, Any?>) {
        editableColorFields.forEach { field ->
            keyData.remove(field.customKey)
            keyData.remove(field.monetKey)
        }
        keyColorOverrides = LinkedHashMap(colors)
        colors.forEach { (key, value) ->
            keyData[key] = value
        }
    }

    private fun availableColorFields(): List<EditableColorField> {
        return editableColorFields.filter { field ->
            field.supportedTypes?.contains(selectedType) ?: true
        }
    }

    companion object {
        private const val THEME_COLOR_REF_PREFIX = "theme:"
        private const val MENU_SAVE_ID = 5001
        private const val MENU_DELETE_ID = 5002

        const val EXTRA_KEY_DATA = "key_data"
        const val EXTRA_ROW_INDEX = "row_index"
        const val EXTRA_KEY_INDEX = "key_index"
        const val EXTRA_IS_EDITING_SUBMODE_LAYOUT = "is_editing_submode_layout"
        const val EXTRA_CURRENT_SUBMODE_LABEL = "current_submode_label"
        const val EXTRA_HAS_MULTI_SUBMODE_SUPPORT = "has_multi_submode_support"
        const val EXTRA_AVAILABLE_LAYOUT_TARGETS = "available_layout_targets"
        const val EXTRA_LOCK_TYPE_SELECTION = "lock_type_selection"
        const val EXTRA_DISABLE_WEIGHT_EDITING = "disable_weight_editing"
        const val EXTRA_COMPOSE_OVERRIDE_EDITOR_MODE = "compose_override_editor_mode"
        const val EXTRA_HAS_INITIAL_COMPOSE_OVERRIDE = "has_initial_compose_override"
        const val EXTRA_FIXED_TYPE = "fixed_type"
        const val EXTRA_TITLE_OVERRIDE = "title_override"
        private const val EXTRA_BASE_KEY_COLOR_DATA = "base_key_color_data"

        const val EXTRA_RESULT_ACTION = "result_action"
        const val EXTRA_RESULT_KEY_DATA = "result_key_data"

        const val RESULT_ACTION_SAVE = "save"
        const val RESULT_ACTION_DELETE = "delete"

        @JvmStatic
        @Suppress("UNCHECKED_CAST")
        fun toSerializableMap(input: Map<String, Any?>): LinkedHashMap<String, Any?> {
            return normalizeValue(input) as LinkedHashMap<String, Any?>
        }

        private fun normalizeValue(value: Any?): Any? {
            return when (value) {
                is Map<*, *> -> {
                    val normalized = LinkedHashMap<String, Any?>()
                    value.forEach { (k, v) ->
                        val key = k?.toString() ?: return@forEach
                        normalized[key] = normalizeValue(v)
                    }
                    normalized
                }
                is List<*> -> {
                    val normalized = ArrayList<Any?>()
                    value.forEach { item -> normalized.add(normalizeValue(item)) }
                    normalized
                }
                is String, is Number, is Boolean, null -> value
                else -> value.toString()
            }
        }

        @Suppress("DEPRECATION")
        private inline fun <reified T : Serializable> serializableExtraCompat(intent: Intent, key: String): T? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getSerializableExtra(key, T::class.java)
            } else {
                intent.getSerializableExtra(key) as? T
            }
        }
    }
}
