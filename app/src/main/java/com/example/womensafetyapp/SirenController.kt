package com.example.womensafetyapp

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

/**
 * Plays a loud two-tone alarm via [AudioTrack] and flashes the device torch when available.
 */
class SirenController(context: Context) {

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val torchCameraId: String? = findTorchCameraId()

    @Volatile
    private var running = false
    private var audioThread: Thread? = null
    private var audioTrack: AudioTrack? = null
    private var torchOn = false

    val isRunning: Boolean
        get() = running

    val hasTorch: Boolean
        get() = torchCameraId != null

    private val torchRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            torchOn = !torchOn
            setTorch(torchOn)
            handler.postDelayed(this, TORCH_INTERVAL_MS)
        }
    }

    fun start() {
        if (running) return
        running = true
        startAlarmAudio()
        if (torchCameraId != null) {
            torchOn = true
            setTorch(true)
            handler.postDelayed(torchRunnable, TORCH_INTERVAL_MS)
        }
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(torchRunnable)
        torchOn = false
        setTorch(false)
        stopAlarmAudio()
    }

    private fun findTorchCameraId(): String? {
        val manager = cameraManager ?: return null
        return try {
            val ids = manager.cameraIdList
            // Prefer back-facing camera with flash, otherwise any camera with flash.
            ids.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun setTorch(enabled: Boolean) {
        val id = torchCameraId ?: return
        try {
            cameraManager?.setTorchMode(id, enabled)
        } catch (_: Exception) {
            // Ignore if camera is currently in use or torch cannot be toggled.
        }
    }

    private fun startAlarmAudio() {
        val sampleRate = 44100
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(sampleRate / 2)

        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(minBuffer)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Exception) {
            return
        }

        audioTrack = track
        try {
            track.play()
        } catch (_: Exception) {
            track.release()
            audioTrack = null
            return
        }

        audioThread = thread(start = true, name = "SirenAudioThread") {
            val chunkSamples = sampleRate / 4 // 250ms per tone step
            val buffer = ShortArray(chunkSamples)
            var highTone = true
            var phase = 0.0

            while (running) {
                val freq = if (highTone) 1200.0 else 880.0
                highTone = !highTone
                val phaseStep = 2.0 * PI * freq / sampleRate

                for (i in buffer.indices) {
                    buffer[i] = (sin(phase) * Short.MAX_VALUE).toInt().toShort()
                    phase += phaseStep
                    if (phase >= 2.0 * PI) phase -= 2.0 * PI
                }

                try {
                    if (!running) break
                    track.write(buffer, 0, buffer.size)
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private fun stopAlarmAudio() {
        val track = audioTrack
        audioTrack = null
        try {
            track?.pause()
            track?.flush()
            track?.stop()
        } catch (_: Exception) {
        } finally {
            try {
                track?.release()
            } catch (_: Exception) {
            }
        }
        audioThread = null
    }

    companion object {
        private const val TORCH_INTERVAL_MS = 300L
    }
}
