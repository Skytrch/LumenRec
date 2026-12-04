package com.lumenrec.device

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Environment
import android.os.StatFs
import android.view.Display
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Consulta as capacidades REAIS do aparelho. Nada é simulado. */
object DeviceProfile {
    data class Encoder(
        val name: String,
        val mime: String,
        val hardware: Boolean,
        val caps: MediaCodecInfo.VideoCapabilities,
    )

    data class Screen(val shortSide: Int, val longSide: Int, val refreshHz: Float, val dpi: Int, val portrait: Boolean)

    fun mimeFor(codec: String) = if (codec == "hevc") "video/hevc" else "video/avc"

    fun screen(ctx: Context): Screen {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val b = wm.maximumWindowMetrics.bounds
        val d = ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        return Screen(
            min(b.width(), b.height()), max(b.width(), b.height()), d.refreshRate,
            ctx.resources.displayMetrics.densityDpi, b.height() >= b.width(),
        )
    }

    fun encoder(mime: String): Encoder? {
        val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
            info.isEncoder && !info.isAlias && info.supportedTypes.any { it.equals(mime, true) }
        }
        val best = infos.sortedWith(
            compareByDescending<MediaCodecInfo> { it.isHardwareAccelerated && !it.isSoftwareOnly }
        ).firstOrNull() ?: return null
        val caps = best.getCapabilitiesForType(mime).videoCapabilities ?: return null
        return Encoder(best.name, mime, best.isHardwareAccelerated && !best.isSoftwareOnly, caps)
    }

    private fun roundTo(v: Int, a: Int) = max(a, ((v + a / 2) / a) * a)

    /** Tamanho de saída para o lado menor desejado, mantendo a proporção da tela e alinhado ao encoder. */
    fun sizeFor(enc: Encoder, screen: Screen, shortTarget: Int, portrait: Boolean): Pair<Int, Int> {
        val align = max(2, max(enc.caps.widthAlignment, enc.caps.heightAlignment))
        val ratio = screen.longSide.toDouble() / screen.shortSide
        val s = roundTo(shortTarget, align)
        val l = roundTo((shortTarget * ratio).roundToInt(), align)
        return if (portrait) s to l else l to s
    }

    fun resolutionIssue(screen: Screen, enc: Encoder?, shortTarget: Int): String? {
        if (enc == null) return "nenhum encoder disponível"
        if (shortTarget > screen.shortSide + 8)
            return "a tela tem ${screen.shortSide}px no lado menor; ampliar não seria uma gravação real"
        val (w, h) = sizeFor(enc, screen, shortTarget, true)
        if (!runCatching { enc.caps.isSizeSupported(w, h) }.getOrDefault(false))
            return "o encoder não suporta ${w}x$h"
        return null
    }

    fun fpsIssue(screen: Screen, enc: Encoder?, fps: Int, shortTarget: Int): String? {
        if (enc == null) return "nenhum encoder disponível"
        if (fps > screen.refreshHz.roundToInt() + 1)
            return "a tela atual roda a ${screen.refreshHz.roundToInt()} Hz"
        val (w, h) = sizeFor(enc, screen, min(shortTarget, screen.shortSide), true)
        val ok = runCatching { enc.caps.areSizeAndRateSupported(w, h, fps.toDouble()) }.getOrDefault(false)
        return if (ok) null else "o encoder não sustenta $fps fps em ${w}x$h"
    }

    fun maxBitrateMbps(enc: Encoder?): Int = ((enc?.caps?.bitrateRange?.upper ?: 80_000_000) / 1_000_000).coerceIn(5, 80)

    fun freeBytes(): Long = StatFs(Environment.getExternalStorageDirectory().path).availableBytes

    /** Estimativa de bytes para [seconds] de gravação. */
    fun estimateBytes(mbps: Int, audioKbps: Int, seconds: Int): Long =
        ((mbps * 1_000_000L + audioKbps * 1000L) / 8) * seconds
}
