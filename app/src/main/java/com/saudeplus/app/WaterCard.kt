package com.saudeplus.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

val WaterBlue = Color(0xFF29B6F6)
private val WaterDark = Color(0xFF0277BD)
private val WaterLight = Color(0xFFE1F5FE)

/** Garrafa desenhada que enche conforme a meta do dia (0..1). */
@Composable
fun WaterBottle(progress: Float, modifier: Modifier = Modifier) {
    val level by animateFloatAsState(progress.coerceIn(0f, 1f), animationSpec = tween(600), label = "agua")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = 3.dp.toPx()
        // Tampa
        val capW = w * 0.38f
        val capH = h * 0.08f
        drawRoundRect(
            WaterDark,
            topLeft = Offset((w - capW) / 2, 0f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
        // Corpo: gargalo + ombros + corpo arredondado
        val neckW = w * 0.34f
        val neckTop = capH
        val shoulder = h * 0.24f
        val bodyLeft = stroke
        val bodyRight = w - stroke
        val bottom = h - stroke
        val r = w * 0.18f
        val bottle = Path().apply {
            moveTo((w - neckW) / 2, neckTop)
            lineTo((w + neckW) / 2, neckTop)
            lineTo((w + neckW) / 2, neckTop + h * 0.05f)
            quadraticBezierTo(bodyRight, neckTop + h * 0.07f, bodyRight, shoulder)
            lineTo(bodyRight, bottom - r)
            quadraticBezierTo(bodyRight, bottom, bodyRight - r, bottom)
            lineTo(bodyLeft + r, bottom)
            quadraticBezierTo(bodyLeft, bottom, bodyLeft, bottom - r)
            lineTo(bodyLeft, shoulder)
            quadraticBezierTo(bodyLeft, neckTop + h * 0.07f, (w - neckW) / 2, neckTop + h * 0.05f)
            close()
        }
        // Fundo claro e água preenchendo de baixo para cima
        drawPath(bottle, WaterLight)
        clipPath(bottle) {
            val waterTop = neckTop + (bottom - neckTop) * (1f - level)
            drawRect(WaterBlue, topLeft = Offset(0f, waterTop), size = Size(w, h - waterTop))
            // brilho
            drawRoundRect(
                Color.White.copy(alpha = 0.35f),
                topLeft = Offset(w * 0.16f, shoulder),
                size = Size(w * 0.1f, (bottom - shoulder) * 0.6f),
                cornerRadius = CornerRadius(8.dp.toPx()),
            )
        }
        drawPath(bottle, WaterDark, style = Stroke(width = stroke))
        // Marcas de nível (25%, 50%, 75%)
        listOf(0.25f, 0.5f, 0.75f).forEach { f ->
            val y = neckTop + (bottom - neckTop) * (1f - f)
            if (y > shoulder) drawLine(WaterDark.copy(alpha = 0.5f), Offset(w * 0.68f, y), Offset(w * 0.86f, y), strokeWidth = 2.dp.toPx())
        }
    }
}

/** Card da tela principal: garrafa + botão para registrar água. */
@Composable
fun WaterCard(today: LocalDate) {
    val entries by WaterStore.entries.collectAsState()
    val settings by WaterStore.settings.collectAsState()
    var showSettings by remember { mutableStateOf(false) }
    val total = WaterStore.totalOn(today, entries)
    val progress = total.toFloat() / settings.goalMl
    val done = total >= settings.goalMl
    val remaining = (settings.goalMl - total).coerceAtLeast(0)
    val cupsLeft = if (remaining == 0) 0 else (remaining + settings.cupMl - 1) / settings.cupMl

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            // Tocar na garrafa também registra.
            WaterBottle(
                progress,
                Modifier
                    .size(width = 56.dp, height = 96.dp)
                    .clickable { WaterStore.add(settings.cupMl) },
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("💧 Água", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showSettings = true }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Settings, contentDescription = "Configurar água", tint = Color.Gray)
                    }
                }
                Text(
                    "${fmtWater(total)} de ${fmtWater(settings.goalMl)}",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = WaterDark,
                )
                Text(
                    if (done) "Meta do dia atingida! 🎉"
                    else "Faltam ${fmtWater(remaining)} (~$cupsLeft × ${fmtWater(settings.cupMl)})",
                    fontSize = 13.sp,
                    color = if (done) Green else Color.Gray,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { WaterStore.add(settings.cupMl) },
                        colors = ButtonDefaults.buttonColors(containerColor = WaterDark),
                    ) { Text("+ ${fmtWater(settings.cupMl)}") }
                    if (total > 0) {
                        TextButton(onClick = { WaterStore.undoLast(today) }) { Text("Desfazer", color = Color.Gray) }
                    }
                }
            }
        }
    }

    if (showSettings) WaterSettingsDialog(settings, onDismiss = { showSettings = false })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WaterSettingsDialog(current: WaterSettings, onDismiss: () -> Unit) {
    var cup by remember { mutableStateOf(current.cupMl.toString()) }
    var goal by remember { mutableStateOf(fmtQty(current.goalMl / 1000.0)) }
    val cupMl = cup.toIntOrNull()
    val goalMl = goal.replace(',', '.').toDoubleOrNull()?.let { (it * 1000).toInt() }
    val valid = cupMl != null && cupMl in 50..2000 && goalMl != null && goalMl in 500..6000

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("💧 Configurar água") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quantidade de cada toque", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(200, 250, 300, 350, 500, 750, 1000).forEach { ml ->
                        FilterChip(selected = cupMl == ml, onClick = { cup = ml.toString() }, label = { Text(fmtWater(ml)) })
                    }
                }
                OutlinedTextField(
                    value = cup,
                    onValueChange = { cup = it.filter(Char::isDigit) },
                    label = { Text("Outro valor (ml)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Meta por dia", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1500, 2000, 2500, 3000, 3500).forEach { ml ->
                        FilterChip(
                            selected = goalMl == ml,
                            onClick = { goal = fmtQty(ml / 1000.0) },
                            label = { Text(fmtWater(ml)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = goal,
                    onValueChange = { goal = it },
                    label = { Text("Outra meta (litros)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Se o médico pediu para limitar líquidos (ex.: problema no coração ou nos rins), use a meta que ele indicou.",
                    fontSize = 12.sp,
                    color = Color.Gray,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    WaterStore.saveSettings(WaterSettings(cupMl!!, goalMl!!))
                    onDismiss()
                },
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
