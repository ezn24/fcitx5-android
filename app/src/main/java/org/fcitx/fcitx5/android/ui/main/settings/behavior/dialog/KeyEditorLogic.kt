/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior.dialog

/**
 * Android-free core of the key editor: turns plain form values into the key JSON map,
 * and validates them. Both the legacy View form and the Compose form feed this, so the
 * saved layout data cannot drift between the two.
 *
 * `null` text means "this widget does not exist for the current key type".
 */
data class DisplayTextForm(
    val modeSpecific: Boolean = false,
    /** Text of the single-line editor, or null when that editor is not shown. */
    val simpleEdit: String? = null,
    val simpleValue: String = "",
    /** (mode, value) rows of the mode-specific editor. */
    val rows: List<Pair<String, String>> = emptyList()
)

data class KeyEditorForm(
    val type: String,
    val disableWeightEditing: Boolean = false,
    val composeOverrideEditorMode: Boolean = false,
    val independentColor: Boolean = false,
    /** Already serialized composeOverride map, if any. */
    val composeOverride: Map<String, Any?>? = null,
    val rowHeightPercent: String? = null,

    val alphabetMain: String? = null,
    val alphabetAlt: String? = null,
    val alphabetWeight: String? = null,
    val alphabetDisplayText: DisplayTextForm = DisplayTextForm(),

    val layoutSwitchLabel: String? = null,
    /** Value of the selected switch target option, or null when no spinner. */
    val layoutSwitchTarget: String? = null,
    val layoutSwitchWeight: String? = null,

    val symbolLabel: String? = null,
    val symbolWeight: String? = null,

    val macroLabel: String? = null,
    val macroDisplayText: DisplayTextForm = DisplayTextForm(),
    val macroAltLabel: String? = null,
    val macroLongPressLabel: String? = null,
    val macroWeight: String? = null,
    val macroTapSteps: List<Any> = emptyList(),
    val macroSwipeSteps: List<Any> = emptyList(),
    val macroLongPressSteps: List<Any> = emptyList(),

    val numPadLabel: String? = null,
    /** sym of the selected numpad option, or null when no spinner. */
    val numPadSym: Int? = null,

    val simpleWeight: String? = null,
    val nonMacroSwipeLabel: String? = null,
    val nonMacroSwipeSteps: List<Any> = emptyList()
)

enum class KeyEditorError {
    ALPHABET_MAIN_REQUIRED,
    ALPHABET_ALT_REQUIRED,
    ALPHABET_MAIN_LENGTH_INVALID,
    ALPHABET_ALT_LENGTH_INVALID,
    MACRO_LABEL_REQUIRED,
    ROW_HEIGHT_INVALID
}

data class KeyEditorValidation(
    val error: KeyEditorError? = null,
    /** Show the "long press label falls back" notice (non-blocking). */
    val longPressLabelNotice: Boolean = false
)

object KeyEditorLogic {

    fun parseWeight(text: String?): Float? {
        val weight = text?.toFloatOrNull()
        return weight?.takeIf { it in 0.0f..1.0f }
    }

    fun parseRowHeightPercent(text: String?): Float? {
        val value = text?.trim()
            ?.takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }
            ?.toFloatOrNull()
        return value?.takeIf { it in 1f..100f }
    }

    fun validate(form: KeyEditorForm): KeyEditorValidation {
        if (form.type == "AlphabetKey") {
            val main = form.alphabetMain?.trim().orEmpty()
            val alt = form.alphabetAlt?.trim().orEmpty()
            if (main.isEmpty()) return KeyEditorValidation(KeyEditorError.ALPHABET_MAIN_REQUIRED)
            if (alt.isEmpty()) return KeyEditorValidation(KeyEditorError.ALPHABET_ALT_REQUIRED)
            if (main.length != 1) return KeyEditorValidation(KeyEditorError.ALPHABET_MAIN_LENGTH_INVALID)
            if (alt.length != 1) return KeyEditorValidation(KeyEditorError.ALPHABET_ALT_LENGTH_INVALID)
        }
        var notice = false
        if (form.type == "MacroKey") {
            if (form.macroLabel?.trim().orEmpty().isEmpty()) {
                return KeyEditorValidation(KeyEditorError.MACRO_LABEL_REQUIRED)
            }
            val longPressLabel = form.macroLongPressLabel?.trim().orEmpty()
            if (form.macroLongPressSteps.isNotEmpty() && longPressLabel.isEmpty()) notice = true
        }
        if (!form.composeOverrideEditorMode) {
            val raw = form.rowHeightPercent?.trim().orEmpty()
            if (raw.isNotEmpty() && parseRowHeightPercent(raw) == null) {
                return KeyEditorValidation(KeyEditorError.ROW_HEIGHT_INVALID, notice)
            }
        }
        return KeyEditorValidation(null, notice)
    }

    private fun MutableMap<String, Any?>.putDisplayText(form: DisplayTextForm) {
        if (form.modeSpecific) {
            val map = mutableMapOf<String, String>()
            form.rows.forEach { (mode, value) ->
                val m = mode.trim()
                val v = value.trim()
                if (m.isNotEmpty() && v.isNotEmpty()) map[m] = v
            }
            if (map.isNotEmpty()) this["displayText"] = map
        } else {
            val text = form.simpleEdit?.trim() ?: form.simpleValue.trim()
            if (text.isNotEmpty()) this["displayText"] = text
        }
    }

    private fun MutableMap<String, Any?>.putWeight(form: KeyEditorForm, raw: String?) {
        if (!form.disableWeightEditing) parseWeight(raw)?.let { this["weight"] = it }
    }

    private fun MutableMap<String, Any?>.putNonMacroSwipe(form: KeyEditorForm) {
        val swipeLabel = form.nonMacroSwipeLabel?.trim().orEmpty()
        if (swipeLabel.isNotEmpty()) this["swipeLabel"] = swipeLabel
    }

    private fun MutableMap<String, Any?>.putNonMacroSwipeSteps(form: KeyEditorForm) {
        if (form.nonMacroSwipeSteps.isNotEmpty()) {
            this["swipe"] = mapOf("macro" to form.nonMacroSwipeSteps)
        }
    }

    /**
     * @param forSave true: the final map written back to the layout (always-present
     * fields, default macro tap). false: the draft used for change detection.
     */
    private fun build(form: KeyEditorForm, forSave: Boolean): MutableMap<String, Any?> {
        val out = mutableMapOf<String, Any?>()
        out["type"] = form.type
        when (form.type) {
            "AlphabetKey" -> {
                val main = form.alphabetMain.orEmpty()
                val alt = form.alphabetAlt.orEmpty()
                if (forSave || main.isNotEmpty()) out["main"] = main
                if (forSave || alt.isNotEmpty()) out["alt"] = alt
                out.putWeight(form, form.alphabetWeight)
                out.putDisplayText(form.alphabetDisplayText)
            }
            "LayoutSwitchKey" -> {
                val label = form.layoutSwitchLabel?.ifEmpty { "?123" }.orEmpty()
                if (forSave || label.isNotEmpty()) out["label"] = label
                val target = form.layoutSwitchTarget.orEmpty()
                if (target.isNotEmpty()) out["subLabel"] = target
                out.putNonMacroSwipe(form)
                out.putWeight(form, form.layoutSwitchWeight)
                out.putNonMacroSwipeSteps(form)
            }
            "SymbolKey" -> {
                val label = form.symbolLabel?.ifEmpty { "." }.orEmpty()
                if (forSave || label.isNotEmpty()) out["label"] = label
                out.putNonMacroSwipe(form)
                out.putWeight(form, form.symbolWeight)
                out.putNonMacroSwipeSteps(form)
            }
            "MacroKey" -> {
                val label = form.macroLabel.orEmpty()
                if (forSave || label.isNotEmpty()) out["label"] = label
                val alt = form.macroAltLabel.orEmpty()
                if (alt.isNotEmpty()) out["altLabel"] = alt
                val longPress = form.macroLongPressLabel.orEmpty()
                if (longPress.isNotEmpty()) out["longPressLabel"] = longPress
                out.putWeight(form, form.macroWeight)
                out.putDisplayText(form.macroDisplayText)
                if (form.macroTapSteps.isNotEmpty()) {
                    out["tap"] = mapOf("macro" to form.macroTapSteps)
                } else if (forSave) {
                    out["tap"] = mapOf("macro" to listOf(mapOf("type" to "text", "text" to "")))
                }
                if (form.macroSwipeSteps.isNotEmpty()) {
                    out["swipe"] = mapOf("macro" to form.macroSwipeSteps)
                }
                if (form.macroLongPressSteps.isNotEmpty()) {
                    out["longPress"] = mapOf("macro" to form.macroLongPressSteps)
                }
            }
            "CapsKey", "ReturnKey", "BackspaceKey" -> {
                out.putNonMacroSwipe(form)
                out.putWeight(form, form.simpleWeight)
                out.putNonMacroSwipeSteps(form)
            }
            "CommaKey", "LanguageKey", "SpaceKey", "MiniSpaceKey" -> {
                out.putWeight(form, form.simpleWeight)
            }
            "NumPadKey" -> {
                val label = form.numPadLabel?.ifEmpty { "0" }.orEmpty()
                if (forSave || label.isNotEmpty()) out["label"] = label
                form.numPadSym?.let { out["sym"] = it }
                out.putWeight(form, form.simpleWeight)
            }
        }
        if (!form.composeOverrideEditorMode) {
            parseRowHeightPercent(form.rowHeightPercent)?.let { out["rowHeightPercent"] = it }
        }
        form.composeOverride?.let { out["composeOverride"] = it }
        if (form.composeOverrideEditorMode) out["independentColor"] = form.independentColor
        return out
    }

    fun buildDraft(form: KeyEditorForm): MutableMap<String, Any?> = build(form, forSave = false)

    fun buildSaved(form: KeyEditorForm): MutableMap<String, Any?> = build(form, forSave = true)
}
