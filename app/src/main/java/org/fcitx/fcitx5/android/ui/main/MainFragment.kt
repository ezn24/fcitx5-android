/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.compose.ComposeSettingsFragment
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup
import org.fcitx.fcitx5.android.ui.compose.SettingsGroupScope
import org.fcitx.fcitx5.android.ui.compose.SettingsPage
import org.fcitx.fcitx5.android.ui.compose.SettingsRow
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.ui.main.settings.icon.IconThemeListActivity
import org.fcitx.fcitx5.android.utils.Const
import org.fcitx.fcitx5.android.utils.item
import org.fcitx.fcitx5.android.utils.navigateWithAnim

class MainFragment : ComposeSettingsFragment() {

    override fun onViewCreated(
        view: View, savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)
        // AboutMenuProvider is tied to viewLifecycleOwner, so the about menu items
        // are automatically shown when this Fragment is visible and removed when it's not
        requireActivity().addMenuProvider(
            AboutMenuProvider(), viewLifecycleOwner, Lifecycle.State.STARTED
        )
    }

    private inner class AboutMenuProvider : MenuProvider {
        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
            menu.item(R.string.faq) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Const.faqUrl)))
            }
            menu.item(R.string.developer) {
                navigateWithAnim(SettingsRoute.Developer)
            }
            menu.item(R.string.about) {
                navigateWithAnim(SettingsRoute.About)
            }
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean = false
    }

    private fun SettingsGroupScope.destination(
        @StringRes title: Int,
        @DrawableRes icon: Int,
        onClick: () -> Unit
    ) = row { shape ->
        SettingsRow(
            shape = shape,
            title = stringResource(title),
            icon = painterResource(icon),
            onClick = onClick
        )
    }

    private fun SettingsGroupScope.destination(
        @StringRes title: Int,
        @DrawableRes icon: Int,
        route: SettingsRoute
    ) = destination(title, icon) { navigateWithAnim(route) }

    @Composable
    override fun Content() {
        SettingsPage {
            SettingsGroup("Fcitx") {
                destination(R.string.global_options, R.drawable.ic_baseline_tune_24, SettingsRoute.GlobalConfig)
                destination(R.string.input_methods, R.drawable.ic_baseline_language_24, SettingsRoute.InputMethodList)
                destination(R.string.addons, R.drawable.ic_baseline_extension_24, SettingsRoute.AddonList)
            }
            SettingsGroup("Android") {
                destination(R.string.theme, R.drawable.ic_baseline_palette_24, SettingsRoute.Theme)
                destination(R.string.icon_theme, R.drawable.ic_icon_theme_24) {
                    startActivity(Intent(requireContext(), IconThemeListActivity::class.java))
                }
                destination(R.string.virtual_keyboard, R.drawable.ic_baseline_keyboard_24, SettingsRoute.VirtualKeyboard)
                destination(R.string.candidates_window, R.drawable.ic_baseline_list_alt_24, SettingsRoute.CandidatesWindow)
                destination(R.string.clipboard, R.drawable.ic_clipboard, SettingsRoute.Clipboard)
                destination(R.string.emoji_and_symbols, R.drawable.ic_baseline_emoji_symbols_24, SettingsRoute.Symbol)
                destination(R.string.plugins, R.drawable.ic_baseline_android_24, SettingsRoute.Plugin)
                destination(R.string.advanced, R.drawable.ic_baseline_more_horiz_24, SettingsRoute.Advanced)
            }
        }
    }
}
