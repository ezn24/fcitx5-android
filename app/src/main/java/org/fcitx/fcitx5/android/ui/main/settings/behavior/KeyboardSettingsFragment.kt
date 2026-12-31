/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.compose.ComposeSettingsFragment
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup
import org.fcitx.fcitx5.android.ui.compose.SettingsGroupScope
import org.fcitx.fcitx5.android.ui.compose.SettingsPage
import org.fcitx.fcitx5.android.ui.compose.SettingsRow
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.ui.main.settings.behavior.webeditor.ImeWebEditorBridgeServer
import org.fcitx.fcitx5.android.utils.navigateWithAnim

class KeyboardSettingsFragment : ComposeSettingsFragment() {

    private fun SettingsGroupScope.category(
        @StringRes title: Int,
        summary: String? = null,
        route: SettingsRoute
    ) = row { shape ->
        SettingsRow(
            shape = shape,
            title = stringResource(title),
            summary = summary,
            onClick = { navigateWithAnim(route) }
        )
    }

    /** Bumps every time the page is resumed, so the web editor indicator is re-read. */
    @Composable
    private fun rememberResumeCount(): Int {
        var count by remember { mutableIntStateOf(0) }
        val owner = LocalLifecycleOwner.current
        DisposableEffect(owner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) count++
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
        return count
    }

    @Composable
    override fun Content() {
        @Suppress("UNUSED_VARIABLE") val resumed = rememberResumeCount()
        val editorsSummary = if (ImeWebEditorBridgeServer.currentSession() != null) {
            stringResource(R.string.web_editor_bridge_running_indicator)
        } else null
        SettingsPage {
            SettingsGroup {
                category(
                    R.string.keyboard_category_layout,
                    route = SettingsRoute.KeyboardGroup(KeyboardGroupFragment.GROUP_LAYOUT)
                )
                category(
                    R.string.keyboard_category_behavior,
                    route = SettingsRoute.KeyboardGroup(KeyboardGroupFragment.GROUP_BEHAVIOR)
                )
                category(
                    R.string.keyboard_category_feedback,
                    route = SettingsRoute.KeyboardGroup(KeyboardGroupFragment.GROUP_FEEDBACK)
                )
                category(
                    R.string.keyboard_category_toolbar,
                    route = SettingsRoute.KeyboardGroup(KeyboardGroupFragment.GROUP_TOOLBAR)
                )
                category(
                    R.string.keyboard_category_editors,
                    summary = editorsSummary,
                    route = SettingsRoute.KeyboardGroup(KeyboardGroupFragment.GROUP_EDITORS)
                )
            }
        }
    }
}
