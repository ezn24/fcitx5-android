/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import kotlin.math.roundToInt

private val OuterCorner = 20.dp
private val InnerCorner = 6.dp

/** Collects the rows of one card group; each row receives the corner shape for its position. */
class SettingsGroupScope {
    /** Bumped by callers whose rows read plain (non-snapshot) values, so the group is rebuilt. */
    internal var version = 0
    internal val rows = mutableListOf<@Composable (Shape) -> Unit>()

    fun row(content: @Composable (Shape) -> Unit) {
        rows.add(content)
    }

    /** A plain clickable row, e.g. opening another screen or running an action. */
    fun action(
        title: String,
        summary: String? = null,
        onLongClick: (() -> Unit)? = null,
        onClick: () -> Unit
    ) = row { shape ->
        SettingsRow(
            shape = shape,
            title = title,
            summary = summary,
            onClick = onClick,
            onLongClick = onLongClick
        )
    }
}

/** Scrollable page: a column of [SettingsGroup]s with comfortable side padding. */
@Composable
fun SettingsPage(content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .padding(WindowInsets.navigationBars.asPaddingValues()),
            content = content
        )
    }
}

/** A titled group of rows drawn as separate rounded cards, large corners on the outside only. */
@Composable
fun SettingsGroup(
    title: String? = null,
    /**
     * Change this when the rows read values that are not Compose state (preferences, config).
     * It is stored in the scope, so the compiler counts it as used and recomposes the group
     * instead of skipping it, while row state (animations, dialogs) is kept.
     */
    version: Int = 0,
    build: @Composable SettingsGroupScope.() -> Unit
) {
    val scope = SettingsGroupScope()
    scope.version = version
    scope.build()
    if (scope.rows.isEmpty()) return
    // Plays once when the group first appears: a short fade and rise, so pages settle in.
    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = appear,
        enter = fadeIn(tween(240)) + slideInVertically(tween(300)) { it / 12 }
    ) {
        Column {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)
                )
            } else {
                Spacer(Modifier.height(8.dp))
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                // rows that appear, disappear or change height glide instead of jumping
                modifier = Modifier.animateContentSize(spring(stiffness = 400f, dampingRatio = 0.8f))
            ) {
                val last = scope.rows.lastIndex
                scope.rows.forEachIndexed { index, row ->
                    val top = if (index == 0) OuterCorner else InnerCorner
                    val bottom = if (index == last) OuterCorner else InnerCorner
                    row(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
/** The common row: optional icon, title with optional summary, optional trailing content. */
@Composable
fun SettingsRow(
    shape: Shape,
    title: String,
    summary: String? = null,
    icon: Painter? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // the row sinks slightly while held and fades when disabled, both eased rather than snapped
    val scale by animateFloatAsState(
        if (pressed && enabled && onClick != null) 0.97f else 1f,
        spring(stiffness = Spring.StiffnessMediumLow),
        label = "row_press"
    )
    val dim by animateFloatAsState(if (enabled) 1f else 0.5f, tween(220), label = "row_enabled")
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = dim }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .then(
                    if (onClick != null && enabled) {
                        Modifier.combinedClickable(
                            interactionSource = interaction,
                            indication = androidx.compose.material3.ripple(),
                            onLongClick = onLongClick,
                            onClick = onClick
                        )
                    } else Modifier
                )
                .defaultMinSize(minHeight = 52.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (icon != null) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                if (!summary.isNullOrEmpty()) {
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
    }
}

@Composable
fun SwitchRow(
    shape: Shape,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    summary: String? = null,
    enabled: Boolean = true
) {
    SettingsRow(
        shape = shape,
        title = title,
        summary = summary,
        enabled = enabled,
        onClick = { onCheckedChange(!checked) },
        trailing = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) }
    )
}

@Composable
fun <T> ChoiceRow(
    shape: Shape,
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit,
    enabled: Boolean = true
) {
    var open by remember { mutableStateOf(false) }
    SettingsRow(
        shape = shape,
        title = title,
        summary = options.firstOrNull { it.first == selected }?.second,
        enabled = enabled,
        onClick = { open = true }
    )
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    options.forEach { (value, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected = value == selected, onClick = {
                                    open = false
                                    onSelected(value)
                                })
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(selected = value == selected, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }
}

/** An integer setting edited with a slider (small ranges) or a number field (large ranges). */
@Composable
fun IntRow(
    shape: Shape,
    title: String,
    value: Int,
    min: Int,
    max: Int,
    step: Int,
    unit: String,
    onValueChange: (Int) -> Unit,
    defaultValue: Int? = null,
    defaultLabel: String? = null,
    enabled: Boolean = true
) {
    var open by remember { mutableStateOf(false) }
    fun format(v: Int) = if (defaultLabel != null && v == defaultValue) defaultLabel else "$v $unit".trim()
    SettingsRow(
        shape = shape,
        title = title,
        summary = format(value),
        enabled = enabled,
        onClick = { open = true }
    )
    if (!open) return
    val useSlider = max != Int.MAX_VALUE && (max - min) / step.coerceAtLeast(1) <= 1000
    if (useSlider) {
        var draft by remember { mutableFloatStateOf(value.toFloat()) }
        val stepSize = step.coerceAtLeast(1)
        val shown = (min + ((draft - min) / stepSize).roundToInt() * stepSize).coerceIn(min, max)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column {
                    Text(format(shown), style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = draft,
                        onValueChange = { draft = it },
                        valueRange = min.toFloat()..max.toFloat(),
                        steps = 0
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    open = false
                    onValueChange(shown)
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    } else {
        var text by remember { mutableStateOf(value.toString()) }
        val parsed = text.toIntOrNull()
        val valid = parsed != null && parsed in min..max
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text("$min – ${if (max == Int.MAX_VALUE) "∞" else max.toString()}") }
                )
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    open = false
                    onValueChange(parsed!!)
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }
}

/** Two related integers (e.g. portrait / landscape) edited together in one dialog. */
@Composable
fun TwinIntRow(
    shape: Shape,
    title: String,
    label: String,
    secondaryLabel: String,
    value: Int,
    secondaryValue: Int,
    min: Int,
    max: Int,
    step: Int,
    unit: String,
    onValuesChange: (Int, Int) -> Unit,
    defaultValue: Int? = null,
    defaultLabel: String? = null,
    enabled: Boolean = true
) {
    var open by remember { mutableStateOf(false) }
    fun format(v: Int) = if (defaultLabel != null && v == defaultValue) defaultLabel else "$v $unit".trim()
    SettingsRow(
        shape = shape,
        title = title,
        summary = "$label ${format(value)} / $secondaryLabel ${format(secondaryValue)}",
        enabled = enabled,
        onClick = { open = true }
    )
    if (!open) return
    val stepSize = step.coerceAtLeast(1)
    var first by remember { mutableFloatStateOf(value.toFloat()) }
    var second by remember { mutableFloatStateOf(secondaryValue.toFloat()) }
    fun snap(v: Float) = (min + ((v - min) / stepSize).roundToInt() * stepSize).coerceIn(min, max)
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column {
                Text("$label: ${format(snap(first))}", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = first,
                    onValueChange = { first = it },
                    valueRange = min.toFloat()..max.toFloat(),
                    steps = 0
                )
                Text("$secondaryLabel: ${format(snap(second))}", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = second,
                    onValueChange = { second = it },
                    valueRange = min.toFloat()..max.toFloat(),
                    steps = 0
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                open = false
                onValuesChange(snap(first), snap(second))
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
        }
    )
}

/** A free-text setting edited in a dialog. */
@Composable
fun TextRow(
    shape: Shape,
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    description: String? = null,
    enabled: Boolean = true
) {
    var open by remember { mutableStateOf(false) }
    SettingsRow(
        shape = shape,
        title = title,
        summary = value.ifEmpty { null },
        enabled = enabled,
        onClick = { open = true }
    )
    if (!open) return
    var draft by remember { mutableStateOf(value) }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column {
                if (!description.isNullOrEmpty()) {
                    Text(description, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(value = draft, onValueChange = { draft = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                open = false
                onValueChange(draft)
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
        }
    )
}
