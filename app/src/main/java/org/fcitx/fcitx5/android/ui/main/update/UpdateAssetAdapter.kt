/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.update

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue


enum class AssetStatus {
    IDLE,
    DOWNLOADING,
    FINISHED,
    FAILED,
    CANCELED
}

data class AssetUiState(
    val asset: ReleaseAsset,
    val status: AssetStatus = AssetStatus.IDLE,
    val progressPercent: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = asset.sizeBytes,
    val speedBytesPerSec: Long = 0L,
    val downloadId: Long? = null,
    val installUri: android.net.Uri? = null,
    val error: String? = null
)

class UpdateAssetAdapter {
    var items by androidx.compose.runtime.mutableStateOf(listOf<AssetUiState>())
        private set
    var releaseNotesText by androidx.compose.runtime.mutableStateOf<CharSequence>("")
        private set

    fun submitList(newItems: List<AssetUiState>) {
        items = newItems.toList()
    }

    fun setReleaseNotes(notes: CharSequence) {
        releaseNotesText = notes
    }

    fun currentList(): List<AssetUiState> = items
}
