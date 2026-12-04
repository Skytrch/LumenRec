package com.lumenrec.recorder

import android.Manifest
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.app.Service
import androidx.core.content.IntentCompat
import com.lumenrec.data.RecordingsRepository
import com.lumenrec.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScreenRecorderService : Service() {
    companion object {
        const val ACTION_START = "com.lumenrec.START"
        const val ACTION_PAUSE = "com.lumenrec.PAUSE"
        const val ACTION_RESUME = "com.lumenrec.RESUME"
        const val ACTION_STOP = "com.lumenrec.STOP"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"

        fun startIntent(ctx: Context, code: Int, data: Intent) =
            Intent(ctx, ScreenRecorderService::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, data)

        fun controlIntent(ctx: Context, action: String) =
            Intent(ctx, ScreenRecorderService::class.java).setAction(action)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var sessionJob: Job? = null
    private var projection: MediaProjection? = null
    private var encoder: ScreenEncoder? = null
    private var outUri: Uri? = null
    private var cfg: RecordingConfig? = null

    private var activeStartMs = 0L
    private var pausedAccumMs = 0L
    private var pauseBeganMs = 0L
    private var totalFrames = 0L
    private var prevFilter = -1

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> if (RecorderState.ui.value.phase == Phase.IDLE) begin(intent) else stopSelfIfIdle()
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_STOP -> stopSession()
        }
        return START_NOT_STICKY
    }

    private fun stopSelfIfIdle() { if (RecorderState.ui.value.phase == Phase.IDLE) stopSelf() }

    // ------------------------------------------------------------------ início
    private fun begin(intent: Intent) {
        val code = intent.getIntExtra(EXTRA_CODE, 0)
        val data = IntentCompat.getParcelableExtra(intent, EXTRA_DATA, Intent::class.java)
        val s = SettingsStore.get()
        val audioGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (s.mic && audioGranted && Build.VERSION.SDK_INT >= 30) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        startForeground(Notifications.REC_ID, Notifications.recording(this, "Preparando…", false, false), type)

        if (data == null) { fail("Permissão de captura não recebida."); return }

        sessionJob = scope.launch {
            var n = s.countdown
            while (n > 0) {
                RecorderState.update { it.copy(phase = Phase.COUNTDOWN, countdown = n, message = null) }
                notify("Começando em $n…", false)
                delay(1000); n--
            }
            val ok = withContext(Dispatchers.IO) { startCapture(code, data, audioGranted) }
            if (!ok) return@launch
            RecorderState.update { it.copy(phase = Phase.RECORDING, countdown = 0, elapsedMs = 0, fps = 0) }
            tickLoop()
        }
    }

    private fun startCapture(code: Int, data: Intent, audioGranted: Boolean): Boolean {
        val s = SettingsStore.get()
        var config = ConfigBuilder.build(this, s, audioGranted).getOrElse { fail(it.message ?: "Configuração inválida."); return false }

        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = try { mpm.getMediaProjection(code, data) } catch (e: Exception) { fail("Não foi possível iniciar a captura: ${e.message}"); return false }
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { scope.launch { stopSession() } }
        }, Handler(Looper.getMainLooper()))
        projection = proj

        if (s.muteNotifications) enableDnd()

        var warn: String? = if (!audioGranted && (s.internalAudio || s.mic)) "Permissão de áudio negada: gravando sem áudio." else null
        var attempt = 0
        while (true) {
            val (uri, pfd) = openOutput(s.folder) ?: run { fail("Não foi possível criar o arquivo de saída."); return false }
            val enc = ScreenEncoder(proj, config, pfd) { msg -> scope.launch { fail(msg, stopNow = true) } }
            try {
                enc.start()
                encoder = enc; outUri = uri; cfg = config
                activeStartMs = SystemClock.elapsedRealtime(); pausedAccumMs = 0; totalFrames = 0
                if (warn != null) RecorderState.update { it.copy(message = warn) }
                return true
            } catch (e: Exception) {
                runCatching { enc.stop() }
                contentResolver.delete(uri, null, null)
                if (attempt == 0 && (config.internalAudio || config.mic)) {
                    attempt++
                    config = config.copy(internalAudio = false, mic = false)
                    warn = "Áudio indisponível (${e.message}). Gravando somente vídeo."
                } else { fail("Falha ao iniciar o encoder: ${e.message}"); return false }
            }
        }
    }

    private fun openOutput(folder: String): Pair<Uri, ParcelFileDescriptor>? {
        val name = "Lumen_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        val sub = folder.trim().ifEmpty { "LumenRec" }.replace(Regex("[\\\\:*?\"<>|]"), "_")
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/$sub")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        val pfd = contentResolver.openFileDescriptor(uri, "w") ?: return null
        return uri to pfd
    }

    // ------------------------------------------------------------------ andamento
    private suspend fun tickLoop() {
        while (scope.isActive && encoder != null) {
            delay(1000)
            val enc = encoder ?: break
            val phase = RecorderState.ui.value.phase
            val frames = enc.framesEncoded.getAndSet(0)
            totalFrames += frames
            val elapsed = elapsedMs()
            val fps = if (phase == Phase.RECORDING) frames else 0
            RecorderState.update { it.copy(elapsedMs = elapsed, fps = fps) }
            val t = "%02d:%02d".format(elapsed / 60000, elapsed / 1000 % 60)
            notify(if (phase == Phase.PAUSED) "Pausado · $t" else "Gravando · $t · $fps fps", phase == Phase.PAUSED)
        }
    }

    private fun elapsedMs(): Long {
        val now = if (pauseBeganMs > 0) pauseBeganMs else SystemClock.elapsedRealtime()
        return now - activeStartMs - pausedAccumMs
    }

    private fun pause() {
        if (RecorderState.ui.value.phase != Phase.RECORDING) return
        encoder?.pause(); pauseBeganMs = SystemClock.elapsedRealtime()
        RecorderState.update { it.copy(phase = Phase.PAUSED, fps = 0) }
        notify("Pausado", true)
    }

    private fun resume() {
        if (RecorderState.ui.value.phase != Phase.PAUSED) return
        pausedAccumMs += SystemClock.elapsedRealtime() - pauseBeganMs; pauseBeganMs = 0
        encoder?.resume()
        RecorderState.update { it.copy(phase = Phase.RECORDING) }
        notify("Gravando", false)
    }

    // ------------------------------------------------------------------ fim
    @Synchronized
    private fun stopSession() {
        if (RecorderState.ui.value.phase == Phase.IDLE && encoder == null) { cleanupService(); return }
        val enc = encoder; val uri = outUri; val c = cfg
        val seconds = (elapsedMs() / 1000f).coerceAtLeast(1f)
        val frames = totalFrames + (enc?.framesEncoded?.get() ?: 0)
        sessionJob?.cancel()
        encoder = null; outUri = null; cfg = null
        scope.launch(Dispatchers.IO) {
            runCatching { enc?.stop() }
            runCatching { projection?.stop() }; projection = null
            if (uri != null) {
                contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                if (c != null) {
                    val id = android.content.ContentUris.parseId(uri)
                    RecordingsRepository.saveMeta(applicationContext, id, c.fps, c.bitrate / 1_000_000, c.mime.removePrefix("video/"), frames / seconds, c.audioLabel)
                }
            }
            restoreDnd()
            pauseBeganMs = 0
            RecorderState.update { it.copy(phase = Phase.IDLE, countdown = 0, fps = 0, lastSaved = uri ?: it.lastSaved, savedTick = if (uri != null) it.savedTick + 1 else it.savedTick) }
            withContext(Dispatchers.Main) { cleanupService() }
        }
    }

    private fun fail(msg: String, stopNow: Boolean = false) {
        RecorderState.update { it.copy(message = msg) }
        if (stopNow && encoder != null) { stopSession(); return }
        sessionJob?.cancel()
        runCatching { projection?.stop() }; projection = null
        restoreDnd()
        RecorderState.update { it.copy(phase = Phase.IDLE, countdown = 0, fps = 0) }
        cleanupService()
    }

    private fun cleanupService() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notify(text: String, paused: Boolean) {
        getSystemService(NotificationManager::class.java)
            .notify(Notifications.REC_ID, Notifications.recording(this, text, paused, RecorderState.ui.value.phase != Phase.COUNTDOWN))
    }

    private fun enableDnd() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.isNotificationPolicyAccessGranted) {
            prevFilter = nm.currentInterruptionFilter
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        }
    }

    private fun restoreDnd() {
        if (prevFilter >= 0) {
            runCatching { getSystemService(NotificationManager::class.java).setInterruptionFilter(prevFilter) }
            prevFilter = -1
        }
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { encoder?.stop() }
        restoreDnd()
        super.onDestroy()
    }
}
