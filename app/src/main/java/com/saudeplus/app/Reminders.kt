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

    private fun setAlarm(context: Context, at: LocalDateTime, pi: PendingIntent) {
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val am = context.getSystemService(AlarmManager::class.java)
        try {
            if (canScheduleExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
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
        setAlarm(context, next, remindIntent(context, med.id))
    }

    /** Após disparar, agenda o próximo dia programado (nunca o mesmo dia de novo). */
    internal fun onAlarmFired(context: Context, med: Medication) {
        val time = LocalTime.of(med.hour, med.minute)
        setAlarm(context, LocalDateTime.of(med.nextDueDate(LocalDate.now().plusDays(1)), time), remindIntent(context, med.id))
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
        setAlarm(context, LocalDateTime.now().plusMinutes(FOLLOW_UP_MINUTES), followUpIntent(context, medId, count))
    }

    /** Marcou como tomado: some com o aviso e cancela as repetições. */
    fun onTaken(context: Context, medId: Int) {
        NotificationManagerCompat.from(context).cancel(medId)
        context.getSystemService(AlarmManager::class.java).cancel(followUpIntent(context, medId, 0))
    }

    fun cancel(context: Context, medId: Int) {
        context.getSystemService(AlarmManager::class.java).cancel(remindIntent(context, medId))
        onTaken(context, medId)
    }

    fun scheduleAll(context: Context) {
        MedStore.meds.value.forEach { schedule(context, it) }
    }

    fun showNotification(context: Context, med: Medication, test: Boolean = false, late: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        createChannel(context)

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
            .setContentIntent(openApp)
            .setAutoCancel(true)
        // No teste o botão "Tomei" não aparece, para não marcar o remédio sem querer.
        if (!test) builder.addAction(0, "✓ Tomei", takenAction)
        NotificationManagerCompat.from(context).notify(if (test) TEST_ID else med.id, builder.build())
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        MedStore.init(context)
        val medId = intent.getIntExtra(Reminders.EXTRA_MED_ID, -1)
        val med = MedStore.find(medId) ?: return
        when (intent.action) {
            Reminders.ACTION_REMIND -> {
                if (med.isDueOn(LocalDate.now()) && MedStore.takenAt(med.id) == null) {
                    Reminders.showNotification(context, med)
                    Reminders.scheduleFollowUp(context, med.id, 1)
                }
                Reminders.onAlarmFired(context, med) // próximo dia programado
            }
            Reminders.ACTION_FOLLOW_UP -> {
                // Avisa de novo enquanto não marcar como tomado (até MAX_FOLLOW_UPS vezes).
                val count = intent.getIntExtra(Reminders.EXTRA_COUNT, 1)
                if (MedStore.takenAt(med.id) == null) {
                    Reminders.showNotification(context, med, late = true)
                    if (count < Reminders.MAX_FOLLOW_UPS) Reminders.scheduleFollowUp(context, med.id, count + 1)
                }
            }
            Reminders.ACTION_TAKEN -> {
                MedStore.setTaken(med.id, true)
                Reminders.onTaken(context, med.id)
            }
        }
    }
}

/** Reagenda tudo após reiniciar, atualizar o app, mudar a hora ou liberar alarmes exatos. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        MedStore.init(context)
        Reminders.scheduleAll(context)
    }
}
