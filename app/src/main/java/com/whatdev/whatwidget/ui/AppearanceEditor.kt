package com.whatdev.whatwidget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whatdev.whatwidget.BackgroundMode
import com.whatdev.whatwidget.CardShape
import com.whatdev.whatwidget.WidgetAppearance
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Text

/**
 * Shared appearance editor used both in General (global defaults) and in Widgets (per-widget
 * overrides when a widget breaks off from the default scheme).
 */
@Composable
internal fun AppearanceEditor(
    appearance: WidgetAppearance,
    colors: WhatWidgetColors,
    foregroundLabel: String = "Custom icon & text color",
    showForeground: Boolean = true,
    onChange: (WidgetAppearance) -> Unit,
) {
    val shapes = CardShape.entries
    val modes = BackgroundMode.entries
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Card Shape", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
        SegmentButton(
            items = shapes.map { it.label },
            selectedIndex = appearance.shape.ordinal,
            onSelectedIndexChange = { idx ->
                onChange(appearance.copy(shape = shapes[idx]))
            },
            modifier = Modifier.fillMaxWidth(),
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

        Text("Background Style", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
        SegmentButton(
            items = modes.map { it.label },
            selectedIndex = appearance.backgroundMode.ordinal,
            onSelectedIndexChange = { idx ->
                onChange(appearance.copy(backgroundMode = modes[idx]))
            },
            modifier = Modifier.fillMaxWidth(),
        )

        when (appearance.backgroundMode) {
            BackgroundMode.STOCK -> {
                SettingSwitchRow(
                    title = "Contour Glow",
                    subtitle = "Matches ColorOS liquid-glass rim glow when enabled in system settings",
                    checked = appearance.contourGlow,
                    colors = colors,
                    onCheckedChange = { onChange(appearance.copy(contourGlow = it)) },
                )
            }
            BackgroundMode.BLUR -> {
                Text(
                    text = "Uses SystemUI's SurfaceFlinger frosted window blur without rim glow.",
                    fontSize = 13.sp,
                    color = colors.secondary,
                )
            }
            BackgroundMode.SOLID -> {
                ColorPickerSection(
                    label = "Solid Background Color",
                    color = appearance.solidBackgroundColor,
                    allowAlpha = true,
                    isForeground = false,
                    colors = colors,
                    onColorChange = { onChange(appearance.copy(solidBackgroundColor = it)) },
                )
            }
        }

        if (showForeground) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            SettingSwitchRow(
                title = foregroundLabel,
                subtitle = if (appearance.useCustomForegroundColor) {
                    "Overrides the default white widget icon & text"
                } else {
                    "Using default crisp white"
                },
                checked = appearance.useCustomForegroundColor,
                colors = colors,
                onCheckedChange = { onChange(appearance.copy(useCustomForegroundColor = it)) },
            )

            if (appearance.useCustomForegroundColor) {
                ColorPickerSection(
                    label = "Foreground Color",
                    color = appearance.foregroundColor,
                    allowAlpha = false,
                    isForeground = true,
                    colors = colors,
                    onColorChange = { onChange(appearance.copy(foregroundColor = it)) },
                )
            }
        }
    }
}
