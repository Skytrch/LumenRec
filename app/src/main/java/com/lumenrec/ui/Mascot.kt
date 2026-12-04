package com.lumenrec.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.lumenrec.R
import com.lumenrec.recorder.Phase
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Mood(val label: String) {
    CALM("calmo"), FOCUS("focado"), WAIT("em pausa"), PROUD("orgulhoso"), READY("pronto")
}

private val tips = listOf(
    "Dica: ative o Não Perturbe para uma gravação sem notificações.",
    "Dica: 60 FPS com 16–24 Mbps é o ponto doce para a maioria dos jogos.",
    "Dica: aqueça o aparelho menos — resolução menor também esfria.",
    "Dica: HEVC gera arquivos menores no mesmo bitrate.",
    "Dica: arraste o botão flutuante para um canto; ele fica translúcido ao gravar.",
    "Dica: rode o Diagnóstico antes de sessões longas.",
)
private val poke = listOf(
    "Ei! Eu vejo tudo, mas só gravo quando você mandar.",
    "Pronto quando você estiver.",
    "Foco. A próxima jogada é lendária.",
    "Cuidado com a luz, ela me acorda.",
)

@Composable
fun MascotCard(
    name: String, phase: Phase, savedTick: Int, glow: Float, accent: Color,
    tipsOn: Boolean, reactionsOn: Boolean, modifier: Modifier = Modifier,
) {
    var msg by remember { mutableStateOf("Oi, eu sou $name.") }
    var mood by remember { mutableStateOf(Mood.READY) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var finishedFlash by remember { mutableStateOf(false) }

    LaunchedEffect(savedTick) {
        if (savedTick > 0) { finishedFlash = true; delay(6000); finishedFlash = false }
    }
    LaunchedEffect(phase, finishedFlash, tipsOn, name) {
        when {
            phase == Phase.COUNTDOWN -> { mood = Mood.FOCUS; msg = "Respira fundo… já vai começar!" }
            phase == Phase.RECORDING -> { mood = Mood.FOCUS; msg = "Estou de olho. Pode jogar tranquilo." }
            phase == Phase.PAUSED -> { mood = Mood.WAIT; msg = "Pausa. Eu guardo o seu lugar." }
            finishedFlash -> { mood = Mood.PROUD; msg = "Gravação salva! Ficou lendária." }
            else -> {
                mood = Mood.READY
                var i = 0
                while (tipsOn) { msg = tips[i % tips.size]; i++; delay(9000) }
                if (!tipsOn) msg = "Pronto quando você estiver."
            }
        }
    }

    val inf = rememberInfiniteTransition(label = "mascot")
    val breathe by inf.animateFloat(
        1f, 1.04f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse), label = "breathe",
    )
    val pulse by inf.animateFloat(
        0.45f, 1f,
        infiniteRepeatable(tween(if (phase == Phase.RECORDING) 900 else 2000, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    val borderColor = when (phase) {
        Phase.RECORDING -> Color(0xFFFF4D6D)
        Phase.PAUSED -> Color(0xFFFFC857)
        else -> accent
    }
    val shape = RoundedCornerShape(28.dp)

    Box(
        modifier
            .fillMaxWidth().height(300.dp)
            .shadow((28 * glow).dp, shape, ambientColor = borderColor, spotColor = borderColor)
            .clip(shape)
            .border(2.dp, borderColor.copy(alpha = 0.4f + 0.6f * pulse * glow), shape)
            .clickable(enabled = reactionsOn) {
                scope.launch {
                    repeat(3) { shake.animateTo(10f, tween(50)); shake.animateTo(-10f, tween(50)) }
                    shake.animateTo(0f, tween(50))
                }
                msg = poke.random()
            },
    ) {
        Image(
            painterResource(R.drawable.mascot), contentDescription = name,
            contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize().offset(x = shake.value.dp).scale(breathe),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD0A0612)), startY = 400f)
            )
        )
        Surface(
            color = Color(0xAA140C22), shape = RoundedCornerShape(50),
            modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
        ) {
            Text(
                "$name · ${mood.label}", color = Color.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Surface(
            color = Color(0xCC221536), shape = RoundedCornerShape(18.dp),
            modifier = Modifier.align(Alignment.BottomCenter).padding(14.dp).fillMaxWidth(),
        ) {
            Crossfade(msg, label = "msg") {
                Text(it, color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
            }
        }
    }
}
