package com.saudeplus.app

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Log de diagnóstico gravado em arquivo (sobrevive ao app ser fechado).
 * Registra alarmes agendados/disparados, notificações, permissões, backup e erros.
 */
object DiagLog {
    private const val FILE = "diag.log"
    private const val MAX_BYTES = 600_000L
    private val stampFmt = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss.SSS")
    private val shortFmt = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")
    @Volatile private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        file = File(context.applicationContext.filesDir, FILE)
        // Erros que fecham o app também vão para o log.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { write("CRASH", "${t.name}: ${e.stackTraceToString().take(3000)}") }
            previous?.uncaughtException(t, e)
        }
    }

    fun log(context: Context, tag: String, msg: String) {
        init(context)
        write(tag, msg)
    }

    fun error(context: Context, tag: String, msg: String, e: Throwable?) {
        log(context, tag, "ERRO $msg: ${e?.javaClass?.simpleName}: ${e?.message}" +
            (e?.stackTrace?.take(4)?.joinToString("") { "\n    at $it" } ?: ""))
    }

    @Synchronized
    private fun write(tag: String, msg: String) {
        val f = file ?: return
        runCatching {
            f.appendText("${LocalDateTime.now().format(stampFmt)} [$tag] $msg\n")
            if (f.length() > MAX_BYTES) {
                // Mantém a metade mais recente.
                val text = f.readText()
                val cut = text.indexOf('\n', text.length / 2).coerceAtLeast(0)
                f.writeText("--- log antigo apagado ---\n" + text.substring(cut + 1))
            }
        }
    }

    @Synchronized
    fun read(context: Context): String {
        init(context)
        return runCatching { file!!.readText() }.getOrDefault("")
    }

    @Synchronized
    fun clear(context: Context) {
        init(context)
        runCatching { file!!.writeText("") }
        write("LOG", "Log limpo")
    }

    fun fmt(millis: Long): String =
        if (millis <= 0) "-" else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(shortFmt)

    // ---------- Alarmes: guarda quando cada um foi marcado e quando disparou ----------

    private fun alarmPrefs(c: Context) = c.getSharedPreferences("diag_alarms", Context.MODE_PRIVATE)

    fun alarmScheduled(c: Context, label: String, atMillis: Long, type: String) {
        alarmPrefs(c).edit().putLong("sched:$label", atMillis).apply()
        log(c, "AGENDA", "$label para ${fmt(atMillis)} via $type")
    }

    /** Chamado no receiver: registra o disparo e o atraso em relação ao horário marcado. */
    fun alarmFired(c: Context, label: String) {
        val p = alarmPrefs(c)
        val sched = p.getLong("sched:$label", 0L)
        val now = System.currentTimeMillis()
        p.edit().putLong("fired:$label", now).commit()
        val delay = if (sched > 0) " (marcado ${fmt(sched)}, atraso ${(now - sched) / 1000}s)" else " (sem registro de agendamento)"
        log(c, "DISPARO", "$label$delay | ${powerSummary(c)}")
    }

    fun firedAt(c: Context, label: String) = alarmPrefs(c).getLong("fired:$label", 0L)

    /** Na abertura do app: procura lembretes de hoje cujo horário passou sem o alarme disparar. */
    fun checkMissed(c: Context) {
        val today = LocalDate.now()
        val now = LocalTime.now()
        MedStore.meds.value.filter { it.isDueOn(today) }.forEach { med ->
            val at = LocalTime.of(med.hour, med.minute)
            if (now.isBefore(at.plusMinutes(2))) return@forEach
            val fired = firedAt(c, "lembrete:${med.id}")
            val firedToday = fired > 0 &&
                Instant.ofEpochMilli(fired).atZone(ZoneId.systemDefault()).toLocalDate() == today
            if (!firedToday) {
                log(c, "PERDIDO", "${med.name} ${med.timeText}: o alarme de hoje NÃO disparou " +
                    "(tomado=${MedStore.takenAt(med.id) != null}, último disparo ${fmt(fired)})")
            }
        }
    }

    // ---------- Estado do aparelho ----------

    private fun sysProp(name: String): String = runCatching {
        val c = Class.forName("android.os.SystemProperties")
        c.getMethod("get", String::class.java).invoke(null, name) as String
    }.getOrDefault("")

    fun powerSummary(c: Context): String {
        val pm = c.getSystemService(PowerManager::class.java)
        return "tela=${if (pm.isInteractive) "ligada" else "desligada"} doze=${pm.isDeviceIdleMode} " +
            "economia=${pm.isPowerSaveMode}"
    }

    fun deviceInfo(c: Context): String {
        val pm = c.getSystemService(PowerManager::class.java)
        val am = c.getSystemService(AlarmManager::class.java)
        val nm = c.getSystemService(NotificationManager::class.java)
        val ch = nm.getNotificationChannel(Reminders.CHANNEL_ID)
        val act = c.getSystemService(ActivityManager::class.java)
        val bucket = if (Build.VERSION.SDK_INT >= 28) {
            when (c.getSystemService(UsageStatsManager::class.java).appStandbyBucket) {
                UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "ativo"
                UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "uso frequente"
                UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "frequente"
                UsageStatsManager.STANDBY_BUCKET_RARE -> "raro"
                45 -> "RESTRITO"
                else -> "outro"
            }
        } else "-"
        val miui = sysProp("ro.miui.ui.version.name")
        val hyper = sysProp("ro.mi.os.version.name")
        val next = am.nextAlarmClock
        return buildString {
            appendLine("Aparelho: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})" +
                (if (miui.isNotBlank()) " MIUI $miui" else "") + (if (hyper.isNotBlank()) " HyperOS $hyper" else ""))
            appendLine("App versão ${Updater.currentVersionCode(c)}")
            appendLine("Fuso: ${ZoneId.systemDefault()}  Agora: ${LocalDateTime.now().format(shortFmt)}")
            appendLine("Notificações: ${Reminders.notificationsEnabled(c)}  canal: " +
                (ch?.let { "importância ${it.importance}" } ?: "não criado"))
            appendLine("Alarmes exatos: ${Reminders.canScheduleExact(c)}")
            appendLine("Sem otimização de bateria: ${pm.isIgnoringBatteryOptimizations(c.packageName)}")
            if (Build.VERSION.SDK_INT >= 28) appendLine("Segundo plano restrito: ${act.isBackgroundRestricted}")
            appendLine("Grupo de espera (standby): $bucket")
            appendLine(powerSummary(c))
            appendLine("Próximo despertador do sistema: " +
                (next?.let { "${fmt(it.triggerTime)} (${it.showIntent?.creatorPackage})" } ?: "nenhum"))
            appendLine("Medicamentos: ${MedStore.meds.value.size}")
            MedStore.meds.value.forEach { m ->
                appendLine("  #${m.id} ${m.name} ${m.timeText} dias=${m.daysText} início=${m.startDate} " +
                    "hoje=${m.isDueOn(LocalDate.now())} tomado=${MedStore.takenAt(m.id) != null} " +
                    "último disparo=${fmt(firedAt(c, "lembrete:${m.id}"))}")
            }
        }
    }
}
