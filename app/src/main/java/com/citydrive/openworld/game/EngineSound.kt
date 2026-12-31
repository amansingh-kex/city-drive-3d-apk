package com.citydrive.openworld.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Lightweight pure-Kotlin procedural audio engine:
 * - Dynamic car engine hum tracking RPM/speed
 * - Car horn double-tone
 * - Door open/close clunk
 * - Soft footstep taps
 * - Bump impact thud
 */
class EngineSound {
    private val sampleRate = 22050
    @Volatile private var running = false
    @Volatile var muted = false
    @Volatile var inCar = false
    @Volatile var carSpeedRatio = 0f
    @Volatile private var hornFrames = 0
    @Volatile private var stepFrames = 0
    @Volatile private var doorFrames = 0
    @Volatile private var bumpFrames = 0
    private var audioThread: Thread? = null

    fun start() {
        if (running) return
        running = true
        audioThread = thread(start = true, isDaemon = true, name = "CityDriveAudio") {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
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
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Throwable) {
                return@thread
            }

            try {
                track.play()
                val chunk = ShortArray(512)
                var phase1 = 0.0
                var phase2 = 0.0
                var hornPhase = 0.0
                var seed = 1234567

                while (running) {
                    val speedR = carSpeedRatio.coerceIn(0f, 1f)
                    val engineFreq = 52.0 + speedR * 135.0
                    val engineAmp = if (!muted && inCar) (0.11 + speedR * 0.14) else 0.0

                    for (i in chunk.indices) {
                        var s = 0.0
                        if (engineAmp > 0.001) {
                            phase1 += (2.0 * PI * engineFreq) / sampleRate
                            phase2 += (2.0 * PI * engineFreq * 2.02) / sampleRate
                            // Soft warm boxer/V6 harmonic purr
                            s += (sin(phase1) * 0.65 + sin(phase2) * 0.25 + sin(phase1 * 0.5) * 0.18) * engineAmp
                        }
                        if (!muted && hornFrames > 0) {
                            hornPhase += (2.0 * PI * 420.0) / sampleRate
                            s += (sin(hornPhase) * 0.55 + sin(hornPhase * 1.24) * 0.45) * 0.24
                            hornFrames--
                        }
                        if (!muted && stepFrames > 0) {
                            seed = seed * 1103515245 + 12345
                            val noise = ((seed shr 16) and 0x7FFF) / 16384.0 - 1.0
                            val env = stepFrames / 900.0
                            s += noise * 0.10 * env
                            stepFrames--
                        }
                        if (!muted && doorFrames > 0) {
                            val env = doorFrames / 1600.0
                            s += sin(doorFrames * 0.12) * 0.28 * env
                            doorFrames--
                        }
                        if (!muted && bumpFrames > 0) {
                            val env = bumpFrames / 2400.0
                            s += sin(bumpFrames * 0.045) * 0.32 * env
                            bumpFrames--
                        }
                        chunk[i] = (s.coerceIn(-0.95, 0.95) * 32767.0).toInt().toShort()
                    }
                    track.write(chunk, 0, chunk.size)
                }
            } catch (_: Throwable) {
                // ignore audio shutdown issues
            } finally {
                try {
                    track.stop()
                    track.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun stop() {
        running = false
        audioThread?.interrupt()
        audioThread = null
    }

    fun playHorn() { hornFrames = (sampleRate * 0.28).toInt() }
    fun playStep() { stepFrames = 900 }
    fun playDoor() { doorFrames = 1600 }
    fun playBump(strength: Float) {
        if (abs(strength) > 2f) bumpFrames = 2400
    }
}
