package `in`.swatantra.focus.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import `in`.swatantra.focus.ledger.AmbientSoundMode
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure offline procedural soundscape generator using Android AudioTrack.
 * Produces deep Brown Noise, Pink Noise, or Warm Rain without MP3 downloads or network access.
 */
object FocusAudioEngine {

    private const val SAMPLE_RATE = 22050
    private val running = AtomicBoolean(false)
    private val currentMode = AtomicReference(AmbientSoundMode.OFF)
    private var audioThread: Thread? = null

    fun setMode(mode: AmbientSoundMode) {
        currentMode.set(mode)
        if (mode == AmbientSoundMode.OFF) {
            stop()
        } else if (!running.get()) {
            startLoop()
        }
    }

    fun getCurrentMode(): AmbientSoundMode = currentMode.get()

    fun stop() {
        running.set(false)
        runCatching { audioThread?.interrupt() }
        audioThread = null
    }

    private fun startLoop() {
        if (!running.compareAndSet(false, true)) return
        audioThread = Thread({
            val minBufBytes = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(4096)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBufBytes * 2)
                    .build()
            }.getOrNull() ?: run {
                running.set(false)
                return@Thread
            }

            val samples = ShortArray(minBufBytes / 2)
            var brownState = 0.0
            var b0 = 0.0; var b1 = 0.0; var b2 = 0.0; var b3 = 0.0
            var rainPhase = 0.0
            val rng = Random(System.nanoTime())

            runCatching {
                track.play()
                while (running.get() && currentMode.get() != AmbientSoundMode.OFF) {
                    val mode = currentMode.get() ?: AmbientSoundMode.OFF
                    for (i in samples.indices) {
                        val white = rng.nextDouble() * 2.0 - 1.0
                        val rawSample = when (mode) {
                            AmbientSoundMode.BROWN_NOISE -> {
                                brownState = (brownState + 0.03 * white).coerceIn(-1.0, 1.0)
                                brownState * 0.55
                            }
                            AmbientSoundMode.PINK_NOISE -> {
                                b0 = 0.997 * b0 + white * 0.029
                                b1 = 0.985 * b1 + white * 0.032
                                b2 = 0.950 * b2 + white * 0.048
                                b3 = 0.860 * b3 + white * 0.080
                                (b0 + b1 + b2 + b3) * 0.38
                            }
                            AmbientSoundMode.WARM_RAIN -> {
                                rainPhase += 0.00018
                                val swell = 0.72 + 0.28 * sin(rainPhase)
                                b0 = 0.994 * b0 + white * 0.034
                                brownState = (brownState + 0.025 * white).coerceIn(-1.0, 1.0)
                                (b0 * 0.5 + brownState * 0.3) * swell * 0.55
                            }
                            AmbientSoundMode.OFF -> 0.0
                        }
                        samples[i] = (rawSample.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
                    }
                    track.write(samples, 0, samples.size)
                }
            }
            runCatching { track.stop() }
            runCatching { track.release() }
            running.set(false)
        }, "SwatantraFocusAudio").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY + 1
            start()
        }
    }
}
