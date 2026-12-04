package com.lumenrec.recorder

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Pipeline: MediaProjection -> VirtualDisplay -> Surface do MediaCodec (hardware) -> MediaMuxer (MP4).
 * Áudio: AudioPlaybackCapture (interno) e/ou microfone -> mix PCM -> AAC -> mesmo muxer.
 * Pausa: encoder de vídeo suspenso (PARAMETER_KEY_SUSPEND) + timestamps compensados.
 */
class ScreenEncoder(
    private val projection: MediaProjection,
    private val cfg: RecordingConfig,
    private val pfd: ParcelFileDescriptor,
    private val onError: (String) -> Unit,
) {
    val framesEncoded = AtomicInteger(0)

    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile private var pausedUs = 0L
    @Volatile private var deadlineMs = Long.MAX_VALUE
    private var pauseStartUs = 0L
    private var baseUs = 0L

    private lateinit var muxer: MediaMuxer
    private val muxLock = Any()
    private var muxStarted = false
    private var videoTrack = -1
    private var audioTrack = -1
    private val wantAudio = cfg.internalAudio || cfg.mic
    private val audioReady = CountDownLatch(1)

    private var vEnc: MediaCodec? = null
    private var vSurface: Surface? = null
    private var vDisplay: VirtualDisplay? = null
    private var aEnc: MediaCodec? = null
    private var recInternal: AudioRecord? = null
    private var recMic: AudioRecord? = null
    private var vThread: Thread? = null
    private var aThread: Thread? = null

    private fun nowUs() = System.nanoTime() / 1000

    fun start() {
        muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        baseUs = nowUs()
        running = true
        if (wantAudio) {
            setupAudio()
            aThread = thread(name = "lumen-audio", priority = Thread.MAX_PRIORITY) { audioLoop() }
            if (!audioReady.await(3, TimeUnit.SECONDS) || audioTrack < 0)
                throw IllegalStateException("O áudio não iniciou (captura bloqueada ou microfone ocupado).")
        }
        setupVideo()
        vThread = thread(name = "lumen-video", priority = Thread.MAX_PRIORITY) { videoLoop() }
    }

    fun pause() {
        if (paused) return
        pauseStartUs = nowUs()
        paused = true
        runCatching { vEnc?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_SUSPEND, 1) }) }
    }

    fun resume() {
        if (!paused) return
        pausedUs += nowUs() - pauseStartUs
        runCatching {
            vEnc?.setParameters(Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_SUSPEND, 0)
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            })
        }
        paused = false
    }

    /** Bloqueia até finalizar o arquivo. Chamar fora da thread principal. */
    fun stop() {
        if (!running) { cleanup(); return }
        if (paused) resume()
        deadlineMs = SystemClock.elapsedRealtime() + 3000
        running = false
        runCatching { vDisplay?.release() }
        runCatching { vEnc?.signalEndOfInputStream() }
        aThread?.join(4000)
        vThread?.join(4000)
        cleanup()
    }

    // ---------------------------------------------------------------- vídeo
    private fun setupVideo() {
        val fmt = MediaFormat.createVideoFormat(cfg.mime, cfg.width, cfg.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, cfg.bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, cfg.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            setInteger(MediaFormat.KEY_PRIORITY, 0) // tempo real
            setInteger(MediaFormat.KEY_OPERATING_RATE, cfg.fps)
        }
        val enc = MediaCodec.createByCodecName(cfg.encoderName)
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        vSurface = enc.createInputSurface()
        enc.start()
        vEnc = enc
        vDisplay = projection.createVirtualDisplay(
            "LumenRec", cfg.width, cfg.height, cfg.dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, vSurface, null, null,
        )
    }

    private fun videoLoop() {
        val enc = vEnc ?: return
        val info = MediaCodec.BufferInfo()
        var lastPts = -1L
        try {
            while (true) {
                val i = enc.dequeueOutputBuffer(info, 10_000)
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    synchronized(muxLock) { videoTrack = muxer.addTrack(enc.outputFormat); startMuxerIfReady() }
                } else if (i >= 0) {
                    val buf = enc.getOutputBuffer(i)
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && buf != null && muxStarted && !paused) {
                        var pts = (info.presentationTimeUs - baseUs - pausedUs).coerceAtLeast(0)
                        if (pts <= lastPts) pts = lastPts + 1
                        lastPts = pts
                        info.presentationTimeUs = pts
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        synchronized(muxLock) { muxer.writeSampleData(videoTrack, buf, info) }
                        framesEncoded.incrementAndGet()
                    }
                    enc.releaseOutputBuffer(i, false)
                    if (eos) break
                } else if (!running && SystemClock.elapsedRealtime() > deadlineMs) break
            }
        } catch (e: Exception) {
            if (running) onError("Falha no encoder de vídeo: ${e.message}")
        }
    }

    // ---------------------------------------------------------------- áudio
    private companion object {
        const val RATE = 48_000
        const val FRAMES = 1024
    }

    private fun setupAudio() {
        val chunkBytes = FRAMES * 2 * 2
        if (cfg.internalAudio) {
            val capture = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            recInternal = AudioRecord.Builder()
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
                )
                .setBufferSizeInBytes(chunkBytes * 8)
                .setAudioPlaybackCaptureConfig(capture)
                .build()
        }
        if (cfg.mic) {
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = AudioRecord(
                MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min, chunkBytes * 4),
            )
            check(rec.state == AudioRecord.STATE_INITIALIZED) { "Microfone indisponível." }
            recMic = rec
        }
        val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, cfg.audioKbps * 1000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, chunkBytes * 2)
        }
        aEnc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also {
            it.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); it.start()
        }
    }

    private fun readFully(r: AudioRecord, buf: ShortArray): Boolean {
        var off = 0
        while (off < buf.size && running) {
            val n = r.read(buf, off, buf.size - off)
            if (n < 0) return false
            off += n
        }
        return true
    }

    private fun audioLoop() {
        val enc = aEnc ?: return
        val internal = ShortArray(FRAMES * 2)
        val micBuf = ShortArray(FRAMES)
        val mix = ShortArray(FRAMES * 2)
        val info = MediaCodec.BufferInfo()
        var total = 0L
        var startUs = -1L
        var lastPts = -1L
        try {
            recInternal?.startRecording(); recMic?.startRecording()
            while (running) {
                var ok = true
                recInternal?.let { ok = readFully(it, internal) }
                recMic?.let { ok = ok && readFully(it, micBuf) }
                if (!ok) { if (running) onError("A captura de áudio foi interrompida."); break }
                if (startUs < 0) startUs = nowUs() - FRAMES * 1_000_000L / RATE
                var pts = startUs + total * 1_000_000L / RATE - baseUs - pausedUs
                total += FRAMES
                if (paused) { drainAudio(enc, info); continue }
                for (k in 0 until FRAMES * 2) {
                    var v = if (recInternal != null) internal[k].toInt() else 0
                    if (recMic != null) v += micBuf[k / 2].toInt()
                    mix[k] = v.coerceIn(-32768, 32767).toShort()
                }
                if (pts <= lastPts) pts = lastPts + 1
                lastPts = pts
                val idx = enc.dequeueInputBuffer(10_000)
                if (idx >= 0) {
                    val b = enc.getInputBuffer(idx)!!
                    b.clear(); b.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(mix)
                    enc.queueInputBuffer(idx, 0, mix.size * 2, pts, 0)
                }
                drainAudio(enc, info)
            }
            // fim de fluxo
            val idx = enc.dequeueInputBuffer(50_000)
            if (idx >= 0) enc.queueInputBuffer(idx, 0, 0, lastPts + 1, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            val end = SystemClock.elapsedRealtime() + 2000
            while (SystemClock.elapsedRealtime() < end) { if (drainAudio(enc, info)) break; Thread.sleep(5) }
        } catch (e: Exception) {
            if (running) onError("Falha no áudio: ${e.message}")
        } finally {
            runCatching { recInternal?.stop() }; runCatching { recMic?.stop() }
            audioReady.countDown()
        }
    }

    /** @return true quando o EOS foi recebido */
    private fun drainAudio(enc: MediaCodec, info: MediaCodec.BufferInfo): Boolean {
        while (true) {
            val i = enc.dequeueOutputBuffer(info, 0)
            when {
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> synchronized(muxLock) {
                    audioTrack = muxer.addTrack(enc.outputFormat); startMuxerIfReady(); audioReady.countDown()
                }
                i >= 0 -> {
                    val buf = enc.getOutputBuffer(i)
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && buf != null && muxStarted) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        synchronized(muxLock) { muxer.writeSampleData(audioTrack, buf, info) }
                    }
                    enc.releaseOutputBuffer(i, false)
                    if (eos) return true
                }
                else -> return false
            }
        }
    }

    private fun startMuxerIfReady() {
        if (!muxStarted && videoTrack >= 0 && (!wantAudio || audioTrack >= 0)) {
            muxer.start(); muxStarted = true
        }
    }

    private fun cleanup() {
        running = false
        runCatching { vDisplay?.release() }; vDisplay = null
        runCatching { vEnc?.stop() }; runCatching { vEnc?.release() }; vEnc = null
        runCatching { vSurface?.release() }; vSurface = null
        runCatching { aEnc?.stop() }; runCatching { aEnc?.release() }; aEnc = null
        runCatching { recInternal?.release() }; recInternal = null
        runCatching { recMic?.release() }; recMic = null
        if (::muxer.isInitialized) {
            runCatching { if (muxStarted) muxer.stop() }
            runCatching { muxer.release() }
        }
        muxStarted = false
        runCatching { pfd.close() }
    }
}
