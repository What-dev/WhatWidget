package com.whatdev.whatwidget.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.window.WindowDialog
import kotlin.math.roundToInt

private val SolidBgPresets = listOf(
    0xCC1E222B.toInt(), // Slate Dark
    0xE6000000.toInt(), // Deep Black
    0xD9FFFFFF.toInt(), // Frosted White
    0xCC1B3A5C.toInt(), // Ocean Blue
    0xCC3B1E54.toInt(), // Plum Purple
    0xCC1E4631.toInt(), // Forest Green
    0xCC5C2E1E.toInt(), // Warm Terracotta
    0xCC6B4F1D.toInt(), // Amber Gold
)

internal val ForegroundPresets = listOf(
    AndroidColor.WHITE,
    0xFF14161A.toInt(), // Dark Ink
    0xFFFFD54F.toInt(), // Warm Amber
    0xFF64B5F6.toInt(), // Sky Blue
    0xFF81C784.toInt(), // Mint Green
    0xFFFF8A65.toInt(), // Coral
    0xFFCE93D8.toInt(), // Lavender
    0xFFF48FB1.toInt(), // Rose
)

@Composable
internal fun ColorPickerSection(
    label: String,
    color: Int,
    allowAlpha: Boolean,
    isForeground: Boolean,
    colors: WhatWidgetColors,
    onColorChange: (Int) -> Unit,
) {
    var showDialog by remember { mutableStateOf(false) }
    val presets = if (isForeground) ForegroundPresets else SolidBgPresets

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = formatHex(color, allowAlpha),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = colors.secondary,
                )
                Button(
                    onClick = { showDialog = true },
                    modifier = Modifier.height(32.dp),
                ) {
                    Text("Custom", fontSize = 12.sp)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            presets.forEach { preset ->
                val selected = preset == color
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(preset))
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) colors.accent else colors.divider,
                            shape = CircleShape,
                        )
                        .clickable { onColorChange(preset) },
                )
            }
        }
    }

    if (showDialog) {
        ColorPickerDialog(
            title = label,
            initialColor = color,
            allowAlpha = allowAlpha,
            colors = colors,
            onDismiss = { showDialog = false },
            onConfirm = { picked ->
                showDialog = false
                onColorChange(picked)
            },
        )
    }
}

@Composable
internal fun ColorPickerDialog(
    title: String,
    initialColor: Int,
    allowAlpha: Boolean,
    colors: WhatWidgetColors,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var r by remember(initialColor) { mutableIntStateOf(AndroidColor.red(initialColor)) }
    var g by remember(initialColor) { mutableIntStateOf(AndroidColor.green(initialColor)) }
    var b by remember(initialColor) { mutableIntStateOf(AndroidColor.blue(initialColor)) }
    var a by remember(initialColor) {
        mutableIntStateOf(if (allowAlpha) AndroidColor.alpha(initialColor) else 255)
    }
    val current = AndroidColor.argb(a, r, g, b)

    WindowDialog(
        show = true,
        title = title,
        summary = formatHex(current, allowAlpha),
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(SquircleShape(14.dp))
                    .background(Color(current))
                    .border(1.dp, colors.divider, SquircleShape(14.dp)),
            )
            ChannelSlider("Red", r, colors) { r = it }
            ChannelSlider("Green", g, colors) { g = it }
            ChannelSlider("Blue", b, colors) { b = it }
            if (allowAlpha) {
                ChannelSlider("Opacity", a, colors) { a = it }
            }
            DialogButtonBar(
                negative = DialogButtonBarAction("Cancel") { onDismiss() },
                positive = DialogButtonBarAction("Apply") { onConfirm(current) },
            )
        }
    }
}

@Composable
private fun ChannelSlider(
    name: String,
    value: Int,
    colors: WhatWidgetColors,
    onChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name, fontSize = 13.sp, color = colors.secondary)
            Text(value.toString(), fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = colors.primary)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

internal fun formatHex(color: Int, includeAlpha: Boolean): String = if (includeAlpha) {
    String.format("#%08X", color)
} else {
    String.format("#%06X", color and 0xFFFFFF)
}
