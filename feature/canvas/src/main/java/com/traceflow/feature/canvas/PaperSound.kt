package com.traceflow.feature.canvas

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import com.traceflow.core.domain.PaperNoise
import com.traceflow.core.domain.ScratchSampler
import com.traceflow.core.domain.ScratchSource
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Plays the pen-on-paper sound while drawing: a recorded stylus-scratch loop ([ScratchSampler], from
 * CC0 recordings — see docs/credits.md) driven by pen speed and pressure, or synthesised scratching
 * ([PaperNoise]) if the recording can't be loaded. Samples stream to a low-latency audio track on its
 * own thread; when the pen lifts and the sound has faded, the track pauses and the thread sleeps
 * until the next stroke, so it costs nothing while idle.
 */
class PaperSound(context: Context) {
    private val resources = context.applicationContext.resources

    @Volatile private var noise: ScratchSource = PaperNoise(SAMPLE_RATE)
    private var loaded = false
    private val lock = Object()

    @Volatile private var running = false

    @Volatile private var active = false
    private var thread: Thread? = null
    private var track: AudioTrack? = null

    /** A stroke begins: the recording continues from a fresh random point. */
    fun onStrokeStart() {
        noise.onStrokeStart()
    }

    /** Called for every pen move while drawing. */
    fun onMove(
        speedDpPerMs: Float,
        pressure: Float,
    ) {
        noise.speed = speedDpPerMs
        noise.target = PaperNoise.gainFor(speedDpPerMs, pressure)
        if (!active) {
            synchronized(lock) {
                active = true
                lock.notifyAll()
            }
        }
        ensureStarted()
    }

    /** Pen lifted or stroke cancelled: fade out. */
    fun onLift() {
        noise.target = 0f
        noise.speed = 0f
    }

    fun release() {
        running = false
        synchronized(lock) { lock.notifyAll() }
        thread?.join(200)
        thread = null
        runCatching { track?.release() }
        track = null
    }

    /** The recording is 16-bit little-endian mono PCM at 44.1 kHz with no header. */
    private fun loadRecording(): ScratchSource? =
        runCatching {
            val bytes = resources.openRawResource(R.raw.paper_scratch).use { it.readBytes() }
            val pcm = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm)
            ScratchSampler(pcm, SAMPLE_RATE)
        }.onFailure { Log.w(TAG, "Using synthesised drawing sound", it) }.getOrNull()

    private fun ensureStarted() {
        if (running) return
        if (!loaded) {
            loaded = true
            loadRecording()?.let { noise = it }
        }
        val t = runCatching { createTrack() }.onFailure { Log.w(TAG, "No drawing sound", it) }.getOrNull() ?: return
        track = t
        running = true
        thread = Thread(::loop, "PaperSound").apply { start() }
    }

    private fun createTrack(): AudioTrack {
        val minBuffer =
            AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            ).setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            ).setBufferSizeInBytes(minBuffer)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val buf = ShortArray(CHUNK)
        val t = track ?: return
        t.play()
        while (running) {
            if (noise.target == 0f && noise.gain < SILENT) {
                // Faded out: stop feeding the speaker until the pen moves again.
                t.pause()
                t.flush()
                synchronized(lock) {
                    active = false
                    while (running && !active) lock.wait()
                }
                if (!running) break
                t.play()
            }
            noise.render(buf)
            t.write(buf, 0, buf.size)
        }
        runCatching { t.stop() }
    }

    private companion object {
        const val TAG = "PaperSound"
        const val SAMPLE_RATE = 44_100

        /** ~2.9 ms per chunk keeps the sound tight to the pen. */
        const val CHUNK = 128
        const val SILENT = 0.002f
    }
}

/** Turns pen movement into the paper sound: speed in dp/ms and pressure, start and lift. */
internal class StrokeSound(
    private val sound: PaperSound,
    private val density: Float,
) {
    var enabled = true
    private var x = 0f
    private var y = 0f
    private var t = 0L

    fun start(
        sx: Float,
        sy: Float,
        time: Long,
    ) {
        sound.onStrokeStart()
        x = sx
        y = sy
        t = time
    }

    fun move(
        mx: Float,
        my: Float,
        time: Long,
        pressure: Float,
    ) {
        if (!enabled) return
        val dt = (time - t).coerceAtLeast(1L)
        sound.onMove(kotlin.math.hypot(mx - x, my - y) / density / dt, pressure)
        x = mx
        y = my
        t = time
    }

    fun lift() = sound.onLift()

    fun release() = sound.release()
}
