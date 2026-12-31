/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior.dialog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks the key JSON produced by the key editor. Expectations were derived from the
 * original View implementation (buildDraftKeyData / validateAndSave) before it was
 * moved here, so any UI rewrite that feeds [KeyEditorLogic] keeps the saved layout stable.
 */
class KeyEditorLogicTest {

    private val tapMacro = listOf(mapOf("type" to "tap", "keys" to listOf(mapOf("fcitx" to "a"))))

    // ---- parsing

    @Test fun weightAcceptsZeroToOne() {
        assertEquals(0f, KeyEditorLogic.parseWeight("0")!!, 0f)
        assertEquals(0.5f, KeyEditorLogic.parseWeight("0.5")!!, 0f)
        assertEquals(1f, KeyEditorLogic.parseWeight("1")!!, 0f)
    }

    @Test fun weightRejectsOutOfRangeAndGarbage() {
        assertNull(KeyEditorLogic.parseWeight("1.01"))
        assertNull(KeyEditorLogic.parseWeight("-0.1"))
        assertNull(KeyEditorLogic.parseWeight("abc"))
        assertNull(KeyEditorLogic.parseWeight(""))
        assertNull(KeyEditorLogic.parseWeight(null))
    }

    @Test fun rowHeightRange() {
        assertEquals(1f, KeyEditorLogic.parseRowHeightPercent("1")!!, 0f)
        assertEquals(100f, KeyEditorLogic.parseRowHeightPercent(" 100 ")!!, 0f)
        assertNull(KeyEditorLogic.parseRowHeightPercent("0.5"))
        assertNull(KeyEditorLogic.parseRowHeightPercent("101"))
        assertNull(KeyEditorLogic.parseRowHeightPercent("null"))
        assertNull(KeyEditorLogic.parseRowHeightPercent("NULL"))
        assertNull(KeyEditorLogic.parseRowHeightPercent(""))
        assertNull(KeyEditorLogic.parseRowHeightPercent(null))
    }

    // ---- validation

    @Test fun alphabetRequiresSingleCharMainAndAlt() {
        fun v(main: String?, alt: String?) =
            KeyEditorLogic.validate(KeyEditorForm("AlphabetKey", alphabetMain = main, alphabetAlt = alt)).error
        assertEquals(KeyEditorError.ALPHABET_MAIN_REQUIRED, v("", "b"))
        assertEquals(KeyEditorError.ALPHABET_MAIN_REQUIRED, v("  ", "b"))
        assertEquals(KeyEditorError.ALPHABET_MAIN_REQUIRED, v(null, "b"))
        assertEquals(KeyEditorError.ALPHABET_ALT_REQUIRED, v("a", ""))
        assertEquals(KeyEditorError.ALPHABET_MAIN_LENGTH_INVALID, v("ab", "b"))
        assertEquals(KeyEditorError.ALPHABET_ALT_LENGTH_INVALID, v("a", "bc"))
        assertNull(v("a", "b"))
        assertNull(v(" a ", " b "))
    }

    @Test fun macroRequiresLabel() {
        assertEquals(
            KeyEditorError.MACRO_LABEL_REQUIRED,
            KeyEditorLogic.validate(KeyEditorForm("MacroKey", macroLabel = "  ")).error
        )
        assertNull(KeyEditorLogic.validate(KeyEditorForm("MacroKey", macroLabel = "x")).error)
    }

    @Test fun macroLongPressNoticeOnlyWhenStepsWithoutLabel() {
        val noLabel = KeyEditorLogic.validate(
            KeyEditorForm("MacroKey", macroLabel = "x", macroLongPressSteps = tapMacro)
        )
        assertTrue(noLabel.longPressLabelNotice)
        assertNull(noLabel.error)
        val withLabel = KeyEditorLogic.validate(
            KeyEditorForm("MacroKey", macroLabel = "x", macroLongPressLabel = "L", macroLongPressSteps = tapMacro)
        )
        assertFalse(withLabel.longPressLabelNotice)
        val noSteps = KeyEditorLogic.validate(KeyEditorForm("MacroKey", macroLabel = "x"))
        assertFalse(noSteps.longPressLabelNotice)
    }

    @Test fun noticeIsKeptWhenRowHeightAlsoFails() {
        val r = KeyEditorLogic.validate(
            KeyEditorForm("MacroKey", macroLabel = "x", macroLongPressSteps = tapMacro, rowHeightPercent = "500")
        )
        assertEquals(KeyEditorError.ROW_HEIGHT_INVALID, r.error)
        assertTrue(r.longPressLabelNotice)
    }

    @Test fun noNoticeWhenEarlierErrorReturns() {
        val r = KeyEditorLogic.validate(
            KeyEditorForm("MacroKey", macroLabel = "", macroLongPressSteps = tapMacro)
        )
        assertEquals(KeyEditorError.MACRO_LABEL_REQUIRED, r.error)
        assertFalse(r.longPressLabelNotice)
    }

    @Test fun rowHeightValidatedUnlessComposeOverrideMode() {
        assertEquals(
            KeyEditorError.ROW_HEIGHT_INVALID,
            KeyEditorLogic.validate(KeyEditorForm("SpaceKey", rowHeightPercent = "0")).error
        )
        assertNull(KeyEditorLogic.validate(KeyEditorForm("SpaceKey", rowHeightPercent = "")).error)
        assertNull(
            KeyEditorLogic.validate(
                KeyEditorForm("SpaceKey", rowHeightPercent = "0", composeOverrideEditorMode = true)
            ).error
        )
    }

    // ---- saved map: alphabet

    @Test fun alphabetSaved() {
        val form = KeyEditorForm(
            "AlphabetKey", alphabetMain = "a", alphabetAlt = "1", alphabetWeight = "0.1",
            alphabetDisplayText = DisplayTextForm(simpleEdit = " A ")
        )
        val saved = KeyEditorLogic.buildSaved(form)
        assertEquals(listOf("type", "main", "alt", "weight", "displayText"), saved.keys.toList())
        assertEquals("a", saved["main"])
        assertEquals("1", saved["alt"])
        assertEquals(0.1f, saved["weight"])
        assertEquals("A", saved["displayText"])
    }

    @Test fun alphabetSavedKeepsUntrimmedMainAlt() {
        val saved = KeyEditorLogic.buildSaved(KeyEditorForm("AlphabetKey", alphabetMain = " a", alphabetAlt = "1 "))
        assertEquals(" a", saved["main"])
        assertEquals("1 ", saved["alt"])
    }

    @Test fun alphabetDraftOmitsEmptyMainAlt_savedKeepsThem() {
        val form = KeyEditorForm("AlphabetKey")
        assertEquals(mapOf<String, Any?>("type" to "AlphabetKey"), KeyEditorLogic.buildDraft(form))
        val saved = KeyEditorLogic.buildSaved(form)
        assertEquals("", saved["main"])
        assertEquals("", saved["alt"])
    }

    @Test fun displayTextModeSpecificTrimsAndSkipsBlankRows() {
        val form = KeyEditorForm(
            "AlphabetKey", alphabetMain = "a", alphabetAlt = "1",
            alphabetDisplayText = DisplayTextForm(
                modeSpecific = true,
                rows = listOf(" pinyin " to " Q ", "" to "x", "en" to "  ", "zh" to "中")
            )
        )
        assertEquals(mapOf("pinyin" to "Q", "zh" to "中"), KeyEditorLogic.buildSaved(form)["displayText"])
    }

    @Test fun displayTextModeSpecificAllBlankOmitsKey() {
        val form = KeyEditorForm(
            "AlphabetKey", alphabetMain = "a", alphabetAlt = "1",
            alphabetDisplayText = DisplayTextForm(modeSpecific = true, rows = listOf("" to ""))
        )
        assertFalse(KeyEditorLogic.buildSaved(form).containsKey("displayText"))
    }

    @Test fun displayTextSimpleFallsBackToStoredValueWhenNoEditor() {
        val form = KeyEditorForm(
            "AlphabetKey", alphabetMain = "a", alphabetAlt = "1",
            alphabetDisplayText = DisplayTextForm(simpleEdit = null, simpleValue = "  v ")
        )
        assertEquals("v", KeyEditorLogic.buildSaved(form)["displayText"])
    }

    @Test fun displayTextBlankEditorOverridesStoredValue() {
        val form = KeyEditorForm(
            "AlphabetKey", alphabetMain = "a", alphabetAlt = "1",
            alphabetDisplayText = DisplayTextForm(simpleEdit = "  ", simpleValue = "old")
        )
        assertFalse(KeyEditorLogic.buildSaved(form).containsKey("displayText"))
    }

    @Test fun weightIgnoredWhenWeightEditingDisabled() {
        val form = KeyEditorForm(
            "AlphabetKey", alphabetMain = "a", alphabetAlt = "1", alphabetWeight = "0.5",
            disableWeightEditing = true
        )
        assertFalse(KeyEditorLogic.buildSaved(form).containsKey("weight"))
    }

    @Test fun invalidWeightIsDropped() {
        val form = KeyEditorForm("SpaceKey", simpleWeight = "2")
        assertFalse(KeyEditorLogic.buildSaved(form).containsKey("weight"))
    }

    // ---- layout switch / symbol / numpad

    @Test fun layoutSwitchDefaultsAndOrder() {
        val saved = KeyEditorLogic.buildSaved(
            KeyEditorForm(
                "LayoutSwitchKey", layoutSwitchLabel = "", layoutSwitchTarget = "Sym",
                nonMacroSwipeLabel = " s ", layoutSwitchWeight = "0.2", nonMacroSwipeSteps = tapMacro
            )
        )
        assertEquals(
            listOf("type", "label", "subLabel", "swipeLabel", "weight", "swipe"),
            saved.keys.toList()
        )
        assertEquals("?123", saved["label"])
        assertEquals("Sym", saved["subLabel"])
        assertEquals("s", saved["swipeLabel"])
        assertEquals(mapOf("macro" to tapMacro), saved["swipe"])
    }

    @Test fun layoutSwitchEmptyTargetOmitsSubLabel() {
        val saved = KeyEditorLogic.buildSaved(
            KeyEditorForm("LayoutSwitchKey", layoutSwitchLabel = "x", layoutSwitchTarget = "")
        )
        assertFalse(saved.containsKey("subLabel"))
    }

    @Test fun symbolDefaultLabelIsDot() {
        assertEquals(".", KeyEditorLogic.buildSaved(KeyEditorForm("SymbolKey", symbolLabel = ""))["label"])
        assertEquals(",", KeyEditorLogic.buildSaved(KeyEditorForm("SymbolKey", symbolLabel = ","))["label"])
    }

    @Test fun numPadDefaultsAndSym() {
        val saved = KeyEditorLogic.buildSaved(
            KeyEditorForm("NumPadKey", numPadLabel = "", numPadSym = 7, simpleWeight = "0.3")
        )
        assertEquals(listOf("type", "label", "sym", "weight"), saved.keys.toList())
        assertEquals("0", saved["label"])
        assertEquals(7, saved["sym"])
    }

    @Test fun numPadWithoutSpinnerHasNoSym() {
        assertFalse(KeyEditorLogic.buildSaved(KeyEditorForm("NumPadKey", numPadLabel = "1")).containsKey("sym"))
    }

    // ---- macro key

    @Test fun macroSavedAddsDefaultTapMacro() {
        val saved = KeyEditorLogic.buildSaved(KeyEditorForm("MacroKey", macroLabel = "M"))
        assertEquals(
            mapOf("macro" to listOf(mapOf("type" to "text", "text" to ""))),
            saved["tap"]
        )
    }

    @Test fun macroDraftHasNoDefaultTapMacro() {
        assertFalse(KeyEditorLogic.buildDraft(KeyEditorForm("MacroKey", macroLabel = "M")).containsKey("tap"))
    }

    @Test fun macroFullOrderAndContent() {
        val saved = KeyEditorLogic.buildSaved(
            KeyEditorForm(
                "MacroKey", macroLabel = "M", macroAltLabel = "A", macroLongPressLabel = "L",
                macroWeight = "0.4",
                macroDisplayText = DisplayTextForm(simpleEdit = "D"),
                macroTapSteps = tapMacro, macroSwipeSteps = tapMacro, macroLongPressSteps = tapMacro
            )
        )
        assertEquals(
            listOf("type", "label", "altLabel", "longPressLabel", "weight", "displayText", "tap", "swipe", "longPress"),
            saved.keys.toList()
        )
        assertEquals(mapOf("macro" to tapMacro), saved["tap"])
        assertEquals(mapOf("macro" to tapMacro), saved["swipe"])
        assertEquals(mapOf("macro" to tapMacro), saved["longPress"])
    }

    @Test fun macroAltAndLongPressLabelsKeptUntrimmed() {
        val saved = KeyEditorLogic.buildSaved(
            KeyEditorForm("MacroKey", macroLabel = " M ", macroAltLabel = " A ", macroLongPressLabel = " L ")
        )
        assertEquals(" M ", saved["label"])
        assertEquals(" A ", saved["altLabel"])
        assertEquals(" L ", saved["longPressLabel"])
    }

    // ---- simple keys

    @Test fun capsReturnBackspaceHaveSwipeAndWeight() {
        for (type in listOf("CapsKey", "ReturnKey", "BackspaceKey")) {
            val saved = KeyEditorLogic.buildSaved(
                KeyEditorForm(type, nonMacroSwipeLabel = "w", simpleWeight = "0.1", nonMacroSwipeSteps = tapMacro)
            )
            assertEquals(listOf("type", "swipeLabel", "weight", "swipe"), saved.keys.toList())
        }
    }

    @Test fun commaLanguageSpaceMiniSpaceOnlyWeight() {
        for (type in listOf("CommaKey", "LanguageKey", "SpaceKey", "MiniSpaceKey")) {
            val saved = KeyEditorLogic.buildSaved(
                KeyEditorForm(type, simpleWeight = "0.1", nonMacroSwipeLabel = "ignored", nonMacroSwipeSteps = tapMacro)
            )
            assertEquals(listOf("type", "weight"), saved.keys.toList())
        }
    }

    @Test fun unknownTypeOnlyKeepsType() {
        assertEquals(mapOf<String, Any?>("type" to "Mystery"), KeyEditorLogic.buildSaved(KeyEditorForm("Mystery")))
    }

    // ---- common trailing fields

    @Test fun rowHeightAppendedAfterTypeFields() {
        val saved = KeyEditorLogic.buildSaved(KeyEditorForm("SpaceKey", simpleWeight = "0.1", rowHeightPercent = "50"))
        assertEquals(listOf("type", "weight", "rowHeightPercent"), saved.keys.toList())
        assertEquals(50f, saved["rowHeightPercent"])
    }

    @Test fun composeOverrideModeSkipsRowHeightAndAddsIndependentColor() {
        val override = mapOf<String, Any?>("main" to "x")
        val saved = KeyEditorLogic.buildSaved(
            KeyEditorForm(
                "SpaceKey", composeOverrideEditorMode = true, independentColor = true,
                composeOverride = override, rowHeightPercent = "50"
            )
        )
        assertEquals(listOf("type", "composeOverride", "independentColor"), saved.keys.toList())
        assertEquals(true, saved["independentColor"])
        assertEquals(override, saved["composeOverride"])
    }

    @Test fun draftAndSavedAgreeOnceAllRequiredFieldsPresent() {
        val form = KeyEditorForm(
            "AlphabetKey", alphabetMain = "a", alphabetAlt = "1", alphabetWeight = "0.2",
            alphabetDisplayText = DisplayTextForm(simpleEdit = "A"), rowHeightPercent = "40"
        )
        assertEquals(KeyEditorLogic.buildDraft(form), KeyEditorLogic.buildSaved(form))
    }
}
