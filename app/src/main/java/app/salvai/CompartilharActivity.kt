package app.salvai

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Aberta pelo menu "Compartilhar": pergunta vídeo ou áudio, começa a baixar e some. */
class CompartilharActivity : ComponentActivity() {
    // Se outro link chegar com a caixa ainda aberta, ela passa a mostrar o novo
    private val link = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!receber(intent)) return
        setContent {
            val atual = link.value ?: return@setContent
            TemaSalvai {
                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text("Salvar com o Salvaí") },
                    text = { Text(atual, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    confirmButton = {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { comecar(atual, false) }, Modifier.fillMaxWidth().height(48.dp)) {
                                Icon(Icons.Rounded.Movie, null)
                                Text("  Vídeo")
                            }
                            FilledTonalButton(onClick = { comecar(atual, true) }, Modifier.fillMaxWidth().height(48.dp)) {
                                Icon(Icons.Rounded.MusicNote, null)
                                Text("  Só o áudio (MP3)")
                            }
                            TextButton(onClick = { finish() }, Modifier.fillMaxWidth()) { Text("Cancelar") }
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receber(intent)
    }

    private fun receber(intent: Intent?): Boolean {
        val achado = extrairLink(intent?.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT))
        if (achado == null) {
            Toast.makeText(this, "Não achei um link nesse compartilhamento.", Toast.LENGTH_LONG).show()
            if (link.value == null) finish()
            return false
        }
        link.value = achado
        return true
    }

    private fun comecar(link: String, audio: Boolean) {
        baixar(this, link, audio)
        Toast.makeText(this, "Baixando… acompanhe pela notificação.", Toast.LENGTH_SHORT).show()
        finish()
    }
}
