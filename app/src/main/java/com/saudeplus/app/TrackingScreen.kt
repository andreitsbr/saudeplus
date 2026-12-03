package com.saudeplus.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

// Cores do gráfico: categóricas validadas (azul/laranja) + tinta de texto neutra.
private val Series1 = Color(0xFF257DE0)
private val Series2 = Color(0xFFF47230)
private val GridInk = Color(0xFFE6E6E6)
private val AxisInk = Color(0xFF6B6B6B)
private val TextInk = Color(0xFF1F1F1F)
private val BandFill = Color(0x1A0AAC23) // faixa de referência, bem suave

// Status (com ícone + rótulo, nunca só cor).
private val StatusGood = Color(0xFF0AAC23)
private val StatusWarn = Color(0xFFFBB315)
private val StatusCritical = Color(0xFFDC3C3D)

private fun Flag.color() = when (this) {
    Flag.OK -> StatusGood
    Flag.ATTENTION -> StatusWarn
    Flag.HIGH, Flag.LOW -> StatusCritical
}

private fun Flag.icon() = when (this) {
    Flag.OK -> "✓"
    Flag.ATTENTION -> "!"
    Flag.HIGH -> "▲"
    Flag.LOW -> "▼"
}

/** Etiqueta de status: ícone + texto sobre fundo de status (cor nunca sozinha). */
@Composable
fun FlagChip(flag: Flag) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(flag.color().copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(flag.icon(), color = TextInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(4.dp))
        Text(flag.label, color = TextInk, fontSize = 12.sp)
    }
}

private const val SYMPTOMS_TAB = -1

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrackingScreen(initialType: MeasureType?, onBack: () -> Unit, onAddSymptom: () -> Unit) {
    BackHandler(onBack = onBack)
    val all by HealthStore.items.collectAsState()
    val symptoms by MedStore.symptoms.collectAsState()
    val meds by MedStore.meds.collectAsState()
    val taken by MedStore.taken.collectAsState()
    val tabs = MeasureType.entries.map { it.ordinal } + SYMPTOMS_TAB
    var tab by remember { mutableStateOf(initialType?.ordinal ?: MeasureType.PRESSURE.ordinal) }
    var periodDays by remember { mutableStateOf(30) }
    var adding by remember { mutableStateOf<MeasureType?>(null) }
    val today = LocalDate.now()
    val from = today.minusDays(periodDays.toLong() - 1)

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Acompanhamento", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Teal,
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                    ),
                )
                ScrollableTabRow(selectedTabIndex = tabs.indexOf(tab), edgePadding = 8.dp) {
                    tabs.forEach { t ->
                        val label = if (t == SYMPTOMS_TAB) "🤒 Sintomas" else MeasureType.entries[t].let { "${it.emoji} ${it.label}" }
                        Tab(selected = tab == t, onClick = { tab = t }, text = { Text(label) })
                    }
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { if (tab == SYMPTOMS_TAB) onAddSymptom() else adding = MeasureType.entries[tab] },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Registrar") },
                containerColor = Teal,
                contentColor = Color.White,
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "periodo") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(7, 30, 90, 365).forEach { d ->
                        FilterChip(
                            selected = periodDays == d,
                            onClick = { periodDays = d },
                            label = { Text(if (d == 365) "1 ano" else "$d dias") },
                        )
                    }
                }
            }

            if (tab == SYMPTOMS_TAB) {
                val inPeriod = symptoms.filter { !it.date.isBefore(from) && !it.date.isAfter(today) }
                item(key = "sintomas") { SymptomPatterns(inPeriod, periodDays, meds, taken, from, today) }
                return@LazyColumn
            }

            val type = MeasureType.entries[tab]
            val list = all.filter { it.type == type && !it.dateTime.toLocalDate().isBefore(from) }
                .sortedBy { it.dateTime }
            item(key = "grafico$tab") {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            if (type.unit.isNotBlank()) "${type.label} (${type.unit})" else type.label,
                            fontWeight = FontWeight.SemiBold,
                            color = TextInk,
                        )
                        Spacer(Modifier.height(6.dp))
                        if (list.isEmpty()) {
                            Text(
                                "Nenhum registro de ${type.label.lowercase()} neste período.\nToque em \"Registrar\" para começar.",
                                color = AxisInk,
                                modifier = Modifier.padding(vertical = 24.dp),
                            )
                        } else {
                            MeasurementChart(type, list, from.atStartOfDay(), today.plusDays(1).atStartOfDay())
                        }
                    }
                }
            }
            if (list.isNotEmpty()) {
                item(key = "resumo$tab") { MeasurementSummary(type, list) }
            }
            item(key = "historico$tab") {
                Text("Histórico", fontWeight = FontWeight.SemiBold, color = TextInk, modifier = Modifier.padding(top = 4.dp))
            }
            items(list.reversed(), key = { it.id }) { m -> MeasurementRow(m) }
        }
    }

    adding?.let { t -> MeasurementDialog(type = t, onDismiss = { adding = null }) }
}

/** Gráfico de linha (1 série, ou 2 na pressão) com faixa de referência e toque para ver o valor. */
@Composable
private fun MeasurementChart(type: MeasureType, list: List<Measurement>, start: LocalDateTime, end: LocalDateTime) {
    val measurer = rememberTextMeasurer()
    var selected by remember(list) { mutableStateOf<Measurement?>(list.lastOrNull()) }
    val twoSeries = type == MeasureType.PRESSURE
    val values = list.flatMap { listOfNotNull(it.value, if (twoSeries) it.value2 else null) }
    val band = type.referenceBand()
    var lo = values.min()
    var hi = values.max()
    band?.let { lo = minOf(lo, it.start); hi = maxOf(hi, it.endInclusive) }
    if (type == MeasureType.MOOD) { lo = 1.0; hi = 5.0 }
    val pad = ((hi - lo) * 0.12).coerceAtLeast(if (type == MeasureType.MOOD) 0.3 else 1.0)
    lo -= pad
    hi += pad
    val totalMinutes = ChronoUnit.MINUTES.between(start, end).toFloat().coerceAtLeast(1f)
    val fmt = DateTimeFormatter.ofPattern("dd/MM")

    // Legenda (2 séries) acima do gráfico.
    if (twoSeries) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendItem(Series1, "Sistólica (máx.)")
            LegendItem(Series2, "Diastólica (mín.)")
        }
        Spacer(Modifier.height(6.dp))
    }
    // Valor do ponto tocado (tooltip).
    selected?.let { m ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                m.dateTime.format(DateTimeFormatter.ofPattern("dd/MM HH:mm")) + "  ",
                color = AxisInk,
                fontSize = 13.sp,
            )
            Text(m.valueText(), color = TextInk, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.width(6.dp))
            if (type != MeasureType.WEIGHT) FlagChip(m.flag())
        }
        Spacer(Modifier.height(4.dp))
    }

    val leftAxis = 40.dp
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(200.dp)
            .pointerInput(list) {
                detectTapGestures { pos ->
                    val l = leftAxis.toPx()
                    val w = size.width - l - 12.dp.toPx()
                    selected = list.minByOrNull { m ->
                        val x = l + w * ChronoUnit.MINUTES.between(start, m.dateTime) / totalMinutes
                        kotlin.math.abs(x - pos.x)
                    }
                }
            }
    ) {
        val l = leftAxis.toPx()
        val r = size.width - 12.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 22.dp.toPx()
        fun x(dt: LocalDateTime) = l + (r - l) * ChronoUnit.MINUTES.between(start, dt) / totalMinutes
        fun y(v: Double) = (bottom - (bottom - top) * ((v - lo) / (hi - lo))).toFloat()
        val labelStyle = TextStyle(color = AxisInk, fontSize = 11.sp)

        // Faixa de referência.
        band?.let {
            val y1 = y(it.endInclusive)
            val y2 = y(it.start)
            drawRect(BandFill, topLeft = Offset(l, y1), size = Size(r - l, y2 - y1))
        }
        // Grade recessiva + rótulos do eixo Y (4 linhas).
        val ticks = if (type == MeasureType.MOOD) listOf(1.0, 2.0, 3.0, 4.0, 5.0) else (0..3).map { lo + pad + (hi - lo - 2 * pad) * it / 3 }
        ticks.forEach { t ->
            val yy = y(t)
            drawLine(GridInk, Offset(l, yy), Offset(r, yy), strokeWidth = 1.dp.toPx())
            val txt = measurer.measure(fmtQty(Math.round(t * 10) / 10.0), labelStyle)
            drawText(txt, topLeft = Offset(l - txt.size.width - 6.dp.toPx(), yy - txt.size.height / 2))
        }
        // Rótulos do eixo X: início e fim do período.
        val startTxt = measurer.measure(start.toLocalDate().format(fmt), labelStyle)
        val endTxt = measurer.measure(end.toLocalDate().minusDays(1).format(fmt), labelStyle)
        drawText(startTxt, topLeft = Offset(l, bottom + 4.dp.toPx()))
        drawText(endTxt, topLeft = Offset(r - endTxt.size.width, bottom + 4.dp.toPx()))

        fun series(color: Color, pick: (Measurement) -> Double?) {
            val pts = list.mapNotNull { m -> pick(m)?.let { Offset(x(m.dateTime), y(it)) } }
            if (pts.size > 1) {
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            pts.forEach { p ->
                drawCircle(Color.White, radius = 5.dp.toPx(), center = p) // anel de superfície
                drawCircle(color, radius = 4.dp.toPx(), center = p)
            }
        }
        series(Series1) { it.value }
        if (twoSeries) series(Series2) { it.value2 }

        // Linha vertical no ponto selecionado.
        selected?.let { m ->
            val sx = x(m.dateTime)
            drawLine(
                AxisInk, Offset(sx, top), Offset(sx, bottom), strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
            )
        }
    }
    if (band != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(BandFill.copy(alpha = 0.35f)))
            Spacer(Modifier.width(4.dp))
            Text("Faixa de referência geral · toque no gráfico para ver cada valor", fontSize = 11.sp, color = AxisInk)
        }
    } else {
        Text("Toque no gráfico para ver cada valor", fontSize = 11.sp, color = AxisInk)
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 12.sp, color = TextInk)
    }
}

/** Média, mínimo, máximo, fora da faixa e tendência (padrões ao longo dos dias). */
@Composable
private fun MeasurementSummary(type: MeasureType, list: List<Measurement>) {
    fun stats(pick: (Measurement) -> Double?): Triple<Double, Double, Double>? {
        val v = list.mapNotNull(pick)
        if (v.isEmpty()) return null
        return Triple(v.average(), v.min(), v.max())
    }
    val s1 = stats { it.value }
    val s2 = if (type == MeasureType.PRESSURE) stats { it.value2 } else null
    val outOfRange = list.count { it.flag() != Flag.OK }
    fun r(v: Double) = fmtQty(Math.round(v * 10) / 10.0)

    // Tendência: média da 1ª metade x 2ª metade do período.
    val trend = if (list.size >= 4 && type != MeasureType.MOOD) {
        val half = list.size / 2
        val a = list.take(half).map { it.value }.average()
        val b = list.drop(half).map { it.value }.average()
        val diff = b - a
        val threshold = when (type) {
            MeasureType.WEIGHT -> 0.5
            MeasureType.TEMPERATURE -> 0.3
            MeasureType.OXYGEN -> 1.0
            else -> 5.0
        }
        when {
            diff > threshold -> "↗ Subindo (média passou de ${r(a)} para ${r(b)})"
            diff < -threshold -> "↘ Descendo (média passou de ${r(a)} para ${r(b)})"
            else -> "→ Estável no período"
        }
    } else if (type == MeasureType.MOOD && list.size >= 4) {
        val bad = list.count { it.value <= 2 }
        if (bad > 0) "$bad ${if (bad == 1) "dia" else "dias"} com humor baixo no período" else "Humor estável no período"
    } else null

    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Resumo do período (${list.size} ${if (list.size == 1) "registro" else "registros"})", fontWeight = FontWeight.SemiBold)
            if (type == MeasureType.MOOD) {
                Text("Média: " + (MOOD_LABELS[Math.round(s1!!.first).toInt()] ?: r(s1.first)))
            } else if (s2 != null) {
                Text("Média: ${r(s1!!.first)}/${r(s2.first)} mmHg")
                Text("Maior: ${r(s1.third)}/${r(s2.third)}  ·  Menor: ${r(s1.second)}/${r(s2.second)}", color = AxisInk, fontSize = 14.sp)
            } else {
                Text("Média: ${r(s1!!.first)} ${type.unit}")
                Text("Maior: ${r(s1.third)}  ·  Menor: ${r(s1.second)}", color = AxisInk, fontSize = 14.sp)
            }
            if (type != MeasureType.WEIGHT && type != MeasureType.MOOD) {
                Text(
                    if (outOfRange == 0) "✓ Todas dentro da faixa de referência"
                    else "! $outOfRange fora da faixa de referência",
                    color = TextInk,
                    fontWeight = if (outOfRange > 0) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            trend?.let { Text(it, color = TextInk) }
            if (type != MeasureType.WEIGHT && type != MeasureType.MOOD) {
                Text("Referência geral. Siga as metas combinadas com seu médico.", fontSize = 11.sp, color = AxisInk)
            }
        }
    }
}

@Composable
private fun MeasurementRow(m: Measurement) {
    var confirm by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.valueText(), fontWeight = FontWeight.SemiBold, color = TextInk)
                    Spacer(Modifier.width(8.dp))
                    if (m.type != MeasureType.WEIGHT) FlagChip(m.flag())
                }
                Text(
                    listOfNotNull(
                        m.dateTime.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")),
                        m.context.ifBlank { null },
                        m.note.ifBlank { null },
                    ).joinToString(" · "),
                    fontSize = 13.sp,
                    color = AxisInk,
                )
            }
            IconButton(onClick = { confirm = true }) { Icon(Icons.Filled.Close, contentDescription = "Excluir", tint = AxisInk) }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Excluir registro?") },
            text = { Text(m.valueText()) },
            confirmButton = { TextButton(onClick = { HealthStore.remove(m.id); confirm = false }) { Text("Excluir", color = LateRed) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

/** Padrões de sintomas: frequência, efeitos colaterais suspeitos e relação com doses esquecidas. */
@Composable
private fun SymptomPatterns(
    list: List<Symptom>,
    periodDays: Int,
    meds: List<Medication>,
    taken: Map<String, Long>,
    from: LocalDate,
    today: LocalDate,
) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.isEmpty()) {
                Text("Nenhum sintoma registrado nos últimos $periodDays dias.", color = AxisInk)
                return@Column
            }
            val days = list.map { it.date }.distinct()
            Text("Sintomas em ${days.size} de $periodDays dias", fontWeight = FontWeight.SemiBold)

            // Frequência por sintoma (barras horizontais, uma cor só).
            val counts = list.groupingBy { it.name }.eachCount().entries.sortedByDescending { it.value }
            val max = counts.first().value
            counts.take(8).forEach { (name, n) ->
                Column {
                    Row {
                        Text(name, Modifier.weight(1f), fontSize = 14.sp, color = TextInk)
                        Text("${n}x", fontSize = 14.sp, color = TextInk, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        Modifier
                            .fillMaxWidth(n.toFloat() / max)
                            .height(8.dp)
                            .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                            .background(Series1)
                    )
                }
            }

            // Efeitos colaterais suspeitos.
            val side = list.filter { it.relatedMed.isNotBlank() }.groupBy { it.relatedMed }
            if (side.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Possíveis efeitos colaterais", fontWeight = FontWeight.SemiBold)
                side.forEach { (med, items) ->
                    val names = items.groupingBy { it.name }.eachCount().entries
                        .sortedByDescending { it.value }.joinToString(", ") { "${it.key} (${it.value}x)" }
                    Text("💊 $med: $names", fontSize = 14.sp)
                }
            }

            // Relação com doses esquecidas no mesmo dia ou no dia anterior.
            val missedDays = (0 until periodDays).map { from.plusDays(it.toLong()) }
                .filter { d -> !d.isAfter(today) && meds.any { m -> m.isDueOn(d) && !taken.containsKey(MedStore.key(m.id, d)) && d.isBefore(today) } }
                .toSet()
            val afterMissed = days.count { it in missedDays || it.minusDays(1) in missedDays }
            if (missedDays.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Relação com doses esquecidas", fontWeight = FontWeight.SemiBold)
                Text(
                    "$afterMissed de ${days.size} dias com sintoma foram no dia ou logo após esquecer algum medicamento.",
                    fontSize = 14.sp,
                )
            }
            Text("Mostre estes dados ao seu médico na próxima consulta.", fontSize = 11.sp, color = AxisInk)
        }
    }
}

/** Registro de uma medição. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeasurementDialog(type: MeasureType, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var v1 by remember { mutableStateOf("") }
    var v2 by remember { mutableStateOf("") }
    var pulse by remember { mutableStateOf("") }
    var mood by remember { mutableStateOf(0) }
    var ctx by remember { mutableStateOf(if (type == MeasureType.GLUCOSE) "Jejum" else "") }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var time by remember { mutableStateOf(LocalTime.now().withSecond(0).withNano(0)) }
    fun num(s: String) = s.replace(',', '.').toDoubleOrNull()

    val valid = when (type) {
        MeasureType.PRESSURE -> num(v1) != null && num(v2) != null
        MeasureType.MOOD -> mood in 1..5
        else -> num(v1) != null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${type.emoji} ${type.label}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                when (type) {
                    MeasureType.PRESSURE -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(v1, { v1 = it }, label = { Text("Máxima") }, placeholder = { Text("120") },
                                singleLine = true, keyboardOptions = decimal, modifier = Modifier.weight(1f))
                            OutlinedTextField(v2, { v2 = it }, label = { Text("Mínima") }, placeholder = { Text("80") },
                                singleLine = true, keyboardOptions = decimal, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(pulse, { pulse = it }, label = { Text("Pulso (bpm, opcional)") },
                            singleLine = true, keyboardOptions = decimal, modifier = Modifier.fillMaxWidth())
                        Text("Ex.: 12 por 8 = máxima 120, mínima 80.", fontSize = 12.sp, color = AxisInk)
                    }
                    MeasureType.MOOD -> {
                        Text("Como você está se sentindo?")
                        MOOD_LABELS.forEach { (level, label) ->
                            FilterChip(selected = mood == level, onClick = { mood = level }, label = { Text(label, fontSize = 16.sp) },
                                modifier = Modifier.fillMaxWidth())
                        }
                    }
                    else -> {
                        val (label, hint) = when (type) {
                            MeasureType.GLUCOSE -> "Glicemia (mg/dL)" to "98"
                            MeasureType.WEIGHT -> "Peso (kg)" to "72,5"
                            MeasureType.TEMPERATURE -> "Temperatura (°C)" to "36,5"
                            else -> "Saturação (%)" to "97"
                        }
                        OutlinedTextField(v1, { v1 = it }, label = { Text(label) }, placeholder = { Text(hint) },
                            singleLine = true, keyboardOptions = decimal, modifier = Modifier.fillMaxWidth())
                        if (type == MeasureType.GLUCOSE) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                GLUCOSE_CONTEXTS.forEach { c ->
                                    FilterChip(selected = ctx == c, onClick = { ctx = c }, label = { Text(c) })
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(context, { _, y, m, d -> date = LocalDate.of(y, m + 1, d) },
                                date.year, date.monthValue - 1, date.dayOfMonth).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (date == LocalDate.now()) "Hoje" else date.format(DateTimeFormatter.ofPattern("dd/MM"))) }
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(context, { _, h, m -> time = LocalTime.of(h, m) }, time.hour, time.minute, true).show()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("%02d:%02d".format(time.hour, time.minute)) }
                }
                OutlinedTextField(
                    note, { note = it }, label = { Text("Observação (opcional)") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val m = Measurement(
                        id = 0,
                        type = type,
                        dateTime = date.atTime(time),
                        value = if (type == MeasureType.MOOD) mood.toDouble() else num(v1)!!,
                        value2 = if (type == MeasureType.PRESSURE) num(v2) else null,
                        pulse = if (type == MeasureType.PRESSURE) num(pulse) else null,
                        context = ctx,
                        note = note.trim(),
                    )
                    HealthStore.add(m)
                    val f = m.flag()
                    val msg = if (f == Flag.OK || type == MeasureType.WEIGHT) "Registrado" else "Registrado · ${f.label}"
                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Escolha rápida do que registrar (sintoma ou uma medição). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordChooserDialog(onSymptom: () -> Unit, onMeasure: (MeasureType) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("O que registrar?") },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = false, onClick = onSymptom, label = { Text("🤒 Sintoma / efeito colateral", fontSize = 16.sp) })
                MeasureType.entries.forEach { t ->
                    FilterChip(selected = false, onClick = { onMeasure(t) }, label = { Text("${t.emoji} ${t.label}", fontSize = 16.sp) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Card da tela principal com a última medição de cada tipo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LatestMeasurementsCard(latest: List<Measurement>, onOpen: (MeasureType) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(12.dp)) {
            Text("Últimas medições", fontWeight = FontWeight.SemiBold, color = TextInk)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                latest.forEach { m ->
                    OutlinedButton(onClick = { onOpen(m.type) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Column {
                            Text("${m.type.emoji} ${m.type.label} · ${relativeDays(m.dateTime.toLocalDate())}", fontSize = 11.sp, color = AxisInk)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(m.valueText(), fontSize = 14.sp, color = TextInk, fontWeight = FontWeight.SemiBold)
                                if (m.type != MeasureType.WEIGHT && m.flag() != Flag.OK) {
                                    Spacer(Modifier.width(4.dp))
                                    Text(m.flag().icon(), fontSize = 12.sp, color = TextInk, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
