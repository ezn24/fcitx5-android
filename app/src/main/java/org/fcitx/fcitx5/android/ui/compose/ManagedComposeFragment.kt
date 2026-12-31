/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.compose

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceProvider

/**
 * Compose counterpart of [org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceFragment]:
 * shows a provider's managed preferences, plus optional rows before and after them.
 */
abstract class ManagedComposeFragment(
    private val provider: ManagedPreferenceProvider
) : ComposeSettingsFragment() {

    /** Limit the page to these preference keys; null shows all of them. */
    protected open val keys: Set<String>? = null

    protected open val hooks: ManagedHooks get() = ManagedHooks()

    /** Extra groups drawn above the managed preferences. */
    @Composable
    protected open fun ColumnScopeBefore() {}

    /** Extra groups drawn below the managed preferences. */
    @Composable
    protected open fun ColumnScopeAfter() {}

    @Composable
    override fun Content() {
        SettingsPage {
            ColumnScopeBefore()
            SettingsGroupScopeHost(provider = provider, keys = keys, hooks = hooks)
            ColumnScopeAfter()
        }
    }

    override fun onStop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            lifecycleScope.launch(Dispatchers.IO) {
                AppPrefs.getInstance().syncToDeviceEncryptedStorage()
            }
        }
        super.onStop()
    }
}
