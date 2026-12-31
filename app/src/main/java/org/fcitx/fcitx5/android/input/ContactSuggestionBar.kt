/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.Keep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.theme.Theme

/**
 * The row of contact name suggestions under the toolbar. [InputView] only forwards preedit
 * changes to it and places [row] in its layout; everything else lives here.
 */
internal class ContactSuggestionBar(
    private val context: Context,
    theme: Theme,
    private val scope: CoroutineScope,
    private val host: Host
) {
    interface Host {
        /** The keyboard itself (not a picker or editor window) is showing and may host the row. */
        fun canShow(): Boolean

        fun currentImeName(): String

        fun commit(name: String)
    }

    private val enabledPref = AppPrefs.getInstance().keyboard.suggestContacts

    val row = LinearLayout(context).apply {
        id = View.generateViewId()
        gravity = Gravity.CENTER
        setBackgroundColor(theme.barColor)
        visibility = View.GONE
    }

    private var editorAllowed = false
    private var names: List<ContactSuggestions.Name>? = null
    private var load: Job? = null
    private var query = ""
    private var clientPreedit = ""
    private var panelPreedit = ""
    private var shownQuery = ""
    private var observing = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            names = null
            load?.cancel()
            load = null
            refresh()
        }
    }

    @Keep
    private val preferenceListener = ManagedPreference.OnChangeListener<Boolean> { _, _ -> refresh() }

    // At most three suggestions are shown, so the labels are created once and reused.
    private val labels = List(3) {
        TextView(context).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(theme.keyTextColor)
            isFocusable = true
            setOnClickListener {
                if (query == shownQuery && usable() && host.canShow()) {
                    val name = text.toString()
                    query = ""
                    refresh()
                    host.commit(name)
                }
            }
        }
    }

    fun attach() {
        enabledPref.registerOnChangeListener(preferenceListener)
    }

    fun release() {
        enabledPref.unregisterOnChangeListener(preferenceListener)
        clear()
    }

    /** A new editor was focused; suggestions are never offered for sensitive fields. */
    fun startInput(allowed: Boolean) {
        finishInput()
        editorAllowed = allowed
    }

    fun finishInput() {
        editorAllowed = false
        query = ""
        clientPreedit = ""
        panelPreedit = ""
        hideRow()
        if (!usableSetting()) clear()
    }

    fun onClientPreedit(text: String) {
        if (!usable()) return
        clientPreedit = text
        updateQuery()
    }

    fun onPanelPreedit(text: String) {
        if (!usable()) return
        panelPreedit = text
        updateQuery()
    }

    fun onImeChanged() {
        query = ""
        clientPreedit = ""
        panelPreedit = ""
        refresh()
    }

    fun hideRow() {
        row.removeAllViews()
        row.visibility = View.GONE
    }

    private fun usableSetting() = enabledPref.getValue() && ContactSuggestions.hasPermission(context)

    private fun usable() = editorAllowed && usableSetting()

    private fun updateQuery() {
        val text = panelPreedit.ifEmpty { clientPreedit }
        if (query == text) return
        query = text
        refresh()
    }

    fun refresh() {
        hideRow()
        if (!usableSetting()) {
            clear()
            return
        }
        if (!editorAllowed || !host.canShow()) return
        // Cheap checks first: this runs on every preedit change, and the IME lookup blocks on fcitx.
        val current = query
        if (ContactSuggestions.normalize(current).length < 2) return
        val ime = host.currentImeName()
        if (ime != "keyboard-us" && ime != "pinyin") return
        val loaded = names
        if (loaded == null) {
            startLoading()
            return
        }
        shownQuery = current
        ContactSuggestions.match(loaded, current, ime == "pinyin").forEachIndexed { index, name ->
            val label = labels[index]
            label.text = name
            row.addView(label, LinearLayout.LayoutParams(0, -1, 1f))
        }
        if (row.childCount > 0) row.visibility = View.VISIBLE
    }

    private fun startLoading() {
        if (load != null) return
        if (!observing) {
            try {
                context.contentResolver.registerContentObserver(
                    ContactsContract.AUTHORITY_URI, true, observer
                )
                observing = true
            } catch (_: SecurityException) {
                return
            }
        }
        load = scope.launch {
            delay(100)
            names = withContext(Dispatchers.IO) {
                try {
                    ContactSuggestions.load(context)
                } catch (_: SecurityException) {
                    emptyList()
                } catch (_: java.io.IOException) {
                    emptyList()
                }
            }
            load = null
            refresh()
        }
    }

    /** Drops the in-memory index and stops watching contacts. */
    private fun clear() {
        load?.cancel()
        load = null
        names = null
        hideRow()
        if (observing) {
            context.contentResolver.unregisterContentObserver(observer)
            observing = false
        }
    }
}
