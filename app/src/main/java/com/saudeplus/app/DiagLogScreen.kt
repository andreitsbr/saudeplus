package com.saudeplus.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Mostra o log de diagnóstico, com o estado atual do aparelho no topo, para enviar ao suporte. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagLogScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val info = remember(version) { DiagLog.deviceInfo(context) }
    // Mostra só o fim na tela (o arquivo inteiro vai no "Enviar").
    val log = remember(version) { DiagLog.read(context).lines().takeLast(400).joinToString("\n") }
    val scroll = rememberScrollState()
    LaunchedEffect(version) { scroll.scrollTo(scroll.maxValue) }

    fun fullReport() = "=== Saúde+ diagnóstico ===\n$info\n=== Log ===\n${DiagLog.read(context)}"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Log de diagnóstico", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
                },
                actions = {
                    TextButton(onClick = { version++ }) { Text("Atualizar", color = Color.White) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Teal,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                ),
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_SUBJECT, "Saúde+ diagnóstico")
                            .putExtra(Intent.EXTRA_TEXT, fullReport().takeLast(90_000))
                        context.startActivity(Intent.createChooser(send, "Enviar diagnóstico"))
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Enviar") }
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm.setPrimaryClip(ClipData.newPlainText("Saúde+ diagnóstico", fullReport().takeLast(90_000)))
                        Toast.makeText(context, "Log copiado. Cole na conversa.", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Copiar") }
                OutlinedButton(
                    onClick = {
                        DiagLog.clear(context)
                        version++
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Limpar") }
            }
            SelectionContainer(Modifier.weight(1f)) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll).horizontalScroll(rememberScrollState())) {
                    Text(info, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(log.ifBlank { "(log vazio)" }, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        }
    }
}
