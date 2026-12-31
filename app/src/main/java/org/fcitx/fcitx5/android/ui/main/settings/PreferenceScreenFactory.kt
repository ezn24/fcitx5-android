/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings

import android.app.AlertDialog
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.Fragment
import arrow.core.getOrElse
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.Key
import org.fcitx.fcitx5.android.core.RawConfig
import org.fcitx.fcitx5.android.daemon.FcitxDaemon
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ui.compose.ChoiceRow
import org.fcitx.fcitx5.android.ui.compose.IntRow
import org.fcitx.fcitx5.android.ui.compose.SettingsGroup
import org.fcitx.fcitx5.android.ui.compose.SettingsGroupScope
import org.fcitx.fcitx5.android.ui.compose.SwitchRow
import org.fcitx.fcitx5.android.ui.compose.TextRow
import org.fcitx.fcitx5.android.utils.buildDocumentsProviderIntent
import org.fcitx.fcitx5.android.utils.buildPrimaryStorageIntent
import org.fcitx.fcitx5.android.utils.config.ConfigDescriptor
import org.fcitx.fcitx5.android.utils.config.ConfigDescriptor.ConfigBool
import org.fcitx.fcitx5.android.utils.config.ConfigDescriptor.ConfigCustom
import org.fcitx.fcitx5.android.utils.config.ConfigDescriptor.ConfigEnum
import org.fcitx.fcitx5.android.utils.config.ConfigDescriptor.ConfigEnumList
import org.fcitx.fcitx5.android.utils.config.ConfigDescriptor.ConfigExternal
import org.fcitx.fcitx5.android.utils.config.ConfigDescriptor.ConfigInt
import org.fcitx.fcitx5.android.utils.config.ConfigDescriptor.ConfigKey
import org.fcitx.fcitx5.android.utils.config.ConfigDescriptor.ConfigList
import org.fcitx.fcitx5.android.utils.config.ConfigDescriptor.ConfigString
import org.fcitx.fcitx5.android.utils.config.ConfigType
import org.fcitx.fcitx5.android.utils.navigateWithAnim
import org.fcitx.fcitx5.android.utils.parcelableArray
import org.fcitx.fcitx5.android.utils.toast
import timber.log.Timber

/** One card group of the generated config page. */
class ConfigSegment(
    val title: String?,
    val parent: RawConfig,
    val items: List<ConfigDescriptor<*, *>>
)

/** Builds the Compose page of a fcitx config (`raw["cfg"]` values described by `raw["desc"]`). */
object PreferenceScreenFactory {

    private val hideKeyConfig by AppPrefs.getInstance().advanced.hideKeyConfig

    fun pageTitle(raw: RawConfig): String? =
        ConfigDescriptor.parseTopLevel(raw["desc"]).getOrElse { throw it }.name

    fun segments(raw: RawConfig): List<ConfigSegment> {
        val cfg = raw["cfg"]
        val topLevelDesc = ConfigDescriptor.parseTopLevel(raw["desc"]).getOrElse { throw it }
        val out = mutableListOf<ConfigSegment>()
        collect(cfg, topLevelDesc.values, null, out)
        return out
    }

    private fun collect(
        parent: RawConfig,
        values: List<ConfigDescriptor<*, *>>,
        title: String?,
        out: MutableList<ConfigSegment>
    ) {
        var items = mutableListOf<ConfigDescriptor<*, *>>()
        var currentTitle = title
        fun flush() {
            if (items.isNotEmpty()) out.add(ConfigSegment(currentTitle, parent, items))
            items = mutableListOf()
        }
        values.forEach { d ->
            // Hide key related configs
            if (hideKeyConfig && ConfigType.pretty(d.ty).contains("Key")) return@forEach
            if (d is ConfigCustom) {
                flush()
                val sub = parent[d.name]
                collect(sub, d.customTypeDef?.values ?: emptyList(), d.description ?: d.name, out)
                currentTitle = null
            } else {
                items.add(d)
            }
        }
        flush()
    }

    @Composable
    fun Segments(
        fragment: Fragment,
        segments: List<ConfigSegment>,
        revision: MutableIntState,
        save: () -> Unit
    ) {
        segments.forEach { seg ->
            SettingsGroup(seg.title) {
                seg.items.forEach { d -> configRow(fragment, seg.parent, d, revision, save) }
            }
        }
    }

    private fun SettingsGroupScope.configRow(
        fragment: Fragment,
        parent: RawConfig,
        d: ConfigDescriptor<*, *>,
        revision: MutableIntState,
        save: () -> Unit
    ) {
        val context = fragment.requireContext()
        val title = d.description ?: d.name
        fun changed() {
            revision.intValue++
            save()
        }

        fun <T : Any> navigate(route: T): Boolean = try {
            fragment.navigateWithAnim(route)
            true
        } catch (e: Exception) {
            Timber.w("Unable to navigate(route=$route): $e")
            false
        }

        fun nav(route: () -> Any?) = action(title) { route()?.let { navigate(it) } }

        fun listRow(subtype: ConfigType<*>) = row { shape ->
            @Suppress("UNUSED_VARIABLE") val rev = revision.intValue
            val cfg = parent[d.name]
            val summary = if (subtype == ConfigType.TyKey) {
                val keys = cfg.subItems?.joinToString("\n") { Key.parse(it.value).localizedString }
                if (keys.isNullOrEmpty()) stringResource(R.string.none) else keys
            } else null
            org.fcitx.fcitx5.android.ui.compose.SettingsRow(
                shape = shape,
                title = title,
                summary = summary,
                onClick = {
                    val fm = fragment.parentFragmentManager
                    navigate(SettingsRoute.ListConfig(cfg, d))
                    fm.setFragmentResultListener(d.name, fragment) { _, v ->
                        cfg.subItems = v.parcelableArray(d.name)
                        changed()
                    }
                }
            )
        }

        when (d) {
            is ConfigBool -> row { shape ->
                @Suppress("UNUSED_VARIABLE") val rev = revision.intValue
                SwitchRow(
                    shape = shape,
                    title = title,
                    summary = d.tooltip,
                    checked = parent[d.name].value == "True",
                    onCheckedChange = {
                        parent[d.name].value = if (it) "True" else "False"
                        changed()
                    }
                )
            }
            is ConfigEnum -> row { shape ->
                @Suppress("UNUSED_VARIABLE") val rev = revision.intValue
                val labels = d.entriesI18n ?: d.entries
                ChoiceRow(
                    shape = shape,
                    title = title,
                    options = d.entries.mapIndexed { i, e -> e to (labels.getOrNull(i) ?: e) },
                    selected = parent[d.name].value.ifEmpty { d.defaultValue ?: "" },
                    onSelected = {
                        parent[d.name].value = it
                        changed()
                    }
                )
            }
            is ConfigEnumList -> listRow(ConfigType.TyEnum)
            is ConfigList -> if (d.ty.subtype in ListFragment.supportedSubtypes) {
                listRow(d.ty.subtype)
            } else {
                action(title, "${context.getString(R.string.unimplemented_type)} '${ConfigType.pretty(d.ty)}'") {}
            }
            is ConfigInt -> row { shape ->
                @Suppress("UNUSED_VARIABLE") val rev = revision.intValue
                val min = d.intMin ?: -1_000_000_000
                val max = d.intMax ?: Int.MAX_VALUE
                IntRow(
                    shape = shape,
                    title = title,
                    value = parent[d.name].value.toIntOrNull() ?: d.defaultValue ?: min.coerceAtLeast(0),
                    min = min,
                    max = max,
                    step = 1,
                    unit = "",
                    onValueChange = {
                        parent[d.name].value = it.toString()
                        changed()
                    }
                )
            }
            is ConfigString -> row { shape ->
                @Suppress("UNUSED_VARIABLE") val rev = revision.intValue
                TextRow(
                    shape = shape,
                    title = title,
                    value = parent[d.name].value,
                    description = d.tooltip,
                    onValueChange = {
                        parent[d.name].value = it
                        changed()
                    }
                )
            }
            is ConfigKey -> row { shape ->
                @Suppress("UNUSED_VARIABLE") val rev = revision.intValue
                val current = parent[d.name].value.ifEmpty { d.defaultValue ?: "" }
                val none = stringResource(R.string.none)
                org.fcitx.fcitx5.android.ui.compose.SettingsRow(
                    shape = shape,
                    title = title,
                    summary = Key.parse(current).localizedString.ifEmpty { none },
                    onClick = {
                        val ui = KeyPreferenceUi(context).apply { setKey(Key.parse(current)) }
                        AlertDialog.Builder(context)
                            .setTitle(title)
                            .setView(ui.root)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                parent[d.name].value = ui.lastKey.portableString
                                changed()
                            }
                            .setNeutralButton(android.R.string.cancel, null)
                            .show()
                    }
                )
            }
            is ConfigExternal -> when (d.knownType) {
                ConfigExternal.ETy.PinyinDict -> nav { SettingsRoute.PinyinDict("") }
                ConfigExternal.ETy.Punctuation -> nav {
                    // fcitx://config/addon/punctuation/punctuationmap/zh_CN
                    SettingsRoute.Punctuation(title, d.uri?.substringAfterLast('/'))
                }
                ConfigExternal.ETy.QuickPhrase -> nav { SettingsRoute.QuickPhraseList }
                ConfigExternal.ETy.Chttrans -> nav {
                    SettingsRoute.AddonConfig(d.description ?: d.name, "chttrans")
                }
                ConfigExternal.ETy.TableGlobal -> nav {
                    SettingsRoute.AddonConfig(d.description ?: d.name, "table")
                }
                ConfigExternal.ETy.AndroidTable -> nav { SettingsRoute.TableInputMethods }
                ConfigExternal.ETy.PinyinCustomPhrase -> nav { SettingsRoute.PinyinCustomPhrase }
                ConfigExternal.ETy.MultiSelect -> nav {
                    d.uri?.let { parseMultiSelectRoute(it, title) }
                }
                ConfigExternal.ETy.AddonDirProfileManager -> nav {
                    d.uri?.let { parseAddonDirProfileRoute(it, title) }
                }
                ConfigExternal.ETy.AddonAction -> action(title) {
                    d.uri?.let { parseAddonActionRoute(it) }?.let { (addon, path) ->
                        runAddonAction(context, addon, path)
                    }
                }
                ConfigExternal.ETy.RimeUserDataDir -> action(
                    title,
                    onLongClick = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        { openCurrentRimeDataDir(context) }
                    } else null
                ) {
                    AlertDialog.Builder(context)
                        .setTitle(title)
                        .setMessage(R.string.open_rime_user_data_dir)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            openCurrentRimeDataDir(context)
                        }
                        .show()
                }
                else -> action(
                    title,
                    "${context.getString(R.string.unimplemented_type)} '${ConfigType.pretty(d.ty)}'"
                ) {}
            }
            is ConfigCustom -> {}
        }
    }

    internal fun parseMultiSelectRoute(
        uriText: String,
        title: String
    ): SettingsRoute.MultiSelect? {
        val uri = Uri.parse(uriText)
        val segments = uri.pathSegments
        if (segments.size < 3 || segments.first() != "addon") {
            Timber.w("Invalid multi-select URI: $uriText")
            return null
        }
        val addon = segments[1]
        val path = segments.drop(2).joinToString("/")
        val option = uri.getQueryParameter("option")
        if (option.isNullOrBlank()) {
            Timber.w("Missing option in multi-select URI: $uriText")
            return null
        }
        val min = uri.getQueryParameter("min")?.toIntOrNull() ?: 0
        return SettingsRoute.MultiSelect(
            title = title,
            addon = addon,
            path = path,
            option = option,
            min = min
        )
    }

    internal fun parseAddonDirProfileRoute(
        uriText: String,
        title: String
    ): SettingsRoute.AddonDirProfileManager? {
        val uri = Uri.parse(uriText)
        val segments = uri.pathSegments
        if (segments.size < 3 || segments.first() != "addon") {
            Timber.w("Invalid addon dir profile URI: $uriText")
            return null
        }
        val addon = segments[1]
        val path = segments.drop(2).joinToString("/")
        if (addon.isBlank() || path.isBlank()) {
            Timber.w("Invalid addon/path in URI: $uriText")
            return null
        }
        return SettingsRoute.AddonDirProfileManager(title, addon, path)
    }

    internal fun parseAddonActionRoute(uriText: String): Pair<String, String>? {
        val uri = Uri.parse(uriText)
        val segments = uri.pathSegments
        if (segments.size < 3 || segments.first() != "addon") {
            Timber.w("Invalid addon action URI: $uriText")
            return null
        }
        val addon = segments[1]
        val path = segments.drop(2).joinToString("/")
        if (addon.isBlank() || path.isBlank()) {
            Timber.w("Invalid addon action target in URI: $uriText")
            return null
        }
        return addon to path
    }

    internal fun runAddonAction(context: Context, addon: String, path: String): Boolean {
        FcitxApplication.getInstance().coroutineScope.launch {
            val connectionName = "settings-addon-action-${System.nanoTime()}"
            val conn = FcitxDaemon.connect(connectionName)
            try {
                conn.runOnReady {
                    setAddonSubConfig(addon, path, RawConfig())
                }
                context.toast(R.string.done)
            } catch (e: Exception) {
                Timber.w("Addon action failed: addon=$addon path=$path error=$e")
                context.toast(e)
            } finally {
                FcitxDaemon.disconnect(connectionName)
            }
        }
        return true
    }

    internal fun openCurrentRimeDataDir(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return try {
                context.startActivity(buildDocumentsProviderIntent())
                true
            } catch (e: Exception) {
                context.toast(e)
                false
            }
        }

        FcitxApplication.getInstance().coroutineScope.launch {
            val connectionName = "settings-rime-user-dir-${System.nanoTime()}"
            val conn = FcitxDaemon.connect(connectionName)
            val currentDir = try {
                conn.runOnReady {
                    val raw = getAddonSubConfig("rime", "profile-manager")
                    val cfg = raw.findByName("cfg") ?: raw
                    cfg.findByName("Current")?.value?.trim().orEmpty().ifBlank { "rime" }
                }
            } catch (e: Exception) {
                Timber.w("Unable to get current rime directory: $e")
                "rime"
            } finally {
                FcitxDaemon.disconnect(connectionName)
            }
            try {
                context.startActivity(buildPrimaryStorageIntent("data/$currentDir"))
            } catch (e: Exception) {
                try {
                    context.startActivity(buildDocumentsProviderIntent())
                } catch (fallback: Exception) {
                    context.toast(fallback)
                }
            }
        }
        return true
    }

}
