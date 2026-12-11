package app.salvai

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Aberta pelo menu "Compartilhar". Aceita um link, um texto com vários links, a conversa
 * exportada do WhatsApp ou prints. Mostra o que achou, pergunta vídeo ou áudio e enfileira tudo.
 */
class CompartilharActivity : ComponentActivity() {
    private sealed interface Estado {
        data object Lendo : Estado
        data class Achou(val links: List<String>) : Estado
    }

    private val estado = mutableStateOf<Estado>(Estado.Lendo)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ler(intent)
        setContent {
            TemaSalvai {
                when (val e = estado.value) {
                    Estado.Lendo -> AlertDialog(
                        onDismissRequest = { finish() },
                        title = { Text("Procurando links…") },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                                Text("   Lendo o que foi compartilhado")
                            }
                        },
                        confirmButton = { TextButton(onClick = { finish() }) { Text("Cancelar") } },
                    )
                    is Estado.Achou -> Escolher(e.links)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        ler(intent)
    }

    private fun ler(intent: Intent?) {
        estado.value = Estado.Lendo
        lifecycleScope.launch {
            val links = linksDoCompartilhamento(this@CompartilharActivity, intent)
            if (links.isEmpty()) {
                Toast.makeText(this@CompartilharActivity, "Não achei nenhum link nisso.", Toast.LENGTH_LONG).show()
                finish()
            } else {
                estado.value = Estado.Achou(links)
            }
        }
    }

    @Composable
    private fun Escolher(links: List<String>) {
        // Começa com tudo marcado; numa conversa longa dá para desmarcar o que não é vídeo
        val marcados = remember(links) { mutableStateListOf(*Array(links.size) { true }) }
        val qtd = marcados.count { it }
        val escolhidos = { links.filterIndexed { i, _ -> marcados[i] } }

        AlertDialog(
            onDismissRequest = { finish() },
            icon = { Icon(Icons.Rounded.Download, null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(if (links.size == 1) "Salvar com o Salvaí" else "${links.size} links encontrados") },
            text = {
                if (links.size == 1) {
                    Text(links[0], maxLines = 2, overflow = TextOverflow.Ellipsis)
                } else {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                val todos = qtd < links.size
                                for (i in marcados.indices) marcados[i] = todos
                            }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = qtd == links.size, onCheckedChange = null)
                            Text("  Marcar todos", style = MaterialTheme.typography.labelLarge)
                        }
                        HorizontalDivider()
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            itemsIndexed(links) { i, link ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { marcados[i] = !marcados[i] }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = marcados[i], onCheckedChange = null)
                                    Column(Modifier.padding(start = 12.dp)) {
                                        Text(
                                            Uri.parse(link).host?.removePrefix("www.") ?: link,
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                        Text(
                                            link, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val sufixo = if (links.size > 1) " ($qtd)" else ""
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { comecar(escolhidos(), false) }, enabled = qtd > 0,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Movie, null)
                        Text("  Vídeo$sufixo")
                    }
                    FilledTonalButton(
                        onClick = { comecar(escolhidos(), true) }, enabled = qtd > 0,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Icon(Icons.Rounded.MusicNote, null)
                        Text("  Só o áudio (MP3)$sufixo")
                    }
                    TextButton(onClick = { finish() }, Modifier.fillMaxWidth()) { Text("Cancelar") }
                }
            },
        )
    }

    private fun comecar(links: List<String>, audio: Boolean) {
        baixar(this, links, audio)
        val msg = if (links.size == 1) "Baixando… acompanhe pela notificação."
        else "${links.size} downloads na fila. Acompanhe no Salvaí."
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        finish()
    }
}
