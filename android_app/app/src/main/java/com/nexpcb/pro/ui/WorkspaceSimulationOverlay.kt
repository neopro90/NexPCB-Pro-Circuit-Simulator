package com.nexpcb.pro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.TelemetryData
import com.nexpcb.pro.ui.theme.*
import java.util.Locale

@Composable
fun BoxScope.WorkspaceSimulationOverlay(
    isSimRunning: Boolean,
    simulationInvalid: Boolean,
    telemetry: TelemetryData?,
    selectedComponent: ComponentInstance?
) {
    if (!isSimRunning) return
    if (simulationInvalid) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 12.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xF5070B14))
                .border(1.5.dp, AccentRed, RoundedCornerShape(10.dp))
                .padding(12.dp)
        ) {
            Column(modifier = Modifier.width(280.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("⛔ SIMULATION INVALID", color = AccentRed, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Text("Newton-Raphson không hội tụ — telemetry bị vô hiệu hóa", color = TextMain, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
        return
    }
    if (telemetry == null || selectedComponent == null) return
    val statusColor = when (telemetry.status) {
        "BLOWN", "OVERHEAT", "OVERCURRENT", "ERROR" -> AccentRed
        "DROPOUT", "NO_HEX", "FIRMWARE_UNSUPPORTED" -> AccentAmber
        else -> AccentGreen
    }
    Box(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 14.dp, bottom = 12.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xF5070B14))
            .border(1.3.dp, PrimaryCyan, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Column(modifier = Modifier.width(245.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("📊 ${telemetry.id} (${selectedComponent.formattedLabel})", color = PrimaryCyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Text(telemetry.status, color = statusColor, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
            telemetry.values.entries.chunked(2).forEach { rowEntries ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    rowEntries.forEach { entry ->
                        Text(
                            "${entry.key}: ${String.format(Locale.US, "%.2f", entry.value)}",
                            color = TextMain,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}
