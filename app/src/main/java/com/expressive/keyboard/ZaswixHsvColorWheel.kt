package com.expressive.keyboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

object ZaswixColorWheelMath {
    fun formatHex(argb: Long, includeAlpha: Boolean = false): String {
        val v = argb and 0xFFFFFFFFL
        return if (includeAlpha) "#%08X".format(v) else "#%06X".format(v and 0xFFFFFFL)
    }

    fun parseHexColor(raw: String): Long? {
        val clean = raw.trim().removePrefix("#")
        return when (clean.length) {
            6 -> clean.toLongOrNull(16)?.let { 0xFF000000L or it }
            8 -> clean.toLongOrNull(16)
            else -> null
        }
    }

    fun hsvToArgb(hueDeg: Float, saturation: Float, value: Float, alpha: Float = 1f): Long {
        val h = ((hueDeg % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val aInt = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val c = v * s
        val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
        val m = v - c
        val (rf, gf, bf) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val rInt = ((rf + m) * 255f).roundToInt().coerceIn(0, 255)
        val gInt = ((gf + m) * 255f).roundToInt().coerceIn(0, 255)
        val bInt = ((bf + m) * 255f).roundToInt().coerceIn(0, 255)
        return (aInt.toLong() shl 24) or (rInt.toLong() shl 16) or (gInt.toLong() shl 8) or bInt.toLong()
    }

    fun argbToHsv(argb: Long): FloatArray {
        val r = ((argb ushr 16) and 0xFFL) / 255f
        val g = ((argb ushr 8) and 0xFFL) / 255f
        val b = (argb and 0xFFL) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        val hue = when {
            delta < 1e-5f -> 0f
            max == r -> 60f * (((g - b) / delta) % 6f)
            max == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { ((it % 360f) + 360f) % 360f }
        val sat = if (max <= 1e-5f) 0f else (delta / max).coerceIn(0f, 1f)
        val value = max.coerceIn(0f, 1f)
        return floatArrayOf(hue, sat, value)
    }
}

@Composable
internal fun ZaswixHsvColorWheelDialog(
    title: String,
    initialArgb: Int,
    allowAuto: Boolean = false,
    supportsAlpha: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val startLong = if (initialArgb == 0) 0xFFFF0000L else (initialArgb.toLong() and 0xFFFFFFFFL)
    val initialHsv = remember(startLong) { ZaswixColorWheelMath.argbToHsv(startLong) }
    var hue by remember(startLong) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(startLong) { mutableFloatStateOf(initialHsv[1]) }
    var value by remember(startLong) { mutableFloatStateOf(initialHsv[2]) }
    var alpha by remember(startLong) {
        mutableFloatStateOf(if (supportsAlpha) (((startLong ushr 24) and 0xFFL) / 255f).coerceIn(0f, 1f) else 1f)
    }

    val currentArgb = remember(hue, saturation, value, alpha, supportsAlpha) {
        ZaswixColorWheelMath.hsvToArgb(hue, saturation, value, if (supportsAlpha) alpha else 1f)
    }
    var hexText by remember(currentArgb) {
        mutableStateOf(ZaswixColorWheelMath.formatHex(currentArgb, includeAlpha = supportsAlpha))
    }

    fun applyArgb(argb: Long) {
        val hsv = ZaswixColorWheelMath.argbToHsv(argb)
        hue = hsv[0]
        saturation = hsv[1]
        value = hsv[2]
        if (supportsAlpha) alpha = (((argb ushr 24) and 0xFFL) / 255f).coerceIn(0f, 1f)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(Color(currentArgb))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                )
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        ZaswixColorWheelMath.formatHex(currentArgb, includeAlpha = supportsAlpha),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HsvWheelCanvas(
                    hue = hue,
                    saturation = saturation,
                    value = value,
                    onHueSatChange = { h, s -> hue = h; saturation = s },
                    modifier = Modifier.size(210.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(0xFFFF0000L to "Red", 0xFF000000L to "Black", 0xFFFFFFFFL to "White").forEach { (col, lbl) ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable { applyArgb(col) }
                        ) {
                            Row(
                                Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(Color(col)).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                                Text(lbl, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                GradientBar(
                    label = "Brightness",
                    valueText = "${(value * 100).roundToInt()}%",
                    fraction = value,
                    startColor = Color.Black,
                    endColor = Color(ZaswixColorWheelMath.hsvToArgb(hue, saturation, 1f, 1f)),
                    onFractionChange = { value = it }
                )
                if (supportsAlpha) {
                    GradientBar(
                        label = "Opacity",
                        valueText = "${(alpha * 100).roundToInt()}%",
                        fraction = alpha,
                        startColor = Color(ZaswixColorWheelMath.hsvToArgb(hue, saturation, value, 0f)),
                        endColor = Color(ZaswixColorWheelMath.hsvToArgb(hue, saturation, value, 1f)),
                        onFractionChange = { alpha = it }
                    )
                }
                OutlinedTextField(
                    value = hexText,
                    onValueChange = { input ->
                        hexText = input.take(9)
                        ZaswixColorWheelMath.parseHexColor(input)?.let { parsed ->
                            applyArgb(if (supportsAlpha) parsed else (0xFF000000L or (parsed and 0xFFFFFFL)))
                        }
                    },
                    label = { Text(if (supportsAlpha) "Hex (#AARRGGBB or #RRGGBB)" else "Hex (#RRGGBB)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (allowAuto) {
                    TextButton(onClick = { onConfirm(0) }) { Text("Auto") }
                }
                TextButton(onClick = { onConfirm(currentArgb.toInt()) }) { Text("Apply") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun HsvWheelCanvas(
    hue: Float,
    saturation: Float,
    value: Float,
    onHueSatChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val hueStops = remember {
        listOf(
            Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
            Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000)
        )
    }
    Box(
        modifier = modifier.pointerInput(Unit) {
            fun updateFromOffset(pos: Offset) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val radius = (minOf(size.width, size.height) / 2f).coerceAtLeast(1f)
                val dx = pos.x - cx
                val dy = pos.y - cy
                val dist = hypot(dx, dy).coerceAtMost(radius)
                val nextSat = (dist / radius).coerceIn(0f, 1f)
                val rawDeg = atan2(dy, dx) * (180f / PI.toFloat())
                val nextHue = ((rawDeg % 360f) + 360f) % 360f
                onHueSatChange(nextHue, nextSat)
            }
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                updateFromOffset(down.position)
                drag(down.id) { change -> change.consume(); updateFromOffset(change.position) }
            }
        }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = (minOf(size.width, size.height) / 2f) - 4.dp.toPx()
            val cx = size.width / 2f
            val cy = size.height / 2f
            val center = Offset(cx, cy)
            drawCircle(Brush.sweepGradient(hueStops, center), radius, center)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), center, radius), radius, center)
            if (value < 0.999f) drawCircle(Color.Black.copy(alpha = (1f - value).coerceIn(0f, 1f)), radius, center)
            drawCircle(Color.Gray.copy(alpha = 0.45f), radius, center, style = Stroke(1.5.dp.toPx()))
            val rad = hue * (PI.toFloat() / 180f)
            val thumbCenter = Offset(cx + cos(rad) * saturation.coerceIn(0f, 1f) * radius, cy + sin(rad) * saturation.coerceIn(0f, 1f) * radius)
            drawCircle(Color(ZaswixColorWheelMath.hsvToArgb(hue, saturation, value, 1f)), 10.dp.toPx(), thumbCenter)
            drawCircle(Color.White, 10.dp.toPx(), thumbCenter, style = Stroke(2.5.dp.toPx()))
            drawCircle(Color.Black.copy(alpha = 0.65f), 11.5.dp.toPx(), thumbCenter, style = Stroke(1.dp.toPx()))
        }
    }
}

@Composable
private fun GradientBar(
    label: String,
    valueText: String,
    fraction: Float,
    startColor: Color,
    endColor: Color,
    onFractionChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Box(
            Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(13.dp)).pointerInput(Unit) {
                fun updateX(x: Float) = onFractionChange((x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f))
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    updateX(down.position.x)
                    drag(down.id) { change -> change.consume(); updateX(change.position.x) }
                }
            }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.height / 2f
                drawRoundRect(Brush.horizontalGradient(listOf(startColor, endColor)), cornerRadius = CornerRadius(r, r))
                drawRoundRect(Color.Gray.copy(alpha = 0.4f), cornerRadius = CornerRadius(r, r), style = Stroke(1.dp.toPx()))
                val thumbX = (fraction.coerceIn(0f, 1f) * size.width).coerceIn(r, (size.width - r).coerceAtLeast(r))
                val tc = Offset(thumbX, size.height / 2f)
                drawCircle(Color.White, r - 2.dp.toPx(), tc)
                drawCircle(Color.Black.copy(alpha = 0.65f), r - 2.dp.toPx(), tc, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}
