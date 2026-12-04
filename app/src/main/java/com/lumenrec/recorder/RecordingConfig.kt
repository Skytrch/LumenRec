package com.lumenrec.recorder

import android.content.Context
import com.lumenrec.data.AppSettings
import com.lumenrec.device.DeviceProfile

data class RecordingConfig(
    val width: Int,
    val height: Int,
    val dpi: Int,
    val fps: Int,
    val bitrate: Int,
    val mime: String,
    val encoderName: String,
    val internalAudio: Boolean,
    val mic: Boolean,
    val audioKbps: Int,
) {
    val audioLabel: String
        get() = when {
            internalAudio && mic -> "interno+mic"
            internalAudio -> "interno"
            mic -> "mic"
            else -> "sem áudio"
        }
}

object ConfigBuilder {
    /** Valida as opções contra o hardware real. Falha com mensagem clara em vez de "simular" algo. */
    fun build(ctx: Context, s: AppSettings, audioGranted: Boolean): Result<RecordingConfig> {
        val screen = DeviceProfile.screen(ctx)
        val enc = DeviceProfile.encoder(DeviceProfile.mimeFor(s.codec))
            ?: return Result.failure(IllegalStateException("Este aparelho não tem encoder ${if (s.codec == "hevc") "H.265" else "H.264"}."))

        DeviceProfile.resolutionIssue(screen, enc, s.shortSide)?.let {
            return Result.failure(IllegalStateException("Resolução ${s.shortSide}p indisponível: $it."))
        }
        DeviceProfile.fpsIssue(screen, enc, s.fps, s.shortSide)?.let {
            return Result.failure(IllegalStateException("${s.fps} FPS indisponível: $it."))
        }
        val portrait = when (s.orientation) { 1 -> true; 2 -> false; else -> screen.portrait }
        val (w, h) = DeviceProfile.sizeFor(enc, screen, s.shortSide, portrait)
        val maxBps = enc.caps.bitrateRange.upper
        val bps = (s.bitrateMbps * 1_000_000L).coerceAtMost(maxBps.toLong()).toInt()
        return Result.success(
            RecordingConfig(
                w, h, screen.dpi, s.fps, bps, enc.mime, enc.name,
                internalAudio = s.internalAudio && audioGranted,
                mic = s.mic && audioGranted,
                audioKbps = s.audioKbps,
            )
        )
    }
}
