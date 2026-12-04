package com.lumenrec.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lumenrec.data.AppSettings
import com.lumenrec.data.SettingsStore
import com.lumenrec.recorder.FloatingButtonService
import com.lumenrec.recorder.Phase

@Composable
fun CustomizeScreen(s: AppSettings) {
    val ctx = LocalContext.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Personalizar mascote", style = MaterialTheme.typography.headlineSmall)
        MascotCard(s.mascotName, Phase.IDLE, 0, s.glow, Accents[s.accent.coerceIn(0, Accents.lastIndex)].first, s.tips, s.reactions)

        OutlinedTextField(
            value = s.mascotName, onValueChange = { v -> SettingsStore.update { it.copy(mascotName = v.take(16)) } },
            label = { Text("Nome") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        ChipGroup("Cor do brilho", Accents.mapIndexed { i, (_, n) -> Opt(n, i) }, s.accent) { v ->
            SettingsStore.update { it.copy(accent = v) }; FloatingButtonService.sync(ctx)
        }
        Column {
            Text("Intensidade do brilho", fontWeight = FontWeight.SemiBold)
            Slider(s.glow, { v -> SettingsStore.update { it.copy(glow = v) } }, valueRange = 0f..1f)
        }
        ChipGroup("Tamanho do botão flutuante", listOf(48, 64, 80).map { Opt("${it}dp", it) }, s.floatSizeDp) { v ->
            SettingsStore.update { it.copy(floatSizeDp = v) }; FloatingButtonService.sync(ctx)
        }
        SwitchRow("Dicas do mascote", "Mostra dicas de gravação na tela inicial.", s.tips) { v -> SettingsStore.update { it.copy(tips = v) } }
        SwitchRow("Reações ao toque", "Toque no mascote para vê-lo reagir.", s.reactions) { v -> SettingsStore.update { it.copy(reactions = v) } }
        Text(
            "O mascote usa a arte enviada como referência; as “expressões” são estados (calmo, focado, em pausa, orgulhoso) combinando brilho, cor, movimento e mensagem.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
