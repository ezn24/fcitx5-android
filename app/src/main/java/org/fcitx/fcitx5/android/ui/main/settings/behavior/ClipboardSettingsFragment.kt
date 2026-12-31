/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.clipboardsync.ui.ClipboardSyncSettingsActivity
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ui.compose.ManagedComposeFragment
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup

class ClipboardSettingsFragment : ManagedComposeFragment(AppPrefs.getInstance().clipboard) {

    @Composable
    override fun ColumnScopeAfter() {
        val ctx = requireContext()
        SettingsGroup {
            action(
                title = stringResource(R.string.clipboard_sync_settings),
                summary = stringResource(R.string.clipboard_sync_settings_summary)
            ) {
                startActivity(Intent(ctx, ClipboardSyncSettingsActivity::class.java))
            }
        }
    }
}
