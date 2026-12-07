package com.saudeplus.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Agenda e exibe os lembretes de cada medicamento (diários ou em dias da semana). */
object Reminders {
    const val CHANNEL_ID = "lembretes"
    const val ACTION_REMIND = "com.saudeplus.app.REMIND"
    const val ACTION_TAKEN = "com.saudeplus.app.TAKEN"
    const val ACTION_FOLLOW_UP = "com.saudeplus.app.FOLLOW_UP"
    const val EXTRA_COUNT = "count"
    const val ACTION_CAREGIVER = "com.saudeplus.app.CAREGIVER"
    const val ACTION_APPOINTMENT = "com.saudeplus.app.APPOINTMENT"
    const val EXTRA_APPT_ID = "appt_id"
    const val EXTRA_STAGE = "stage"
    const val EXTRA_MED_ID = "med_id"
    private const val TEST_ID = 999_999

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Lembretes de medicamentos",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = "Avisa na hora de tomar cada medicamento" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun remindIntent(context: Context, medId: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ACTION_REMIND)
            .putExtra(EXTRA_MED_ID, medId)
        return PendingIntent.getBroadcast(
            context, medId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** true se o app pode agendar alarmes no horário exato. */
    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** true se as notificações do app estão liberadas (permissão + configurações do sistema). */
    fun notificationsEnabled(context: Context): Boolean {
        val permissionOk = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return permissionOk && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Intervalo entre os avisos repetidos quando o medicamento ainda não foi tomado. */
    const val FOLLOW_UP_MINUTES = 30L
    /** Quantos avisos extras ("ainda não tomou") são enviados depois do horário. */
    const val MAX_FOLLOW_UPS = 2

    /**
     * Agenda um alarme. Com [alarmClock], usa o mesmo tipo de alarme de um despertador:
     * é o único que os celulares com economia de bateria agressiva (Xiaomi, Motorola,
     * Samsung...) não atrasam nem cortam com o app fechado.
     */
    private fun setAlarm(
        context: Context,
        at: LocalDateTime,
        pi: PendingIntent,
        alarmClock: Boolean = false,
        label: String = "alarme",
    ) {
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val am = context.getSystemService(AlarmManager::class.java)
        val exact = canScheduleExact(context)
        val type = when {
            alarmClock && exact -> "despertador(setAlarmClock)"
            exact -> "exato(setExactAndAllowWhileIdle)"
            else -> "INEXATO(setAndAllowWhileIdle, sem permissão de alarme exato)"
        }
        try {
            when {
                alarmClock && canScheduleExact(context) -> {
                    val show = PendingIntent.getActivity(
                        context, 4_000_000,
                        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(millis, show), pi)
                }
                canScheduleExact(context) -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
                else -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            }
            DiagLog.alarmScheduled(context, label, millis, type)
        } catch (e: SecurityException) {
            DiagLog.error(context, "AGENDA", "$label: sistema recusou $type, usando inexato", e)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            DiagLog.alarmScheduled(context, label, millis, "INEXATO(fallback)")
        } catch (e: Exception) {
            DiagLog.error(context, "AGENDA", "$label: falha ao agendar", e)
        }
    }

    /** false se o usuário silenciou/bloqueou o canal "Lembretes de medicamentos". */
    fun channelEnabled(context: Context): Boolean {
        val ch = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_ID)
        return ch == null || ch.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** true se o usuário colocou o app em "Restrito" (bateria) — o sistema bloqueia alarmes e avisos. */
    fun backgroundRestricted(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 28 &&
            context.getSystemService(android.app.ActivityManager::class.java).isBackgroundRestricted

    /** Tudo o que o lembrete precisa para funcionar com o app fechado. */
    fun allPermissionsOk(context: Context): Boolean =
        notificationsEnabled(context) && channelEnabled(context) && canScheduleExact(context) &&
            ignoringBatteryOptimizations(context) && !backgroundRestricted(context)

    /** true se o sistema não restringe o app em segundo plano (economia de bateria). */
    fun ignoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(android.os.PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)

    const val ACTION_TEST = "com.saudeplus.app.TEST"
    const val EXTRA_NAME = "name"

    /** Teste real do caminho do lembrete: dispara pelo alarme daqui a [seconds], com o app fechado. */
    fun scheduleTest(context: Context, name: String, seconds: Long = 60) {
        val pi = PendingIntent.getBroadcast(
            context, TEST_ID,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_TEST).putExtra(EXTRA_NAME, name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val at = LocalDateTime.now().plusSeconds(seconds)
        ReminderTestLog.scheduled(context, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        DiagLog.log(context, "TESTE", "Teste de aviso com app fechado pedido")
        setAlarm(context, at, pi, alarmClock = true, label = "teste")
    }

    /**
     * Agenda o próximo lembrete no horário exato, no próximo dia programado
     * (hoje, se for dia e o horário ainda não passou ou é o minuto atual).
     */
    fun schedule(context: Context, med: Medication, now: LocalDateTime = LocalDateTime.now()) {
        val time = LocalTime.of(med.hour, med.minute)
        val todayAt = LocalDateTime.of(now.toLocalDate(), time)
        val dueToday = med.isDueOn(now.toLocalDate())
        val next = when {
            dueToday && todayAt.isAfter(now) -> todayAt
            // Horário no minuto atual: avisa já (ex.: cadastrou para "agora").
            dueToday && !todayAt.plusMinutes(1).isBefore(now) -> now.plusSeconds(2)
            else -> LocalDateTime.of(med.nextDueDate(now.toLocalDate().plusDays(1)), time)
        }
        DiagLog.log(
            context, "LEMBRETE",
            "${med.name} (#${med.id}) ${med.timeText} dias=${med.daysText}: hoje=$dueToday, próximo=$next",
        )
        setAlarm(context, next, remindIntent(context, med.id), alarmClock = true, label = "lembrete:${med.id}")
    }

    /** Após disparar, agenda o próximo dia programado (nunca o mesmo dia de novo). */
    internal fun onAlarmFired(context: Context, med: Medication) {
        val time = LocalTime.of(med.hour, med.minute)
        setAlarm(
            context, LocalDateTime.of(med.nextDueDate(LocalDate.now().plusDays(1)), time),
            remindIntent(context, med.id), alarmClock = true, label = "lembrete:${med.id}",
        )
    }

    private fun followUpIntent(context: Context, medId: Int, count: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, 200_000 + medId,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_FOLLOW_UP)
                .putExtra(EXTRA_MED_ID, medId)
                .putExtra(EXTRA_COUNT, count),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Agenda um novo aviso daqui a [FOLLOW_UP_MINUTES] caso ainda não tenha tomado. */
    internal fun scheduleFollowUp(context: Context, medId: Int, count: Int) {
        setAlarm(context, LocalDateTime.now().plusMinutes(FOLLOW_UP_MINUTES), followUpIntent(context, medId, count), alarmClock = true, label = "repeticao:$medId")
    }

    /** Marcou como tomado: some com o aviso e cancela as repetições e o aviso ao familiar. */
    fun onTaken(context: Context, medId: Int) {
        NotificationManagerCompat.from(context).cancel(medId)
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(followUpIntent(context, medId, 0))
        am.cancel(caregiverIntent(context, medId))
    }

    // ---------- Familiar / cuidador ----------

    private fun caregiverIntent(context: Context, medId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, 300_000 + medId,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_CAREGIVER)
                .putExtra(EXTRA_MED_ID, medId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Agenda o SMS ao familiar caso a dose continue sem ser marcada. */
    internal fun scheduleCaregiverAlert(context: Context, med: Medication) {
        val c = CareStore.caregiver.value
        if (!c.enabled || c.phone.isBlank()) return
        setAlarm(context, LocalDateTime.now().plusMinutes(c.delayMinutes.toLong()), caregiverIntent(context, med.id), label = "familiar:${med.id}")
    }

    fun canSendSms(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    /** Envia um SMS ao familiar. Retorna false se faltar permissão, número ou se falhar. */
    fun sendCaregiverSms(context: Context, text: String): Boolean {
        val c = CareStore.caregiver.value
        if (c.phone.isBlank() || !canSendSms(context)) return false
        return try {
            val sms = if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(android.telephony.SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                android.telephony.SmsManager.getDefault()
            }
            sms.sendMultipartTextMessage(c.phone, null, sms.divideMessage(text), null, null)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun caregiverMessage(med: Medication): String {
        val who = CareStore.caregiver.value.patientName.ifBlank { "O paciente" }
        val dose = if (med.dose.isNotBlank()) " (${med.dose})" else ""
        return "Saúde+: $who ainda não marcou a dose de ${med.name}$dose das ${med.timeText} de hoje. " +
            "Talvez valha a pena ligar para confirmar."
    }

    // ---------- Estoque ----------

    fun showLowStock(context: Context, med: Medication) {
        if (!notificationsEnabled(context)) return
        createChannel(context)
        val st = med.stock ?: return
        val title = if (st <= 0.0) "${med.name}: acabou o estoque" else "${med.name}: estoque baixo"
        val left = med.daysLeft
        val text = if (st <= 0.0) {
            "Compre mais ou renove a receita para não ficar sem."
        } else {
            "Restam ${fmtQty(st)} (~$left ${if (left == 1) "dia" else "dias"}). Compre ou renove a receita a tempo."
        }
        val openApp = PendingIntent.getActivity(
            context, 500_000 + med.id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pill)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(500_000 + med.id, n)
        } catch (e: SecurityException) { }
    }

    // ---------- Consultas e exames ----------

    private fun appointmentIntent(context: Context, apptId: Int, stage: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, 1_000_000 + apptId * 2 + stage,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_APPOINTMENT)
                .putExtra(EXTRA_APPT_ID, apptId)
                .putExtra(EXTRA_STAGE, stage),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Avisa 1 dia antes e 2 horas antes da consulta/exame. */
    fun scheduleAppointment(context: Context, appt: Appointment) {
        val now = LocalDateTime.now()
        listOf(0 to appt.dateTime.minusDays(1), 1 to appt.dateTime.minusHours(2)).forEach { (stage, at) ->
            if (at.isAfter(now)) setAlarm(context, at, appointmentIntent(context, appt.id, stage), label = "consulta:${appt.id}:$stage")
        }
    }

    fun cancelAppointment(context: Context, apptId: Int) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(appointmentIntent(context, apptId, 0))
        am.cancel(appointmentIntent(context, apptId, 1))
        NotificationManagerCompat.from(context).cancel(2_000_000 + apptId)
    }

    internal fun showAppointment(context: Context, appt: Appointment, stage: Int) {
        if (!notificationsEnabled(context)) return
        createChannel(context)
        val whenText = if (stage == 0) "Amanhã" else "Hoje"
        val time = appt.dateTime.toLocalTime().toString().take(5)
        val text = buildString {
            append("$whenText às $time")
            if (appt.place.isNotBlank()) append(" · ${appt.place}")
            if (appt.notes.isNotBlank()) append("\n${appt.notes}")
        }
        val openApp = PendingIntent.getActivity(
            context, 2_000_000 + appt.id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pill)
            .setContentTitle("${appt.kind}: ${appt.title}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(2_000_000 + appt.id, n)
        } catch (e: SecurityException) { }
    }

    fun cancel(context: Context, medId: Int) {
        context.getSystemService(AlarmManager::class.java).cancel(remindIntent(context, medId))
        onTaken(context, medId)
    }

    fun scheduleAll(context: Context) {
        MedStore.meds.value.forEach { schedule(context, it) }
        CareStore.appointments.value.forEach { scheduleAppointment(context, it) }
    }

    fun showNotification(context: Context, med: Medication, test: Boolean = false, late: Boolean = false) {
        val what = "${if (test) "teste" else if (late) "atraso" else "lembrete"} ${med.name}"
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            DiagLog.log(context, "NOTIF", "BLOQUEADA $what: sem permissão de notificação")
            return
        }
        createChannel(context)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            DiagLog.log(context, "NOTIF", "BLOQUEADA $what: notificações do app desativadas nas configurações")
        }
        if (!channelEnabled(context)) DiagLog.log(context, "NOTIF", "BLOQUEADA $what: canal 'Lembretes' desativado")

        val openApp = PendingIntent.getActivity(
            context, med.id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val takenAction = PendingIntent.getBroadcast(
            context, 100_000 + med.id,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_TAKEN)
                .putExtra(EXTRA_MED_ID, med.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = buildString {
            append(if (late) "Ainda não tomou! Era para tomar" else "Hora de tomar")
            if (med.dose.isNotBlank()) append(" ${med.dose}")
            append(" (${med.timeText})")
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pill)
            .setContentTitle(
                when {
                    test -> "Teste: ${med.name}"
                    late -> "⚠ ${med.name} atrasado"
                    else -> med.name
                }
            )
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC) // aparece na tela de bloqueio
            .setContentIntent(openApp)
            .setAutoCancel(true)
        // No teste o botão "Tomei" não aparece, para não marcar o remédio sem querer.
        if (!test) builder.addAction(0, "✓ Tomei", takenAction)
        try {
            NotificationManagerCompat.from(context).notify(if (test) TEST_ID else med.id, builder.build())
            val ch = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_ID)
            DiagLog.log(context, "NOTIF", "Enviada $what (canal importância ${ch?.importance})")
        } catch (e: Exception) {
            DiagLog.error(context, "NOTIF", "falha ao mostrar $what", e)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        DiagLog.log(
            context, "RECEIVER",
            "action=${intent.action?.substringAfterLast('.')} med=${intent.getIntExtra(Reminders.EXTRA_MED_ID, -1)}",
        )
        try {
            handle(context, intent)
        } catch (e: Exception) {
            DiagLog.error(context, "RECEIVER", "falha ao tratar ${intent.action}", e)
        }
    }

    private fun handle(context: Context, intent: Intent) {
        MedStore.init(context)
        if (intent.action == Reminders.ACTION_TEST) {
            DiagLog.alarmFired(context, "teste")
            val name = intent.getStringExtra(Reminders.EXTRA_NAME) ?: "Seu medicamento"
            val now = java.time.LocalTime.now()
            Reminders.showNotification(context, Medication(0, name, "", now.hour, now.minute), test = true)
            ReminderTestLog.fired(context, shown = Reminders.notificationsEnabled(context) && Reminders.channelEnabled(context))
            return
        }
        if (intent.action == Reminders.ACTION_APPOINTMENT) {
            val id = intent.getIntExtra(Reminders.EXTRA_APPT_ID, -1)
            DiagLog.alarmFired(context, "consulta:$id:${intent.getIntExtra(Reminders.EXTRA_STAGE, 0)}")
            val appt = CareStore.appointments.value.firstOrNull { it.id == id } ?: return
            Reminders.showAppointment(context, appt, intent.getIntExtra(Reminders.EXTRA_STAGE, 0))
            return
        }
        val medId = intent.getIntExtra(Reminders.EXTRA_MED_ID, -1)
        val med = MedStore.find(medId)
        if (med == null) {
            DiagLog.log(context, "RECEIVER", "medicamento #$medId não existe mais (ignorado)")
            return
        }
        when (intent.action) {
            Reminders.ACTION_REMIND -> {
                DiagLog.alarmFired(context, "lembrete:${med.id}")
                val due = med.isDueOn(LocalDate.now())
                val taken = MedStore.takenAt(med.id) != null
                if (!due || taken) DiagLog.log(context, "LEMBRETE", "${med.name}: sem aviso (dia programado=$due, já tomado=$taken)")
                if (due && !taken) {
                    Reminders.showNotification(context, med)
                    Reminders.scheduleFollowUp(context, med.id, 1)
                    Reminders.scheduleCaregiverAlert(context, med)
                }
                Reminders.onAlarmFired(context, med) // próximo dia programado
            }
            Reminders.ACTION_FOLLOW_UP -> {
                // Avisa de novo enquanto não marcar como tomado (até MAX_FOLLOW_UPS vezes).
                val count = intent.getIntExtra(Reminders.EXTRA_COUNT, 1)
                DiagLog.alarmFired(context, "repeticao:${med.id}")
                if (MedStore.takenAt(med.id) == null) {
                    Reminders.showNotification(context, med, late = true)
                    if (count < Reminders.MAX_FOLLOW_UPS) Reminders.scheduleFollowUp(context, med.id, count + 1)
                }
            }
            Reminders.ACTION_CAREGIVER -> {
                // Dose ainda não marcada depois do prazo: avisa o familiar por SMS.
                DiagLog.alarmFired(context, "familiar:${med.id}")
                if (MedStore.takenAt(med.id) == null) {
                    val ok = Reminders.sendCaregiverSms(context, Reminders.caregiverMessage(med))
                    DiagLog.log(context, "FAMILIAR", "SMS para familiar sobre ${med.name}: ${if (ok) "enviado" else "FALHOU"}")
                }
            }
            Reminders.ACTION_TAKEN -> {
                DiagLog.log(context, "TOMADO", "${med.name} marcado pela notificação")
                MedStore.setTaken(med.id, true)
                Reminders.onTaken(context, med.id)
            }
        }
    }
}

/** Reagenda tudo após reiniciar, atualizar o app, mudar a hora ou liberar alarmes exatos. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        DiagLog.log(context, "SISTEMA", "Evento ${intent.action?.substringAfterLast('.')}: reagendando tudo")
        MedStore.init(context)
        Reminders.scheduleAll(context)
        AutoBackup.schedule(context)
    }
}
