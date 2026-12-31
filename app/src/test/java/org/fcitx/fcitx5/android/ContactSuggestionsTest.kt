/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android

import org.fcitx.fcitx5.android.input.ContactSuggestions
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactSuggestionsTest {
    @Test
    fun exactMatchesPrecedePrefixes() {
        val names = listOf("Anna", "Anne", "Annie", "Ann").map {
            ContactSuggestions.Name(it, ContactSuggestions.normalize(it), null)
        }
        assertEquals(listOf("Ann", "Anna", "Anne"), ContactSuggestions.match(names, "ANN", false))
        assertEquals(emptyList<String>(), ContactSuggestions.match(names, "a", false))
        assertEquals(emptyList<String>(), ContactSuggestions.match(names, "ann@", false))
    }

    @Test
    fun pinyinMatchesOnlyInChineseMode() {
        val names = listOf(ContactSuggestions.Name("張偉", "", "zhangwei"))
        assertEquals(listOf("張偉"), ContactSuggestions.match(names, "zhang'wei", true))
        assertEquals(emptyList<String>(), ContactSuggestions.match(names, "zhang", false))
    }

    @Test
    fun initialsMatchOnlyInChineseMode() {
        assertEquals("xm", ContactSuggestions.initialsOf("xiao'ming"))
        val names = listOf(
            ContactSuggestions.Name("小明", "", "xiaoming", "xm"),
            ContactSuggestions.Name("徐萌", "", "xumeng", "xm"),
            ContactSuggestions.Name("王芳", "", "wangfang", "wf")
        )
        assertEquals(listOf("小明", "徐萌"), ContactSuggestions.match(names, "xm", true))
        assertEquals(listOf("王芳"), ContactSuggestions.match(names, "wf", true))
        assertEquals(emptyList<String>(), ContactSuggestions.match(names, "xm", false))
    }
}
