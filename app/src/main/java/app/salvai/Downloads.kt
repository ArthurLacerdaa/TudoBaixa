package app.salvai

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

const val TAG_DOWNLOAD = "download"
const val CHAVE_URL = "url"
const val CHAVE_AUDIO = "audio"
const val CHAVE_TITULO = "titulo"
const val CHAVE_PROGRESSO = "progresso"
const val CHAVE_ETA = "eta"
const val CHAVE_URI = "uri"
const val CHAVE_ERRO = "erro"
const val CHAVE_TIPO = "tipo"
const val CHAVE_CAPA = "capa"
const val CHAVE_ERRO_BRUTO = "erro_bruto"

const val PREFIXO_ORDEM = "ordem:"
const val CHAVE_NA_FILA = "na_fila"

/** Quantos downloads rodam ao mesmo tempo; o resto espera a vez, na ordem em que chegou. */
private val vez = Semaphore(2)

fun baixar(contexto: Context, url: String, soAudio: Boolean) = baixar(contexto, listOf(url), soAudio)

fun baixar(contexto: Context, urls: List<String>, soAudio: Boolean) {
    val agora = System.currentTimeMillis()
    val pedidos = urls.distinct().mapIndexed { i, url ->
        OneTimeWorkRequestBuilder<BaixarWorker>()
            .setInputData(workDataOf(CHAVE_URL to url, CHAVE_AUDIO to soAudio))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG_DOWNLOAD)
            .addTag(PREFIXO_ORDEM + (agora + i)) // para a lista mostrar na ordem da fila
            .build()
    }
    if (pedidos.isNotEmpty()) WorkManager.getInstance(contexto).enqueue(pedidos)
}

/** Posição na fila de um download (menor = entrou antes). */
fun ordemDe(tags: Set<String>): Long =
    tags.firstOrNull { it.startsWith(PREFIXO_ORDEM) }?.removePrefix(PREFIXO_ORDEM)?.toLongOrNull() ?: 0L

class BaixarWorker(contexto: Context, params: WorkerParameters) : CoroutineWorker(contexto, params) {

    private val notificacaoId = id.hashCode()
    private val nm = contexto.getSystemService(NotificationManager::class.java)
    private var titulo: String? = null
    private var capa: String? = null
    private var ultimoAviso = 0L

    override suspend fun getForegroundInfo() = infoPrimeiroPlano("Preparando…", 0, true)

    override suspend fun doWork(): Result {
        val url = inputData.getString(CHAVE_URL) ?: return Result.failure()
        val soAudio = inputData.getBoolean(CHAVE_AUDIO, false)
        setProgress(workDataOf(CHAVE_NA_FILA to true))
        return vez.withPermit { baixarAgora(url, soAudio) }
    }

    private suspend fun baixarAgora(url: String, soAudio: Boolean): Result {
        setProgress(workDataOf(CHAVE_NA_FILA to false))
        runCatching { setForeground(getForegroundInfo()) }
        val pasta = File(applicationContext.cacheDir, "baixando/$id").apply { mkdirs() }
        return try {
            Motor.esperar()
            try {
                executar(url, soAudio, pasta, alternativo = false)
            } catch (e: CancellationException) {
                throw e
            } catch (primeira: Throwable) {
                // Quase sempre é o site que mudou: atualiza o motor e tenta mais uma vez,
                // pedindo o vídeo ao YouTube por outro caminho (outros "clientes")
                if (naoAdiantaTentar(primeira)) throw primeira
                runCatching { Motor.atualizar(applicationContext) }
                pasta.listFiles()?.forEach { it.deleteRecursively() }
                executar(url, soAudio, pasta, alternativo = true)
            }
            val arquivo = pasta.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                ?.maxByOrNull { it.length() }
                ?: throw IllegalStateException("O download terminou, mas nenhum arquivo apareceu.")
            val nome = titulo ?: arquivo.nameWithoutExtension
            val uri = salvarNaGaleria(applicationContext, arquivo, soAudio)
            avisarPronto(nome, uri, soAudio)
            Result.success(
                workDataOf(
                    CHAVE_TITULO to nome, CHAVE_URI to uri.toString(),
                    CHAVE_TIPO to tipoMime(arquivo), CHAVE_AUDIO to soAudio, CHAVE_CAPA to capa,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(
                workDataOf(
                    CHAVE_ERRO to mensagemDeErro(e), CHAVE_TITULO to titulo,
                    CHAVE_URL to url, CHAVE_AUDIO to soAudio, CHAVE_CAPA to capa,
                    // O erro completo, para copiar e mostrar a quem for consertar
                    CHAVE_ERRO_BRUTO to (e.message ?: e.toString()).takeLast(3000),
                )
            )
        } finally {
            pasta.deleteRecursively()
        }
    }

    private suspend fun executar(url: String, soAudio: Boolean, pasta: File, alternativo: Boolean) = withContext(Dispatchers.IO) {
        val pedido = YoutubeDLRequest(url).apply {
            addOption("-o", "${pasta.absolutePath}/%(title).70B [%(id)s].%(ext)s")
            addOption("--no-playlist")
            addOption("--no-mtime")
            addOption("--trim-filenames", 120)
            // Imprime o título antes de baixar, para mostrar na notificação
            addOption("--print", "before_dl:TITULO %(title)s")
            addOption("--print", "before_dl:CAPA %(thumbnail)s")
            addOption("--retries", 5)
            addOption("--fragment-retries", 10)
            if (alternativo) addOption("--extractor-args", "youtube:player_client=default,tv,web_safari,mweb")
            addOption("--no-simulate")
            addOption("--newline")
            if (soAudio) {
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
            } else {
                // Melhor qualidade até 1080p, preferindo MP4 (abre em qualquer celular)
                addOption("-f", "bv*[height<=1080][ext=mp4]+ba[ext=m4a]/b[height<=1080][ext=mp4]/bv*[height<=1080]+ba/b")
                addOption("-S", "vcodec:h264,res,acodec:m4a")
                addOption("--merge-output-format", "mp4")
            }
        }
        val processo = id.toString()
        val tarefa = async {
            YoutubeDL.getInstance().execute(pedido, processo) { progresso, eta, linha ->
                if (linha.startsWith("TITULO ")) titulo = linha.removePrefix("TITULO ").trim()
                if (linha.startsWith("CAPA http")) capa = linha.removePrefix("CAPA ").trim()
                informar(progresso, eta)
            }
        }
        try {
            tarefa.await()
        } catch (e: CancellationException) {
            YoutubeDL.getInstance().destroyProcessById(processo) // para o yt-dlp de verdade
            throw e
        }
    }

    private fun informar(progresso: Float, eta: Long) {
        val agora = System.currentTimeMillis()
        if (agora - ultimoAviso < 700) return
        ultimoAviso = agora
        val pct = progresso.coerceIn(0f, 100f).toInt()
        setProgressAsync(
            Data.Builder()
                .putInt(CHAVE_PROGRESSO, pct)
                .putLong(CHAVE_ETA, eta)
                .putString(CHAVE_TITULO, titulo)
                .putString(CHAVE_CAPA, capa)
                .build()
        )
        val texto = if (pct >= 100) "Juntando áudio e vídeo…" else "$pct%" + (if (eta > 0) " · falta ${eta}s" else "")
        setForegroundAsync(infoPrimeiroPlano(texto, pct, pct <= 0))
    }

    private fun infoPrimeiroPlano(texto: String, pct: Int, indefinido: Boolean): ForegroundInfo {
        val cancelar = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val n = NotificationCompat.Builder(applicationContext, CANAL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setContentTitle(titulo ?: "Baixando")
            .setContentText(texto)
            .setProgress(100, pct, indefinido)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(abrirApp())
            .addAction(0, "Cancelar", cancelar)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificacaoId, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificacaoId, n)
        }
    }

    private fun abrirApp(): PendingIntent = PendingIntent.getActivity(
        applicationContext, 0,
        Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun avisarPronto(nome: String, uri: Uri, soAudio: Boolean) {
        val abrir = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, if (soAudio) "audio/*" else "video/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(
            applicationContext, notificacaoId, abrir,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(applicationContext, CANAL_PRONTOS)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setContentTitle(if (soAudio) "Áudio salvo" else "Vídeo salvo")
            .setContentText(nome)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(notificacaoId + 1, n) } // sem permissão de notificação: só não avisa
    }
}

private fun tipoMime(arquivo: File) = when (arquivo.extension.lowercase()) {
    "mp3" -> "audio/mpeg"
    "m4a" -> "audio/mp4"
    "opus", "ogg" -> "audio/ogg"
    "webm" -> "video/webm"
    "mkv" -> "video/x-matroska"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    else -> "video/mp4"
}

/** Copia para Filmes/Salvaí (vídeo) ou Música/Salvaí (áudio): aparece na galeria e no player. */
private suspend fun salvarNaGaleria(contexto: Context, arquivo: File, audio: Boolean): Uri =
    withContext(Dispatchers.IO) {
        val mime = tipoMime(arquivo)
        val pastaPublica = if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val colecao = if (audio) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val valores = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, arquivo.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$pastaPublica/Salvaí")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val r = contexto.contentResolver
            val uri = r.insert(colecao, valores) ?: error("Não foi possível criar o arquivo na galeria.")
            try {
                r.openOutputStream(uri)!!.use { saida -> arquivo.inputStream().use { it.copyTo(saida) } }
                r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Throwable) {
                r.delete(uri, null, null)
                throw e
            }
            uri
        } else {
            @Suppress("DEPRECATION")
            val destino = File(Environment.getExternalStoragePublicDirectory(pastaPublica), "Salvaí")
                .apply { mkdirs() }
                .let { File(it, arquivo.name) }
            arquivo.copyTo(destino, overwrite = true)
            suspendCancellableCoroutine { cont ->
                MediaScannerConnection.scanFile(contexto, arrayOf(destino.absolutePath), arrayOf(mime)) { _, uri ->
                    cont.resume(uri ?: Uri.fromFile(destino))
                }
            }
        }
    }

/** Erros em que tentar de novo não muda nada: link errado, conteúdo privado, sem internet. */
private fun naoAdiantaTentar(e: Throwable): Boolean {
    val t = e.message ?: return false
    return listOf("Unsupported URL", "404", "Private video", "Unable to resolve host", "No space", "truncated")
        .any { it in t }
}

/** Traduz os erros mais comuns do yt-dlp para algo que dá para entender. */
fun mensagemDeErro(e: Throwable): String {
    val t = (e.message ?: e.toString())
    return when {
        "Sign in to confirm" in t || "not a bot" in t ->
            "O YouTube desconfiou que é um robô. Tente de novo daqui a pouco ou troque de rede (Wi-Fi ↔ dados)."
        "Unsupported URL" in t || "404" in t || "Unable to download webpage" in t ->
            "Não achei um vídeo nesse link."
        "Private" in t || "private" in t -> "Esse conteúdo é privado."
        "login" in t.lowercase() || "cookies" in t.lowercase() ->
            "O site pediu login para esse conteúdo. Tente atualizar o motor; se continuar, ele só abre logado."
        "truncated" in t || "Incomplete YouTube ID" in t || "unavailable" in t.lowercase() ||
            "not available" in t.lowercase() || "removed" in t.lowercase() || "does not exist" in t ->
            "Esse vídeo não existe ou foi removido. Se o link veio de um print, confira as letras."
        "Unable to resolve host" in t || "Network" in t || "timed out" in t -> "Sem conexão com a internet."
        "No space" in t -> "Sem espaço no celular."
        else -> t.lineSequence().lastOrNull { it.contains("ERROR") }?.substringAfter("ERROR:")?.trim()
            ?.take(160) ?: "Não deu certo. Atualize o motor e tente de novo."
    }
}
