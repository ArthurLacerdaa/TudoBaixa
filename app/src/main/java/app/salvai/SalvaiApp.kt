package app.salvai

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class SalvaiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        criarCanais(this)
        Motor.preparar(this)
    }
}

/**
 * O "motor" é o yt-dlp (com Python e ffmpeg embutidos) rodando no próprio celular.
 * Na primeira vez ele descompacta os arquivos, o que leva alguns segundos.
 */
object Motor {
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pronto = CompletableDeferred<Unit>()

    fun preparar(contexto: Context) {
        escopo.launch {
            try {
                YoutubeDL.getInstance().init(contexto)
                FFmpeg.getInstance().init(contexto)
                pronto.complete(Unit)
                atualizarSeAntigo(contexto)
            } catch (e: Throwable) {
                pronto.completeExceptionally(e)
            }
        }
    }

    suspend fun esperar() = pronto.await()

    fun versao(contexto: Context): String? =
        if (pronto.isCompleted && !pronto.isCancelled) YoutubeDL.getInstance().versionName(contexto) else null

    private val trava = Mutex()

    /**
     * O YouTube muda quase toda semana e a versão do yt-dlp que vem no APK envelhece.
     * Atualiza sozinho uma vez por dia, em segundo plano. Sem internet, tenta na próxima.
     */
    private suspend fun atualizarSeAntigo(contexto: Context) {
        val prefs = contexto.getSharedPreferences("motor", Context.MODE_PRIVATE)
        val ultima = prefs.getLong("ultima_atualizacao", 0L)
        if (System.currentTimeMillis() - ultima < 24 * 60 * 60 * 1000L) return
        runCatching { atualizar(contexto) }.onSuccess {
            prefs.edit().putLong("ultima_atualizacao", System.currentTimeMillis()).apply()
        }
    }

    /**
     * Baixa a versão mais nova do yt-dlp: os sites mudam e o motor precisa acompanhar.
     *
     * Não usa a API do GitHub (como a biblioteca faz): ela limita a 60 consultas por hora por IP,
     * e na internet do celular muita gente divide o mesmo IP, então a atualização vivia falhando.
     * O link "releases/latest/download" não tem esse limite e o redirecionamento diz a versão.
     */
    suspend fun atualizar(contexto: Context): String = withContext(Dispatchers.IO) {
        esperar()
        trava.withLock { atualizarDireto(contexto.applicationContext) }
    }

    private const val ULTIMA = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"

    private fun atualizarDireto(contexto: Context): String {
        val versaoNova = versaoMaisNova()
        val atual = YoutubeDL.getInstance().versionName(contexto)
        if (versaoNova == atual) return "O motor já está na versão mais nova ($atual)"

        val pasta = File(contexto.noBackupFilesDir, "${YoutubeDL.baseName}/${YoutubeDL.ytdlpDirName}")
        val arquivo = File(pasta, YoutubeDL.ytdlpBin)
        val novo = File(contexto.cacheDir, "yt-dlp.novo")
        val reserva = File(contexto.cacheDir, "yt-dlp.reserva")
        baixarArquivo("https://github.com/yt-dlp/yt-dlp/releases/download/$versaoNova/yt-dlp", novo)
        if (novo.length() < 1_000_000) throw IllegalStateException("O arquivo do motor veio incompleto.")

        pasta.mkdirs()
        if (arquivo.exists()) arquivo.copyTo(reserva, overwrite = true)
        novo.copyTo(arquivo, overwrite = true)
        novo.delete()

        // Confere se a versão nova roda no Python que vem no app; se não rodar, volta a anterior
        val funciona = runCatching {
            YoutubeDL.getInstance().execute(YoutubeDLRequest(emptyList<String>()).addOption("--version"))
                .out.trim() == versaoNova
        }.getOrDefault(false)
        if (!funciona) {
            if (reserva.exists()) reserva.copyTo(arquivo, overwrite = true)
            throw IllegalStateException("A versão $versaoNova do motor não rodou neste aparelho; mantive a anterior.")
        }
        reserva.delete()
        // Mesmo lugar onde a biblioteca guarda a versão, para versionName() continuar certo
        contexto.getSharedPreferences(YoutubeDL.baseName, Context.MODE_PRIVATE).edit()
            .putString("dlpVersion", versaoNova).putString("dlpVersionName", versaoNova).apply()
        return "Motor atualizado para a versão $versaoNova"
    }

    /** Lê a versão pelo redirecionamento: …/releases/download/2026.12.06/yt-dlp */
    private fun versaoMaisNova(): String {
        val con = (URL(ULTIMA).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = "HEAD"
            connectTimeout = 15_000
            readTimeout = 15_000
        }
        try {
            val destino = con.getHeaderField("Location")
                ?: throw IllegalStateException("O GitHub não respondeu (código ${con.responseCode}).")
            return Regex("/download/([^/]+)/").find(destino)?.groupValues?.get(1)
                ?: throw IllegalStateException("Não entendi a versão em $destino")
        } finally {
            con.disconnect()
        }
    }

    private fun baixarArquivo(url: String, destino: File) {
        val con = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 60_000
        }
        try {
            if (con.responseCode !in 200..299) throw IllegalStateException("Download do motor falhou (código ${con.responseCode}).")
            con.inputStream.use { entrada -> destino.outputStream().use { entrada.copyTo(it) } }
        } finally {
            con.disconnect()
        }
    }
}

const val CANAL_DOWNLOADS = "downloads"
const val CANAL_PRONTOS = "prontos"

private fun criarCanais(contexto: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = contexto.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(
        NotificationChannel(CANAL_DOWNLOADS, "Baixando", NotificationManager.IMPORTANCE_LOW)
    )
    nm.createNotificationChannel(
        NotificationChannel(CANAL_PRONTOS, "Downloads prontos", NotificationManager.IMPORTANCE_DEFAULT)
    )
}
