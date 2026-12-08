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

private val CoffeeBrown = Color(0xFF6D4C41)
private val CoffeeDark = Color(0xFF4E342E)
private val SodaRed = Color(0xFFE53935)
private val TeaAmber = Color(0xFFC98A2E)
private val TeaDark = Color(0xFF8D5A16)

/** Xícara de café; com café quando [filled] (e vapor). */
@Composable
fun CoffeeCup(filled: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.5.dp.toPx()
        val top = h * 0.40f
        val bottom = h * 0.92f
        val left = w * 0.10f
        val right = w * 0.72f
        val cup = Path().apply {
            moveTo(left, top)
            lineTo(right, top)
            lineTo(right - w * 0.04f, bottom - h * 0.06f)
            quadraticBezierTo(right - w * 0.06f, bottom, right - w * 0.16f, bottom)
            lineTo(left + w * 0.16f, bottom)
            quadraticBezierTo(left + w * 0.06f, bottom, left + w * 0.04f, bottom - h * 0.06f)
            close()
        }
        drawPath(cup, Color(0xFFEFEBE9))
        if (filled) clipPath(cup) {
            drawRect(CoffeeBrown, topLeft = Offset(0f, top + h * 0.06f), size = Size(w, h))
        }
        drawPath(cup, CoffeeDark, style = Stroke(stroke))
        // Asa
        drawArc(
            CoffeeDark, startAngle = -90f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(right - w * 0.10f, top + h * 0.08f), size = Size(w * 0.28f, h * 0.26f),
            style = Stroke(stroke),
        )
        // Pires
        drawLine(CoffeeDark, Offset(0f, h * 0.96f), Offset(w * 0.86f, h * 0.96f), strokeWidth = stroke)
        // Vapor
        if (filled) {
            listOf(0.28f, 0.48f).forEach { x ->
                val steam = Path().apply {
                    moveTo(w * x, top - h * 0.06f)
                    quadraticBezierTo(w * (x - 0.07f), top - h * 0.15f, w * x, top - h * 0.22f)
                    quadraticBezierTo(w * (x + 0.07f), top - h * 0.29f, w * x, top - h * 0.36f)
                }
                drawPath(steam, Color.Gray.copy(alpha = 0.6f), style = Stroke(2.dp.toPx()))
            }
        }
    }
}

/** Lata de refrigerante; colorida quando [filled]. */
@Composable
fun SodaCan(filled: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.5.dp.toPx()
        val left = w * 0.20f
        val right = w * 0.80f
        val top = h * 0.10f
        val bottom = h * 0.96f
        val body = RoundRect(left, top, right, bottom, CornerRadius(w * 0.10f))
        val path = Path().apply { addRoundRect(body) }
        drawPath(path, if (filled) SodaRed else Color(0xFFFFEBEE))
        clipPath(path) {
            // Faixa branca ondulada
            val wave = Path().apply {
                moveTo(left, h * 0.52f)
                quadraticBezierTo(w * 0.5f, h * 0.40f, right, h * 0.52f)
                lineTo(right, h * 0.62f)
                quadraticBezierTo(w * 0.5f, h * 0.50f, left, h * 0.62f)
                close()
            }
            drawPath(wave, Color.White.copy(alpha = if (filled) 0.9f else 0.6f))
            // Topo e fundo metálicos
            drawRect(Color(0xFFB0BEC5), topLeft = Offset(left, top), size = Size(right - left, h * 0.07f))
            drawRect(Color(0xFFB0BEC5), topLeft = Offset(left, bottom - h * 0.05f), size = Size(right - left, h * 0.05f))
        }
        drawPath(path, Color(0xFFB71C1C), style = Stroke(stroke))
        // Anel de abrir
        drawLine(Color(0xFF78909C), Offset(w * 0.45f, top - h * 0.03f), Offset(w * 0.58f, top - h * 0.03f), strokeWidth = stroke)
    }
}

/** Xícara de chá com saquinho; com chá quando [filled]. */
@Composable
fun TeaCup(filled: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.5.dp.toPx()
        val top = h * 0.48f
        val bottom = h * 0.90f
        val left = w * 0.04f
        val right = w * 0.76f
        val cup = Path().apply {
            moveTo(left, top)
            lineTo(right, top)
            quadraticBezierTo(right, bottom, (left + right) / 2, bottom)
            quadraticBezierTo(left, bottom, left, top)
            close()
        }
        drawPath(cup, Color(0xFFFFF8E1))
        if (filled) clipPath(cup) {
            drawRect(TeaAmber, topLeft = Offset(0f, top + h * 0.05f), size = Size(w, h))
        }
        drawPath(cup, TeaDark, style = Stroke(stroke))
        drawArc(
            TeaDark, startAngle = -80f, sweepAngle = 160f, useCenter = false,
            topLeft = Offset(right - w * 0.10f, top + h * 0.04f), size = Size(w * 0.26f, h * 0.20f),
            style = Stroke(stroke),
        )
        drawLine(TeaDark, Offset(0f, h * 0.95f), Offset(w * 0.84f, h * 0.95f), strokeWidth = stroke)
        // Cordão e etiqueta do saquinho
        drawLine(Color.Gray, Offset(w * 0.30f, top + h * 0.10f), Offset(w * 0.20f, top - h * 0.24f), strokeWidth = 1.5.dp.toPx())
        drawRect(
            if (filled) Color(0xFF66BB6A) else Color(0xFFC8E6C9),
            topLeft = Offset(w * 0.08f, top - h * 0.38f), size = Size(w * 0.24f, h * 0.15f),
        )
    }
}

/** Card da tela principal: água (com meta) + café, refrigerante e chá, lado a lado. */
@Composable
fun WaterCard(today: LocalDate) {
    val entries by WaterStore.entries.collectAsState()
    val settings by WaterStore.settings.collectAsState()
    var showSettings by remember { mutableStateOf(false) }
    val total = WaterStore.totalOn(today, entries)
    val done = total >= settings.goalMl
    val remaining = (settings.goalMl - total).coerceAtLeast(0)
    val anyToday = entries.any { it.dateTime.toLocalDate() == today }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bebidas de hoje", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                if (anyToday) {
                    TextButton(onClick = { WaterStore.undoLast(today) }) { Text("Desfazer", color = Color.Gray, fontSize = 13.sp) }
                }
                IconButton(onClick = { showSettings = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Settings, contentDescription = "Configurar bebidas", tint = Color.Gray)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Drink.entries.forEach { d ->
                    val ml = settings.sizeOf(d)
                    val dayTotal = WaterStore.totalOn(today, entries, d)
                    val count = WaterStore.countOn(today, d, entries)
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable { WaterStore.add(ml, drink = d) }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val art = Modifier.size(width = 40.dp, height = 60.dp)
                        when (d) {
                            Drink.WATER -> WaterBottle(total.toFloat() / settings.goalMl, art)
                            Drink.COFFEE -> CoffeeCup(count > 0, art)
                            Drink.SODA -> SodaCan(count > 0, art)
                            Drink.TEA -> TeaCup(count > 0, art)
                        }
                        Text(d.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            if (d == Drink.WATER) "${fmtWater(dayTotal)}/${fmtWater(settings.goalMl)}"
                            else if (count == 0) "–" else "$count× · ${fmtWater(dayTotal)}",
                            fontSize = 11.sp,
                            color = if (d == Drink.WATER) WaterDark else Color.DarkGray,
                            maxLines = 1,
                        )
                        Text("+ ${fmtWater(ml)}", fontSize = 11.sp, color = Teal, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Text(
                if (done) "💧 Meta de água atingida! 🎉" else "💧 Faltam ${fmtWater(remaining)} de água. Toque numa bebida para registrar.",
                fontSize = 12.sp,
                color = if (done) Green else Color.Gray,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    if (showSettings) WaterSettingsDialog(settings, onDismiss = { showSettings = false })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WaterSettingsDialog(current: WaterSettings, onDismiss: () -> Unit) {
    var cup by remember { mutableStateOf(current.cupMl.toString()) }
    var goal by remember { mutableStateOf(fmtQty(current.goalMl / 1000.0)) }
    var coffee by remember { mutableStateOf(current.coffeeMl) }
    var soda by remember { mutableStateOf(current.sodaMl) }
    var tea by remember { mutableStateOf(current.teaMl) }
    val cupMl = cup.toIntOrNull()
    val goalMl = goal.replace(',', '.').toDoubleOrNull()?.let { (it * 1000).toInt() }
    val valid = cupMl != null && cupMl in 50..2000 && goalMl != null && goalMl in 500..6000

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configurar bebidas") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("💧 Água: quantidade de cada toque", fontWeight = FontWeight.SemiBold)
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
                Text("☕ Café", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(50, 100, 150, 200, 300).forEach { ml ->
                        FilterChip(selected = coffee == ml, onClick = { coffee = ml }, label = { Text(fmtWater(ml)) })
                    }
                }
                Text("🥤 Refrigerante", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(200, 350, 500, 600).forEach { ml ->
                        FilterChip(selected = soda == ml, onClick = { soda = ml }, label = { Text(fmtWater(ml)) })
                    }
                }
                Text("🍵 Chá", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(150, 200, 250, 300).forEach { ml ->
                        FilterChip(selected = tea == ml, onClick = { tea = ml }, label = { Text(fmtWater(ml)) })
                    }
                }
                Text("Só a água conta para a meta do dia.", fontSize = 12.sp, color = Color.Gray)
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
                    WaterStore.saveSettings(WaterSettings(cupMl!!, goalMl!!, coffee, soda, tea))
                    onDismiss()
                },
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
