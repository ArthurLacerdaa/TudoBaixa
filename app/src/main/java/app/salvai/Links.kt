package app.salvai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.zip.ZipInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val LINK = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)

// Num print o "https://" muitas vezes não aparece: "youtu.be/abc", "instagram.com/reel/…"
private val LINK_SEM_ESQUEMA = Regex(
    """(?:https?://)?(?:www\.|m\.|vm\.|vt\.)?[a-z0-9][a-z0-9-]*(?:\.[a-z0-9-]+)*\.(?:com|be|tv|net|org|br|me|ly|gg|app|co|to)(?:\.br)?/[^\s<>"'`]+""",
    RegexOption.IGNORE_CASE,
)

private fun limpar(link: String) = link.trimEnd('.', ',', ';', ':', ')', ']', '}', '!', '?', '*', '_', '~', '…')

/** Todos os links de um texto, sem repetir e na ordem em que aparecem. */
fun extrairLinks(texto: String?): List<String> =
    texto?.let { t -> LINK.findAll(t).map { limpar(it.value) }.filter { it.length > 10 }.distinct().toList() }
        ?: emptyList()

/** O primeiro link de um texto: os apps costumam compartilhar "Olha isso! https://…". */
fun extrairLink(texto: String?): String? = extrairLinks(texto).firstOrNull()

/**
 * Links de um texto lido por OCR. Junta as linhas quebradas de um mesmo link
 * (no print o link longo ocupa duas ou três linhas) e aceita links sem "https://".
 */
private fun linksDoOcr(texto: Text): List<String> {
    val achados = mutableListOf<String>()
    for (bloco in texto.textBlocks) {
        val linhas = bloco.lines.map { it.text.trim() }
        val juntas = StringBuilder()
        for ((i, linha) in linhas.withIndex()) {
            juntas.append(linha)
            val anterior = linha.substringAfterLast(' ')
            val proxima = linhas.getOrNull(i + 1)
            // A linha termina no meio de um link e a próxima continua sem espaços: é o mesmo link
            val continua = proxima != null && '/' in anterior && ' ' !in proxima &&
                !proxima.startsWith("http", ignoreCase = true) && anterior.length >= 12
            if (!continua) juntas.append('\n')
        }
        LINK_SEM_ESQUEMA.findAll(juntas).forEach { m ->
            val bruto = limpar(m.value.replace("…", ""))
            achados += if (bruto.startsWith("http", ignoreCase = true)) bruto else "https://$bruto"
        }
    }
    return achados
}

private suspend fun lerPrint(contexto: Context, uri: Uri): List<String> {
    val imagem = withContext(Dispatchers.IO) { InputImage.fromFilePath(contexto, uri) }
    val leitor = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    return try {
        val texto = suspendCancellableCoroutine<Text> { cont ->
            leitor.process(imagem)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        linksDoOcr(texto)
    } finally {
        leitor.close()
    }
}

/** Conversa exportada do WhatsApp (.txt ou .zip com o .txt dentro) ou qualquer arquivo de texto. */
private suspend fun lerArquivo(contexto: Context, uri: Uri, tipo: String?): List<String> = withContext(Dispatchers.IO) {
    val r = contexto.contentResolver
    val ehZip = tipo?.contains("zip") == true || uri.toString().endsWith(".zip", ignoreCase = true)
    if (ehZip) {
        val links = mutableListOf<String>()
        r.openInputStream(uri)?.use { bruto ->
            ZipInputStream(bruto).use { zip ->
                while (true) {
                    val entrada = zip.nextEntry ?: break
                    if (entrada.name.endsWith(".txt", ignoreCase = true)) {
                        links += extrairLinks(zip.readBytes().decodeToString())
                    }
                }
            }
        }
        links
    } else {
        // Até 20 MB de texto: dá para anos de conversa
        val bytes = r.openInputStream(uri)?.use { it.readNBytesCompat(20 shl 20) } ?: ByteArray(0)
        extrairLinks(bytes.decodeToString())
    }
}

private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val saida = java.io.ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    while (saida.size() < max) {
        val n = read(buf)
        if (n < 0) break
        saida.write(buf, 0, n)
    }
    return saida.toByteArray()
}

/** Lê links de imagens (prints) e arquivos, na ordem. Ignora o que não der para ler. */
suspend fun linksDeArquivos(contexto: Context, uris: List<Uri>): List<String> {
    val links = mutableListOf<String>()
    for (uri in uris) {
        val tipo = contexto.contentResolver.getType(uri)
        links += runCatching {
            if (tipo?.startsWith("image/") == true) lerPrint(contexto, uri) else lerArquivo(contexto, uri, tipo)
        }.getOrDefault(emptyList())
    }
    return links.distinct()
}

/** Tudo o que veio num compartilhamento: texto com links, arquivos e prints. */
suspend fun linksDoCompartilhamento(contexto: Context, intent: Intent?): List<String> {
    if (intent == null) return emptyList()
    val doTexto = extrairLinks(intent.getStringExtra(Intent.EXTRA_TEXT))
    val uris: List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(intent.streamExtra())
        Intent.ACTION_SEND_MULTIPLE -> intent.streamListExtra()
        else -> emptyList()
    }
    return (doTexto + linksDeArquivos(contexto, uris)).distinct()
}

@Suppress("DEPRECATION")
private fun Intent.streamExtra(): Uri? =
    if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    else getParcelableExtra(Intent.EXTRA_STREAM)

@Suppress("DEPRECATION")
private fun Intent.streamListExtra(): List<Uri> =
    (if (Build.VERSION.SDK_INT >= 33) getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
    else getParcelableArrayListExtra(Intent.EXTRA_STREAM)) ?: emptyList()
