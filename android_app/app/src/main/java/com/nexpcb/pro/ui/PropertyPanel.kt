package com.nexpcb.pro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexpcb.pro.domain.footprint.FootprintLibrary
import com.nexpcb.pro.engine.SpiceSimulator
import com.nexpcb.pro.model.ComponentCategory
import com.nexpcb.pro.model.ComponentInstance
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.ProductionPartLibrary
import com.nexpcb.pro.model.WireConnection
import com.nexpcb.pro.ui.theme.*
import com.nexpcb.pro.util.PedLocalization

@Composable
fun PropertyPanel(
    comp: ComponentInstance,
    onUpdate: (ComponentInstance) -> Unit,
    onRotate: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    onPickHex: (() -> Unit)? = null,
    onLoadSampleHex: (() -> Unit)? = null
) {
    val lang = PedLocalization.currentLanguage
    Row(
        modifier = Modifier
            .wrapContentWidth()
            .widthIn(max = 680.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xF50F172A))
            .border(1.dp, PrimaryCyan.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${comp.def.icon} ${comp.id}",
            color = PrimaryCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )

        when {
            comp.isPowerSupply -> {
                MiniPill(
                    label = if (comp.supplyMode == "AC") "AC" else "DC",
                    bg = if (comp.supplyMode == "AC") AccentAmber else PrimaryDim,
                    onClick = { onUpdate(comp.copy(supplyMode = if (comp.supplyMode == "AC") "DC" else "AC")) }
                )
                MicroField(label = "V", value = comp.voltageStr, width = 52.dp) {
                    onUpdate(comp.copy(voltageStr = it))
                }
                MicroField(label = "A", value = comp.currentLimitStr, width = 44.dp) {
                    onUpdate(comp.copy(currentLimitStr = it))
                }
                if (comp.supplyMode == "AC") {
                    MicroField(label = "Hz", value = comp.frequencyStr, width = 54.dp) {
                        onUpdate(comp.copy(frequencyStr = it))
                    }
                }
            }

            comp.isGround -> {
                MicroField(label = "GND#", value = comp.gndNet, width = 40.dp) {
                    onUpdate(comp.copy(gndNet = it.filter { c -> c.isLetterOrDigit() }))
                }
            }

            else -> {
                MicroField(label = "", value = comp.value, width = 84.dp) {
                    onUpdate(comp.copy(value = it))
                }

                if (comp.def.typeId in listOf("CAP", "CAP_POL", "CAP_CER")) {
                    val isPol = comp.def.typeId != "CAP_CER"
                    MiniPill(
                        label = if (isPol) "⫴+" else "||",
                        bg = if (isPol) AccentAmber.copy(alpha = 0.35f) else BgCard,
                        onClick = {
                            val nd = ComponentLibrary.findDefinition(if (isPol) "CAP_CER" else "CAP_POL")
                            onUpdate(comp.copy(def = nd))
                        }
                    )
                }

                // Honest AVR-only firmware restriction (Audit P1-1 / B-02)
                if (comp.def.category == ComponentCategory.MCU) {
                    if (SpiceSimulator.supportsAvrFirmware(comp.def.typeId)) {
                        if (onPickHex != null) {
                            MiniPill(label = "📂 .HEX", bg = Color(0xFF0284C7), onClick = onPickHex)
                        }
                        if (onLoadSampleHex != null) {
                            MiniPill(label = "⚡ AVR Blink", bg = Color(0xFF059669), onClick = onLoadSampleHex)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(AccentAmber.copy(alpha = 0.2f))
                                .border(0.8.dp, AccentAmber, RoundedCornerShape(5.dp))
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "⚠ ${comp.def.typeId}: chưa hỗ trợ nạp .HEX (chỉ AVR)",
                                color = AccentAmber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                val productionParts = ProductionPartLibrary.forComponent(comp.def)
                if (productionParts.isNotEmpty()) {
                    val currentIndex = productionParts.indexOfFirst { it.partId == comp.productionPartId }
                    val nextPart = productionParts[(currentIndex + 1).mod(productionParts.size)]
                    MiniPill(
                        label = "MPN: ${productionParts.getOrNull(currentIndex)?.mpn ?: "Generic"}",
                        bg = Color(0xFF14532D),
                        onClick = {
                            onUpdate(
                                comp.copy(
                                    productionPartId = nextPart.partId,
                                    value = nextPart.value,
                                    footprintId = nextPart.footprintId
                                )
                            )
                        }
                    )
                }
            }
        }

        if (comp.def.isPcbCapable) {
            val candidates = FootprintLibrary.candidateFootprintsForType(comp.def.typeId)
            MiniPill(
                label = "⬚ ${comp.footprintId ?: "None"}",
                bg = if (comp.footprintId == null) AccentRed.copy(alpha = 0.35f) else Color(0xFF334155),
                onClick = {
                    val idx = candidates.indexOf(comp.footprintId)
                    val next = candidates[(idx + 1).mod(candidates.size)]
                    onUpdate(comp.copy(footprintId = next))
                }
            )
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF0284C7))
                .semantics { contentDescription = PedLocalization.tr("rotate", lang) }
                .clickable(onClick = onRotate),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "↻", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(AccentRed.copy(alpha = 0.25f))
                .border(0.8.dp, AccentRed, RoundedCornerShape(6.dp))
                .semantics { contentDescription = PedLocalization.tr("delete", lang) }
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "🗑", fontSize = 13.sp)
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(6.dp))
                .semantics { contentDescription = PedLocalization.tr("close", lang) }
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "✕", color = TextSub, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun WirePropertyHUD(
    wire: WireConnection,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .wrapContentWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xF50F172A))
            .border(1.dp, AccentAmber.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Net [${wire.netName}]: ${wire.fromCompId}.${wire.fromPinId} ↔ ${wire.toCompId}.${wire.toPinId}",
            color = AccentAmber,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(AccentRed.copy(alpha = 0.25f))
                .border(0.8.dp, AccentRed, RoundedCornerShape(6.dp))
                .semantics { contentDescription = "Delete Wire" }
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "🗑", fontSize = 13.sp)
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(6.dp))
                .semantics { contentDescription = "Close Wire HUD" }
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "✕", color = TextSub, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MiniPill(label: String, bg: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .border(0.8.dp, BorderSubtle, RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun MicroField(
    label: String,
    value: String,
    width: Dp,
    onChange: (String) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (label.isNotEmpty()) {
            Text(text = label, color = TextSub, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(
            modifier = Modifier
                .width(width)
                .height(28.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xFF030712))
                .border(0.9.dp, PrimaryCyan.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                cursorBrush = SolidColor(PrimaryCyan),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
