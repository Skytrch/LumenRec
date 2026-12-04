package com.lumenrec.ui

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lumenrec.data.AppSettings
import com.lumenrec.data.SettingsStore
import com.lumenrec.device.DeviceProfile
import com.lumenrec.recorder.FloatingButtonService
import kotlin.math.roundToInt

data class Opt<T>(val label: String, val value: T, val reason: String? = null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChipGroup(title: String, opts: List<Opt<T>>, selected: T, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            opts.forEach {
                FilterChip(selected = it.value == selected, onClick = { onSelect(it.value) }, enabled = it.reason == null, label = { Text(it.label) })
            }
        }
        opts.filter { it.reason != null }.forEach {
            Text("${it.label}: indisponível — ${it.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange)
    }
}

@Composable
fun SettingsScreen(s: AppSettings) {
    val ctx = LocalContext.current
    val screen = remember { DeviceProfile.screen(ctx) }
    val enc = remember(s.codec) { DeviceProfile.encoder(DeviceProfile.mimeFor(s.codec)) }
    val hevc = remember { DeviceProfile.encoder("video/hevc") }
    val avc = remember { DeviceProfile.encoder("video/avc") }
    val upd = SettingsStore::update

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Configurações avançadas", style = MaterialTheme.typography.headlineSmall)

        ChipGroup("Resolução (lado menor)",
            listOf(720 to "720p", 1080 to "1080p", 1440 to "1440p", 2160 to "4K").map { (v, l) ->
                Opt(l, v, DeviceProfile.resolutionIssue(screen, enc, v))
            }, s.shortSide) { v -> upd { it.copy(shortSide = v) } }

        ChipGroup("Taxa de quadros",
            listOf(30, 60, 90, 120).map { Opt("$it FPS", it, DeviceProfile.fpsIssue(screen, enc, it, s.shortSide)) },
            s.fps) { v -> upd { it.copy(fps = v) } }

        val maxMbps = DeviceProfile.maxBitrateMbps(enc)
        Column {
            Text("Bitrate: ${s.bitrateMbps.coerceAtMost(maxMbps)} Mbps", fontWeight = FontWeight.SemiBold)
            Slider(
                value = s.bitrateMbps.coerceAtMost(maxMbps).toFloat(),
                onValueChange = { v -> upd { it.copy(bitrateMbps = v.roundToInt()) } },
                valueRange = 5f..maxMbps.coerceAtLeast(6).toFloat(),
            )
            Text("Máximo suportado por este encoder: $maxMbps Mbps", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        ChipGroup("Codec",
            listOf(
                Opt("H.264 (AVC)", "avc", if (avc == null) "sem encoder" else null),
                Opt("H.265 (HEVC)", "hevc", if (hevc == null) "este aparelho não tem encoder HEVC" else null),
            ), s.codec) { v -> upd { it.copy(codec = v) } }
        enc?.let { Text("Encoder: ${it.name} (${if (it.hardware) "hardware" else "software"})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        ChipGroup("Orientação", listOf(Opt("Automática", 0), Opt("Retrato", 1), Opt("Paisagem", 2)), s.orientation) { v -> upd { it.copy(orientation = v) } }
        Text("Automática usa a orientação da tela no instante em que a gravação começa. Em modo manual, use a mesma orientação do app/jogo gravado.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SwitchRow("Áudio interno", "Captura o som do aparelho. Apps que bloqueiam captura (DRM, alguns jogos) saem mudos.", s.internalAudio) { v -> upd { it.copy(internalAudio = v) } }
        SwitchRow("Microfone", "Pode ser usado junto com o áudio interno.", s.mic) { v -> upd { it.copy(mic = v) } }
        ChipGroup("Qualidade do áudio (AAC)", listOf(96, 128, 192, 256).map { Opt("$it kbps", it) }, s.audioKbps) { v -> upd { it.copy(audioKbps = v) } }
        ChipGroup("Contagem regressiva", listOf(0, 3, 5, 10).map { Opt(if (it == 0) "Nenhuma" else "${it}s", it) }, s.countdown) { v -> upd { it.copy(countdown = v) } }

        val nm = ctx.getSystemService(NotificationManager::class.java)
        SwitchRow("Silenciar notificações ao gravar", "Usa o modo Não Perturbe (exige acesso especial). O Android não permite ocultar notificações de outra forma.", s.muteNotifications) { v ->
            if (v && !nm.isNotificationPolicyAccessGranted) ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            upd { it.copy(muteNotifications = v) }
        }

        SwitchRow("Botão flutuante", "Exibe o mascote sobre outros apps. Exige permissão de sobreposição.", s.floatingButton) { v ->
            if (v && !Settings.canDrawOverlays(ctx))
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            upd { it.copy(floatingButton = v) }
            FloatingButtonService.sync(ctx)
        }

        OutlinedTextField(
            value = s.folder, onValueChange = { v -> upd { it.copy(folder = v.take(40)) } },
            label = { Text("Subpasta em Movies/") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Text("Os vídeos são salvos em Movies/<subpasta> (armazenamento compartilhado, sem permissão extra).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
