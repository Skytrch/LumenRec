package com.lumenrec.device

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import com.lumenrec.data.AppSettings
import com.lumenrec.data.RecordingsRepository
import kotlin.math.roundToInt

enum class Level { OK, WARN, BAD }
data class DiagItem(val label: String, val value: String, val level: Level)

object Diagnostics {
    fun run(ctx: Context, s: AppSettings): List<DiagItem> {
        val out = ArrayList<DiagItem>()
        val screen = DeviceProfile.screen(ctx)
        out += DiagItem("Tela", "${screen.shortSide}x${screen.longSide} · ${screen.refreshHz.roundToInt()} Hz", Level.OK)

        for ((codec, label) in listOf("avc" to "H.264", "hevc" to "H.265/HEVC")) {
            val e = DeviceProfile.encoder(DeviceProfile.mimeFor(codec))
            out += when {
                e == null -> DiagItem("Encoder $label", "não disponível", if (codec == "avc") Level.BAD else Level.WARN)
                e.hardware -> DiagItem("Encoder $label", "hardware (${e.name})", Level.OK)
                else -> DiagItem("Encoder $label", "somente software (${e.name})", Level.WARN)
            }
        }

        val enc = DeviceProfile.encoder(DeviceProfile.mimeFor(s.codec))
        if (enc != null) {
            val tgt = minOf(2160, screen.shortSide)
            val (w, h) = DeviceProfile.sizeFor(enc, screen, tgt, true)
            val maxFps = runCatching { enc.caps.getSupportedFrameRatesFor(w, h).upper.toInt() }.getOrNull()
            out += DiagItem("Máx. resolução real", "${w}x$h", Level.OK)
            out += DiagItem("Máx. FPS nessa resolução", maxFps?.toString() ?: "n/d", if (maxFps != null && maxFps >= 60) Level.OK else Level.WARN)
            out += DiagItem("Bitrate máx. do encoder", "${DeviceProfile.maxBitrateMbps(enc)} Mbps", Level.OK)
        }

        val free = DeviceProfile.freeBytes()
        val need10 = DeviceProfile.estimateBytes(s.bitrateMbps, s.audioKbps, 600)
        out += DiagItem(
            "Espaço livre", "${RecordingsRepository.formatBytes(free)} (10 min ≈ ${RecordingsRepository.formatBytes(need10)})",
            if (free < need10 * 2) Level.BAD else if (free < need10 * 6) Level.WARN else Level.OK,
        )

        val bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (bat != null) {
            val lvl = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val temp = bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            val plugged = bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            out += DiagItem("Bateria", "$lvl%${if (plugged) " (carregando)" else ""}", if (lvl < 20 && !plugged) Level.WARN else Level.OK)
            out += DiagItem("Temperatura da bateria", "%.1f °C".format(temp), if (temp >= 42) Level.BAD else if (temp >= 38) Level.WARN else Level.OK)
        }

        val pm = ctx.getSystemService(PowerManager::class.java)
        val th = pm.currentThermalStatus
        out += DiagItem(
            "Estado térmico", listOf("normal", "leve", "moderado", "severo", "crítico", "emergência", "desligamento").getOrElse(th) { "?" },
            if (th >= 3) Level.BAD else if (th >= 2) Level.WARN else Level.OK,
        )
        out += DiagItem("Economia de energia", if (pm.isPowerSaveMode) "ativa (reduz desempenho)" else "desativada", if (pm.isPowerSaveMode) Level.WARN else Level.OK)

        val mi = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
        out += DiagItem("RAM livre", "${mi.availMem shr 20} MB de ${mi.totalMem shr 20} MB", if (mi.lowMemory) Level.BAD else if (mi.availMem < 1500L shl 20) Level.WARN else Level.OK)
        return out
    }
}
