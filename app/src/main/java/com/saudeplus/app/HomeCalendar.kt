package com.saudeplus.app

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

val Yellow = Color(0xFFF9A825)
val SymptomRed = Color(0xFFD32F2F)

private val PtBrLocale = Locale("pt", "BR")

/** Situação geral de um dia: sintomas > esqueceu remédio > tudo certo. */
enum class DayOverall { SYMPTOMS, MISSED, ALL_OK, PENDING, NONE }

fun overallStatus(
    date: LocalDate,
    now: LocalDateTime,
    meds: List<Medication>,
    taken: Map<String, Long>,
    symptoms: List<Symptom>,
): DayOverall {
    val today = now.toLocalDate()
    if (date.isAfter(today)) return DayOverall.NONE
    if (symptoms.any { it.date == date }) return DayOverall.SYMPTOMS
    val due = meds.filter { it.isDueOn(date) }
    if (due.isEmpty()) return DayOverall.NONE
    val missed = due.any { m ->
        !taken.containsKey(MedStore.key(m.id, date)) &&
            (date.isBefore(today) || now.toLocalTime() > LocalTime.of(m.hour, m.minute))
    }
    return when {
        missed -> DayOverall.MISSED
        due.all { taken.containsKey(MedStore.key(it.id, date)) } -> DayOverall.ALL_OK
        else -> DayOverall.PENDING
    }
}

/** Calendário geral da tela principal. */
@Composable
fun GeneralCalendarCard(
    now: LocalDateTime,
    meds: List<Medication>,
    taken: Map<String, Long>,
    symptoms: List<Symptom>,
    appointmentDays: Set<LocalDate> = emptySet(),
    onDayClick: (LocalDate) -> Unit,
) {
    val today = now.toLocalDate()
    var month by remember { mutableStateOf(YearMonth.from(today)) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = month.minusMonths(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Mês anterior")
                }
                Text(
                    month.format(DateTimeFormatter.ofPattern("MMMM 'de' yyyy", PtBrLocale))
                        .replaceFirstChar { it.uppercase() },
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                )
                IconButton(onClick = { month = month.plusMonths(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Próximo mês")
                }
            }
            Row(Modifier.fillMaxWidth()) {
                WEEK_ORDER.forEach { d ->
                    Text(
                        dayShort(d).take(1),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        color = Color.Gray,
                        fontSize = 13.sp,
                    )
                }
            }
            val days = (1..month.lengthOfMonth()).map { month.atDay(it) }
            val leading = month.atDay(1).dayOfWeek.value % 7 // domingo = 0
            (List<LocalDate?>(leading) { null } + days).chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).padding(2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (date != null) {
                                OverallCell(
                                    date = date,
                                    status = overallStatus(date, now, meds, taken, symptoms),
                                    isToday = date == today,
                                    hasAppointment = date in appointmentDays,
                                    onClick = { onDayClick(date) },
                                )
                            }
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                LegendDot(Green, "Tudo certo")
                LegendDot(Yellow, "Esqueceu")
                LegendDot(SymptomRed, "Sintomas")
                LegendDot(ApptBlue, "Consulta")
            }
        }
    }
}

@Composable
private fun OverallCell(
    date: LocalDate,
    status: DayOverall,
    isToday: Boolean,
    hasAppointment: Boolean,
    onClick: () -> Unit,
) {
    val (bg, fg) = when (status) {
        DayOverall.SYMPTOMS -> SymptomRed to Color.White
        DayOverall.MISSED -> Yellow to Color(0xFF3E2723)
        DayOverall.ALL_OK -> Green to Color.White
        DayOverall.PENDING -> Color.Transparent to Teal
        DayOverall.NONE -> Color.Transparent to Color(0xFF9E9E9E)
    }
    var m = Modifier.fillMaxSize().clip(CircleShape).background(bg)
    if (isToday) m = m.border(3.dp, Color(0xFF263238), CircleShape)
    Box(m.clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(
            date.dayOfMonth.toString(),
            color = fg,
            fontSize = 14.sp,
            fontWeight = if (status != DayOverall.NONE || isToday) FontWeight.Bold else FontWeight.Normal,
        )
        // Ponto azul = dia com consulta/exame.
        if (hasAppointment) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(ApptBlue)
                    .border(1.dp, Color.White, CircleShape)
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 12.sp)
    }
}

/** Detalhe de um dia: medicamentos (tomou/não tomou) e sintomas. */
@Composable
fun DayDetailDialog(
    date: LocalDate,
    now: LocalDateTime,
    meds: List<Medication>,
    taken: Map<String, Long>,
    symptoms: List<Symptom>,
    appointments: List<Appointment> = emptyList(),
    measurements: List<Measurement> = emptyList(),
    onAddSymptom: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val today = now.toLocalDate()
    val due = meds.filter { it.isDueOn(date) || taken.containsKey(MedStore.key(it.id, date)) }
        .sortedWith(compareBy({ it.hour }, { it.minute }))
    val daySymptoms = symptoms.filter { it.date == date }.sortedBy { it.time }
    val title = date.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", PtBrLocale))
        .replaceFirstChar { it.uppercase() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                appointments.sortedBy { it.dateTime }.forEach { a ->
                    Text(
                        "📅 ${a.kind}: ${a.title} às ${a.dateTime.toLocalTime().toString().take(5)}",
                        color = ApptBlue,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (appointments.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text("Medicamentos", fontWeight = FontWeight.SemiBold)
                if (due.isEmpty()) Text("Nenhum programado.", color = Color.Gray, fontSize = 14.sp)
                due.forEach { m ->
                    val wasTaken = taken.containsKey(MedStore.key(m.id, date))
                    val late = !wasTaken && (date.isBefore(today) ||
                        (date == today && now.toLocalTime() > LocalTime.of(m.hour, m.minute)))
                    val (icon, color, label) = when {
                        wasTaken -> Triple("✓", Green, "tomou")
                        late -> Triple("✗", Yellow, "não tomou")
                        date.isAfter(today) -> Triple("•", Color.Gray, "programado")
                        else -> Triple("•", Teal, "pendente")
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !date.isAfter(today)) {
                                // Toque para corrigir: marca/desmarca como tomado.
                                MedStore.setTaken(m.id, !wasTaken, date)
                                if (!wasTaken && date == today) Reminders.onTaken(context, m.id)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(icon, color = color, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.width(24.dp))
                        Text("${m.timeText}  ${m.name}", Modifier.weight(1f))
                        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (due.isNotEmpty() && !date.isAfter(today)) {
                    Text("Toque num medicamento para marcar/desmarcar.", fontSize = 12.sp, color = Color.Gray)
                }

                val water = WaterStore.totalOn(date)
                val others = listOf(Drink.COFFEE, Drink.SODA, Drink.TEA)
                    .map { it to WaterStore.totalOn(date, drink = it) }
                    .filter { it.second > 0 }
                if (water > 0 || others.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    if (water > 0) {
                        Text(
                            "💧 Água: ${fmtWater(water)} de ${fmtWater(WaterStore.settings.value.goalMl)}",
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF0277BD),
                        )
                    }
                    others.forEach { (d, ml) ->
                        Text("${d.emoji} ${d.label}: ${fmtWater(ml)} (${WaterStore.countOn(date, d)}×)", fontSize = 14.sp)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text("Sintomas", fontWeight = FontWeight.SemiBold)
                if (daySymptoms.isEmpty()) Text("Nenhum sintoma registrado.", color = Color.Gray, fontSize = 14.sp)
                daySymptoms.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                listOfNotNull(s.time.ifBlank { null }, s.name).joinToString("  "),
                                color = SymptomRed,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                listOfNotNull(
                                    INTENSITY_LABELS[s.intensity],
                                    s.relatedMed.ifBlank { null }?.let { "efeito de $it?" },
                                    s.note.ifBlank { null },
                                ).joinToString(" · "),
                                fontSize = 13.sp,
                                color = Color.Gray,
                            )
                        }
                        IconButton(onClick = { MedStore.removeSymptom(s.id) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Remover sintoma", tint = Color.Gray)
                        }
                    }
                }
                if (measurements.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text("Medições", fontWeight = FontWeight.SemiBold)
                    measurements.sortedBy { it.dateTime }.forEach { m ->
                        Text(
                            "${m.dateTime.toLocalTime().toString().take(5)}  ${m.type.emoji} ${m.type.label}: ${m.valueText()}" +
                                if (m.type != MeasureType.WEIGHT && m.flag() != Flag.OK) " (${m.flag().label})" else "",
                            fontSize = 14.sp,
                        )
                    }
                }
                if (!date.isAfter(today)) {
                    OutlinedButton(onClick = onAddSymptom, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = SymptomRed)
                        Spacer(Modifier.width(6.dp))
                        Text("Adicionar sintoma", color = SymptomRed)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}

/** Registro de sintomas: atalhos para os mais comuns, intensidade, horário e observação. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SymptomDialog(date: LocalDate, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val isToday = date == LocalDate.now()
    var selected by remember { mutableStateOf(setOf<String>()) }
    var other by remember { mutableStateOf("") }
    var intensity by remember { mutableStateOf(1) }
    var note by remember { mutableStateOf("") }
    var relatedMed by remember { mutableStateOf("") }
    val medNames = remember { MedStore.meds.value.map { it.name }.distinct() }
    val nowTime = remember { LocalTime.now() }
    var time by remember { mutableStateOf(if (isToday) "%02d:%02d".format(nowTime.hour, nowTime.minute) else "") }

    val names = selected.toList() + listOfNotNull(other.trim().ifBlank { null })
    val dateText = if (isToday) "hoje" else date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sintomas de $dateText") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("O que você sentiu? (pode escolher vários)", fontSize = 14.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    COMMON_SYMPTOMS.forEach { name ->
                        FilterChip(
                            selected = name in selected,
                            onClick = { selected = if (name in selected) selected - name else selected + name },
                            label = { Text(name) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFFFFCDD2),
                            ),
                        )
                    }
                }
                OutlinedTextField(
                    value = other,
                    onValueChange = { other = it },
                    label = { Text("Outro sintoma") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Intensidade", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    INTENSITY_LABELS.forEach { (level, label) ->
                        FilterChip(
                            selected = intensity == level,
                            onClick = { intensity = level },
                            label = { Text(label) },
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        val (h, m) = time.split(":").let {
                            (it.getOrNull(0)?.toIntOrNull() ?: nowTime.hour) to (it.getOrNull(1)?.toIntOrNull() ?: nowTime.minute)
                        }
                        TimePickerDialog(context, { _, hh, mm -> time = "%02d:%02d".format(hh, mm) }, h, m, true).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (time.isBlank()) "Horário (opcional)" else "Horário: $time")
                }
                if (medNames.isNotEmpty()) {
                    Text("Pode ser efeito colateral de algum remédio? (opcional)", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        medNames.forEach { n ->
                            FilterChip(
                                selected = relatedMed == n,
                                onClick = { relatedMed = if (relatedMed == n) "" else n },
                                label = { Text(n) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Observação (opcional)") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = names.isNotEmpty(),
                onClick = {
                    names.forEach { MedStore.addSymptom(date, time, it, intensity, note, relatedMed) }
                    android.widget.Toast.makeText(
                        context,
                        if (names.size == 1) "Sintoma registrado" else "${names.size} sintomas registrados",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                    onDismiss()
                },
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
