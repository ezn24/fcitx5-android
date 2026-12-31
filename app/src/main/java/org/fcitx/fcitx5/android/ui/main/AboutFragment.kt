/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import org.fcitx.fcitx5.android.BuildConfig
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.compose.ComposeSettingsFragment
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup
import org.fcitx.fcitx5.android.ui.compose.SettingsPage
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.ui.main.update.UpdateCheckActivity
import org.fcitx.fcitx5.android.ui.main.update.UpdateRepository
import org.fcitx.fcitx5.android.utils.Const
import org.fcitx.fcitx5.android.utils.formatDateTime
import org.fcitx.fcitx5.android.utils.navigateWithAnim
import timber.log.Timber

class AboutFragment : ComposeSettingsFragment() {

    private fun open(url: String) = startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    /** The current version, or a hint that a newer one is available. */
    private suspend fun versionSummary(): String {
        return try {
            val latest = UpdateRepository.fetchLatestRelease(requireContext())
            val versionFallback = latest.assets.firstOrNull()?.name ?: latest.releaseName
            if (UpdateRepository.isNewerVersion(
                    latest.tagName,
                    Const.versionName,
                    latest.publishedAt,
                    BuildConfig.BUILD_TIME,
                    versionFallback
                )
            ) {
                // Extract version string from asset name (e.g. "0.1.2-352-g6f8634b9")
                val versionFromAsset =
                    Regex("""([\w.]+-\d+-g[0-9a-fA-F]+)""").find(versionFallback)?.value
                getString(
                    R.string.about_current_version_new_available,
                    Const.versionName,
                    versionFromAsset ?: latest.tagName
                )
            } else {
                Const.versionName
            }
        } catch (t: Throwable) {
            Timber.w(t, "Failed to check latest version on About page")
            Const.versionName
        }
    }

    @Composable
    override fun Content() {
        var version by remember { mutableStateOf(Const.versionName) }
        LaunchedEffect(Unit) { version = versionSummary() }
        SettingsPage {
            SettingsGroup {
                action(stringResource(R.string.privacy_policy)) { open(Const.privacyPolicyUrl) }
                action(
                    stringResource(R.string.open_source_licenses),
                    stringResource(R.string.licenses_of_third_party_libraries)
                ) { navigateWithAnim(SettingsRoute.License) }
                action(
                    stringResource(R.string.source_code),
                    stringResource(R.string.github_repo)
                ) { open(Const.githubRepo) }
                action(stringResource(R.string.license), Const.licenseSpdxId) {
                    open(Const.licenseUrl)
                }
            }
            SettingsGroup(stringResource(R.string.version)) {
                action(stringResource(R.string.current_version), version) {
                    startActivity(Intent(requireContext(), UpdateCheckActivity::class.java))
                }
                action(stringResource(R.string.build_git_hash), BuildConfig.BUILD_GIT_HASH) {
                    val commit = BuildConfig.BUILD_GIT_HASH.substringBefore('-')
                    open("${Const.githubRepo}/commit/${commit}")
                }
                action(
                    stringResource(R.string.build_time),
                    formatDateTime(BuildConfig.BUILD_TIME)
                ) {}
            }
        }
    }
}
