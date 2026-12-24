package com.example.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

enum class ChimeType {
    WAKE,
    PET_PURR,
    SURPRISE,
    SUCCESS,
    TIMER_DONE,
    ERROR,
    ACK,
    STANDBY
}

class SynthAudioEngine(private val scope: CoroutineScope) {

    @Volatile
    var enabled: Boolean = true

    private var activeJob: Job? = null

    fun play(chime: ChimeType) {
        if (!enabled) return
        activeJob?.cancel()
        activeJob = scope.launch(Dispatchers.Default) {
            val sequence = when (chime) {
                ChimeType.WAKE -> listOf(523.25 to 75, 783.99 to 95)
                ChimeType.PET_PURR -> listOf(659.25 to 70, 783.99 to 70, 1046.50 to 120)
                ChimeType.SURPRISE -> listOf(880.0 to 55, 1174.66 to 110)
                ChimeType.SUCCESS -> listOf(587.33 to 70, 880.0 to 115)
                ChimeType.TIMER_DONE -> listOf(880.0 to 110, 0.0 to 50, 880.0 to 110, 0.0 to 50, 1174.66 to 180)
                ChimeType.ERROR -> listOf(330.0 to 100, 246.94 to 150)
                ChimeType.ACK -> listOf(698.46 to 60)
                ChimeType.STANDBY -> listOf(523.25 to 90, 349.23 to 130)
            }
            playSequenceSafe(sequence)
        }
    }

    private fun playSequenceSafe(notes: List<Pair<Double, Int>>) {
        try {
            val sampleRate = 22050
            val totalSamples = notes.sumOf { (it.second * sampleRate) / 1000 }
            if (totalSamples <= 0) return

            val buffer = ShortArray(totalSamples)
            var cursor = 0
            for ((freq, durationMs) in notes) {
                val count = (durationMs * sampleRate) / 1000
                for (i in 0 until count) {
                    if (cursor >= buffer.size) break
                    val env = if (i < 120) i / 120.0 else if (count - i < 180) (count - i) / 180.0 else 1.0
                    val sample = if (freq > 0.0) {
                        val angle = 2.0 * PI * freq * i / sampleRate
                        (sin(angle) * env * 0.22 * Short.MAX_VALUE).toInt().toShort()
                    } else {
                        0
                    }
                    buffer[cursor++] = sample
                }
            }

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(buffer.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(buffer, 0, buffer.size)
            track.play()
            val totalMs = notes.sumOf { it.second.toLong() } + 80L
            Thread.sleep(totalMs)
            track.stop()
            track.release()
        } catch (_: Throwable) {
            // Safe no-op on Robolectric or headless audio-less targets
        }
    }
}
