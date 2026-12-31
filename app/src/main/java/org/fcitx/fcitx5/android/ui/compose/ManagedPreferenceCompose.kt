/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceProvider
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceUi
import org.fcitx.fcitx5.android.input.voice.VoiceInputProviderManager
import org.fcitx.fcitx5.android.utils.InputMethodUtil

/** Per-screen customisation of how managed preferences behave in the Compose renderer. */
class ManagedHooks(
    /** Return false to veto turning a switch to [value] (e.g. while a permission is requested). */
    val beforeSwitchChange: ((key: String, value: Boolean) -> Boolean)? = null,
    /** Click handlers for rows that only open something else (string-set preferences). */
    val onClick: Map<String, () -> Unit> = emptyMap(),
    /** Extra enabled conditions, combined with the preference's own. */
    val enabled: Map<String, () -> Boolean> = emptyMap(),
    /** Summary text for such rows. */
    val summary: Map<String, () -> String?> = emptyMap(),
)

/** Increases every time any preference of [provider] changes, to recompose dependent rows. */
@Composable
private fun rememberRevision(provider: ManagedPreferenceProvider): Int {
    var revision by remember(provider) { mutableIntStateOf(0) }
    DisposableEffect(provider) {
        // The provider holds listeners weakly; this reference keeps it alive until disposed.
        val listener = ManagedPreferenceProvider.OnChangeListener { revision++ }
        provider.registerOnChangeListener(listener)
        onDispose { provider.unregisterOnChangeListener(listener) }
    }
    return revision
}

/**
 * Renders the managed preferences of [provider] (only those in [keys], if given) as one card
 * group, in the provider's own order, reading and writing through the same [ManagedPreference]
 * objects as the classic preference screens do.
 */
@Composable
fun SettingsGroupScopeHost(
    provider: ManagedPreferenceProvider,
    keys: Set<String>? = null,
    title: String? = null,
    hooks: ManagedHooks = ManagedHooks()
) {
    val revision = rememberRevision(provider)
    val context = LocalContext.current
    // The rows read plain (non-snapshot) preference values, so hand the group a version that
    // changes with every preference change; it then recomposes but keeps its animation state.
    SettingsGroup(title, version = revision) {
        provider.managedPreferencesUi
            .filter { keys == null || it.key in keys }
            .forEach { ui -> managedRow(provider, ui, hooks, context) }
    }
}

@Suppress("UNCHECKED_CAST")
private fun SettingsGroupScope.managedRow(
    provider: ManagedPreferenceProvider,
    ui: ManagedPreferenceUi<*>,
    hooks: ManagedHooks,
    context: android.content.Context
) {
    val pref = provider.managedPreferences[ui.key] ?: return
    val isOn = ui.isEnabled() && (hooks.enabled[ui.key]?.invoke() ?: true)
    when (ui) {
        is ManagedPreferenceUi.Switch -> row { shape ->
            val p = pref as ManagedPreference<Boolean>
            SwitchRow(
                shape = shape,
                title = stringResource(ui.title),
                summary = ui.summary?.let { stringResource(it) },
                checked = p.getValue(),
                enabled = isOn,
                onCheckedChange = {
                    if (hooks.beforeSwitchChange?.invoke(ui.key, it) != false) p.setValue(it)
                }
            )
        }
        is ManagedPreferenceUi.StringList<*> -> row { shape ->
            val list = ui as ManagedPreferenceUi.StringList<Any>
            val p = pref as ManagedPreference<Any>
            ChoiceRow(
                shape = shape,
                title = stringResource(list.title),
                options = list.entryValues.zip(list.entryLabels).map { (value, label) ->
                    value to stringResource(label)
                },
                selected = p.getValue(),
                enabled = isOn,
                onSelected = { p.setValue(it) }
            )
        }
        is ManagedPreferenceUi.VoiceInputList -> row { shape ->
            val p = pref as ManagedPreference<String>
            val systemDefault = stringResource(R.string.system_default)
            val notAvailable = stringResource(R.string._not_available_)
            val options = remember {
                buildList {
                    add("" to systemDefault)
                    InputMethodUtil.listVoiceInputMethods().forEach {
                        add(it.first.id to it.first.loadLabel(context.packageManager).toString())
                    }
                    VoiceInputProviderManager.listProviders(context).forEach {
                        add(it.id to it.label.toString())
                    }
                }
            }
            val current = p.getValue()
            ChoiceRow(
                shape = shape,
                title = stringResource(ui.title),
                // shows "(Not Available)" if the selected id is not present
                options = if (options.any { it.first == current }) options
                else options + (current to notAvailable),
                selected = current,
                enabled = isOn,
                onSelected = { p.setValue(it) }
            )
        }
        is ManagedPreferenceUi.SeekBarInt -> row { shape ->
            val p = pref as ManagedPreference<Int>
            IntRow(
                shape = shape,
                title = stringResource(ui.title),
                value = p.getValue(),
                min = ui.min,
                max = ui.max,
                step = ui.step,
                unit = ui.unit,
                defaultValue = ui.defaultValue,
                defaultLabel = ui.defaultLabel?.let { stringResource(it) },
                enabled = isOn,
                onValueChange = { p.setValue(it) }
            )
        }
        is ManagedPreferenceUi.EditTextInt -> row { shape ->
            val p = pref as ManagedPreference<Int>
            IntRow(
                shape = shape,
                title = stringResource(ui.title),
                value = p.getValue(),
                min = ui.min,
                max = ui.max,
                step = 1,
                unit = ui.unit,
                enabled = isOn,
                onValueChange = { p.setValue(it) }
            )
        }
        is ManagedPreferenceUi.TwinSeekBarInt -> row { shape ->
            val primary = pref as ManagedPreference<Int>
            val secondary = provider.managedPreferences[ui.secondaryKey] as ManagedPreference<Int>
            TwinIntRow(
                shape = shape,
                title = stringResource(ui.title),
                label = stringResource(ui.label),
                secondaryLabel = stringResource(ui.secondaryLabel),
                value = primary.getValue(),
                secondaryValue = secondary.getValue(),
                min = ui.min,
                max = ui.max,
                step = ui.step,
                unit = ui.unit,
                defaultValue = ui.defaultValue,
                defaultLabel = ui.defaultLabel?.let { stringResource(it) },
                enabled = isOn,
                onValuesChange = { a, b ->
                    primary.setValue(a)
                    secondary.setValue(b)
                }
            )
        }
        is ManagedPreferenceUi.StringSet -> row { shape ->
            SettingsRow(
                shape = shape,
                title = stringResource(ui.title),
                summary = hooks.summary[ui.key]?.invoke() ?: ui.summary?.let { stringResource(it) },
                enabled = isOn,
                onClick = hooks.onClick[ui.key]
            )
        }
    }
}
