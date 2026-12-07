package com.saudeplus.app

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter

/** Configuração do backup automático: pasta no Google Drive (principal) ou um arquivo escolhido. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(onBack: () -> Unit, onManualBackup: () -> Unit, onRestore: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by AutoBackup.state.collectAsState()
    var running by remember { mutableStateOf(false) }
    val driveAuth = rememberDriveAuth()
    var found by remember { mutableStateOf<Pair<String, DriveBackup.RemoteBackup>?>(null) }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    fun backupNow() {
        running = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { AutoBackup.runNow(context) }
            running = false
            val now = AutoBackup.state.value
            toast(
                when {
                    ok && now.drive -> "Backup salvo no Drive, pasta ${DriveBackup.FOLDER_NAME}"
                    ok -> "Backup salvo em ${now.fileName}"
                    else -> "Falhou: ${now.lastError ?: "erro"}"
                }
            )
        }
    }

    fun connectDrive() {
        driveAuth auth@{ token ->
            if (token == null) {
                toast("Não foi possível conectar ao Google Drive")
                return@auth
            }
            AutoBackup.enableDrive(context)
            backupNow()
        }
    }

    // Procura a pasta no Drive e pega o backup mais recente.
    fun findLatest() {
        driveAuth auth@{ token ->
            if (token == null) {
                toast("Não foi possível conectar ao Google Drive")
                return@auth
            }
            running = true
            scope.launch {
                val latest = withContext(Dispatchers.IO) { runCatching { DriveBackup.latest(token) } }
                running = false
                latest.onSuccess { b ->
                    if (b == null) toast("Nenhum backup encontrado na pasta ${DriveBackup.FOLDER_NAME} do Drive")
                    else found = token to b
                }.onFailure { toast("Erro ao acessar o Drive: ${it.message}") }
            }
        }
    }

    // Arquivo escolhido (alternativa ao Drive).
    val chooseTarget = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            AutoBackup.disableDrive(context)
            AutoBackup.setTarget(context, uri)
            backupNow()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Backup", fontWeight = FontWeight.Bold) },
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
            Text("Backup automático no Google Drive", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(
                "O app cria a pasta \"${DriveBackup.FOLDER_NAME}\" no seu Google Drive e guarda lá cópias com data " +
                    "(as 30 mais recentes). Para restaurar, ele procura a pasta e usa a cópia mais nova.",
                fontSize = 14.sp,
            )

            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when {
                        st.drive -> Text("✓ Conectado ao Google Drive", fontWeight = FontWeight.SemiBold, color = Green)
                        st.uri != null -> Text("Salvando no arquivo: ${st.fileName}", fontWeight = FontWeight.SemiBold)
                        else -> Text("Backup automático desligado", color = Color.Gray)
                    }
                    val last = st.lastSuccess
                    if (st.configured) {
                        Text(
                            if (last == null) "Ainda não foi feito"
                            else "Último backup: " + last.format(DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm")),
                            color = if (last == null) Color.Gray else Color.Unspecified,
                        )
                    }
                    st.lastError?.let { Text("⚠ Última tentativa falhou: $it", color = LateRed, fontSize = 13.sp) }
                }
            }

            if (!st.drive) {
                Button(
                    onClick = { connectDrive() },
                    enabled = !running,
                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text("Conectar ao Google Drive") }
            }

            if (st.configured) {
                Text("Frequência", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BackupFrequency.entries.forEach { f ->
                        FilterChip(
                            selected = st.frequency == f,
                            onClick = { AutoBackup.setFrequency(context, f) },
                            label = { Text(f.label) },
                        )
                    }
                }
                OutlinedButton(onClick = { backupNow() }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                    Text(if (running) "Aguarde…" else "Fazer backup agora")
                }
            }

            Button(
                onClick = { findLatest() },
                enabled = !running,
                colors = ButtonDefaults.buttonColors(containerColor = ApptBlue),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text("Restaurar o mais recente do Drive") }

            if (st.drive) {
                TextButton(onClick = { AutoBackup.disableDrive(context) }) { Text("Desconectar do Google Drive", color = Color.Gray) }
            }
            Text(
                "O backup roda de madrugada e quando você sai do app, se estiver na hora (diário ou semanal). " +
                    "Para trocar de celular ou reinstalar: instale o Saúde+, abra e toque em \"Restaurar do Google Drive\".",
                fontSize = 12.sp,
                color = Color.Gray,
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Outras opções", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            OutlinedButton(onClick = { chooseTarget.launch("saudeplus-backup.json") }, modifier = Modifier.fillMaxWidth()) {
                Text("Backup automático em um arquivo (sem login)")
            }
            OutlinedButton(onClick = onManualBackup, modifier = Modifier.fillMaxWidth()) { Text("Salvar uma cópia agora") }
            OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) { Text("Restaurar de um arquivo") }
        }
    }

    found?.let { (token, b) -> DriveRestoreConfirm(token, b, onDone = { found = null }) }
}

/** Confirma e aplica a restauração do backup encontrado no Drive. */
@Composable
fun DriveRestoreConfirm(token: String, backup: DriveBackup.RemoteBackup, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!working) onDone() },
        title = { Text("Backup encontrado no Drive") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("De " + backup.modified.format(DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm")), fontWeight = FontWeight.SemiBold)
                Text("Os dados atuais do app serão substituídos por este backup.")
                if (working) Text("Restaurando…", color = Color.Gray)
            }
        },
        confirmButton = {
            TextButton(enabled = !working, onClick = {
                working = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching { AutoBackup.restoreFromContent(context, DriveBackup.download(token, backup.id)) }
                    }
                    working = false
                    Toast.makeText(
                        context,
                        result.fold({ "Backup restaurado: $it medicamento(s)" }, { "Não foi possível restaurar: ${it.message}" }),
                        Toast.LENGTH_LONG,
                    ).show()
                    if (result.isSuccess) AutoBackup.enableDrive(context)
                    onDone()
                }
            }) { Text("Restaurar") }
        },
        dismissButton = { TextButton(enabled = !working, onClick = onDone) { Text("Cancelar") } },
    )
}

/** Card mostrado quando o app está vazio: procura backup no Drive e oferece restaurar. */
@Composable
fun DriveRestoreOffer(onDismiss: () -> Unit, onPickFile: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val driveAuth = rememberDriveAuth()
    var searching by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<Pair<String, DriveBackup.RemoteBackup>?>(null) }

    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Já usou o Saúde+ antes?", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text(
                "Procure seu backup na pasta \"${DriveBackup.FOLDER_NAME}\" do Google Drive e restaure tudo. " +
                    "Ou, no app do Google Drive, toque nos ⋮ do arquivo → Abrir com → Saúde+.",
                fontSize = 14.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !searching,
                    colors = ButtonDefaults.buttonColors(containerColor = ApptBlue),
                    onClick = {
                        driveAuth auth@{ token ->
                            if (token == null) {
                                // Login do Google indisponível: abre o seletor de arquivos (Drive incluso).
                                Toast.makeText(
                                    context,
                                    "Não deu para entrar no Google Drive. Escolha o arquivo do backup: ☰ → Drive.",
                                    Toast.LENGTH_LONG,
                                ).show()
                                onPickFile()
                                return@auth
                            }
                            searching = true
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { runCatching { DriveBackup.latest(token) } }
                                searching = false
                                val b = r.getOrNull()
                                if (b != null) found = token to b
                                else {
                                    Toast.makeText(context, "Nenhum backup encontrado no Drive", Toast.LENGTH_LONG).show()
                                    AutoBackup.setRestoreOffered(context)
                                    onDismiss()
                                }
                            }
                        }
                    },
                ) { Text(if (searching) "Procurando…" else "Restaurar do Google Drive") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPickFile) { Text("Escolher arquivo") }
                TextButton(onClick = {
                    AutoBackup.setRestoreOffered(context)
                    onDismiss()
                }) { Text("Agora não") }
            }
        }
    }

    found?.let { (token, b) ->
        DriveRestoreConfirm(token, b, onDone = {
            found = null
            AutoBackup.setRestoreOffered(context)
            onDismiss()
        })
    }
}
