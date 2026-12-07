package com.saudeplus.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Registro do teste de aviso com o app fechado: quando foi pedido e quando o alarme chegou. */
object ReminderTestLog {
    private fun prefs(c: Context) = c.getSharedPreferences("reminder_test", Context.MODE_PRIVATE)

    fun scheduled(c: Context, atMillis: Long) =
        prefs(c).edit().putLong("scheduled", atMillis).remove("fired").remove("shown").apply()

    fun fired(c: Context, shown: Boolean) =
        prefs(c).edit().putLong("fired", System.currentTimeMillis()).putBoolean("shown", shown).commit()

    /** Xiaomi: o app não consegue ler o "Início automático"; o usuário confirma que ativou. */
    fun autostartConfirmed(c: Context) = prefs(c).getBoolean("autostart_ok", false)
    fun setAutostartConfirmed(c: Context, ok: Boolean) = prefs(c).edit().putBoolean("autostart_ok", ok).apply()

    fun scheduledAt(c: Context) = prefs(c).getLong("scheduled", 0L)
    fun firedAt(c: Context) = prefs(c).getLong("fired", 0L)
    fun wasShown(c: Context) = prefs(c).getBoolean("shown", false)
}

val isXiaomi: Boolean
    get() = Build.MANUFACTURER.lowercase().let { it.contains("xiaomi") || it.contains("redmi") || it.contains("poco") }

/** Abre a tela "Início automático" da Xiaomi/Redmi/POCO; se não existir, abre os detalhes do app. */
fun openAutostart(context: Context) {
    val candidates = listOf(
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ComponentName("com.miui.securitycenter", "com.miui.appmanager.ApplicationsDetailsActivity"),
    )
    for (cn in candidates) {
        val i = Intent().setComponent(cn)
            .putExtra("package_name", context.packageName)
            .putExtra("package_label", "Saúde+")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(i) }.isSuccess) return
    }
    openAppDetails(context)
}

fun openAppDetails(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

private fun fmt(millis: Long): String =
    DateTimeFormatter.ofPattern("HH:mm:ss").format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderCheckScreen(onBack: () -> Unit, onEnableNotifications: () -> Unit, onOpenLog: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    // Lido de novo sempre que a tela volta (tick muda).
    val notifOk = remember(tick) { Reminders.notificationsEnabled(context) }
    val exactOk = remember(tick) { Reminders.canScheduleExact(context) }
    val batteryOk = remember(tick) { Reminders.ignoringBatteryOptimizations(context) }
    val channelOk = remember(tick) { Reminders.channelEnabled(context) }
    val restricted = remember(tick) { Reminders.backgroundRestricted(context) }
    var autostartOk by remember(tick) { mutableStateOf(ReminderTestLog.autostartConfirmed(context)) }
    LaunchedEffect(tick) {
        DiagLog.log(
            context, "PERMISSOES",
            "notif=$notifOk canal=$channelOk exato=$exactOk bateriaLivre=$batteryOk restrito=$restricted " +
                "xiaomi=$isXiaomi inicioAutoConfirmado=${ReminderTestLog.autostartConfirmed(context)}",
        )
    }
    val scheduled = remember(tick) { ReminderTestLog.scheduledAt(context) }
    val fired = remember(tick) { ReminderTestLog.firedAt(context) }
    val shown = remember(tick) { ReminderTestLog.wasShown(context) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Verificar lembretes", fontWeight = FontWeight.Bold) },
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
            Text("Deixe todos os itens verdes para o aviso chegar com o app fechado.", fontSize = 15.sp)
            OutlinedButton(onClick = onOpenLog, modifier = Modifier.fillMaxWidth()) {
                Text("Ver log de diagnóstico (enviar ao suporte)")
            }

            CheckRow("Notificações liberadas", notifOk, "Ativar") { onEnableNotifications() }
            if (Build.VERSION.SDK_INT >= 31) {
                CheckRow("Alarmes e lembretes", exactOk, "Permitir") {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                    )
                }
            }
            CheckRow("Canal \"Lembretes de medicamentos\" ativo", channelOk, "Ativar") {
                context.startActivity(
                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, Reminders.CHANNEL_ID)
                )
            }
            CheckRow("App não está \"Restrito\" em segundo plano", !restricted, "Corrigir") { openAppDetails(context) }
            CheckRow("Sem restrição de bateria", batteryOk, "Liberar") {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                    )
                }.onFailure { openAppDetails(context) }
            }

            if (isXiaomi) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Celular Xiaomi / Redmi / POCO", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Esses celulares fecham o app e cancelam os alarmes. Ative \"Início automático\" " +
                                "para o Saúde+ (o app não consegue ver se está ativo, confira na tela).",
                            fontSize = 14.sp,
                        )
                        Button(onClick = { openAutostart(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Abrir Início automático")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = autostartOk,
                                onCheckedChange = {
                                    autostartOk = it
                                    ReminderTestLog.setAutostartConfirmed(context, it)
                                    DiagLog.log(context, "PERMISSOES", "Usuário confirmou Início automático=$it")
                                },
                            )
                            Text("Já ativei o Início automático", fontSize = 14.sp)
                        }
                        Text(
                            "Na tela do app, em Economia de bateria escolha \"Sem restrições\" e, em Notificações, " +
                                "ative \"Notificações flutuantes\" e \"Tela de bloqueio\".",
                            fontSize = 14.sp,
                        )
                        OutlinedButton(onClick = { openAppDetails(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Abrir configurações do Saúde+")
                        }
                    }
                }
            }

            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Teste", fontWeight = FontWeight.SemiBold)
                    OutlinedButton(
                        onClick = {
                            if (!notifOk) onEnableNotifications()
                            else {
                                val now = java.time.LocalTime.now()
                                Reminders.showNotification(
                                    context, Medication(0, "Seu medicamento", "", now.hour, now.minute), test = true,
                                )
                                Toast.makeText(context, "Puxe a barra de notificações e veja se chegou.", Toast.LENGTH_LONG).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("1. Notificação agora") }
                    Button(
                        onClick = {
                            if (!notifOk) onEnableNotifications()
                            else {
                                Reminders.scheduleTest(context, MedStore.meds.value.firstOrNull()?.name ?: "Seu medicamento")
                                tick++
                                Toast.makeText(
                                    context,
                                    "Saia do app pelo botão Início (não feche na lista de recentes) e bloqueie a tela.",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Teal),
                    ) { Text("2. Aviso com o app fechado (1 min)") }

                    if (scheduled > 0) {
                        val status = when {
                            fired == 0L && System.currentTimeMillis() < scheduled + 15_000 ->
                                "Aguardando… o aviso está marcado para ${fmt(scheduled)}."
                            fired == 0L ->
                                "O alarme NÃO chegou (marcado para ${fmt(scheduled)}). O sistema fechou o app: " +
                                    "ative o Início automático e Sem restrições de bateria."
                            !shown ->
                                "O alarme chegou às ${fmt(fired)}, mas a notificação foi bloqueada. Libere as notificações."
                            else ->
                                "Funcionou: o aviso chegou às ${fmt(fired)}" +
                                    (if (fired - scheduled > 120_000) ", com atraso. Libere a bateria para chegar na hora." else ".")
                        }
                        Text(status, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(label: String, ok: Boolean, button: String, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (ok) "✅" else "❌", fontSize = 18.sp)
        Text(label, Modifier.padding(start = 8.dp).weight(1f), fontSize = 15.sp)
        if (!ok) Button(onClick = onFix) { Text(button) }
    }
}
