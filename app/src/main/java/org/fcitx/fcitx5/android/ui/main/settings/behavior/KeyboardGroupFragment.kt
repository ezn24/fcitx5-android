/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior

import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.activityViewModels
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.input.config.ConfigProviders
import org.fcitx.fcitx5.android.input.config.UserConfigFiles
import org.fcitx.fcitx5.android.ui.compose.ManagedComposeFragment
import org.fcitx.fcitx5.android.ui.compose.ManagedHooks
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup
import org.fcitx.fcitx5.android.ui.main.MainViewModel
import org.fcitx.fcitx5.android.ui.main.settings.behavior.data.LayoutDataManager
import org.fcitx.fcitx5.android.ui.main.settings.behavior.webeditor.ImeWebEditorBridgeServer

/**
 * Shows the preferences belonging to one keyboard settings group, drawn with Compose over the
 * same managed preferences, plus the tool entries that only some groups have.
 */
class KeyboardGroupFragment : ManagedComposeFragment(AppPrefs.getInstance().keyboard) {
    private val contactsPermission = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        AppPrefs.getInstance().keyboard.suggestContacts.setValue(granted)
    }

    private val group: Int get() = arguments?.getInt("group", -1) ?: -1
    private val viewModel: MainViewModel by activityViewModels()

    override val keys: Set<String> get() = KEYS_BY_GROUP[group] ?: emptySet()

    private data class LayoutLayerCache(
        val path: String?,
        val lastModified: Long,
        val layers: List<String>
    )
    private var layoutLayerCache: LayoutLayerCache? = null

    /** Bumped to re-read the dynamic summaries of the tool rows. */
    private var version by mutableIntStateOf(0)
    private fun refresh() { version++ }

    override val hooks: ManagedHooks by lazy {
        val keyboard = AppPrefs.getInstance().keyboard
        ManagedHooks(
            beforeSwitchChange = { key, value ->
                if (key == "suggest_contacts" && value &&
                    !org.fcitx.fcitx5.android.input.ContactSuggestions.hasPermission(requireContext())
                ) {
                    contactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
                    false
                } else true
            },
            enabled = mapOf(
                "split_keyboard_use_landscape_layout" to { keyboard.splitKeyboardEnabled.getValue() }
            )
        )
    }

    @Composable
    override fun ColumnScopeAfter() {
        // Rows below depend on preferences (e.g. split keyboard on/off): follow every change.
        androidx.compose.runtime.DisposableEffect(Unit) {
            val keyboard = AppPrefs.getInstance().keyboard
            // the provider holds listeners weakly; this reference keeps it alive until disposed
            val listener = org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceProvider.OnChangeListener {
                refresh()
            }
            keyboard.registerOnChangeListener(listener)
            onDispose { keyboard.unregisterOnChangeListener(listener) }
        }
        val ver = version
        val ctx = requireContext()
        when (group) {
            GROUP_LAYOUT -> SettingsGroup(version = ver) {
                row { shape ->
                    org.fcitx.fcitx5.android.ui.compose.SettingsRow(
                        shape = shape,
                        title = stringResource(R.string.split_keyboard_calibration_title),
                        enabled = AppPrefs.getInstance().keyboard.splitKeyboardEnabled.getValue(),
                        onClick = {
                            startActivity(Intent(ctx, SplitKeyboardCalibrationActivity::class.java))
                        }
                    )
                }
            }
            GROUP_EDITORS -> SettingsGroup(version = ver) {
                action(stringResource(R.string.edit_fontset)) {
                    startActivity(Intent(ctx, FontsetEditorActivity::class.java))
                }
                action(stringResource(R.string.edit_popup_preset)) {
                    startActivity(Intent(ctx, PopupEditorActivity::class.java))
                }
                action(stringResource(R.string.edit_text_keyboard_layout)) {
                    startActivity(Intent(ctx, TextKeyboardLayoutEditorActivity::class.java))
                }
                action(
                    stringResource(R.string.text_keyboard_layout_file_select_title),
                    buildCurrentTextLayoutFileSummary()
                ) { showSelectTextLayoutFileDialog() }
                action(
                    stringResource(R.string.numeric_layout_override_title),
                    buildNumericLayoutOverrideSummary()
                ) { showNumericLayoutOverrideDialog() }
                action(
                    stringResource(R.string.web_editor_bridge_title),
                    webEditorBridgeSummary()
                ) { toggleWebEditorBridge() }
            }
            GROUP_TOOLBAR -> SettingsGroup(version = ver) {
                action(
                    stringResource(R.string.edit_buttons),
                    stringResource(R.string.edit_buttons_summary)
                ) { startActivity(Intent(ctx, ButtonsCustomizerActivity::class.java)) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.setToolbarTitle(getString(groupTitleRes(group)))
        refresh()
    }

    // ---- helpers ----

    private fun buildCurrentTextLayoutFileSummary() = getString(
        R.string.text_keyboard_layout_file_select_summary,
        displayProfile(currentTextLayoutProfile())
    )

    private fun currentTextLayoutProfile() =
        UserConfigFiles.normalizeTextKeyboardLayoutProfile(
            AppPrefs.getInstance().keyboard.textKeyboardLayoutProfile.getValue()
        ) ?: UserConfigFiles.DEFAULT_TEXT_KEYBOARD_LAYOUT_PROFILE

    private fun displayProfile(profile: String) =
        if (profile == UserConfigFiles.DEFAULT_TEXT_KEYBOARD_LAYOUT_PROFILE)
            getString(R.string.default_) else profile

    private fun buildNumericLayoutOverrideSummary(): String {
        val value = AppPrefs.getInstance().keyboard.numericLayoutOverride.getValue().trim()
        if (value.isEmpty()) return getString(R.string.numeric_layout_override_builtin)
        val available = value in collectLayoutLayerEntries()
        return if (available) value else getString(
            R.string.numeric_layout_override_unavailable,
            value
        )
    }

    /**
     * 列出当前启用的布局文件中的层：基础布局与 ime:submode 子布局。
     * 复用布局编辑器（LayoutDataManager.parseJsonText）的解析逻辑，与编辑页
     * 下拉框枚举的层完全一致。
     */
    private fun collectLayoutLayerEntries(): List<String> {
        val file = ConfigProviders.provider.textKeyboardLayoutFile() ?: return emptyList()
        val path = file.absolutePath
        val lastModified = file.takeIf { it.exists() }?.lastModified() ?: 0L
        layoutLayerCache?.takeIf {
            it.path == path && it.lastModified == lastModified
        }?.let { return it.layers }
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        val parsed = runCatching {
            LayoutDataManager(requireContext()).parseJsonText(text, file.name, fallbackToDefault = false)
        }.getOrNull() ?: return emptyList()
        return parsed.keys.sorted().also {
            layoutLayerCache = LayoutLayerCache(path, lastModified, it)
        }
    }

    private fun showNumericLayoutOverrideDialog() {
        val builtin = getString(R.string.numeric_layout_override_builtin)
        val layers = collectLayoutLayerEntries()
        val items = listOf(builtin) + layers
        val current = AppPrefs.getInstance().keyboard.numericLayoutOverride.getValue().trim()
        val checked = if (current.isEmpty()) 0 else items.indexOf(current).coerceAtLeast(0)
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.numeric_layout_override_title)
            .setSingleChoiceItems(items.toTypedArray(), checked) { dialog, which ->
                AppPrefs.getInstance().keyboard.numericLayoutOverride
                    .setValue(if (which == 0) "" else items[which])
                refresh()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .show()
    }

    private fun showSelectTextLayoutFileDialog() {
        val profiles = UserConfigFiles.listTextKeyboardLayoutProfiles().toMutableList()
        val current = currentTextLayoutProfile()
        if (current !in profiles) profiles += current
        val sortedProfiles = profiles.distinct()
            .sortedWith(compareBy(
                { it != UserConfigFiles.DEFAULT_TEXT_KEYBOARD_LAYOUT_PROFILE }, { it }
            ))
        val labels = sortedProfiles.map { displayProfile(it) }.toTypedArray()
        val initial = sortedProfiles.indexOf(current).coerceAtLeast(0)
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle(R.string.text_keyboard_layout_file_select_title)
            .setSingleChoiceItems(labels, initial) { dialog, which ->
                val sel = sortedProfiles.getOrNull(which) ?: return@setSingleChoiceItems
                AppPrefs.getInstance().keyboard.textKeyboardLayoutProfile.setValue(sel)
                ConfigProviders.provider = ConfigProviders.provider
                refresh()
                refresh()
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun toggleWebEditorBridge() {
        val session = ImeWebEditorBridgeServer.currentSession()
        if (session != null) {
            // Already running — show dialog with open/stop options
            showWebEditorBridgeDialog(session)
        } else {
            // Not running — start it
            val result = runCatching { ImeWebEditorBridgeServer.start() }
            result.onSuccess {
                showWebEditorBridgeDialog(it)
            }.onFailure {
                toast(it.localizedMessage ?: getString(R.string.web_editor_bridge_start_failed, ""))
            }
        }
    }

    private fun webEditorBridgeSummary(): String {
        val session = ImeWebEditorBridgeServer.currentSession()
        return if (session != null) {
            getString(R.string.web_editor_bridge_running_status, session.host, session.port)
        } else {
            getString(R.string.web_editor_bridge_summary)
        }
    }

    private fun showWebEditorBridgeDialog(session: ImeWebEditorBridgeServer.Session) {
        val msg = getString(
            R.string.web_editor_bridge_running_message, session.editorUrl, session.apiBaseUrl)
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle(R.string.web_editor_bridge_title)
            .setMessage(msg)
            .setPositiveButton(R.string.web_editor_bridge_open) { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(session.editorUrl)))
            }
            .setNeutralButton(R.string.web_editor_bridge_stop) { _, _ ->
                ImeWebEditorBridgeServer.stop()
                refresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .setOnDismissListener {
                refresh()
            }
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(requireContext(), msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val CALIBRATION_PREF_KEY = "split_keyboard_calibration"
        private const val TEXT_LAYOUT_FILE_SELECT_PREF_KEY = "text_keyboard_layout_file_select"

        const val GROUP_LAYOUT = 0
        const val GROUP_BEHAVIOR = 1
        const val GROUP_FEEDBACK = 2
        const val GROUP_TOOLBAR = 3
        const val GROUP_EDITORS = 4

        val KEYS_BY_GROUP: Map<Int, Set<String>> = mapOf(
            GROUP_LAYOUT to setOf(
                "keyboard_height_percent", "keyboard_side_padding",
                "keyboard_bottom_padding", "expand_keypress_area",
                "split_keyboard_enabled", "split_keyboard_use_landscape_layout",
            ),
            GROUP_BEHAVIOR to setOf(
                "allow_floating_keyboard_intent",
                "popup_on_key_press", "keyboard_long_press_delay",
                "swipe_symbol_behavior", "keep_keyboard_letters_uppercase",
                "reset_keyboard_on_focus_change",
                "space_long_press_behavior", "space_key_label_mode",
                "space_swipe_move_cursor", "show_lang_switch_key",
                "lang_switch_key_behavior",
            ),
            GROUP_FEEDBACK to setOf(
                "haptic_on_keypress", "haptic_on_keyup", "haptic_on_repeat",
                "button_vibration_press_milliseconds", "button_vibration_press_amplitude",
                "sound_on_keypress", "button_sound_volume", "system_sound_file_mode"
            ),
            GROUP_TOOLBAR to setOf(
                "suggest_contacts",
                "expand_toolbar_by_default", "toolbar_manually_toggled",
                "inline_suggestions", "toolbar_num_row_on_password",
                "horizontal_candidate_style", "expanded_candidate_style",
                "expanded_candidate_grid_span_count_portrait",
                "show_voice_input_button", "preferred_voice_input", "voice_auto_stop_delay",
            ),
            GROUP_EDITORS to emptySet(),
        )

        fun groupTitleRes(group: Int): Int = when (group) {
            GROUP_LAYOUT -> R.string.keyboard_category_layout
            GROUP_BEHAVIOR -> R.string.keyboard_category_behavior
            GROUP_FEEDBACK -> R.string.keyboard_category_feedback
            GROUP_TOOLBAR -> R.string.keyboard_category_toolbar
            GROUP_EDITORS -> R.string.keyboard_category_editors
            else -> throw IllegalArgumentException("Unknown group: $group")
        }
    }
}
