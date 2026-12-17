package com.phoneguard.app.service

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates and plays the PhoneGuard signature alarm tone entirely in-process.
 *
 * The tone is a two-frequency warble (hi-lo siren) that cycles every 600 ms:
 *   300 ms at 1050 Hz  →  300 ms at 700 Hz  →  repeat
 *
 * Using a synthesised tone instead of the device's default ringtone means every
 * PhoneGuard installation produces the exact same recognisable sound regardless of
 * what ringtone or volume preset the owner has configured.
 *
 * Call [start] to begin looping playback and [stop] to release resources.
 */
class PhoneGuardAlarmTone {

  @Volatile private var audioTrack: AudioTrack? = null
  @Volatile private var playing = false
  private var playbackThread: Thread? = null

  fun start(onError: () -> Unit) {
    if (playing) return
    playing = true

    playbackThread = Thread({
      try {
        playLoop()
      } catch (interrupted: InterruptedException) {
        // Normal shutdown path.
      } catch (exception: Exception) {
        Log.e(TAG, "PhoneGuard alarm tone failed.", exception)
        playing = false
        onError()
      }
    }, "phoneguard-alarm-tone").also { it.start() }
  }

  fun stop() {
    playing = false
    playbackThread?.interrupt()
    playbackThread = null
    audioTrack?.let { track ->
      runCatching { track.stop() }
      runCatching { track.release() }
    }
    audioTrack = null
  }

  private fun playLoop() {
    val sampleRate = 44_100
    val bufferSize = AudioTrack.getMinBufferSize(
      sampleRate,
      AudioFormat.CHANNEL_OUT_MONO,
      AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(sampleRate / 10)

    val track = AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_ALARM)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()
      )
      .setAudioFormat(
        AudioFormat.Builder()
          .setSampleRate(sampleRate)
          .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
          .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
          .build()
      )
      .setBufferSizeInBytes(bufferSize)
      .setTransferMode(AudioTrack.MODE_STREAM)
      .build()

    audioTrack = track
    track.play()

    // Pre-generate one full warble cycle (600 ms): 300 ms hi + 300 ms lo.
    val cycleFrames = (sampleRate * CYCLE_MS / 1000)
    val halfFrames = cycleFrames / 2
    val cycleBuffer = ShortArray(cycleFrames)

    for (i in 0 until halfFrames) {
      val angle = 2.0 * PI * FREQ_HI * i / sampleRate
      cycleBuffer[i] = (sin(angle) * AMPLITUDE).toInt().toShort()
    }
    for (i in halfFrames until cycleFrames) {
      val angle = 2.0 * PI * FREQ_LO * (i - halfFrames) / sampleRate
      cycleBuffer[i] = (sin(angle) * AMPLITUDE).toInt().toShort()
    }

    // Write the cycle in chunks, checking the playing flag after each write.
    var offset = 0
    while (playing && !Thread.currentThread().isInterrupted) {
      val remaining = cycleFrames - offset
      val chunk = remaining.coerceAtMost(bufferSize / 2)
      val written = track.write(cycleBuffer, offset, chunk)
      if (written < 0) break
      offset = (offset + written) % cycleFrames
    }
  }

  private companion object {
    const val TAG = "PhoneGuardAlarmTone"
    const val SAMPLE_RATE = 44_100
    const val FREQ_HI = 1050.0   // Hz — high note of the siren
    const val FREQ_LO = 700.0    // Hz — low note of the siren
    const val CYCLE_MS = 600     // ms per complete hi+lo cycle
    const val AMPLITUDE = 32_000.0 // out of 32_767 — near maximum PCM level
  }
}
