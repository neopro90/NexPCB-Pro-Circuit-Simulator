package com.nexpcb.pro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexpcb.pro.ui.theme.*

@Composable
fun WorkspaceFooter(
    statusMessage: String,
    colliding: Boolean,
    pinSelected: Boolean,
    isSimRunning: Boolean,
    simulationInvalid: Boolean,
    solverLabel: String,
    componentCount: Int,
    wireCount: Int,
    simTimeScaleNote: String = ""
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .background(Color(0xFF070B14))
            .border(1.dp, Color(0xFF162032))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = statusMessage,
            color = when {
                colliding -> AccentRed
                pinSelected -> AccentAmber
                else -> PrimaryCyan
            },
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (isSimRunning) {
                val scaleTag = if (simTimeScaleNote.isNotBlank()) " · $simTimeScaleNote" else ""
                "$solverLabel: ${if (simulationInvalid) "INVALID" else "LIVE"}$scaleTag ($componentCount LK | $wireCount Nets)"
            } else {
                "NexPCB Pro v1.0 ($componentCount LK | $wireCount Nets)"
            },
            color = if (isSimRunning && !simulationInvalid) AccentGreen else TextDim,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
