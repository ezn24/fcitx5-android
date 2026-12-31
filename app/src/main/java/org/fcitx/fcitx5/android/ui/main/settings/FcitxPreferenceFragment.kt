/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings

import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.FcitxAPI
import org.fcitx.fcitx5.android.core.RawConfig
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.ui.common.withLoadingDialog
import org.fcitx.fcitx5.android.ui.compose.ComposeSettingsFragment
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup
import org.fcitx.fcitx5.android.ui.compose.SettingsPage
import org.fcitx.fcitx5.android.ui.compose.SettingsRow
import org.fcitx.fcitx5.android.ui.main.MainViewModel
import org.fcitx.fcitx5.android.utils.navigateWithAnim

abstract class FcitxPreferenceFragment : ComposeSettingsFragment() {
    abstract fun getPageTitle(): String
    abstract suspend fun obtainConfig(fcitx: FcitxAPI): RawConfig
    abstract suspend fun saveConfig(fcitx: FcitxAPI, newConfig: RawConfig)

    /** Extra "navigate to" rows appended after the generated config (title resource to route). */
    protected open fun extraRoutes(): List<Pair<Int, Any>> = emptyList()

    private lateinit var raw: RawConfig
    private var configLoaded = false

    private sealed interface UiState {
        data object Loading : UiState
        class Ready(val segments: List<ConfigSegment>) : UiState
        class Message(val title: String, val summary: String?) : UiState
    }

    private var uiState by mutableStateOf<UiState>(UiState.Loading)
    private val revision = mutableIntStateOf(0)

    private val supportedExternalProtocol = 2

    private val supervisorJob = SupervisorJob()
    private val scope = CoroutineScope(supervisorJob)

    private val viewModel: MainViewModel by activityViewModels()

    private val fcitx: FcitxConnection
        get() = viewModel.fcitx

    private fun save() {
        if (!configLoaded) return
        // launch "saveConfig" job under supervisorJob scope
        scope.launch {
            fcitx.runOnReady {
                saveConfig(this, raw["cfg"])
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().onBackPressedDispatcher
            .addCallback(this, object : OnBackPressedCallback(true) {
                // prevent "back" from navigating away from this Fragment when it's still saving
                override fun handleOnBackPressed() {
                    lifecycleScope.withLoadingDialog(requireContext(), R.string.saving) {
                        // complete the parent job and wait all "saveConfig" jobs to finish
                        supervisorJob.complete()
                        supervisorJob.join()
                        scope.cancel()
                        findNavController().popBackStack()
                    }
                }
            })
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // the config is loaded here (not in onCreate): the route params need the NavGraph,
        // which is not ready yet while MainActivity restores child fragments
        if (uiState !is UiState.Loading || configLoaded) return
        val context = requireContext()
        lifecycleScope.withLoadingDialog(context) {
            raw = fcitx.runOnReady { obtainConfig(this) }
            val hasCfgDesc = raw.findByName("cfg") != null && raw.findByName("desc") != null
            val requiredExternalProtocol = maxRequiredExternalProtocol(raw)
            val protocolCompatible = requiredExternalProtocol <= supportedExternalProtocol
            configLoaded = hasCfgDesc && protocolCompatible
            uiState = if (configLoaded) {
                UiState.Ready(PreferenceScreenFactory.segments(raw))
            } else if (hasCfgDesc && !protocolCompatible) {
                UiState.Message(
                    context.getString(R.string.config_protocol_not_supported_title),
                    context.getString(
                        R.string.config_protocol_not_supported_summary,
                        requiredExternalProtocol,
                        supportedExternalProtocol
                    )
                )
            } else {
                UiState.Message(context.getString(R.string.config_addon_not_loaded), null)
            }
        }
    }

    @Composable
    override fun Content() {
        val state = uiState
        SettingsPage {
            when (state) {
                UiState.Loading -> {}
                is UiState.Message -> SettingsGroup {
                    row { shape -> SettingsRow(shape, state.title, state.summary) }
                }
                is UiState.Ready -> {
                    if (state.segments.isEmpty()) {
                        SettingsGroup {
                            row { shape ->
                                SettingsRow(shape, stringResource(R.string.no_config_options))
                            }
                        }
                    }
                    PreferenceScreenFactory.Segments(this@FcitxPreferenceFragment, state.segments, revision, ::save)
                    val extras = extraRoutes()
                    if (extras.isNotEmpty()) {
                        SettingsGroup {
                            extras.forEach { (title, route) ->
                                action(stringResource(title)) { navigateWithAnim(route) }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun maxRequiredExternalProtocol(raw: RawConfig): Int {
        val descRoot = raw.findByName("desc") ?: return 0
        var maxProtocol = 0

        fun updateFromUri(uriText: String) {
            if (!uriText.startsWith("fcitx://")) {
                return
            }
            val required = runCatching {
                val uri = Uri.parse(uriText)
                uri.getQueryParameter("app_proto")?.toIntOrNull()
                    ?: uri.getQueryParameter("min_app_proto")?.toIntOrNull()
                    ?: 0
            }.getOrDefault(0)
            if (required > maxProtocol) {
                maxProtocol = required
            }
        }

        fun walk(node: RawConfig) {
            node.findByName("External")?.value?.let(::updateFromUri)
            node.subItems?.forEach(::walk)
        }

        walk(descRoot)
        return maxProtocol
    }

    override fun onStart() {
        super.onStart()
        viewModel.setToolbarTitle(getPageTitle())
    }
}
