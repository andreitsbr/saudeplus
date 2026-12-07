package com.saudeplus.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Frequência do backup automático. */
enum class BackupFrequency(val key: String, val label: String, val days: Long) {
    OFF("off", "Desativado", 0),
    DAILY("daily", "Diário", 1),
    WEEKLY("weekly", "Semanal", 7);

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: OFF
    }
}

data class AutoBackupState(
    val frequency: BackupFrequency = BackupFrequency.OFF,
    /** Arquivo escolhido pelo usuário (ex.: no Google Drive). */
    val uri: Uri? = null,
    val fileName: String = "",
    val lastSuccess: LocalDateTime? = null,
    val lastError: String? = null,
    /** true = backup na pasta "saudeplusbkp" do Google Drive (API do Drive). */
    val drive: Boolean = false,
    val lastFileName: String = "",
) {
    val configured: Boolean get() = drive || uri != null
}

/**
 * Backup automático: grava o backup sempre no mesmo arquivo escolhido uma vez
 * (ex.: no Google Drive), na frequência configurada.
 */
object AutoBackup {
    private const val PREFS = "saudeplus_autobackup"
    private const val NOTIF_ID = 3_000_000
    private const val REQUEST_CODE = 3_000_001

    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow(AutoBackupState())
    val state: StateFlow<AutoBackupState> = _state.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _state.value = AutoBackupState(
            frequency = BackupFrequency.of(prefs.getString("frequency", null)),
            uri = prefs.getString("uri", null)?.let(Uri::parse),
            fileName = prefs.getString("fileName", "") ?: "",
            lastSuccess = prefs.getString("lastSuccess", null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() },
            lastError = prefs.getString("lastError", null),
            drive = prefs.getBoolean("drive", false),
            lastFileName = prefs.getString("lastFileName", "") ?: "",
        )
    }

    private fun save(s: AutoBackupState) {
        prefs.edit()
            .putString("frequency", s.frequency.key)
            .putString("uri", s.uri?.toString())
            .putString("fileName", s.fileName)
            .putString("lastSuccess", s.lastSuccess?.toString())
            .putString("lastError", s.lastError)
            .putBoolean("drive", s.drive)
            .putString("lastFileName", s.lastFileName)
            .apply()
        _state.value = s
    }

    /** Guarda o arquivo escolhido e a permissão permanente de escrita nele. */
    fun setTarget(context: Context, uri: Uri) {
        init(context)
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: "saudeplus-backup.json"
        val freq = if (_state.value.frequency == BackupFrequency.OFF) BackupFrequency.DAILY else _state.value.frequency
        save(_state.value.copy(uri = uri, fileName = name, frequency = freq, lastError = null))
        schedule(context)
    }

    /** Ativa o backup na pasta do Google Drive (depois de autorizado). */
    fun enableDrive(context: Context) {
        init(context)
        val freq = if (_state.value.frequency == BackupFrequency.OFF) BackupFrequency.DAILY else _state.value.frequency
        save(_state.value.copy(drive = true, frequency = freq, lastError = null))
        schedule(context)
    }

    fun disableDrive(context: Context) {
        init(context)
        save(_state.value.copy(drive = false))
        schedule(context)
    }

    /** Já perguntamos se quer restaurar do Drive (para não insistir a cada abertura). */
    fun restoreOffered(context: Context): Boolean {
        init(context)
        return prefs.getBoolean("restoreOffered", false)
    }

    fun setRestoreOffered(context: Context) {
        init(context)
        prefs.edit().putBoolean("restoreOffered", true).apply()
    }

    /** Aplica um backup: troca os dados e refaz os lembretes. Retorna quantos medicamentos ficaram. */
    fun restoreFromContent(context: Context, content: String): Int {
        val oldIds = MedStore.importBackup(content)
        oldIds.forEach { Reminders.cancel(context, it) }
        Reminders.scheduleAll(context)
        return MedStore.meds.value.size
    }

    fun setFrequency(context: Context, f: BackupFrequency) {
        init(context)
        save(_state.value.copy(frequency = f))
        schedule(context)
    }

    /** Grava o backup agora. Retorna true se deu certo. */
    fun runNow(context: Context): Boolean {
        init(context)
        MedStore.init(context)
        val content = MedStore.exportBackup()
        DiagLog.log(context, "BACKUP", "Iniciando backup (drive=${_state.value.drive}, arquivo=${_state.value.uri != null}, ${content.length} bytes)")
        if (_state.value.drive) {
            // Google Drive: novo arquivo com data na pasta "saudeplusbkp" (criada se não existir).
            val token = DriveBackup.tokenSilently(context)
            val result = if (token == null) {
                Result.failure(IllegalStateException("reconecte ao Google Drive"))
            } else {
                runCatching { DriveBackup.upload(token, content) }
            }
            result.onSuccess { DiagLog.log(context, "BACKUP", "Drive OK: $it") }
                .onFailure { DiagLog.error(context, "BACKUP", "Drive falhou", it) }
            result.onSuccess { name ->
                save(_state.value.copy(lastSuccess = LocalDateTime.now(), lastError = null, lastFileName = name))
                NotificationManagerCompat.from(context).cancel(NOTIF_ID)
            }.onFailure { e ->
                save(_state.value.copy(lastError = e.message ?: "sem internet?"))
                notifyFailure(context)
            }
            return result.isSuccess
        }
        val uri = _state.value.uri ?: return false
        val error = try {
            // "wt" substitui o conteúdo; alguns provedores (como o Drive) só aceitam "w".
            val out = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                ?: context.contentResolver.openOutputStream(uri, "w")
                ?: error("não foi possível abrir o arquivo")
            out.bufferedWriter().use { it.write(content) }
            null
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
        DiagLog.log(context, "BACKUP", if (error == null) "Arquivo OK" else "Arquivo FALHOU: $error")
        if (error == null) {
            save(_state.value.copy(lastSuccess = LocalDateTime.now(), lastError = null))
            NotificationManagerCompat.from(context).cancel(NOTIF_ID)
        } else {
            save(_state.value.copy(lastError = error))
            notifyFailure(context)
        }
        return error == null
    }

    /** Faz o backup se já passou o intervalo configurado desde o último. */
    fun runIfDue(context: Context) {
        init(context)
        val s = _state.value
        if (s.frequency == BackupFrequency.OFF || !s.configured) return
        val last = s.lastSuccess
        val due = last == null || !last.toLocalDate().plusDays(s.frequency.days).isAfter(LocalDate.now())
        if (due) runNow(context)
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST_CODE,
        Intent(context, AutoBackupReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Verificação diária de madrugada (o backup só roda se estiver na hora). */
    fun schedule(context: Context) {
        init(context)
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pendingIntent(context)
        val s = _state.value
        if (s.frequency == BackupFrequency.OFF || !s.configured) {
            am.cancel(pi)
            return
        }
        var first = LocalDate.now().atTime(LocalTime.of(3, 0))
        if (first.isBefore(LocalDateTime.now())) first = first.plusDays(1)
        am.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            first.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            AlarmManager.INTERVAL_DAY,
            pi,
        )
    }

    private fun notifyFailure(context: Context) {
        if (!Reminders.notificationsEnabled(context)) return
        Reminders.createChannel(context)
        val open = PendingIntent.getActivity(
            context, NOTIF_ID,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN, "backup")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, Reminders.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pill)
            .setContentTitle("Backup automático falhou")
            .setContentText("Toque para conferir o backup (Google Drive ou arquivo).")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIF_ID, n)
        } catch (e: SecurityException) { }
    }
}

class AutoBackupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                AutoBackup.runIfDue(context)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
