package com.lumenrec.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumenrec.data.AppSettings
import com.lumenrec.data.RecordingsRepository
import com.lumenrec.device.DeviceProfile
import com.lumenrec.device.DiagItem
import com.lumenrec.device.Diagnostics
import com.lumenrec.device.Level
import com.lumenrec.recorder.Phase
import com.lumenrec.recorder.RecUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    ui: RecUi, s: AppSettings, accent: Color,
    onStart: () -> Unit, onPause: () -> Unit, onResume: () -> Unit, onStop: () -> Unit,
) {
    val ctx = LocalContext.current
    var showDiag by remember { mutableStateOf(false) }
    val rec = Color(0xFFFF4D6D)

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MascotCard(s.mascotName, ui.phase, ui.savedTick, s.glow, accent, s.tips, s.reactions)

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val t = "%02d:%02d".format(ui.elapsedMs / 60000, ui.elapsedMs / 1000 % 60)
                Text(
                    if (ui.phase == Phase.COUNTDOWN) "${ui.countdown}" else t,
                    fontSize = 54.sp, fontWeight = FontWeight.Bold,
                    color = if (ui.phase == Phase.RECORDING) rec else MaterialTheme.colorScheme.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Speed, null, tint = accent)
                    Text(
                        if (ui.phase == Phase.RECORDING) "${ui.fps} FPS (medido)" else "FPS alvo: ${s.fps}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when (ui.phase) {
                    Phase.IDLE -> Button(
                        onClick = onStart, modifier = Modifier.fillMaxWidth().height(56.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = rec, contentColor = Color.White),
                    ) { Icon(Icons.Filled.FiberManualRecord, null); Spacer(Modifier.size(8.dp)); Text("Gravar", fontSize = 18.sp) }

                    Phase.COUNTDOWN -> OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Cancelar") }

                    Phase.RECORDING, Phase.PAUSED -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        FilledIconButton(
                            onClick = if (ui.phase == Phase.RECORDING) onPause else onResume,
                            modifier = Modifier.size(64.dp), shape = CircleShape,
                        ) { Icon(if (ui.phase == Phase.RECORDING) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Pausar/continuar") }
                        FilledIconButton(
                            onClick = onStop, modifier = Modifier.size(64.dp), shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = rec, contentColor = Color.White),
                        ) { Icon(Icons.Filled.Stop, "Parar") }
                    }
                }
                ui.message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = {}, label = { Text("${s.shortSide}p") })
            AssistChip(onClick = {}, label = { Text("${s.fps} fps") })
            AssistChip(onClick = {}, label = { Text("${s.bitrateMbps} Mbps") })
            AssistChip(onClick = {}, label = { Text(if (s.codec == "hevc") "H.265" else "H.264") })
            AssistChip(onClick = {}, label = { Text(when { s.internalAudio && s.mic -> "Áudio interno+mic"; s.internalAudio -> "Áudio interno"; s.mic -> "Microfone"; else -> "Sem áudio" }) })
        }

        val free = remember(ui.phase, ui.savedTick) { DeviceProfile.freeBytes() }
        val perMin = DeviceProfile.estimateBytes(s.bitrateMbps, s.audioKbps, 60)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Armazenamento", fontWeight = FontWeight.SemiBold)
                Text("Livre: ${RecordingsRepository.formatBytes(free)}")
                Text("≈ ${RecordingsRepository.formatBytes(perMin)} por minuto · cabem ≈ ${(free / perMin)} min")
            }
        }
        OutlinedButton(onClick = { showDiag = true }, modifier = Modifier.fillMaxWidth()) { Text("Diagnóstico e teste de compatibilidade") }
        Spacer(Modifier.height(8.dp))
    }

    if (showDiag) DiagnosticsDialog(ctx, s) { showDiag = false }
}

@Composable
private fun DiagnosticsDialog(ctx: Context, s: AppSettings, onClose: () -> Unit) {
    var items by remember { mutableStateOf<List<DiagItem>?>(null) }
    LaunchedEffect(Unit) { items = withContext(Dispatchers.Default) { Diagnostics.run(ctx, s) } }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Fechar") } },
        title = { Text("Diagnóstico do aparelho") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (items == null) Text("Analisando…")
                items?.forEach {
                    val c = when (it.level) { Level.OK -> Color(0xFF7CE0A3); Level.WARN -> Color(0xFFFFC857); Level.BAD -> Color(0xFFFF6B8A) }
                    Column {
                        Text(it.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(it.value, color = c)
                    }
                }
            }
        },
    )
}
