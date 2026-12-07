package com.saudeplus.app

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val Green = Color(0xFF2E7D32)
val Teal = Color(0xFF00796B)
val LateRed = Color(0xFFC62828)

class MainActivity : ComponentActivity() {

    companion object {
        /** Abre uma tela específica ao vir de uma notificação (ex.: "backup"). */
        const val EXTRA_OPEN = "open"
    }

    private val openRequest = mutableStateOf<String?>(null)
    /** Arquivo de backup recebido por "Abrir com" ou "Compartilhar" (ex.: do app do Google Drive). */
    private val importUri = mutableStateOf<Uri?>(null)

    private fun readIncoming(intent: Intent?) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            else -> null
        }
        if (uri != null) importUri.value = uri
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_OPEN)?.let { openRequest.value = it }
        readIncoming(intent)
    }

    override fun onStop() {
        super.onStop()
        // Ao sair do app, faz o backup automático se estiver na hora.
        val ctx = applicationContext
        Thread { AutoBackup.runIfDue(ctx) }.start()
    }

    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MedStore.init(this)
        Reminders.createChannel(this)
        Reminders.scheduleAll(this)
        AutoBackup.init(this)
        AutoBackup.schedule(this)
        openRequest.value = intent.getStringExtra(EXTRA_OPEN)
        readIncoming(intent)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Teal,
                    secondary = Green,
                    background = Color(0xFFF5F7F6),
                    surface = Color(0xFFF5F7F6),
                )
            ) {
                HomeScreen(
                    openRequest = openRequest.value,
                    onOpenHandled = { openRequest.value = null },
                    importUri = importUri.value,
                    onImportHandled = { importUri.value = null },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    openRequest: String? = null,
    onOpenHandled: () -> Unit = {},
    importUri: Uri? = null,
    onImportHandled: () -> Unit = {},
) {
    val context = LocalContext.current
    val meds by MedStore.meds.collectAsState()
    val taken by MedStore.taken.collectAsState()
    val symptoms by MedStore.symptoms.collectAsState()

    // "Agora" atualizado periodicamente e ao voltar para o app (vira o dia, atrasos etc.).
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = LocalDateTime.now()
        }
    }
    LifecycleResumeEffect(Unit) {
        MedStore.reload()
        now = LocalDateTime.now()
        onPauseOrDispose { }
    }

    val today = now.toLocalDate()
    val sorted = meds.sortedWith(compareBy({ it.hour }, { it.minute }, { it.name }))
    // Hoje: só os medicamentos programados para este dia da semana.
    val dueToday = sorted.filter { it.isDueOn(today) }
    val otherDays = sorted.filterNot { it.isDueOn(today) }
    val doneCount = dueToday.count { taken.containsKey(MedStore.key(it.id, today)) }

    var notifOk by remember { mutableStateOf(Reminders.notificationsEnabled(context)) }
    var exactOk by remember { mutableStateOf(Reminders.canScheduleExact(context)) }
    var batteryOk by remember { mutableStateOf(Reminders.ignoringBatteryOptimizations(context)) }
    LifecycleResumeEffect(Unit) {
        notifOk = Reminders.notificationsEnabled(context)
        exactOk = Reminders.canScheduleExact(context)
        batteryOk = Reminders.ignoringBatteryOptimizations(context)
        if (exactOk) Reminders.scheduleAll(context)
        onPauseOrDispose { }
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifOk = Reminders.notificationsEnabled(context)
        val activity = context as? ComponentActivity
        // Negado de vez (o sistema não mostra mais o pedido): abre as configurações.
        if (!granted && activity != null && Build.VERSION.SDK_INT >= 33 &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
        ) {
            openNotificationSettings(context)
        }
    }
    val enableNotifications = {
        val permissionMissing = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (permissionMissing) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else openNotificationSettings(context)
    }

    // Verificação automática (silenciosa) de nova versão ao abrir o app.
    var newRelease by remember { mutableStateOf<Updater.Release?>(null) }
    var showUpdate by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val latest = runCatching { Updater.fetchLatest() }.getOrNull()
        if (latest != null && latest.versionCode > Updater.currentVersionCode(context)) newRelease = latest
    }

    // Backup: salva/abre um arquivo .json escolhido pelo usuário (celular, Drive etc.).
    var showMenu by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use {
                it.write(MedStore.exportBackup())
            }
        }.isSuccess
        Toast.makeText(
            context,
            if (ok) "Backup salvo com sucesso" else "Não foi possível salvar o backup",
            Toast.LENGTH_LONG,
        ).show()
    }
    val restoreFromUri: (Uri) -> Unit = { uri ->
        val result = runCatching {
            val content = (context.contentResolver.openInputStream(uri)
                ?: error("não foi possível abrir o arquivo"))
                .bufferedReader().use { it.readText() }
                .removePrefix("\uFEFF")
            val oldIds = MedStore.importBackup(content)
            oldIds.forEach { Reminders.cancel(context, it) }
            Reminders.scheduleAll(context)
            MedStore.meds.value.size
        }
        Toast.makeText(
            context,
            result.fold(
                onSuccess = { "Backup restaurado: $it medicamento(s)" },
                onFailure = {
                    if (it is org.json.JSONException || it is IllegalArgumentException) {
                        "Este arquivo não é um backup do Saúde+. Escolha o arquivo saudeplus-backup….json."
                    } else {
                        "Não foi possível abrir o arquivo: ${it.message ?: it.javaClass.simpleName}"
                    }
                },
            ),
            Toast.LENGTH_LONG,
        ).show()
        if (result.isSuccess) AutoBackup.setRestoreOffered(context)
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) restoreFromUri(uri) }

    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Medication?>(null) }
    var toDelete by remember { mutableStateOf<Medication?>(null) }
    var calendarMedId by remember { mutableStateOf<Int?>(null) }
    var screen by remember { mutableStateOf<String?>(null) } // "consultas" | "familiar" | "acompanhamento"
    LaunchedEffect(openRequest) {
        if (openRequest != null) {
            screen = openRequest
            onOpenHandled()
        }
    }
    var trackingType by remember { mutableStateOf<MeasureType?>(null) }
    var showRecord by remember { mutableStateOf(false) }
    var showRestoreOffer by remember { mutableStateOf(!AutoBackup.restoreOffered(context)) }
    var measureType by remember { mutableStateOf<MeasureType?>(null) }
    val measurements by HealthStore.items.collectAsState()
    var restock by remember { mutableStateOf<Medication?>(null) }
    val appointments by CareStore.appointments.collectAsState()
    var dayDetail by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var symptomDate by remember { mutableStateOf<java.time.LocalDate?>(null) }
    val calendarMed = calendarMedId?.let { id -> meds.firstOrNull { it.id == id } }

    val dateText = today.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale("pt", "BR")))
        .replaceFirstChar { it.uppercase() }

    if (screen == "backup") {
        BackupScreen(
            onBack = { screen = null },
            onManualBackup = { backupLauncher.launch("saudeplus-backup-$today.json") },
            onRestore = { confirmRestore = true },
        )
    } else if (screen == "acompanhamento") {
        TrackingScreen(
            initialType = trackingType,
            onBack = { screen = null },
            onAddSymptom = { symptomDate = today },
        )
    } else if (screen == "consultas") {
        AppointmentsScreen(onBack = { screen = null })
    } else if (screen == "familiar") {
        CaregiverScreen(onBack = { screen = null })
    } else if (calendarMed != null) {
        CalendarScreen(
            med = calendarMed,
            onBack = { calendarMedId = null },
            onEdit = { editing = calendarMed },
            onDelete = { toDelete = calendarMed },
            onRestock = { restock = calendarMed },
        )
    } else Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Saúde+", fontWeight = FontWeight.Bold)
                        Text(dateText, fontSize = 14.sp)
                    }
                },
                actions = {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Acompanhamento (pressão, glicemia…)") },
                            leadingIcon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                trackingType = null
                                screen = "acompanhamento"
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Consultas e exames") },
                            leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                screen = "consultas"
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Avisar familiar") },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                screen = "familiar"
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Backup (Google Drive)") },
                            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                screen = "backup"
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Verificar atualização") },
                            leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                showUpdate = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Testar notificação") },
                            leadingIcon = { Icon(Icons.Filled.Notifications, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                if (!Reminders.notificationsEnabled(context)) {
                                    enableNotifications()
                                } else {
                                    val sample = sorted.firstOrNull()
                                        ?: Medication(0, "Seu medicamento", "", now.hour, now.minute)
                                    Reminders.showNotification(context, sample, test = true)
                                    Toast.makeText(context, "Notificação de teste enviada", Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Testar aviso com app fechado") },
                            leadingIcon = { Icon(Icons.Filled.Notifications, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                if (!Reminders.notificationsEnabled(context)) {
                                    enableNotifications()
                                } else {
                                    Reminders.scheduleTest(context, sorted.firstOrNull()?.name ?: "Seu medicamento")
                                    Toast.makeText(
                                        context,
                                        "Feche o app e bloqueie a tela. O aviso deve chegar em 1 minuto.",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Teal,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtendedFloatingActionButton(
                    onClick = { showRecord = true },
                    icon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                    text = { Text("Registrar") },
                    containerColor = SymptomRed,
                    contentColor = Color.White,
                )
                ExtendedFloatingActionButton(
                    onClick = { showAdd = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Medicamento") },
                    containerColor = Teal,
                    contentColor = Color.White,
                )
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            if (!notifOk) {
                WarningBanner(
                    text = "As notificações estão desativadas. Sem elas você não recebe o aviso na hora de tomar.",
                    button = "Ativar",
                    onClick = enableNotifications,
                )
            } else if (!exactOk && Build.VERSION.SDK_INT >= 31) {
                WarningBanner(
                    text = "Permita \"Alarmes e lembretes\" para o aviso chegar no horário certo.",
                    button = "Permitir",
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                        )
                    },
                )
            } else if (!batteryOk) {
                WarningBanner(
                    text = "O celular pode bloquear os avisos com o app fechado. Libere o Saúde+ da economia de bateria.",
                    button = "Liberar",
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}"),
                                )
                            )
                        } catch (e: Exception) {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    },
                )
            }
            newRelease?.let { rel ->
                WarningBanner(
                    text = "Nova versão ${rel.versionName} disponível.",
                    button = "Atualizar",
                    onClick = { showUpdate = true },
                    color = Teal,
                    background = Color(0xFFE0F2F1),
                )
            }
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 170.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Estoque baixo: avisa para comprar/renovar receita.
                val lowStock = meds.filter { it.isLowStock }
                items(lowStock, key = { "estoque${it.id}" }) { med ->
                    val st = med.stock ?: 0.0
                    WarningBanner(
                        text = if (st <= 0.0) "${med.name}: acabou! Compre ou renove a receita."
                        else "${med.name}: restam ${fmtQty(st)} (~${med.daysLeft} dias). Compre ou renove a receita.",
                        button = "Repor",
                        onClick = { restock = med },
                        padded = false,
                    )
                }

                // Próximas consultas/exames (até 30 dias).
                val nextAppts = appointments
                    .filter { !it.dateTime.isBefore(now.minusHours(2)) && it.dateTime.isBefore(now.plusDays(30)) }
                    .sortedBy { it.dateTime }
                    .take(2)
                items(nextAppts, key = { "consulta${it.id}" }) { a ->
                    AppointmentCard(a, onClick = { screen = "consultas" })
                }

                // Água: garrafa que enche até a meta do dia.
                item(key = "agua") { WaterCard(today) }

                // Últimas medições (atalho para o acompanhamento).
                val latest = MeasureType.entries.mapNotNull { t ->
                    measurements.filter { it.type == t }.maxByOrNull { it.dateTime }
                }
                if (latest.isNotEmpty()) {
                    item(key = "medicoes") {
                        LatestMeasurementsCard(latest, onOpen = { t ->
                            trackingType = t
                            screen = "acompanhamento"
                        })
                    }
                }

                // Calendário geral: verde = tudo certo, amarelo = esqueceu, vermelho = sintomas.
                item(key = "calendario") {
                    GeneralCalendarCard(
                        now = now,
                        meds = meds,
                        taken = taken,
                        symptoms = symptoms,
                        appointmentDays = appointments.map { it.dateTime.toLocalDate() }.toSet(),
                        onDayClick = { dayDetail = it },
                    )
                }

                if (sorted.isEmpty() && showRestoreOffer) {
                    item(key = "restaurar-drive") { DriveRestoreOffer(
                            onDismiss = { showRestoreOffer = false },
                            onPickFile = { restoreLauncher.launch(arrayOf("*/*")) },
                        ) }
                }
                if (sorted.isEmpty()) {
                    item(key = "vazio") {
                        Text(
                            "Nenhum medicamento ainda.\nToque em \"Medicamento\" para começar.\n\nTem um backup? Use o menu ⋮ → Backup → Restaurar de um arquivo.",
                            textAlign = TextAlign.Center,
                            fontSize = 16.sp,
                            color = Color.Gray,
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                        )
                    }
                } else {
                    item(key = "progresso") {
                        Column(Modifier.padding(top = 4.dp)) {
                            Text(
                                when {
                                    dueToday.isEmpty() -> "Nenhum medicamento para hoje"
                                    doneCount == dueToday.size -> "Tudo tomado hoje! 🎉"
                                    else -> "$doneCount de ${dueToday.size} tomados hoje"
                                },
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (dueToday.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { doneCount.toFloat() / dueToday.size },
                                    modifier = Modifier.fillMaxWidth().height(8.dp),
                                    color = Green,
                                )
                            }
                        }
                    }
                }

                items(dueToday, key = { it.id }) { med ->
                    val takenAt = taken[MedStore.key(med.id, today)]
                    val late = takenAt == null && now.toLocalTime() > LocalTime.of(med.hour, med.minute)
                    MedCard(
                        med = med,
                        takenAt = takenAt,
                        late = late,
                        onToggle = {
                            val nowTaken = takenAt == null
                            MedStore.setTaken(med.id, nowTaken, today)
                            if (nowTaken) Reminders.onTaken(context, med.id)
                        },
                        onOpenCalendar = { calendarMedId = med.id },
                    )
                }
                if (otherDays.isNotEmpty()) {
                    item(key = "outros") {
                        Text(
                            "Outros dias da semana",
                            fontWeight = FontWeight.SemiBold,
                            color = Color.Gray,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(otherDays, key = { "o${it.id}" }) { med ->
                        OtherDayCard(med, today, onOpenCalendar = { calendarMedId = med.id })
                    }
                }
            }
        }
    }

    dayDetail?.let { date ->
        DayDetailDialog(
            date = date,
            now = now,
            meds = meds,
            taken = taken,
            symptoms = symptoms,
            appointments = appointments.filter { it.dateTime.toLocalDate() == date },
            measurements = measurements.filter { it.dateTime.toLocalDate() == date },
            onAddSymptom = { symptomDate = date },
            onDismiss = { dayDetail = null },
        )
    }

    if (showRecord) {
        RecordChooserDialog(
            onSymptom = { showRecord = false; symptomDate = today },
            onMeasure = { showRecord = false; measureType = it },
            onDismiss = { showRecord = false },
        )
    }
    measureType?.let { t -> MeasurementDialog(type = t, onDismiss = { measureType = null }) }

    restock?.let { med ->
        RestockDialog(med = meds.firstOrNull { it.id == med.id } ?: med, onDismiss = { restock = null })
    }

    symptomDate?.let { date ->
        SymptomDialog(date = date, onDismiss = { symptomDate = null })
    }

    if (showUpdate) {
        UpdateDialog(onDismiss = { showUpdate = false })
    }

    if (showAdd) {
        MedDialog(
            initial = null,
            onDismiss = { showAdd = false },
            onSave = { template ->
                val med = MedStore.add(template)
                Reminders.schedule(context, med)
                showAdd = false
            },
        )
    }

    editing?.let { med ->
        MedDialog(
            initial = med,
            onDismiss = { editing = null },
            onSave = { updated ->
                MedStore.update(updated)
                Reminders.schedule(context, updated)
                editing = null
            },
        )
    }

    importUri?.let { uri ->
        AlertDialog(
            onDismissRequest = onImportHandled,
            title = { Text("Restaurar este backup?") },
            text = {
                Text(
                    if (sorted.isEmpty()) "Os medicamentos e o histórico do arquivo serão carregados no app."
                    else "Os medicamentos e o histórico atuais serão substituídos pelos do arquivo."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onImportHandled()
                    restoreFromUri(uri)
                }) { Text("Restaurar") }
            },
            dismissButton = { TextButton(onClick = onImportHandled) { Text("Cancelar") } },
        )
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("Restaurar backup?") },
            text = { Text("Os medicamentos e o histórico atuais serão substituídos pelos do arquivo escolhido.\n\nBackup no Google Drive: na tela que abrir, toque em ☰ (canto de cima) e escolha \"Drive\". Depois abra a pasta onde salvou e toque no arquivo saudeplus-backup….json.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    restoreLauncher.launch(arrayOf("*/*"))
                }) { Text("Escolher arquivo") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("Cancelar") } },
        )
    }

    toDelete?.let { med ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Excluir ${med.name}?") },
            text = { Text("O medicamento, seus lembretes e o histórico do calendário serão removidos.") },
            confirmButton = {
                TextButton(onClick = {
                    Reminders.cancel(context, med.id)
                    MedStore.remove(med.id)
                    toDelete = null
                    calendarMedId = null
                }) { Text("Excluir", color = LateRed) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
fun WarningBanner(
    text: String,
    button: String,
    onClick: () -> Unit,
    color: Color = Color(0xFFE65100),
    background: Color = Color(0xFFFFF3E0),
    padded: Boolean = true,
) {
    Card(
        modifier = Modifier.fillMaxWidth().then(
            if (padded) Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp) else Modifier
        ),
        colors = CardDefaults.cardColors(containerColor = background),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = color)
            Spacer(Modifier.width(10.dp))
            Text(text, Modifier.weight(1f), fontSize = 14.sp)
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = color),
            ) { Text(button) }
        }
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

@Composable
fun MedCard(
    med: Medication,
    takenAt: Long?,
    late: Boolean,
    onToggle: () -> Unit,
    onOpenCalendar: () -> Unit,
) {
    val isTaken = takenAt != null
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenCalendar),
        colors = CardDefaults.cardColors(
            containerColor = if (isTaken) Color(0xFFE8F5E9) else Color.White,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(
            Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    med.timeText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (late) LateRed else Teal,
                )
                Text(med.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                if (med.dose.isNotBlank()) Text(med.dose, color = Color.Gray)
                if (!med.isDaily) Text(med.daysText, color = Teal, fontSize = 13.sp)
                med.stockText?.let {
                    Text(
                        if (med.isLowStock) "⚠ $it" else it,
                        color = if (med.isLowStock) Color(0xFFE65100) else Color.Gray,
                        fontSize = 13.sp,
                        fontWeight = if (med.isLowStock) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
                when {
                    isTaken -> Text("Tomado às ${formatTime(takenAt!!)}", color = Green, fontSize = 13.sp)
                    late -> Text("Atrasado", color = LateRed, fontSize = 13.sp)
                }
            }
            if (isTaken) {
                OutlinedButton(onClick = onToggle) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Green)
                    Spacer(Modifier.width(6.dp))
                    Text("Tomado", color = Green)
                }
            } else {
                Button(
                    onClick = onToggle,
                    colors = ButtonDefaults.buttonColors(containerColor = Green),
                    modifier = Modifier.height(48.dp),
                ) {
                    Text("Tomei", fontSize = 16.sp)
                }
            }
            IconButton(onClick = onOpenCalendar) {
                Icon(Icons.Filled.DateRange, contentDescription = "Calendário", tint = Teal, modifier = Modifier.size(24.dp))
            }
        }
    }
}

/** Medicamento que não é tomado hoje (semanal): mostra quando é o próximo. */
@Composable
fun OtherDayCard(med: Medication, today: java.time.LocalDate, onOpenCalendar: () -> Unit) {
    val next = med.nextDueDate(today)
    val nextText = when (next) {
        today.plusDays(1) -> "amanhã"
        else -> next.dayOfWeek.short().lowercase() + " (" + next.format(DateTimeFormatter.ofPattern("dd/MM")) + ")"
    }
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenCalendar),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFECEFF1)),
    ) {
        Row(
            Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("${med.name} · ${med.timeText}", fontWeight = FontWeight.SemiBold)
                Text("${med.daysText} · próximo: $nextText", color = Color.Gray, fontSize = 13.sp)
            }
            IconButton(onClick = onOpenCalendar) {
                Icon(Icons.Filled.DateRange, contentDescription = "Calendário", tint = Color.Gray)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedDialog(
    initial: Medication?,
    onDismiss: () -> Unit,
    onSave: (Medication) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var dose by remember { mutableStateOf(initial?.dose ?: "") }
    val nowTime = remember { LocalTime.now() }
    var hour by remember { mutableStateOf(initial?.hour ?: nowTime.hour) }
    var minute by remember { mutableStateOf(initial?.minute ?: nowTime.minute) }
    var days by remember { mutableStateOf(initial?.days ?: ALL_DAYS) }
    val daily = days.containsAll(ALL_DAYS)
    // Estoque (opcional).
    var trackStock by remember { mutableStateOf(initial?.stock != null) }
    var stockText by remember { mutableStateOf(initial?.stock?.let { fmtQty(it) } ?: "") }
    var perDoseText by remember { mutableStateOf(fmtQty(initial?.perDose ?: 1.0)) }
    var lowDays by remember { mutableStateOf(initial?.lowDays ?: 7) }
    val stockValue = stockText.replace(',', '.').toDoubleOrNull()
    val perDoseValue = perDoseText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val stockValid = !trackStock || (stockValue != null && stockValue >= 0 && perDoseValue != null)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Novo medicamento" else "Editar medicamento") },
        text = {
            Column(
                Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(
                    value = dose,
                    onValueChange = { dose = it },
                    label = { Text("Dose (ex.: 1 comprimido)") },
                    singleLine = true,
                )
                OutlinedButton(
                    onClick = {
                        TimePickerDialog(context, { _, h, m -> hour = h; minute = m }, hour, minute, true).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Horário: %02d:%02d".format(hour, minute), fontSize = 16.sp)
                }

                Text("Frequência", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = daily,
                        onClick = { days = ALL_DAYS },
                        label = { Text("Todo dia") },
                    )
                    FilterChip(
                        selected = !daily,
                        onClick = {
                            // Semanal: começa com o dia de hoje marcado.
                            if (daily) days = setOf(java.time.LocalDate.now().dayOfWeek.value)
                        },
                        label = { Text("Dias da semana") },
                    )
                }
                if (!daily) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        WEEK_ORDER.forEach { d ->
                            FilterChip(
                                selected = d in days,
                                onClick = { days = if (d in days) days - d else days + d },
                                label = { Text(dayShort(d)) },
                            )
                        }
                    }
                    if (days.isEmpty()) {
                        Text("Escolha pelo menos um dia.", color = LateRed, fontSize = 12.sp)
                    }
                }
                Text(
                    "Toma mais de uma vez ao dia? Adicione um item para cada horário.",
                    fontSize = 12.sp,
                    color = Color.Gray,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Controlar estoque", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    androidx.compose.material3.Switch(checked = trackStock, onCheckedChange = { trackStock = it })
                }
                if (trackStock) {
                    OutlinedTextField(
                        value = stockText,
                        onValueChange = { stockText = it },
                        label = { Text("Quantos comprimidos tem agora") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    )
                    OutlinedTextField(
                        value = perDoseText,
                        onValueChange = { perDoseText = it },
                        label = { Text("Comprimidos por dose") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    )
                    Text("Avisar quando der para:", fontSize = 14.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(3, 5, 7, 10, 15).forEach { d ->
                            FilterChip(selected = lowDays == d, onClick = { lowDays = d }, label = { Text("$d dias") })
                        }
                    }
                    Text(
                        "Ao marcar \"Tomei\" o estoque diminui sozinho. Você é avisado antes de acabar para comprar ou renovar a receita.",
                        fontSize = 12.sp,
                        color = Color.Gray,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val base = initial ?: Medication(0, name, dose, hour, minute)
                    onSave(
                        base.copy(
                            name = name,
                            dose = dose,
                            hour = hour,
                            minute = minute,
                            days = days,
                            stock = if (trackStock) stockValue else null,
                            perDose = if (trackStock) perDoseValue ?: 1.0 else base.perDose,
                            lowDays = lowDays,
                        )
                    )
                },
                enabled = name.isNotBlank() && days.isNotEmpty() && stockValid,
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

private fun formatTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalTime()
        .format(DateTimeFormatter.ofPattern("HH:mm"))

private sealed interface UpdateState {
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Updater.Release) : UpdateState
    data class Downloading(val progress: Float) : UpdateState
    data object Installing : UpdateState
    data class Failed(val message: String) : UpdateState
}

@Composable
fun UpdateDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Checking) }
    var checkKey by remember { mutableStateOf(0) }

    LaunchedEffect(checkKey) {
        state = UpdateState.Checking
        state = try {
            val latest = Updater.fetchLatest()
            if (latest != null && latest.versionCode > Updater.currentVersionCode(context)) {
                UpdateState.Available(latest)
            } else {
                UpdateState.UpToDate
            }
        } catch (e: Exception) {
            UpdateState.Failed("Não foi possível verificar. Confira a internet e tente de novo.")
        }
    }

    fun downloadAndInstall(release: Updater.Release) {
        if (!Updater.canInstall(context)) {
            Toast.makeText(
                context,
                "Permita \"Instalar apps\" para o Saúde+ e toque em Atualizar de novo",
                Toast.LENGTH_LONG,
            ).show()
            Updater.openInstallPermissionSettings(context)
            return
        }
        scope.launch {
            state = UpdateState.Downloading(0f)
            try {
                val apk = Updater.download(context, release.apkUrl) { p -> state = UpdateState.Downloading(p) }
                state = UpdateState.Installing
                Updater.install(context, apk)
            } catch (e: Exception) {
                state = UpdateState.Failed("Falha ao baixar a atualização. Tente de novo.")
            }
        }
    }

    val busy = state is UpdateState.Downloading
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Atualização") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Versão instalada: ${Updater.currentVersionName(context)}", color = Color.Gray, fontSize = 14.sp)
                when (val st = state) {
                    UpdateState.Checking -> {
                        Text("Verificando…")
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    UpdateState.UpToDate -> Text("Você já está com a versão mais recente. ✓", color = Green)
                    is UpdateState.Available -> {
                        Text("Nova versão ${st.release.versionName} disponível!", fontWeight = FontWeight.SemiBold)
                        val notes = st.release.notes.lines().firstOrNull { it.isNotBlank() }
                        if (notes != null) Text(notes, fontSize = 14.sp, color = Color.Gray)
                    }
                    is UpdateState.Downloading -> {
                        Text("Baixando…")
                        if (st.progress >= 0f) {
                            LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth(), color = Green)
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth(), color = Green)
                        }
                    }
                    UpdateState.Installing -> Text("Confirme a instalação na tela do Android.")
                    is UpdateState.Failed -> Text(st.message, color = LateRed)
                }
            }
        },
        confirmButton = {
            when (val st = state) {
                is UpdateState.Available -> TextButton(onClick = { downloadAndInstall(st.release) }) {
                    Text("Baixar e atualizar")
                }
                is UpdateState.Failed -> TextButton(onClick = { checkKey++ }) { Text("Tentar de novo") }
                else -> TextButton(onClick = onDismiss, enabled = !busy) { Text("OK") }
            }
        },
        dismissButton = {
            if (state is UpdateState.Available || state is UpdateState.Failed) {
                TextButton(onClick = onDismiss) { Text("Agora não") }
            }
        },
    )
}
