# Lumen Rec

Gravador de tela nativo para Android (Kotlin + Jetpack Compose) para jogadores e criadores de conteúdo mobile.
A identidade visual (mascote, paleta violeta neon, fundo de floresta roxa, ícone e botão flutuante) vem das imagens de referência em `app/src/main/res/drawable-nodpi/`.

> **Status honesto:** o código foi escrito por completo, mas **ainda não foi compilado nem testado em aparelhos reais** (o ambiente onde foi gerado não tem Android SDK nem rede). Espere pequenos ajustes de compilação na primeira abertura no Android Studio. Veja "Checklist de testes" abaixo.

## Recursos implementados
- Captura via **MediaProjection**, codificação por **MediaCodec** (encoder de hardware preferido), saída **MP4** (MediaMuxer).
- **H.264 e H.265/HEVC** (somente se o aparelho tiver o encoder), 720p/1080p/1440p/4K, 30/60/90/120 FPS, bitrate 5–80 Mbps.
- Opções são **validadas contra o hardware real** (MediaCodecList + taxa de atualização da tela). Opções incompatíveis aparecem desabilitadas com o motivo. Não há upscaling falso (ex.: 4K em tela 1080p fica indisponível).
- **Áudio interno** (AudioPlaybackCapture), **microfone** e **ambos juntos** (mixados), AAC 96–256 kbps.
- Pausar/continuar (encoder suspenso + timestamps compensados), contador de tempo, FPS medido, espaço livre e estimativa de espaço.
- Foreground Service (tipos `mediaProjection` e `microphone`) com notificação com Pausar/Parar.
- Botão flutuante com o mascote (toque: iniciar/pausar/continuar; segurar: parar; arrastar para mover).
- Atalho de launcher "Gravar agora".
- Contagem regressiva, modo Não Perturbe opcional, subpasta de destino em `Movies/`.
- Biblioteca (miniaturas, informações técnicas, renomear, excluir, compartilhar), reprodutor Media3/ExoPlayer.
- Diagnóstico do aparelho (encoders, FPS/resolução máximos, espaço, bateria, temperatura, estado térmico, RAM, economia de energia).
- Mascote interativo (respira, reage ao toque, dicas rotativas, estados calmo/focado/em pausa/orgulhoso) e menu de personalização.

## Compilar e gerar o APK
Requisitos: Android Studio Koala (2024.1) ou mais novo, JDK 17.

1. Abra a pasta do projeto no Android Studio (File ▸ Open) e aguarde o sync do Gradle.
2. Para usar linha de comando, gere o wrapper uma vez (se tiver o Gradle instalado): `gradle wrapper --gradle-version 8.7`
3. APK de debug: **Build ▸ Build APK(s)** ou `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
4. APK de release: crie um keystore, configure `signingConfigs` e rode `./gradlew assembleRelease`.

`minSdk 29` (Android 10), `targetSdk 34`.

## Limitações de hardware e sistema (documentadas, não escondidas)
- **4K / 120 FPS** só aparecem habilitados se o encoder e a tela do aparelho realmente suportarem. 120 FPS exige tela de 120 Hz com o app gravado rodando a 120 Hz.
- **Áudio interno**: Android só captura apps que permitem (`allowAudioPlaybackCapture`); alguns jogos/streaming com DRM saem mudos. Não captura chamadas.
- **Android 14+**: cada gravação exige nova autorização de captura; o aviso "app único / tela inteira" é do sistema.
- **Ocultar notificações**: o Android não permite que apps escondam notificações da captura. A alternativa implementada é o modo Não Perturbe (exige acesso especial concedido pelo usuário).
- **Botão flutuante** é parte da tela e aparece no vídeo (fica translúcido durante a gravação). Arraste-o para um canto ou apare na edição.
- **Orientação** é fixada no início. Girar o aparelho durante a gravação não redimensiona o vídeo.
- **Pasta de destino**: grava em `Movies/<subpasta>` via MediaStore. A escolha de qualquer pasta (Storage Access Framework) **não** está implementada.
- **Expressões do mascote**: a arte de referência é uma imagem única; as "expressões" são estados combinando brilho, cor, movimento e texto, não faces redesenhadas.
- Térmico/desempenho: o app usa encoder de hardware, prioridade de tempo real e VBR, mas não consegue impedir superaquecimento em sessões longas com bitrate/resolução altos.

## Checklist de testes (a executar em aparelho)
- [ ] Compila sem erros no Android Studio.
- [ ] Android 10, 11, 12, 13, 14: permissões (áudio, notificações, sobreposição) e autorização de captura.
- [ ] Gravação 1080p60 com áudio interno, só mic e interno+mic; reproduzir e conferir sincronia A/V.
- [ ] Pausar/continuar: duração e sincronia após retomar.
- [ ] 4K/120 FPS em aparelho compatível; confirmar desabilitados em aparelho incompatível.
- [ ] Sessão longa (30+ min): estabilidade, temperatura, arquivo íntegro.
- [ ] Botão flutuante, atalho de launcher, Não Perturbe.
- [ ] Renomear, excluir, compartilhar e reproduzir na biblioteca.

## Estrutura
```
app/src/main/java/com/lumenrec/
  MainActivity.kt
  data/      AppSettings.kt, RecordingsRepository.kt
  device/    DeviceProfile.kt, Diagnostics.kt
  recorder/  ScreenEncoder.kt, ScreenRecorderService.kt, FloatingButtonService.kt,
             RecordingConfig.kt, RecorderState.kt, Notifications.kt
  ui/        Theme, Mascot, Home, Library, Player, Settings, Customize, LumenApp
app/src/main/res/  imagens do mascote, floresta, ícones, shortcuts, strings, tema
```
