/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior.dialog

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class DisplayRowState(mode: String, value: String) {
    var mode by mutableStateOf(mode)
    var value by mutableStateOf(value)
}

/** Compose state for the displayText editor (single line, or per-input-mode rows). */
class DisplayTextState(
    modeSpecific: Boolean = false,
    simple: String = "",
    rows: List<Pair<String, String>> = emptyList()
) {
    var modeSpecific by mutableStateOf(modeSpecific)
    var simple by mutableStateOf(simple)
    val rows = mutableStateListOf<DisplayRowState>().also { list ->
        rows.forEach { list.add(DisplayRowState(it.first, it.second)) }
    }

    fun toForm() = DisplayTextForm(
        modeSpecific = modeSpecific,
        simpleEdit = if (modeSpecific) null else simple,
        simpleValue = simple,
        rows = rows.map { it.mode to it.value }
    )
}

/** All text/selection state of the key editor form; replaced wholesale on rebuild. */
class KeyFormState {
    var rowHeight by mutableStateOf("")

    var aMain by mutableStateOf("")
    var aAlt by mutableStateOf("")
    var aWeight by mutableStateOf("")
    var aDisplay by mutableStateOf(DisplayTextState())

    var lsLabel by mutableStateOf("")
    var lsTargetIdx by mutableStateOf(0)
    var lsWeight by mutableStateOf("")

    var symLabel by mutableStateOf("")
    var symWeight by mutableStateOf("")

    var mLabel by mutableStateOf("")
    var mAlt by mutableStateOf("")
    var mLongPress by mutableStateOf("")
    var mWeight by mutableStateOf("")
    var mDisplay by mutableStateOf(DisplayTextState())

    var npLabel by mutableStateOf("")
    var npIdx by mutableStateOf(0)

    var simpleWeight by mutableStateOf("")
    var swipeLabel by mutableStateOf("")
}
