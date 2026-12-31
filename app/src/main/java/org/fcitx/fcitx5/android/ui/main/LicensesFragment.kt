/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.entity.Library
import com.mikepenz.aboutlibraries.entity.License
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.compose.ComposeSettingsFragment
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup
import org.fcitx.fcitx5.android.ui.compose.SettingsPage

class LicensesFragment : ComposeSettingsFragment() {

    private fun loadLibraries(): List<Library> {
        val jsonString = resources.openRawResource(R.raw.aboutlibraries)
            .bufferedReader()
            .use { it.readText() }
        return Libs.Builder()
            .withJson(jsonString)
            .build()
            .libraries
            .sortedBy {
                if (it.tag == "native") it.uniqueId.uppercase() else it.uniqueId.lowercase()
            }
    }

    @Composable
    override fun Content() {
        val libraries = remember { loadLibraries() }
        SettingsPage {
            SettingsGroup {
                libraries.forEach {
                    action(
                        title = "${it.uniqueId}:${it.artifactVersion}",
                        summary = it.licenses.joinToString { l -> l.spdxId ?: l.name }
                    ) {
                        showLicenseDialog(it.uniqueId, it.licenses)
                    }
                }
            }
        }
    }

    private fun showLicenseDialog(uniqueId: String, licenses: Set<License>) {
        when (licenses.size) {
            0 -> {}
            1 -> showLicenseContent(licenses.first())
            else -> {
                val licenseArray = licenses.toTypedArray()
                val licenseNames = licenseArray.map { it.spdxId ?: it.name }.toTypedArray()
                AlertDialog.Builder(context)
                    .setTitle(uniqueId)
                    .setItems(licenseNames) { _, idx ->
                        showLicenseContent(licenseArray[idx])
                    }
                    .setPositiveButton(android.R.string.cancel, null)
                    .show()
            }
        }
    }

    private fun showLicenseContent(license: License) {
        if (license.url?.isNotBlank() == true) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(license.url)))
        }
    }

}