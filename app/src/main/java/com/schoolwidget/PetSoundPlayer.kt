package com.schoolwidget

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.sin

/**
 * Small locally synthesized mascot chirps. No network or microphone is used.
 */
object PetSoundPlayer {
    private const val SAMPLE_RATE = 22050
    private var currentTrack: AudioTrack? = null
    private val handler = Handler(Looper.getMainLooper())

    @Synchronized
    fun play(context: android.content.Context, petId: String, volumePercent: Int, greeting: Boolean = false) {
        stop()
        if (volumePercent <= 0) return

        val notes = when (petId) {
            "dog" -> doubleArrayOf(235.0, 175.0, 260.0)
            "fox" -> doubleArrayOf(540.0, 760.0, 620.0)
            "penguin" -> doubleArrayOf(420.0, 690.0, 510.0)
            else -> doubleArrayOf(680.0, 920.0, 560.0)
        }
        val durationMs = if (greeting) 620 else 420
        val count = SAMPLE_RATE * durationMs / 1000
        val samples = ShortArray(count)
        val amplitude = (volumePercent / 100.0 * 0.22).coerceIn(0.0, 0.22)

        for (i in samples.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = t / (durationMs / 1000.0)
            val noteIndex = (progress * notes.size).toInt().coerceIn(0, notes.lastIndex)
            val noteProgress = (progress * notes.size) - noteIndex
            val start = notes[noteIndex]
            val end = notes[minOf(noteIndex + 1, notes.lastIndex)]
            val glide = start + (end - start) * noteProgress
            val vibrato = 1.0 + 0.035 * sin(2.0 * PI * 7.0 * t)
            val envelope = (sin(PI * progress).coerceAtLeast(0.0)).let { it * it }
            val fundamental = sin(2.0 * PI * glide * vibrato * t)
            val harmonic = 0.30 * sin(2.0 * PI * glide * 2.01 * t)
            val softOvertone = 0.12 * sin(2.0 * PI * glide * 3.03 * t)
            val pulse = if (petId == "dog") 0.72 + 0.28 * sin(2.0 * PI * 11.0 * t).coerceAtLeast(0.0) else 1.0
            samples[i] = ((fundamental + harmonic + softOvertone) * envelope * pulse * amplitude * Short.MAX_VALUE)
                .toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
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
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(samples.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(samples, 0, samples.size)
        synchronized(this) { currentTrack = track }
        track.play()
        handler.postDelayed({ synchronized(this) {
            if (currentTrack === track) {
                runCatching { track.stop() }
                track.release()
                currentTrack = null
            }
        } }, durationMs.toLong() + 120L)
    }

    @Synchronized
    fun stop() {
        currentTrack?.let { track ->
            runCatching { track.stop() }
            runCatching { track.release() }
        }
        currentTrack = null
    }
}
