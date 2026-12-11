package app.salvai

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    // Link vindo de "Abrir com" / compartilhamento direto para a tela principal
    private val linkRecebido = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        linkRecebido.value = extrairLink(intent?.getStringExtra(Intent.EXTRA_TEXT))
        setContent { TemaSalvai { Tela(linkRecebido.value) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extrairLink(intent.getStringExtra(Intent.EXTRA_TEXT))?.let { linkRecebido.value = it }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Tela(linkInicial: String?) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val aviso = remember { SnackbarHostState() }
    var link by rememberSaveable { mutableStateOf(linkInicial ?: "") }
    var soAudio by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var atualizando by remember { mutableStateOf(false) }
    val trabalhos by remember { WorkManager.getInstance(contexto).getWorkInfosByTagFlow(TAG_DOWNLOAD) }
        .collectAsState(initial = emptyList())

    LaunchedEffect(linkInicial) { if (linkInicial != null) link = linkInicial }

    val pedirNotificacao = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) pedirNotificacao.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val links = remember(link) { extrairLinks(link) }
    var lendo by remember { mutableStateOf(false) }

    fun comecar() {
        if (links.isEmpty()) {
            escopo.launch { aviso.showSnackbar("Cole um link que comece com http") }
            return
        }
        baixar(contexto, links, soAudio)
        link = ""
        if (links.size > 1) escopo.launch { aviso.showSnackbar("${links.size} downloads na fila") }
    }

    // Prints e a conversa exportada do WhatsApp: os links achados entram no campo, para conferir
    fun lerArquivos(uris: List<Uri>, prints: Boolean) {
        if (uris.isEmpty()) return
        lendo = true
        escopo.launch {
            val achados = linksDeArquivos(contexto, uris).filter { it !in links }
            lendo = false
            if (achados.isEmpty()) {
                aviso.showSnackbar("Não achei nenhum link")
            } else {
                link = (links + achados).joinToString("\n")
                aviso.showSnackbar(
                    "${achados.size} link(s) encontrado(s). " +
                        if (prints) "A leitura de print pode trocar letras: confira antes de baixar." else "Confira e toque em Baixar.",
                )
            }
        }
    }
    val escolherPrints = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) {
        lerArquivos(it, prints = true)
    }
    val escolherConversa = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        lerArquivos(it, prints = false)
    }

    Scaffold(snackbarHost = { SnackbarHost(aviso) }) { espaco ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp,
                top = espaco.calculateTopPadding() + 16.dp,
                bottom = espaco.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Salvaí", fontSize = 34.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "Cole um link ou use o Compartilhar de qualquer app.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Mais opções") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Atualizar o motor") },
                                onClick = {
                                    menu = false
                                    atualizando = true
                                    escopo.launch {
                                        val msg = runCatching { Motor.atualizar(contexto) }
                                            .getOrElse { "Não deu para atualizar: ${it.message ?: "sem internet?"}" }
                                        atualizando = false
                                        aviso.showSnackbar(msg)
                                    }
                                },
                            )
                            if (trabalhos.any { !it.state.isFinished }) DropdownMenuItem(
                                text = { Text("Cancelar todos") },
                                onClick = {
                                    menu = false
                                    WorkManager.getInstance(contexto).cancelAllWorkByTag(TAG_DOWNLOAD)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Limpar a lista") },
                                onClick = {
                                    menu = false
                                    WorkManager.getInstance(contexto).pruneWork()
                                },
                            )
                        }
                    }
                }
                if (atualizando) {
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("  Atualizando o motor…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = link,
                            onValueChange = { link = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Links") },
                            placeholder = { Text("Cole um ou vários links") },
                            minLines = 1,
                            maxLines = 6,
                            supportingText = if (links.size > 1) {
                                { Text("${links.size} links") }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            trailingIcon = {
                                IconButton(onClick = {
                                    val cm = contexto.getSystemService(ClipboardManager::class.java)
                                    cm.primaryClip?.getItemAt(0)?.coerceToText(contexto)?.toString()?.let { colado ->
                                        // Soma ao que já está no campo: dá para colar vários, um de cada vez
                                        val novos = extrairLinks(colado).filter { it !in links }
                                        link = if (links.isEmpty()) colado.trim() else (links + novos).joinToString("\n")
                                    }
                                }) { Icon(Icons.Rounded.ContentPaste, "Colar") }
                            },
                        )
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = !soAudio, onClick = { soAudio = false },
                                shape = SegmentedButtonDefaults.itemShape(0, 2),
                                icon = { Icon(Icons.Rounded.Movie, null, Modifier.size(18.dp)) },
                            ) { Text("Vídeo") }
                            SegmentedButton(
                                selected = soAudio, onClick = { soAudio = true },
                                shape = SegmentedButtonDefaults.itemShape(1, 2),
                                icon = { Icon(Icons.Rounded.MusicNote, null, Modifier.size(18.dp)) },
                            ) { Text("Só áudio") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    escolherPrints.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                enabled = !lendo,
                                modifier = Modifier.weight(1f).height(48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Image, null, Modifier.size(18.dp))
                                Text(" Ler prints")
                            }
                            OutlinedButton(
                                onClick = { escolherConversa.launch(arrayOf("text/*", "application/zip")) },
                                enabled = !lendo,
                                modifier = Modifier.weight(1f).height(48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Forum, null, Modifier.size(18.dp))
                                Text(" Conversa")
                            }
                        }
                        if (lendo) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text("  Procurando links…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Button(
                            onClick = { comecar() },
                            enabled = links.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) {
                            Icon(Icons.Rounded.Download, null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (links.size > 1) "Baixar ${links.size} links" else "Baixar",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            if (trabalhos.isEmpty()) {
                item {
                    Text(
                        "Dicas:\n" +
                            "• No Instagram, TikTok ou YouTube, toque em Compartilhar → “Salvar com o Salvaí”.\n" +
                            "• Vários de uma vez: cole todos os links no campo, compartilhe prints, " +
                            "ou no WhatsApp abra a conversa → ⋮ → Mais → Exportar conversa → Salvaí.\n" +
                            "• Os downloads entram numa fila, dois por vez. Vídeos vão para Filmes/Salvaí; áudios, para Música/Salvaí.",
                        modifier = Modifier.padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                item {
                    Text(
                        "Downloads",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                val pendentes = trabalhos.count { !it.state.isFinished }
                if (pendentes > 1) {
                    item {
                        Text(
                            "$pendentes na fila",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                // Os que estão baixando, depois a fila na ordem em que vai andar, depois os prontos (mais novos primeiro)
                val emOrdem = trabalhos.sortedWith(
                    compareBy<WorkInfo>({ ordem(it) }, { if (it.state.isFinished) -ordemDe(it.tags) else ordemDe(it.tags) }),
                )
                items(emOrdem, key = { it.id }) { ItemDownload(it) }
            }
        }
    }
}

private fun ordem(info: WorkInfo) = when (info.state) {
    WorkInfo.State.RUNNING -> if (info.progress.getBoolean(CHAVE_NA_FILA, false)) 1 else 0
    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> 1
    WorkInfo.State.FAILED -> 2
    else -> 3
}

@Composable
private fun ItemDownload(info: WorkInfo) {
    val contexto = LocalContext.current
    val audio = info.outputData.getBoolean(CHAVE_AUDIO, false)
    val titulo = info.outputData.getString(CHAVE_TITULO) ?: info.progress.getString(CHAVE_TITULO)
        ?: info.outputData.getString(CHAVE_URL)?.let { Uri.parse(it).host?.removePrefix("www.") }
    val pct = info.progress.getInt(CHAVE_PROGRESSO, 0)
    val uri = info.outputData.getString(CHAVE_URI)?.let(Uri::parse)
    val tipo = info.outputData.getString(CHAVE_TIPO) ?: "video/*"

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        titulo ?: "Buscando o vídeo…",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val (texto, cor) = when (info.state) {
                        WorkInfo.State.RUNNING -> if (info.progress.getBoolean(CHAVE_NA_FILA, false)) {
                            "Na fila" to MaterialTheme.colorScheme.onSurfaceVariant
                        } else
                            (if (pct >= 100) "Finalizando…" else if (pct > 0) "Baixando · $pct%" else "Preparando…") to
                                MaterialTheme.colorScheme.primary
                        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> "Na fila (esperando internet)" to MaterialTheme.colorScheme.onSurfaceVariant
                        WorkInfo.State.SUCCEEDED -> (if (audio) "Áudio salvo em Música" else "Vídeo salvo na galeria") to MaterialTheme.colorScheme.onSurfaceVariant
                        WorkInfo.State.FAILED -> (info.outputData.getString(CHAVE_ERRO) ?: "Falhou") to MaterialTheme.colorScheme.error
                        WorkInfo.State.CANCELLED -> "Cancelado" to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                        if (info.state == WorkInfo.State.FAILED) {
                            Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = cor)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(texto, color = cor, style = MaterialTheme.typography.bodySmall)
                    }
                }
                when (info.state) {
                    WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
                        IconButton(onClick = { WorkManager.getInstance(contexto).cancelWorkById(info.id) }) {
                            Icon(Icons.Rounded.Close, "Cancelar")
                        }
                    WorkInfo.State.SUCCEEDED -> if (uri != null) {
                        IconButton(onClick = {
                            contexto.startActivity(
                                Intent(Intent.ACTION_VIEW).setDataAndType(uri, tipo)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            )
                        }) { Icon(Icons.Rounded.PlayArrow, "Abrir") }
                        IconButton(onClick = {
                            val enviar = Intent(Intent.ACTION_SEND).setType(tipo)
                                .putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            contexto.startActivity(Intent.createChooser(enviar, "Enviar"))
                        }) { Icon(Icons.Rounded.Share, "Compartilhar") }
                    }
                    WorkInfo.State.FAILED -> {
                        TextButton(onClick = {
                            info.outputData.getString(CHAVE_URL)?.let { baixar(contexto, it, info.outputData.getBoolean(CHAVE_AUDIO, false)) }
                        }) { Text("Tentar de novo") }
                    }
                    else -> {}
                }
            }
            if (info.state == WorkInfo.State.RUNNING && !info.progress.getBoolean(CHAVE_NA_FILA, false)) {
                if (pct in 1..99) {
                    LinearProgressIndicator(progress = { pct / 100f }, Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp, bottom = 4.dp))
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp, bottom = 4.dp))
                }
            }
        }
    }
}
