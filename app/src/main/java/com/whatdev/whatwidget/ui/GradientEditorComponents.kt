package com.whatdev.whatwidget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whatdev.whatwidget.CustomGradient
import com.whatdev.whatwidget.GradientStop
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import kotlin.math.abs
import kotlin.math.roundToInt

private val GradientSwatches = listOf(
    0xFFFFFFFF.toInt(),
    0xFF38BDF8.toInt(), // Sky Blue
    0xFF34D399.toInt(), // Mint Green
    0xFFFBBF24.toInt(), // Warm Amber
    0xFFFF6B6B.toInt(), // Coral Red
    0xFFC084FC.toInt(), // Lavender
    0xFFF472B6.toInt(), // Rose Pink
    0xFF6366F1.toInt(), // Indigo
    0xFF14161A.toInt(), // Deep Ink
)

/**
 * Interactive multi-stop gradient editor styled with COUI components (`Button`, `Slider`,
 * `HorizontalDivider`, `SquircleShape`, and `ColorPickerDialog`).
 */
@Composable
internal fun GradientEditorSection(
    gradient: CustomGradient,
    defaultGradient: CustomGradient,
    colors: WhatWidgetColors,
    onGradientChange: (CustomGradient) -> Unit,
) {
    val normalized = remember(gradient) { gradient.normalized() }
    val stops = normalized.stops
    var selectedIdx by remember { mutableIntStateOf(0) }
    val safeIdx = selectedIdx.coerceIn(0, stops.lastIndex)
    val selectedStop = stops[safeIdx]
    var showColorDialog by remember { mutableStateOf(false) }

    fun commitStops(updated: List<GradientStop>, trackStop: GradientStop? = null) {
        val sorted = updated
            .map { GradientStop(it.position.coerceIn(0f, 1f), it.color) }
            .sortedBy { it.position }
            .take(CustomGradient.MAX_STOPS)
        if (trackStop != null) {
            val found = sorted.indexOfFirst {
                it.color == trackStop.color && abs(it.position - trackStop.position) < 0.0005f
            }
            if (found >= 0) selectedIdx = found
        }
        onGradientChange(CustomGradient(sorted))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header row: title + stop count badge + Reset button.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Custom Gradient",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.primary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.card)
                        .border(1.dp, colors.divider, RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "${stops.size} colors",
                        fontSize = 12.sp,
                        color = colors.secondary,
                    )
                }
                Button(
                    onClick = {
                        selectedIdx = 0
                        onGradientChange(defaultGradient)
                    },
                    modifier = Modifier.height(32.dp),
                ) {
                    Text("Reset", fontSize = 12.sp)
                }
            }
        }

        // Interactive gradient bar with draggable color stops.
        GradientScaleBar(
            gradient = normalized,
            selectedIdx = safeIdx,
            accentColor = colors.accent,
            borderColor = colors.divider,
            onSelectStop = { idx -> selectedIdx = idx },
            onMoveStop = { idx, newPos ->
                val target = stops.getOrNull(idx) ?: return@GradientScaleBar
                val replacement = GradientStop(newPos.coerceIn(0f, 1f), target.color)
                val next = stops.toMutableList().apply { set(idx, replacement) }
                commitStops(next, replacement)
            },
            onAddStopAt = { pos ->
                if (stops.size < CustomGradient.MAX_STOPS) {
                    val inserted = GradientStop(pos.coerceIn(0f, 1f), normalized.sample(pos))
                    commitStops(stops + inserted, inserted)
                }
            },
        )

        // Action buttons: + Add Color / Remove / Space Evenly.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    if (stops.size < CustomGradient.MAX_STOPS) {
                        val gapPos = findLargestGapMidpoint(stops)
                        val inserted = GradientStop(gapPos, normalized.sample(gapPos))
                        commitStops(stops + inserted, inserted)
                    }
                },
                enabled = stops.size < CustomGradient.MAX_STOPS,
                modifier = Modifier.weight(1f).height(34.dp),
            ) {
                Text("+ Add Color", fontSize = 12.sp, maxLines = 1)
            }
            Button(
                onClick = {
                    if (stops.size > CustomGradient.MIN_STOPS) {
                        val next = stops.toMutableList().apply { removeAt(safeIdx) }
                        selectedIdx = safeIdx.coerceAtMost(next.lastIndex)
                        commitStops(next)
                    }
                },
                enabled = stops.size > CustomGradient.MIN_STOPS,
                modifier = Modifier.weight(1f).height(34.dp),
            ) {
                Text("Remove", fontSize = 12.sp, maxLines = 1)
            }
            Button(
                onClick = { onGradientChange(normalized.spaceEvenly()) },
                modifier = Modifier.weight(1f).height(34.dp),
            ) {
                Text("Space Evenly", fontSize = 12.sp, maxLines = 1)
            }
        }

        HorizontalDivider()

        // Selected Stop Editor.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Stop ${safeIdx + 1} of ${stops.size}",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.primary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = formatHex(selectedStop.color, includeAlpha = false),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = colors.secondary,
                )
                Button(
                    onClick = { showColorDialog = true },
                    modifier = Modifier.height(32.dp),
                ) {
                    Text("Custom", fontSize = 12.sp)
                }
            }
        }

        // Position slider.
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Position", fontSize = 13.sp, color = colors.secondary)
                Text(
                    text = "${(selectedStop.position * 100f).roundToInt()}%",
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    color = colors.primary,
                )
            }
            Slider(
                value = selectedStop.position,
                onValueChange = { pos ->
                    val replacement = GradientStop(pos.coerceIn(0f, 1f), selectedStop.color)
                    val next = stops.toMutableList().apply { set(safeIdx, replacement) }
                    commitStops(next, replacement)
                },
                valueRange = 0f..1f,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Quick color swatches for selected stop.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GradientSwatches.forEach { swatch ->
                val isSelected = swatch == selectedStop.color
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(swatch))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) colors.accent else colors.divider,
                            shape = CircleShape,
                        )
                        .clickable {
                            val replacement = GradientStop(selectedStop.position, swatch)
                            val next = stops.toMutableList().apply { set(safeIdx, replacement) }
                            commitStops(next, replacement)
                        },
                )
            }
        }

        HorizontalDivider()

        // Presets strip.
        Text("Presets", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.secondary)
        val allPresets = remember(defaultGradient) {
            listOf("Default" to defaultGradient) + CustomGradient.PRESETS
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            allPresets.forEach { (name, preset) ->
                val colorStops = remember(preset) {
                    preset.normalized().stops.map { it.position to Color(it.color) }.toTypedArray()
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.card)
                        .border(1.dp, colors.divider, RoundedCornerShape(999.dp))
                        .clickable {
                            selectedIdx = 0
                            onGradientChange(preset)
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(12.dp)
                            .clip(SquircleShape(4.dp))
                            .background(Brush.horizontalGradient(*colorStops))
                            .border(0.5.dp, colors.divider, SquircleShape(4.dp)),
                    )
                    Text(
                        text = name,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary,
                    )
                }
            }
        }
    }

    if (showColorDialog) {
        ColorPickerDialog(
            title = "Stop ${safeIdx + 1} Color",
            initialColor = selectedStop.color,
            allowAlpha = false,
            colors = colors,
            onDismiss = { showColorDialog = false },
            onConfirm = { picked ->
                showColorDialog = false
                val replacement = GradientStop(selectedStop.position, picked)
                val next = stops.toMutableList().apply { set(safeIdx, replacement) }
                commitStops(next, replacement)
            },
        )
    }
}

@Composable
private fun GradientScaleBar(
    gradient: CustomGradient,
    selectedIdx: Int,
    accentColor: Color,
    borderColor: Color,
    onSelectStop: (Int) -> Unit,
    onMoveStop: (Int, Float) -> Unit,
    onAddStopAt: (Float) -> Unit,
) {
    val currentStops by rememberUpdatedState(gradient.stops)
    val currentSelected by rememberUpdatedState(selectedIdx)
    val currentOnSelect by rememberUpdatedState(onSelectStop)
    val currentOnMove by rememberUpdatedState(onMoveStop)
    val currentOnAdd by rememberUpdatedState(onAddStopAt)

    val density = LocalDensity.current
    val hitSlopPx = with(density) { 22.dp.toPx() }
    val barPaddingPx = with(density) { 14.dp.toPx() }

    val brushStops = remember(gradient) {
        gradient.stops.map { it.position to Color(it.color) }.toTypedArray()
    }

    var draggingIdx by remember { mutableIntStateOf(-1) }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val usableW = (size.width - barPaddingPx * 2f).coerceAtLeast(1f)
                    val stops = currentStops
                    val nearestIdx = stops.indices.minByOrNull { idx ->
                        val pinX = barPaddingPx + stops[idx].position * usableW
                        abs(offset.x - pinX)
                    }
                    if (nearestIdx != null) {
                        val pinX = barPaddingPx + stops[nearestIdx].position * usableW
                        if (abs(offset.x - pinX) <= hitSlopPx) {
                            currentOnSelect(nearestIdx)
                            return@detectTapGestures
                        }
                    }
                    val pos = ((offset.x - barPaddingPx) / usableW).coerceIn(0f, 1f)
                    currentOnAdd(pos)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        val usableW = (size.width - barPaddingPx * 2f).coerceAtLeast(1f)
                        val stops = currentStops
                        val nearestIdx = stops.indices.minByOrNull { idx ->
                            val pinX = barPaddingPx + stops[idx].position * usableW
                            abs(startOffset.x - pinX)
                        }
                        if (nearestIdx != null) {
                            val pinX = barPaddingPx + stops[nearestIdx].position * usableW
                            if (abs(startOffset.x - pinX) <= hitSlopPx * 1.4f) {
                                draggingIdx = nearestIdx
                                currentOnSelect(nearestIdx)
                            } else {
                                draggingIdx = -1
                            }
                        }
                    },
                    onDragEnd = { draggingIdx = -1 },
                    onDragCancel = { draggingIdx = -1 },
                    onHorizontalDrag = { change, _ ->
                        val idx = if (draggingIdx >= 0) currentSelected else return@detectHorizontalDragGestures
                        change.consume()
                        val usableW = (size.width - barPaddingPx * 2f).coerceAtLeast(1f)
                        val pos = ((change.position.x - barPaddingPx) / usableW).coerceIn(0f, 1f)
                        currentOnMove(idx, pos)
                    },
                )
            },
    ) {
        val barH = 28.dp.toPx()
        val barTop = (size.height - barH) * 0.5f
        val barLeft = barPaddingPx
        val usableW = (size.width - barPaddingPx * 2f).coerceAtLeast(1f)
        val corner = barH * 0.5f

        drawRoundRect(
            brush = Brush.horizontalGradient(
                colorStops = brushStops,
                startX = barLeft,
                endX = barLeft + usableW,
            ),
            topLeft = Offset(barLeft, barTop),
            size = androidx.compose.ui.geometry.Size(usableW, barH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner),
        )
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(barLeft, barTop),
            size = androidx.compose.ui.geometry.Size(usableW, barH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner),
            style = Stroke(width = 1.dp.toPx()),
        )

        val cy = size.height * 0.5f
        currentStops.forEachIndexed { idx, stop ->
            val cx = barLeft + stop.position * usableW
            val isSelected = idx == currentSelected
            val r = if (isSelected) 12.dp.toPx() else 9.5.dp.toPx()

            if (isSelected) {
                drawCircle(
                    color = accentColor,
                    radius = r + 3.dp.toPx(),
                    center = Offset(cx, cy),
                )
            }
            drawCircle(
                color = Color.White,
                radius = r + 1.5.dp.toPx(),
                center = Offset(cx, cy),
            )
            drawCircle(
                color = Color(stop.color),
                radius = r - 0.5.dp.toPx(),
                center = Offset(cx, cy),
            )
        }
    }
}

private fun findLargestGapMidpoint(stops: List<GradientStop>): Float {
    if (stops.isEmpty()) return 0.5f
    var bestStart = 0f
    var bestEnd = 1f
    var bestGap = -1f
    if (stops.first().position > bestGap) {
        bestGap = stops.first().position
        bestStart = 0f
        bestEnd = stops.first().position
    }
    for (i in 0 until stops.lastIndex) {
        val gap = stops[i + 1].position - stops[i].position
        if (gap > bestGap) {
            bestGap = gap
            bestStart = stops[i].position
            bestEnd = stops[i + 1].position
        }
    }
    val tailGap = 1f - stops.last().position
    if (tailGap > bestGap) {
        bestStart = stops.last().position
        bestEnd = 1f
    }
    return ((bestStart + bestEnd) * 0.5f).coerceIn(0f, 1f)
}
