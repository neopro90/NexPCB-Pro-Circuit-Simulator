package com.nexpcb.pro.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexpcb.pro.model.TelemetryData
import com.nexpcb.pro.ui.theme.PrimaryCyan
import java.util.Locale

data class ScopeSample(val timeSec: Double, val voltage: Float)

@Composable
fun InstrumentsPanel(
    telemetry: TelemetryData?,
    samples: List<Float>,
    simTimeSec: Double,
    sampleDtSec: Double = 0.001,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(0) } // 0=Oscilloscope, 1=DMM, 2=Logic Analyzer
    var voltPerDiv by remember { mutableStateOf(5f) }
    var msPerDiv by remember { mutableStateOf(5f) } // 8 horizontal divs => window = msPerDiv * 8 ms
    var risingEdgeTrigger by remember { mutableStateOf(true) }

    // Estimate signal frequency via rising mid-threshold crossings using real sampleDtSec
    val estFreqHz = remember(samples.size, samples.lastOrNull(), sampleDtSec) {
        if (samples.size < 8 || sampleDtSec <= 0.0) null
        else {
            val minV = samples.minOrNull() ?: 0f
            val maxV = samples.maxOrNull() ?: 0f
            val vpp = maxV - minV
            if (vpp < 0.25f) null
            else {
                val mid = (minV + maxV) * 0.5f
                val crossings = mutableListOf<Int>()
                for (i in 1 until samples.size) {
                    if (samples[i - 1] < mid && samples[i] >= mid) crossings.add(i)
                }
                if (crossings.size >= 2) {
                    val avgPeriodSamples = (crossings.last() - crossings.first()).toDouble() / (crossings.size - 1)
                    val periodSec = avgPeriodSamples * sampleDtSec
                    if (periodSec > 1e-6) 1.0 / periodSec else null
                } else null
            }
        }
    }

    Column(
        modifier = modifier
            .width(360.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xF20B1120))
            .border(1.2.dp, PrimaryCyan.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("📈 Scope", "📟 DMM", "📊 Logic").forEachIndexed { idx, title ->
                    val sel = activeTab == idx
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (sel) PrimaryCyan else Color(0xFF1E293B))
                            .clickable { activeTab = idx }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            color = if (sel) Color(0xFF0F172A) else Color(0xFFCBD5E1),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .semantics { contentDescription = "Close Instruments" }
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "✕", color = Color(0xFFF87171), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }

        when (activeTab) {
            0 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val freqText = estFreqHz?.let { f ->
                        if (f >= 1000.0) String.format(Locale.US, "%.2f kHz", f / 1000.0)
                        else String.format(Locale.US, "%.1f Hz", f)
                    } ?: "DC"
                    Text(
                        text = "${telemetry?.id ?: "CH1"} · f=$freqText · t=${String.format(Locale.US, "%.3f", simTimeSec)}s",
                        color = Color(0xFF22C55E),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${voltPerDiv.toInt()}V/d",
                            color = Color(0xFFFBBF24),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF1E293B))
                                .clickable {
                                    voltPerDiv = when (voltPerDiv) {
                                        2f -> 5f
                                        5f -> 10f
                                        10f -> 20f
                                        else -> 2f
                                    }
                                }
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                        Text(
                            text = "${msPerDiv.toInt()}ms/d",
                            color = PrimaryCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF1E293B))
                                .clickable {
                                    msPerDiv = when (msPerDiv) {
                                        1f -> 2f
                                        2f -> 5f
                                        5f -> 10f
                                        else -> 1f
                                    }
                                }
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                        Text(
                            text = if (risingEdgeTrigger) "TRIG↗" else "FREE",
                            color = if (risingEdgeTrigger) Color(0xFF34D399) else Color(0xFF94A3B8),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF1E293B))
                                .clickable { risingEdgeTrigger = !risingEdgeTrigger }
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(124.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF020617))
                        .border(0.8.dp, Color(0xFF1E293B), RoundedCornerShape(6.dp))
                ) {
                    val w = size.width
                    val h = size.height
                    for (i in 1..7) {
                        val x = w * (i / 8f)
                        drawLine(Color(0xFF1E293B), Offset(x, 0f), Offset(x, h), 0.8f)
                    }
                    for (j in 1..3) {
                        val y = h * (j / 4f)
                        drawLine(Color(0xFF1E293B), Offset(0f, y), Offset(w, y), 0.8f)
                    }
                    drawLine(Color(0xFF334155), Offset(0f, h / 2f), Offset(w, h / 2f), 1.2f)

                    if (samples.size >= 2) {
                        val windowSamples = ((msPerDiv * 8.0 / 1000.0) / sampleDtSec.coerceAtLeast(1e-5))
                            .toInt().coerceIn(8, samples.size)
                        var startIdx = (samples.size - windowSamples).coerceAtLeast(0)
                        if (risingEdgeTrigger && samples.size > windowSamples + 2) {
                            val minV = samples.minOrNull() ?: 0f
                            val maxV = samples.maxOrNull() ?: 0f
                            val mid = (minV + maxV) * 0.5f
                            if (maxV - minV > 0.25f) {
                                for (k in startIdx downTo 1) {
                                    if (samples[k - 1] < mid && samples[k] >= mid) {
                                        startIdx = k
                                        break
                                    }
                                }
                            }
                        }
                        val slice = samples.subList(startIdx, (startIdx + windowSamples).coerceAtMost(samples.size))
                        val path = Path()
                        val pxPerDiv = h / 4f
                        slice.forEachIndexed { idx, v ->
                            val x = (idx.toFloat() / (slice.size - 1).coerceAtLeast(1)) * w
                            val y = (h / 2f) - (v / voltPerDiv) * pxPerDiv
                            val clampedY = y.coerceIn(2f, h - 2f)
                            if (idx == 0) path.moveTo(x, clampedY) else path.lineTo(x, clampedY)
                        }
                        drawPath(path, Color(0xFF22C55E), style = Stroke(width = 2.2f))
                    }
                }
            }
            1 -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF020617))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "DMM: ${telemetry?.id ?: "Chạm linh kiện để đo"} (${telemetry?.status ?: "IDLE"})",
                        color = Color(0xFFFBBF24),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (telemetry == null || telemetry.values.isEmpty()) {
                        Text(
                            text = "0.000 V  |  0.000 mA",
                            color = Color(0xFF94A3B8),
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    } else {
                        telemetry.values.entries.forEach { (k, v) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(k, color = Color(0xFF94A3B8), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                Text(
                                    String.format(Locale.US, "%.3f", v),
                                    color = Color(0xFF22C55E),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(124.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF020617))
                        .border(0.8.dp, Color(0xFF1E293B), RoundedCornerShape(6.dp))
                ) {
                    val w = size.width
                    val h = size.height
                    val rowH = h / 4f
                    for (ch in 0 until 4) {
                        val baseY = (ch + 1) * rowH - 6f
                        val highY = ch * rowH + 6f
                        val color = when (ch) {
                            0 -> Color(0xFF38BDF8)
                            1 -> Color(0xFF22C55E)
                            2 -> Color(0xFFFBBF24)
                            else -> Color(0xFFA855F7)
                        }
                        if (samples.size >= 2) {
                            val path = Path()
                            samples.forEachIndexed { idx, v ->
                                val x = (idx.toFloat() / (samples.size - 1).coerceAtLeast(1)) * w
                                val isHigh = if (ch == 0) v >= 2.5f else (v >= (ch + 1) * 2.5f)
                                val y = if (isHigh) highY else baseY
                                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(path, color, style = Stroke(width = 1.8f))
                        }
                    }
                }
            }
        }
    }
}
