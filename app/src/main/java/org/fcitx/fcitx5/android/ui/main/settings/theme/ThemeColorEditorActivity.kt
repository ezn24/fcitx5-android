/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.theme

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Parcelable
import android.view.View
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContract
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import kotlinx.parcelize.Parcelize
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.compose.SettingsScaffold
import org.fcitx.fcitx5.android.utils.parcelable

class ThemeColorEditorActivity : AppCompatActivity() {

    @Parcelize
    data class EditorInput(
        val fieldName: String,
        @StringRes val titleRes: Int,
        val initialColor: Int,
        val allowClear: Boolean = false
    ) : Parcelable

    @Parcelize
    data class EditorResult(
        val fieldName: String,
        val color: Int?
    ) : Parcelable

    class Contract : ActivityResultContract<EditorInput, EditorResult?>() {
        override fun createIntent(context: Context, input: EditorInput): Intent =
            Intent(context, ThemeColorEditorActivity::class.java).apply {
                putExtra(EXTRA_INPUT, input)
            }

        override fun parseResult(resultCode: Int, intent: Intent?): EditorResult? =
            intent?.parcelable(EXTRA_RESULT)
    }

    private lateinit var currentInput: EditorInput

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        currentInput = intent.parcelable(EXTRA_INPUT) ?: run {
            finish()
            return
        }
        val input = currentInput
        setContent {
            var color by remember { mutableIntStateOf(input.initialColor) }
            val hsv = remember { FloatArray(3).also { Color.colorToHSV(input.initialColor, it) } }
            var hue by remember { mutableFloatStateOf(hsv[0]) }
            var saturation by remember { mutableFloatStateOf(hsv[1]) }
            var value by remember { mutableFloatStateOf(hsv[2]) }
            var text by remember { mutableStateOf(formatArgbHex(input.initialColor)) }

            fun updateFromHsv() {
                color = Color.HSVToColor(Color.alpha(color), floatArrayOf(hue, saturation, value))
                text = formatArgbHex(color)
            }

            SettingsScaffold(
                title = stringResource(input.titleRes),
                onBack = { finish() },
                actions = {
                    if (input.allowClear) {
                        TextButton(onClick = { finishWithResult(null) }) { Text(stringResource(R.string.clear)) }
                    }
                    IconButton(onClick = { finishWithResult(color) }) {
                        Icon(painterResource(R.drawable.ic_baseline_check_24), contentDescription = null)
                    }
                }
            ) { padding ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .padding(padding)
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Box(
                        Modifier
                            .width(260.dp)
                            .height(96.dp)
                            .clip(RoundedCornerShape(16.dp))
                    ) {
                        AndroidView(
                            factory = { ctx -> View(ctx).apply { background = createCheckerboardDrawable((8 * ctx.resources.displayMetrics.density).toInt()) } },
                            modifier = Modifier.matchParentSize()
                        )
                        Box(
                            Modifier
                                .matchParentSize()
                                .background(androidx.compose.ui.graphics.Color(color))
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AndroidView(
                            factory = { ctx ->
                                SaturationValuePickerView(ctx).apply {
                                    onColorChanged = { s, v ->
                                        saturation = s
                                        value = v
                                        updateFromHsv()
                                    }
                                }
                            },
                            update = {
                                it.setHue(hue)
                                it.setSaturation(saturation)
                                it.setValue(value)
                            },
                            modifier = Modifier.size(180.dp)
                        )
                        AndroidView(
                            factory = { ctx ->
                                HueSliderView(ctx).apply {
                                    onHueChanged = { h ->
                                        hue = h
                                        updateFromHsv()
                                    }
                                }
                            },
                            update = { it.setHue(hue) },
                            modifier = Modifier
                                .width(28.dp)
                                .height(180.dp)
                        )
                        AndroidView(
                            factory = { ctx ->
                                AlphaPreviewSlider(ctx).apply {
                                    orientation = AlphaPreviewSlider.Orientation.Vertical
                                    onAlphaChanged = { a ->
                                        color = Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
                                        text = formatArgbHex(color)
                                    }
                                }
                            },
                            update = {
                                it.setColor(color)
                                it.setAlpha(Color.alpha(color))
                            },
                            modifier = Modifier
                                .width(28.dp)
                                .height(180.dp)
                        )
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { newText ->
                            text = newText
                            parseArgbHex(newText)?.let { parsed ->
                                color = parsed
                                val h = FloatArray(3)
                                Color.colorToHSV(parsed, h)
                                hue = h[0]
                                saturation = h[1]
                                value = h[2]
                            }
                        },
                        label = { Text(stringResource(R.string.theme_color_editor_argb_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    private fun finishWithResult(color: Int?) {
        setResult(
            RESULT_OK,
            Intent().apply {
                putExtra(EXTRA_RESULT, EditorResult(currentInput.fieldName, color))
            }
        )
        finish()
    }

    private fun createCheckerboardDrawable(tileSize: Int): BitmapDrawable {
        val size = tileSize * 2
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.color = 0xFFCCCCCC.toInt()
        canvas.drawRect(0f, 0f, tileSize.toFloat(), tileSize.toFloat(), paint)
        canvas.drawRect(tileSize.toFloat(), tileSize.toFloat(), size.toFloat(), size.toFloat(), paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawRect(tileSize.toFloat(), 0f, size.toFloat(), tileSize.toFloat(), paint)
        canvas.drawRect(0f, tileSize.toFloat(), tileSize.toFloat(), size.toFloat(), paint)
        return BitmapDrawable(resources, bitmap).apply {
            setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
        }
    }

    private fun formatArgbHex(color: Int): String = String.format(
        "#%02X%02X%02X%02X",
        Color.alpha(color),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )

    private fun parseArgbHex(input: String): Int? {
        val normalized = input.trim().removePrefix("#")
        val hex = when (normalized.length) {
            6 -> "FF$normalized"
            8 -> normalized
            else -> return null
        }
        return try {
            java.lang.Long.parseLong(hex, 16).toInt()
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val EXTRA_INPUT = "theme_color_editor_input"
        const val EXTRA_RESULT = "theme_color_editor_result"
    }
}
