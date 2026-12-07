package com.saudeplus.app

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Backup na pasta "saudeplusbkp" do Google Drive do usuário (API do Drive, permissão drive.file:
 * o app só enxerga os arquivos que ele mesmo criou).
 */
object DriveBackup {
    const val FOLDER_NAME = "saudeplusbkp"
    private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    private const val API = "https://www.googleapis.com/drive/v3/files"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name"
    /** Quantos backups manter na pasta (os mais antigos são apagados). */
    private const val KEEP = 30

    private val SCOPE = Scope("https://www.googleapis.com/auth/drive.file")

    fun request(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(SCOPE)).build()

    /** Token sem mostrar tela (só funciona depois que o usuário já autorizou). Chamar fora da thread principal. */
    fun tokenSilently(context: Context): String? = runCatching {
        val r = Tasks.await(Identity.getAuthorizationClient(context).authorize(request()), 30, TimeUnit.SECONDS)
        if (r.hasResolution()) {
            DiagLog.log(context, "DRIVE", "Token silencioso: precisa autorizar de novo (resolution)")
            null
        } else r.accessToken
    }.onFailure { DiagLog.error(context, "DRIVE", "token silencioso", it) }.getOrNull()

    data class RemoteBackup(val id: String, val name: String, val modified: LocalDateTime)

    private fun q(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun call(token: String, url: String, method: String = "GET", body: ByteArray? = null, contentType: String? = null): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
            if (contentType != null) setRequestProperty("Content-Type", contentType)
            if (body != null) {
                doOutput = true
                outputStream.use { it.write(body) }
            }
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) error("Drive respondeu $code: ${text.take(300)}")
            return text
        } finally {
            conn.disconnect()
        }
    }

    /** Procura a pasta do app; se [create], cria quando não existir. */
    fun findFolder(token: String, create: Boolean): String? {
        val query = "name = '$FOLDER_NAME' and mimeType = '$FOLDER_MIME' and trashed = false"
        val res = JSONObject(call(token, "$API?q=${q(query)}&fields=files(id)&spaces=drive"))
        val files = res.optJSONArray("files")
        if (files != null && files.length() > 0) return files.getJSONObject(0).getString("id")
        if (!create) return null
        val meta = JSONObject().put("name", FOLDER_NAME).put("mimeType", FOLDER_MIME).toString()
        return JSONObject(call(token, "$API?fields=id", "POST", meta.toByteArray(), "application/json; charset=UTF-8"))
            .getString("id")
    }

    /** Envia um backup novo (arquivo com data e hora) para a pasta. */
    fun upload(token: String, content: String): String {
        val folder = findFolder(token, create = true)!!
        val name = "saudeplus-backup-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm")) + ".json"
        val boundary = "saudeplus" + System.currentTimeMillis()
        val meta = JSONObject().put("name", name).put("parents", org.json.JSONArray().put(folder)).toString()
        val body = buildString {
            append("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n")
            append("--$boundary\r\nContent-Type: application/json\r\n\r\n$content\r\n")
            append("--$boundary--")
        }.toByteArray()
        call(token, UPLOAD, "POST", body, "multipart/related; boundary=$boundary")
        runCatching { prune(token, folder) }
        return name
    }

    private fun list(token: String, folder: String, pageSize: Int): List<RemoteBackup> {
        val query = "'$folder' in parents and trashed = false"
        val res = JSONObject(
            call(token, "$API?q=${q(query)}&orderBy=modifiedTime%20desc&pageSize=$pageSize&fields=files(id,name,modifiedTime)")
        )
        val arr = res.optJSONArray("files") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            RemoteBackup(
                o.getString("id"),
                o.getString("name"),
                OffsetDateTime.parse(o.getString("modifiedTime")).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime(),
            )
        }
    }

    /** Backup mais recente da pasta, ou null se não há pasta/backup. */
    fun latest(token: String): RemoteBackup? {
        val folder = findFolder(token, create = false) ?: return null
        return list(token, folder, 1).firstOrNull()
    }

    fun download(token: String, id: String): String = call(token, "$API/$id?alt=media")

    private fun prune(token: String, folder: String) {
        list(token, folder, 100).drop(KEEP).forEach { call(token, "$API/${it.id}", "DELETE") }
    }
}

/**
 * Pede autorização do Google Drive (mostra a tela de permissão só na primeira vez)
 * e entrega o token (ou null se o usuário recusou / deu erro).
 */
@Composable
fun rememberDriveAuth(): ((String?) -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<((String?) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        DiagLog.log(context, "DRIVE", "Tela de autorização do Google voltou: resultCode=${res.resultCode}")
        val token = runCatching {
            Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(res.data).accessToken
        }.onFailure { DiagLog.error(context, "DRIVE", "resultado da autorização", it) }.getOrNull()
        DiagLog.log(context, "DRIVE", "Token ${if (token != null) "recebido" else "NÃO recebido"}")
        pending?.invoke(token)
        pending = null
    }
    return remember(launcher) {
        val authorize: ((String?) -> Unit) -> Unit = { action ->
            DiagLog.log(context, "DRIVE", "Pedindo autorização ao Google (pacote ${context.packageName})")
            Identity.getAuthorizationClient(context).authorize(DriveBackup.request())
                .addOnSuccessListener { r ->
                    DiagLog.log(context, "DRIVE", "authorize ok: precisa tela=${r.hasResolution()} token=${r.accessToken != null}")
                    val pi = r.pendingIntent
                    if (r.hasResolution() && pi != null) {
                        pending = action
                        launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                    } else {
                        action(r.accessToken)
                    }
                }
                .addOnFailureListener { e ->
                    val code = (e as? com.google.android.gms.common.api.ApiException)?.statusCode
                    DiagLog.error(context, "DRIVE", "authorize falhou (statusCode=$code)", e)
                    action(null)
                }
        }
        authorize
    }
}
