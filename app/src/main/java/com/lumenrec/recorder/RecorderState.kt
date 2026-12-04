package com.lumenrec.recorder

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Phase { IDLE, COUNTDOWN, RECORDING, PAUSED }

data class RecUi(
    val phase: Phase = Phase.IDLE,
    val countdown: Int = 0,
    val elapsedMs: Long = 0,
    val fps: Int = 0,
    val lastSaved: Uri? = null,
    val savedTick: Int = 0,      // incrementa a cada gravação concluída (dispara a animação do mascote)
    val message: String? = null, // avisos/erros mostrados na tela inicial
)

object RecorderState {
    private val _ui = MutableStateFlow(RecUi())
    val ui: StateFlow<RecUi> = _ui
    fun update(block: (RecUi) -> RecUi) { _ui.value = block(_ui.value) }
}
