/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.theme

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.Theme

/** Theme picker: a card to create a theme followed by one thumbnail per theme. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThemeGrid(
    themes: List<Theme>,
    activeName: String?,
    lightName: String?,
    darkName: String?,
    onAdd: () -> Unit,
    onSelect: (Theme) -> Unit,
    onEdit: (Theme) -> Unit,
    onExport: (Theme) -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(128.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
    ) {
        item(key = "add") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(onClick = onAdd)
            ) {
                Icon(
                    painterResource(R.drawable.ic_baseline_plus_24),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    stringResource(R.string.new_theme),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        items(themes, key = { it.name }) { theme ->
            val ctx = LocalContext.current
            val ui = remember { ThemeThumbnailUi(ctx) }
            DisposableEffect(ui) { onDispose { ui.cleanup() } }
            val state = when (theme.name) {
                darkName -> ThemeThumbnailUi.State.DarkMode
                lightName -> ThemeThumbnailUi.State.LightMode
                activeName -> ThemeThumbnailUi.State.Selected
                else -> ThemeThumbnailUi.State.Normal
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .clip(shape)
            ) {
                AndroidView(
                    factory = { ui.root },
                    update = {
                        ui.setTheme(theme)
                        ui.setChecked(state)
                        ui.root.setOnClickListener { onSelect(theme) }
                        ui.root.setOnLongClickListener {
                            if (theme is Theme.Custom || theme is Theme.Monet) {
                                onExport(theme)
                                true
                            } else false
                        }
                        ui.editButton.setOnClickListener { onEdit(theme) }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
