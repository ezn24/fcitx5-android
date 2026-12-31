/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.data.keyboard

import android.util.AtomicFile
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.input.popup.EmojiModifier
import org.fcitx.fcitx5.android.utils.appContext
import java.io.File

/**
 * The English engine lives in native code and cannot read the skin tone preference, so the
 * preferred tone is applied here with the same rules as the emoji picker. The result is a
 * derived copy of the English emoji dictionary that the engine prefers when it exists.
 * With the default tone no copy is kept and the engine reads the dictionary as is.
 */
internal object EnglishEmojiTone {
    private const val fileName = "emoji_keywords_toned.tsv"
    private val dir = File(appContext.getExternalFilesDir(null)!!, "data/androidkeyboard")
    private val tonedFile get() = File(dir, fileName)
    private val customFile get() = File(dir, "emoji_keywords.tsv")

    /** Identifies what the derived copy was built from, so a stale copy is detected. */
    private fun stamp(tone: EmojiModifier.SkinTone): String {
        val custom = customFile
        val source = if (custom.isFile) "custom:${custom.lastModified()}" else {
            val installed = runCatching {
                appContext.packageManager.getPackageInfo(appContext.packageName, 0).lastUpdateTime
            }.getOrDefault(0L)
            "bundled:$installed"
        }
        return "#tone=${tone.name};source=$source"
    }

    @Synchronized
    fun sync() {
        val tone = AppPrefs.getInstance().symbols.defaultEmojiSkinTone.getValue()
        if (tone == EmojiModifier.SkinTone.Default || !EmojiModifier.isSupported()) {
            tonedFile.delete()
            return
        }
        val expected = stamp(tone)
        val current = tonedFile.takeIf { it.isFile }?.bufferedReader()?.use { it.readLine() }
        if (current == expected) return
        val atomic = AtomicFile(tonedFile)
        dir.mkdirs()
        val output = atomic.startWrite()
        try {
            val writer = output.bufferedWriter()
            writer.append(expected).append('\n')
            val cache = HashMap<String, String>()
            EnglishEmojiDictionary.load().forEach { entry ->
                val emoji = cache.getOrPut(entry.emoji) { EmojiModifier.getPreferredTone(entry.emoji, tone) }
                writer.append(entry.keyword).append('\t').append(emoji).append('\n')
            }
            writer.flush()
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
    }
}
