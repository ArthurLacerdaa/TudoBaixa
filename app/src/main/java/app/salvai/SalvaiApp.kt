package app.salvai

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
            } catch (e: Throwable) {
                pronto.completeExceptionally(e)
            }
        }
    }

    suspend fun esperar() = pronto.await()

    fun versao(contexto: Context): String? =
        if (pronto.isCompleted && !pronto.isCancelled) YoutubeDL.getInstance().versionName(contexto) else null

    /** Baixa a versão mais nova do yt-dlp: os sites mudam e o motor precisa acompanhar. */
    suspend fun atualizar(contexto: Context): String = withContext(Dispatchers.IO) {
        esperar()
        val status = YoutubeDL.getInstance().updateYoutubeDL(contexto, YoutubeDL.UpdateChannel.STABLE)
        val versao = YoutubeDL.getInstance().versionName(contexto) ?: "?"
        if (status == YoutubeDL.UpdateStatus.DONE) "Motor atualizado para a versão $versao"
        else "O motor já está na versão mais nova ($versao)"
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
