package app.salvai

import android.Manifest
import android.content.ClipData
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
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { TemaSalvai { Tela() } }
    }
}

@Composable
private fun Tela() {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val aviso = remember { SnackbarHostState() }
    var texto by rememberSaveable { mutableStateOf("") }
    var soAudio by rememberSaveable { mutableStateOf(false) }
    var lendo by remember { mutableStateOf(false) }
    var atualizando by remember { mutableStateOf(false) }
    var detalhes by remember { mutableStateOf<String?>(null) }
    val trabalhos by remember { WorkManager.getInstance(contexto).getWorkInfosByTagFlow(TAG_DOWNLOAD) }
        .collectAsState(initial = emptyList())
    val links = remember(texto) { extrairLinks(texto) }

    val pedirNotificacao = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) pedirNotificacao.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun comecar() {
        if (links.isEmpty()) {
            escopo.launch { aviso.showSnackbar("Cole um link que comece com http") }
            return
        }
        baixar(contexto, links, soAudio)
        texto = ""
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
                texto = (links + achados).joinToString("\n")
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

    fun atualizarMotor() {
        atualizando = true
        escopo.launch {
            val msg = runCatching { Motor.atualizar(contexto) }
                .getOrElse { "Não deu para atualizar: ${it.message ?: "sem internet?"}" }
            atualizando = false
            aviso.showSnackbar(msg)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(aviso) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
    ) { espaco ->
        LazyColumn(
            Modifier.fillMaxSize().padding(espaco),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Cabecalho(
                    atualizando = atualizando,
                    temPendentes = trabalhos.any { !it.state.isFinished },
                    temLista = trabalhos.isNotEmpty(),
                    onAtualizar = ::atualizarMotor,
                    onCancelarTodos = { WorkManager.getInstance(contexto).cancelAllWorkByTag(TAG_DOWNLOAD) },
                    onLimpar = { WorkManager.getInstance(contexto).pruneWork() },
                )
            }
            item {
                CartaoEntrada(
                    texto = texto,
                    onTexto = { texto = it },
                    links = links,
                    soAudio = soAudio,
                    onSoAudio = { soAudio = it },
                    lendo = lendo,
                    onColar = {
                        val cm = contexto.getSystemService(ClipboardManager::class.java)
                        cm.primaryClip?.getItemAt(0)?.coerceToText(contexto)?.toString()?.let { colado ->
                            // Soma ao que já está no campo: dá para colar vários, um de cada vez
                            val novos = extrairLinks(colado).filter { it !in links }
                            texto = if (links.isEmpty()) colado.trim() else (links + novos).joinToString("\n")
                        }
                    },
                    onPrints = {
                        escolherPrints.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onConversa = { escolherConversa.launch(arrayOf("text/*", "application/zip")) },
                    onBaixar = ::comecar,
                    modifier = Modifier.padding(horizontal = 16.dp).offset(y = (-40).dp),
                )
            }

            if (trabalhos.isEmpty()) {
                item { ComoUsar(Modifier.padding(horizontal = 16.dp).offset(y = (-28).dp)) }
            } else {
                val pendentes = trabalhos.count { !it.state.isFinished }
                item {
                    Row(
                        Modifier.padding(horizontal = 20.dp).offset(y = (-28).dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Downloads", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(10.dp))
                        if (pendentes > 0) Etiqueta("$pendentes na fila", MaterialTheme.colorScheme.primary)
                    }
                }
                // Os que estão baixando, depois a fila na ordem em que vai andar, depois os prontos (mais novos primeiro)
                val emOrdem = trabalhos.sortedWith(
                    compareBy<WorkInfo>({ ordem(it) }, { if (it.state.isFinished) -ordemDe(it.tags) else ordemDe(it.tags) }),
                )
                items(emOrdem, key = { it.id }) {
                    ItemDownload(
                        it,
                        onDetalhes = { erro -> detalhes = erro },
                        modifier = Modifier.padding(horizontal = 16.dp).offset(y = (-28).dp).animateItem(),
                    )
                }
            }
            item { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
        }
    }

    detalhes?.let { erro ->
        AlertDialog(
            onDismissRequest = { detalhes = null },
            title = { Text("O que o motor respondeu") },
            text = {
                Box(
                    Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp)
                        .verticalScroll(rememberScrollState()),
                ) { Text(erro, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp) }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cm = contexto.getSystemService(ClipboardManager::class.java)
                    cm.setPrimaryClip(ClipData.newPlainText("Erro do Salvaí", erro))
                    detalhes = null
                }) {
                    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp))
                    Text("  Copiar")
                }
            },
            dismissButton = { TextButton(onClick = { detalhes = null }) { Text("Fechar") } },
        )
    }
}

@Composable
private fun Cabecalho(
    atualizando: Boolean,
    temPendentes: Boolean,
    temLista: Boolean,
    onAtualizar: () -> Unit,
    onCancelarTodos: () -> Unit,
    onLimpar: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFFF8A50), Laranja, Color(0xFFB8321A))))
            .statusBarsPadding()
            .padding(start = 24.dp, end = 8.dp, top = 12.dp, bottom = 64.dp),
    ) {
        Column(Modifier.padding(end = 48.dp, top = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Download, null, tint = Color.White) }
                Spacer(Modifier.width(12.dp))
                Text("Salvaí", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Vídeos e músicas de qualquer app, direto na sua galeria.",
                color = Color.White.copy(alpha = 0.92f),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (atualizando) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(14.dp), color = Color.White, strokeWidth = 2.dp)
                    Text("  Atualizando o motor…", color = Color.White, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Box(Modifier.align(Alignment.TopEnd)) {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Mais opções", tint = Color.White) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Atualizar o motor") },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                    onClick = { menu = false; onAtualizar() },
                )
                if (temPendentes) DropdownMenuItem(
                    text = { Text("Cancelar todos") },
                    leadingIcon = { Icon(Icons.Rounded.Close, null) },
                    onClick = { menu = false; onCancelarTodos() },
                )
                if (temLista) DropdownMenuItem(
                    text = { Text("Limpar a lista") },
                    leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null) },
                    onClick = { menu = false; onLimpar() },
                )
            }
        }
    }
}

@Composable
private fun CartaoEntrada(
    texto: String,
    onTexto: (String) -> Unit,
    links: List<String>,
    soAudio: Boolean,
    onSoAudio: (Boolean) -> Unit,
    lendo: Boolean,
    onColar: () -> Unit,
    onPrints: () -> Unit,
    onConversa: () -> Unit,
    onBaixar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
        Column(Modifier.padding(18.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(
                value = texto,
                onValueChange = onTexto,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Cole aqui um ou vários links") },
                minLines = 1,
                maxLines = 6,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = Color.Transparent,
                ),
                supportingText = if (links.size > 1) {
                    { Text("${links.size} links prontos para baixar") }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                trailingIcon = {
                    FilledTonalIconButton(onClick = onColar, modifier = Modifier.padding(end = 4.dp)) {
                        Icon(Icons.Rounded.ContentPaste, "Colar")
                    }
                },
            )

            // Vídeo ou áudio: duas opções grandes, fáceis de acertar
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
            ) {
                Opcao("Vídeo", Icons.Rounded.Movie, !soAudio, Modifier.weight(1f)) { onSoAudio(false) }
                Opcao("Só áudio", Icons.Rounded.MusicNote, soAudio, Modifier.weight(1f)) { onSoAudio(true) }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Atalho("Ler prints", Icons.Rounded.Image, !lendo, Modifier.weight(1f), onPrints)
                Atalho("Conversa", Icons.Rounded.Forum, !lendo, Modifier.weight(1f), onConversa)
            }
            if (lendo) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("  Procurando links…", style = MaterialTheme.typography.bodySmall)
                }
            }

            Button(
                onClick = onBaixar,
                enabled = links.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Icon(Icons.Rounded.Download, null)
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        links.size > 1 -> "Baixar ${links.size} ${if (soAudio) "áudios" else "vídeos"}"
                        soAudio -> "Baixar áudio"
                        else -> "Baixar vídeo"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun Opcao(rotulo: String, icone: ImageVector, ativo: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val fundo = if (ativo) MaterialTheme.colorScheme.surface else Color.Transparent
    val cor = if (ativo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(fundo).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icone, null, Modifier.size(20.dp), tint = cor)
        Spacer(Modifier.width(6.dp))
        Text(rotulo, color = cor, fontWeight = if (ativo) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun Atalho(rotulo: String, icone: ImageVector, ativo: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = ativo,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(icone, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(rotulo, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ComoUsar(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Como usar",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
        )
        Passo(
            "1", "Pelo Compartilhar",
            "No Instagram, TikTok ou YouTube, toque em Compartilhar e escolha “Salvar com o Salvaí”.",
        )
        Passo(
            "2", "Vários de uma vez",
            "Cole vários links aqui, mande prints, ou no WhatsApp: ⋮ → Mais → Exportar conversa → Salvaí.",
        )
        Passo(
            "3", "Pronto, na galeria",
            "Baixa dois por vez. Vídeos vão para Filmes/Salvaí; áudios, para Música/Salvaí.",
        )
    }
}

@Composable
private fun Passo(numero: String, titulo: String, texto: String) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(numero, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(titulo, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Etiqueta(texto: String, cor: Color, icone: ImageVector? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(cor.copy(alpha = 0.13f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icone != null) {
            Icon(icone, null, Modifier.size(14.dp), tint = cor)
            Spacer(Modifier.width(4.dp))
        }
        Text(texto, color = cor, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

private fun ordem(info: WorkInfo) = when (info.state) {
    WorkInfo.State.RUNNING -> if (info.progress.getBoolean(CHAVE_NA_FILA, false)) 1 else 0
    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> 1
    else -> 2 // prontos, com erro e cancelados juntos, do mais novo para o mais antigo
}

@Composable
private fun ItemDownload(info: WorkInfo, onDetalhes: (String) -> Unit, modifier: Modifier = Modifier) {
    val contexto = LocalContext.current
    val saida = info.outputData
    val audio = saida.getBoolean(CHAVE_AUDIO, false)
    val url = saida.getString(CHAVE_URL)
    val titulo = saida.getString(CHAVE_TITULO) ?: info.progress.getString(CHAVE_TITULO)
    val capa = saida.getString(CHAVE_CAPA) ?: info.progress.getString(CHAVE_CAPA)
    val pct = info.progress.getInt(CHAVE_PROGRESSO, 0)
    val naFila = info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED ||
        (info.state == WorkInfo.State.RUNNING && info.progress.getBoolean(CHAVE_NA_FILA, false))
    val baixando = info.state == WorkInfo.State.RUNNING && !naFila
    val uri = saida.getString(CHAVE_URI)?.let(Uri::parse)
    val tipo = saida.getString(CHAVE_TIPO) ?: "video/*"
    val pronto = info.state == WorkInfo.State.SUCCEEDED && uri != null
    val cores = MaterialTheme.colorScheme
    val verde = Color(0xFF2E7D32)

    // Tocar num download pronto abre o vídeo/áudio
    val abrir = Modifier.clickable(enabled = pronto) {
        contexto.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = cores.surface),
    ) {
        Column(abrir.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Capa do vídeo (ou um ícone enquanto ela não chega)
                Box(
                    Modifier.width(104.dp).height(64.dp).clip(RoundedCornerShape(14.dp))
                        .background(cores.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (audio) Icons.Rounded.MusicNote else Icons.Rounded.Movie, null,
                        tint = cores.onPrimaryContainer.copy(alpha = 0.6f),
                    )
                    if (capa != null) {
                        AsyncImage(
                            model = capa, contentDescription = null,
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (pronto) {
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.PlayArrow, "Abrir", tint = Color.White) }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        titulo ?: url?.let { Uri.parse(it).host?.removePrefix("www.") } ?: "Buscando o vídeo…",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 20.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    when {
                        naFila -> Etiqueta("Na fila", cores.onSurfaceVariant, Icons.Rounded.Schedule)
                        baixando -> Etiqueta(
                            when {
                                pct >= 100 -> "Finalizando…"
                                pct > 0 -> "Baixando · $pct%"
                                else -> "Preparando…"
                            },
                            cores.primary,
                        )
                        info.state == WorkInfo.State.SUCCEEDED -> Etiqueta(
                            if (audio) "Áudio salvo" else "Vídeo salvo", verde, Icons.Rounded.CheckCircle,
                        )
                        info.state == WorkInfo.State.FAILED -> Etiqueta("Não baixou", cores.error, Icons.Rounded.ErrorOutline)
                        else -> Etiqueta("Cancelado", cores.onSurfaceVariant)
                    }
                }
                when {
                    naFila || baixando -> IconButton(onClick = { WorkManager.getInstance(contexto).cancelWorkById(info.id) }) {
                        Icon(Icons.Rounded.Close, "Cancelar", tint = cores.onSurfaceVariant)
                    }
                    pronto -> IconButton(onClick = {
                        val enviar = Intent(Intent.ACTION_SEND).setType(tipo)
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        contexto.startActivity(Intent.createChooser(enviar, "Enviar"))
                    }) { Icon(Icons.Rounded.Share, "Compartilhar", tint = cores.primary) }
                }
            }

            if (baixando) {
                val mod = Modifier.fillMaxWidth().padding(top = 12.dp).height(6.dp).clip(RoundedCornerShape(3.dp))
                if (pct in 1..99) {
                    LinearProgressIndicator(progress = { pct / 100f }, mod, trackColor = cores.primaryContainer)
                } else {
                    LinearProgressIndicator(mod, trackColor = cores.primaryContainer)
                }
            }

            if (info.state == WorkInfo.State.FAILED) {
                Text(
                    saida.getString(CHAVE_ERRO) ?: "Não deu certo.",
                    color = cores.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 10.dp, start = 4.dp),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    saida.getString(CHAVE_ERRO_BRUTO)?.let { bruto ->
                        TextButton(onClick = { onDetalhes(bruto) }) { Text("Detalhes") }
                    }
                    if (url != null) {
                        TextButton(onClick = { baixar(contexto, url, audio) }) {
                            Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                            Text(" Tentar de novo")
                        }
                    }
                }
            }
        }
    }
}
