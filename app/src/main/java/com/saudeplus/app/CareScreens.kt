package com.saudeplus.app

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

val ApptBlue = Color(0xFF1565C0)
private val PtBrCare = Locale("pt", "BR")

fun formatAppointmentDate(dt: LocalDateTime): String =
    dt.format(DateTimeFormatter.ofPattern("EEE, dd/MM 'às' HH:mm", PtBrCare)).replaceFirstChar { it.uppercase() }

/** "hoje", "amanhã", "em 5 dias"… */
fun relativeDays(date: LocalDate, today: LocalDate = LocalDate.now()): String {
    val d = ChronoUnit.DAYS.between(today, date)
    return when {
        d == 0L -> "hoje"
        d == 1L -> "amanhã"
        d > 1 -> "em $d dias"
        d == -1L -> "ontem"
        else -> "há ${-d} dias"
    }
}

// ---------------- Consultas e exames ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppointmentsScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val appts by CareStore.appointments.collectAsState()
    val now = LocalDateTime.now()
    val upcoming = appts.filter { !it.dateTime.isBefore(now.minusHours(2)) }.sortedBy { it.dateTime }
    val past = appts.filter { it.dateTime.isBefore(now.minusHours(2)) }.sortedByDescending { it.dateTime }
    var editing by remember { mutableStateOf<Appointment?>(null) }
    var toDelete by remember { mutableStateOf<Appointment?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Consultas e exames", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ApptBlue,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editing = Appointment(0, "Consulta", "", LocalDate.now().plusDays(7).atTime(9, 0), "", "")
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Agendar") },
                containerColor = ApptBlue,
                contentColor = Color.White,
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (appts.isEmpty()) {
                item {
                    Text(
                        "Nenhuma consulta ou exame agendado.\nToque em \"Agendar\" para guardar retornos, exames e vacinas. " +
                            "O app avisa 1 dia antes e 2 horas antes.",
                        color = Color.Gray,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            if (upcoming.isNotEmpty()) {
                item { Text("Próximos", fontWeight = FontWeight.SemiBold, color = ApptBlue) }
                items(upcoming, key = { it.id }) { a ->
                    AppointmentCard(a, onClick = { editing = a }, onDelete = { toDelete = a })
                }
            }
            if (past.isNotEmpty()) {
                item { Text("Anteriores", fontWeight = FontWeight.SemiBold, color = Color.Gray, modifier = Modifier.padding(top = 8.dp)) }
                items(past, key = { "p${it.id}" }) { a ->
                    AppointmentCard(a, past = true, onClick = { editing = a }, onDelete = { toDelete = a })
                }
            }
        }
    }

    editing?.let { a ->
        AppointmentDialog(
            initial = a,
            onDismiss = { editing = null },
            onSave = { appt ->
                if (appt.id != 0) Reminders.cancelAppointment(context, appt.id)
                val saved = CareStore.saveAppointment(appt)
                Reminders.scheduleAppointment(context, saved)
                editing = null
            },
        )
    }
    toDelete?.let { a ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Excluir ${a.kind.lowercase()}?") },
            text = { Text("${a.title} — ${formatAppointmentDate(a.dateTime)}") },
            confirmButton = {
                TextButton(onClick = {
                    Reminders.cancelAppointment(context, a.id)
                    CareStore.removeAppointment(a.id)
                    toDelete = null
                }) { Text("Excluir", color = LateRed) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
fun AppointmentCard(a: Appointment, past: Boolean = false, onClick: () -> Unit, onDelete: (() -> Unit)? = null) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = if (past) Color(0xFFECEFF1) else Color(0xFFE3F2FD)),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${a.kind} · ${relativeDays(a.dateTime.toLocalDate())}",
                    color = if (past) Color.Gray else ApptBlue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(a.title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(formatAppointmentDate(a.dateTime), fontSize = 14.sp)
                if (a.place.isNotBlank()) Text(a.place, color = Color.Gray, fontSize = 13.sp)
                if (a.notes.isNotBlank()) Text(a.notes, color = Color.Gray, fontSize = 13.sp)
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Excluir", tint = Color.Gray) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppointmentDialog(initial: Appointment, onDismiss: () -> Unit, onSave: (Appointment) -> Unit) {
    val context = LocalContext.current
    var kind by remember { mutableStateOf(initial.kind) }
    var title by remember { mutableStateOf(initial.title) }
    var date by remember { mutableStateOf(initial.dateTime.toLocalDate()) }
    var time by remember { mutableStateOf(initial.dateTime.toLocalTime()) }
    var place by remember { mutableStateOf(initial.place) }
    var notes by remember { mutableStateOf(initial.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0) "Agendar" else "Editar") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    APPOINTMENT_KINDS.forEach { k ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k) })
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("O quê? (ex.: Cardiologista, Hemograma) *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {
                        DatePickerDialog(context, { _, y, m, d -> date = LocalDate.of(y, m + 1, d) }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Data: " + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))) }
                OutlinedButton(
                    onClick = {
                        TimePickerDialog(context, { _, h, m -> time = LocalTime.of(h, m) }, time.hour, time.minute, true).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Horário: %02d:%02d".format(time.hour, time.minute)) }
                OutlinedTextField(
                    value = place,
                    onValueChange = { place = it },
                    label = { Text("Local (opcional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Observações (ex.: jejum de 8h, levar exames)") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Você recebe aviso 1 dia antes e 2 horas antes.", fontSize = 12.sp, color = Color.Gray)
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    onSave(initial.copy(kind = kind, title = title.trim(), dateTime = date.atTime(time), place = place.trim(), notes = notes.trim()))
                },
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ---------------- Familiar / cuidador ----------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CaregiverScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val saved by CareStore.caregiver.collectAsState()
    var enabled by remember { mutableStateOf(saved.enabled) }
    var patientName by remember { mutableStateOf(saved.patientName) }
    var name by remember { mutableStateOf(saved.name) }
    var phone by remember { mutableStateOf(saved.phone) }
    var delay by remember { mutableStateOf(saved.delayMinutes) }
    var smsOk by remember { mutableStateOf(Reminders.canSendSms(context)) }

    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        smsOk = granted
        if (!granted) {
            enabled = false
            Toast.makeText(context, "Sem permissão de SMS o familiar não pode ser avisado.", Toast.LENGTH_LONG).show()
        }
    }

    fun current() = Caregiver(enabled, patientName.trim(), name.trim(), phone.trim(), delay)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Avisar familiar", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Teal,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Se uma dose não for marcada como tomada, o app envia um SMS automático para um familiar ou cuidador.",
                fontSize = 15.sp,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Avisar familiar por SMS", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Switch(
                    checked = enabled,
                    onCheckedChange = { on ->
                        enabled = on
                        if (on && !Reminders.canSendSms(context)) smsPermission.launch(Manifest.permission.SEND_SMS)
                    },
                )
            }
            OutlinedTextField(
                value = patientName,
                onValueChange = { patientName = it },
                label = { Text("Seu nome (aparece na mensagem)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nome do familiar") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Celular do familiar (com DDD)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Avisar quanto tempo depois do horário da dose?", fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30 to "30 min", 60 to "1 hora", 120 to "2 horas", 180 to "3 horas").forEach { (m, label) ->
                    FilterChip(selected = delay == m, onClick = { delay = m }, label = { Text(label) })
                }
            }
            if (enabled && !smsOk) {
                Text("Permita o envio de SMS para o aviso funcionar.", color = LateRed, fontSize = 13.sp)
            }
            Button(
                onClick = {
                    if (enabled && phone.isBlank()) {
                        Toast.makeText(context, "Informe o celular do familiar", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    CareStore.saveCaregiver(current())
                    Toast.makeText(context, "Salvo", Toast.LENGTH_SHORT).show()
                    onBack()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Teal),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text("Salvar") }
            OutlinedButton(
                onClick = {
                    if (!Reminders.canSendSms(context)) {
                        smsPermission.launch(Manifest.permission.SEND_SMS)
                        return@OutlinedButton
                    }
                    CareStore.saveCaregiver(current())
                    val who = patientName.ifBlank { "O paciente" }
                    val ok = Reminders.sendCaregiverSms(
                        context,
                        "Saúde+: teste. Você foi cadastrado(a) para receber avisos quando $who atrasar um medicamento.",
                    )
                    Toast.makeText(
                        context,
                        if (ok) "SMS de teste enviado para ${name.ifBlank { phone }}" else "Não foi possível enviar. Confira o número.",
                        Toast.LENGTH_LONG,
                    ).show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Enviar SMS de teste") }
            Text(
                "O SMS sai do seu chip e pode ter custo conforme seu plano. Exemplo da mensagem:\n" +
                    "\"Saúde+: ${patientName.ifBlank { "Maria" }} ainda não marcou a dose de Losartana das 08:00 de hoje. " +
                    "Talvez valha a pena ligar para confirmar.\"",
                fontSize = 12.sp,
                color = Color.Gray,
            )
        }
    }
}

// ---------------- Estoque ----------------

/** Repor estoque: soma a quantidade comprada (ou corrige o total). */
@Composable
fun RestockDialog(med: Medication, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf("") }
    var setTotal by remember { mutableStateOf(false) }
    val value = amount.replace(',', '.').toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Estoque de ${med.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                med.stockText?.let { Text(it, fontWeight = FontWeight.SemiBold) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !setTotal, onClick = { setTotal = false }, label = { Text("Comprei mais") })
                    FilterChip(selected = setTotal, onClick = { setTotal = true }, label = { Text("Corrigir total") })
                }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text(if (setTotal) "Quantidade que tenho agora" else "Quantos comprimidos comprou") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = value != null && value >= 0,
                onClick = {
                    val v = value ?: return@TextButton
                    if (setTotal) MedStore.addStock(med.id, v - (med.stock ?: 0.0)) else MedStore.addStock(med.id, v)
                    onDismiss()
                },
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
