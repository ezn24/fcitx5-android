/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.Contacts
import androidx.core.content.ContextCompat
import org.fcitx.fcitx5.android.data.pinyin.EmojiPinyinConverter
import java.util.Locale

internal object ContactSuggestions {
    data class Name(
        val display: String,
        val latin: String,
        val pinyin: String?,
        val initials: String? = null
    )

    @Volatile
    private var cachedConverter: EmojiPinyinConverter? = null

    /** The pinyin table is 250 KB; read it once instead of on every contacts change. */
    private fun converter(context: Context): EmojiPinyinConverter = cachedConverter ?: synchronized(this) {
        cachedConverter ?: context.applicationContext.assets.open("emoji/hanzi-pinyin.bin")
            .use(EmojiPinyinConverter::load)
            .also { cachedConverter = it }
    }

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun load(context: Context): List<Name> {
        if (!hasPermission(context)) return emptyList()
        val converter = converter(context)
        val column = Contacts.DISPLAY_NAME_PRIMARY
        return context.contentResolver.query(Contacts.CONTENT_URI, arrayOf(column), null, null, null)
            ?.use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) {
                        cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }.sorted().map {
                    val syllables = converter.convert(it)
                    Name(it, normalize(it), syllables?.let(::normalize), syllables?.let(::initialsOf))
                }
            }.orEmpty()
    }

    /** "xiao'ming" -> "xm" */
    fun initialsOf(syllables: String) =
        syllables.split('\'').mapNotNull { it.firstOrNull { c -> c in 'a'..'z' } }.joinToString("")

    fun normalize(text: String) = text.lowercase(Locale.ROOT).filter { it in 'a'..'z' }

    fun match(names: List<Name>, raw: String, pinyin: Boolean): List<String> {
        if (raw.any { it !in 'a'..'z' && it !in 'A'..'Z' && it != '\'' && it != ' ' }) return emptyList()
        val query = normalize(raw)
        if (query.length < 2) return emptyList()
        val exact = ArrayList<String>(3)
        val prefix = ArrayList<String>(3)
        for (name in names) {
            val key = if (pinyin) name.pinyin ?: name.latin else name.latin
            val initials = if (pinyin) name.initials else null
            if (key == query || initials == query) {
                exact.add(name.display)
                if (exact.size == 3) break
            } else if (prefix.size < 3 &&
                (key.startsWith(query) || initials?.startsWith(query) == true)
            ) {
                prefix.add(name.display)
            }
        }
        return (exact + prefix).take(3)
    }
}
