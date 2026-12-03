package com.saudeplus.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class DayStatus { TAKEN, MISSED, PENDING, SCHEDULED, NONE }

private val PtBr = Locale("pt", "BR")

/** Calendário mensal de um medicamento: verde = tomou, vermelho = não tomou. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    med: Medication,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRestock: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val taken by MedStore.taken.collectAsState()
    val now = LocalDateTime.now()
    val today = now.toLocalDate()
    var month by remember { mutableStateOf(YearMonth.from(today)) }

    fun status(date: LocalDate): DayStatus {
        val wasTaken = taken.containsKey(MedStore.key(med.id, date))
        val due = med.isDueOn(date)
        return when {
            wasTaken -> DayStatus.TAKEN
            !due -> DayStatus.NONE
            date.isBefore(today) -> DayStatus.MISSED
            date == today && now.toLocalTime() > LocalTime.of(med.hour, med.minute) -> DayStatus.MISSED
            date == today -> DayStatus.PENDING
            else -> DayStatus.SCHEDULED
        }
    }

    // Resumo do mês (até hoje).
    val monthDays = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val counted = monthDays.filter { !it.isAfter(today) && (med.isDueOn(it) || status(it) == DayStatus.TAKEN) }
    val takenCount = counted.count { status(it) == DayStatus.TAKEN }
    val missedCount = counted.count { status(it) == DayStatus.MISSED }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(med.name, fontWeight = FontWeight.Bold)
                        Text("${med.timeText} · ${med.daysText}", fontSize = 14.sp)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Editar") }
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Excluir") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Teal,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            // Navegação entre meses.
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = month.minusMonths(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Mês anterior")
                }
                Text(
                    month.format(DateTimeFormatter.ofPattern("MMMM 'de' yyyy", PtBr)).replaceFirstChar { it.uppercase() },
                    modifier = Modifier.weight(1f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                IconButton(onClick = { month = month.plusMonths(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Próximo mês")
                }
            }
            Spacer(Modifier.height(8.dp))

            // Cabeçalho dos dias (domingo primeiro).
            Row(Modifier.fillMaxWidth()) {
                WEEK_ORDER.forEach { d ->
                    Text(
                        dayShort(d).take(1),
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        color = if (d in med.days) Teal else Color.Gray,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))

            // Grade do mês.
            val leading = month.atDay(1).dayOfWeek.value % 7 // domingo = 0
            val cells: List<LocalDate?> = List(leading) { null } + monthDays
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(3.dp), contentAlignment = Alignment.Center) {
                            if (date != null) {
                                val st = status(date)
                                DayCell(
                                    date = date,
                                    status = st,
                                    isToday = date == today,
                                    onClick = {
                                        // Corrige o histórico: toca no dia para marcar/desmarcar.
                                        if (date.isAfter(today)) return@DayCell
                                        if (st == DayStatus.TAKEN) {
                                            MedStore.setTaken(med.id, false, date)
                                        } else if (st == DayStatus.MISSED || st == DayStatus.PENDING) {
                                            MedStore.setTaken(med.id, true, date)
                                            if (date == today) Reminders.onTaken(context, med.id)
                                        }
                                    },
                                )
                            }
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            Spacer(Modifier.height(16.dp))
            med.stockText?.let { stock ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (med.isLowStock) Color(0xFFFFF3E0) else Color.White,
                    ),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stock, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (med.isLowStock) "⚠ Compre ou renove a receita" else "Aviso quando faltar ${med.lowDays} dias",
                                fontSize = 13.sp,
                                color = if (med.isLowStock) Color(0xFFE65100) else Color.Gray,
                            )
                        }
                        androidx.compose.material3.Button(onClick = onRestock) { Text("Repor") }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Resumo do mês", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    if (counted.isEmpty()) {
                        Text("Nenhum dia programado até hoje neste mês.", color = Color.Gray)
                    } else {
                        val pct = takenCount * 100 / counted.size
                        Text("Tomou $takenCount de ${counted.size} dias ($pct%)")
                        if (missedCount > 0) {
                            Text(
                                "⚠ Esqueceu $missedCount ${if (missedCount == 1) "dia" else "dias"}",
                                color = LateRed,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Legend(Green, "Tomou")
            Legend(LateRed, "Não tomou")
            Legend(Teal, "Programado", outlined = true)
            Spacer(Modifier.height(8.dp))
            Text(
                "Toque em um dia que já passou para marcar ou desmarcar como tomado.",
                fontSize = 13.sp,
                color = Color.Gray,
            )
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, status: DayStatus, isToday: Boolean, onClick: () -> Unit) {
    val (bg, fg) = when (status) {
        DayStatus.TAKEN -> Green to Color.White
        DayStatus.MISSED -> LateRed to Color.White
        DayStatus.PENDING, DayStatus.SCHEDULED -> Color.Transparent to Teal
        DayStatus.NONE -> Color.Transparent to Color(0xFFB0B0B0)
    }
    var m = Modifier
        .fillMaxSize()
        .clip(CircleShape)
        .background(bg)
    if (status == DayStatus.PENDING || status == DayStatus.SCHEDULED) {
        m = m.border(2.dp, Teal.copy(alpha = 0.6f), CircleShape)
    }
    if (isToday) m = m.border(3.dp, Color(0xFF263238), CircleShape)
    Box(m.clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(
            date.dayOfMonth.toString(),
            color = fg,
            fontWeight = if (isToday || status == DayStatus.TAKEN || status == DayStatus.MISSED) FontWeight.Bold else FontWeight.Normal,
            fontSize = 15.sp,
        )
    }
}

@Composable
private fun Legend(color: Color, label: String, outlined: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        val m = Modifier.size(16.dp).clip(CircleShape)
        Box(if (outlined) m.border(2.dp, color, CircleShape) else m.background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 14.sp)
    }
}
