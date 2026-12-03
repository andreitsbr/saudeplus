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

/** Configuração do backup automático (ex.: no Google Drive). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(onBack: () -> Unit, onManualBackup: () -> Unit, onRestore: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by AutoBackup.state.collectAsState()
    var running by remember { mutableStateOf(false) }

    fun backupNow() {
        running = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { AutoBackup.runNow(context) }
            running = false
            Toast.makeText(
                context,
                if (ok) "Backup salvo em ${st.fileName}" else "Falhou. Escolha o arquivo de novo.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    // Escolhe (uma vez) o arquivo onde o backup será gravado sempre.
    val chooseTarget = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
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
            Text("Backup automático", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(
                "O app salva sozinho seus medicamentos, histórico, sintomas, medições e consultas " +
                    "num arquivo que você escolhe uma vez — por exemplo no Google Drive.",
                fontSize = 14.sp,
            )

            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (st.uri == null) {
                        Text("Nenhum local escolhido ainda.", color = Color.Gray)
                    } else {
                        Text("Arquivo: ${st.fileName}", fontWeight = FontWeight.SemiBold)
                        val last = st.lastSuccess
                        Text(
                            if (last == null) "Ainda não foi feito"
                            else "Último backup: " + last.format(DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm")),
                            color = if (last == null) Color.Gray else Green,
                        )
                        st.lastError?.let { Text("⚠ Última tentativa falhou: $it", color = LateRed, fontSize = 13.sp) }
                    }
                }
            }

            Text("Frequência", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BackupFrequency.entries.forEach { f ->
                    FilterChip(
                        selected = st.frequency == f,
                        enabled = st.uri != null || f == BackupFrequency.OFF,
                        onClick = { AutoBackup.setFrequency(context, f) },
                        label = { Text(f.label) },
                    )
                }
            }

            Button(
                onClick = { chooseTarget.launch("saudeplus-backup.json") },
                colors = ButtonDefaults.buttonColors(containerColor = Teal),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(if (st.uri == null) "Escolher onde salvar (Google Drive)" else "Trocar local do backup") }
            if (st.uri != null) {
                OutlinedButton(onClick = { backupNow() }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                    Text(if (running) "Salvando…" else "Fazer backup agora")
                }
            }
            Text(
                "Na tela que abrir, toque em ☰ e escolha \"Drive\", depois a pasta, e toque em Salvar. " +
                    "O mesmo arquivo é atualizado a cada backup. O backup também é feito quando você sai do app, se estiver na hora.",
                fontSize = 12.sp,
                color = Color.Gray,
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Backup manual", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            OutlinedButton(onClick = onManualBackup, modifier = Modifier.fillMaxWidth()) { Text("Salvar uma cópia agora") }
            OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) { Text("Restaurar backup") }
            Text(
                "Para restaurar no celular novo ou após reinstalar: instale o Saúde+, toque em Restaurar backup " +
                    "e escolha o arquivo no Drive. Depois configure o backup automático de novo.",
                fontSize = 12.sp,
                color = Color.Gray,
            )
        }
    }
}
