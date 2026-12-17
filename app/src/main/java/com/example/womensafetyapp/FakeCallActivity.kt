package com.example.womensafetyapp

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class FakeCallActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_CALLER_NAME = "extra_caller_name"
    }

    private lateinit var tvStatus: TextView
    private lateinit var btnAccept: Button
    private lateinit var btnDecline: Button

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private var connectedSeconds = 0
    private var isConnected = false

    private val callTimerRunnable = object : Runnable {
        override fun run() {
            if (!isConnected) return
            val mins = connectedSeconds / 60
            val secs = connectedSeconds % 60
            tvStatus.text = String.format(Locale.US, "Connected  %02d:%02d", mins, secs)
            connectedSeconds++
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_fake_call)

        val callerName = intent.getStringExtra(EXTRA_CALLER_NAME)
            ?.trim()
            ?.ifEmpty { "Mom" }
            ?: "Mom"

        findViewById<TextView>(R.id.tvFakeCallerName).text = callerName
        tvStatus = findViewById(R.id.tvCallStatus)
        btnAccept = findViewById(R.id.btnAcceptCall)
        btnDecline = findViewById(R.id.btnDeclineCall)

        btnAccept.setOnClickListener {
            acceptFakeCall()
        }

        btnDecline.setOnClickListener {
            stopRingtoneAndVibration()
            finish()
        }

        startRingtoneAndVibration()
    }

    override fun onStop() {
        stopRingtoneAndVibration()
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacks(callTimerRunnable)
        stopRingtoneAndVibration()
        super.onDestroy()
    }

    private fun acceptFakeCall() {
        stopRingtoneAndVibration()
        isConnected = true
        connectedSeconds = 0
        btnAccept.visibility = View.GONE
        btnDecline.text = "End Call"
        handler.post(callTimerRunnable)
    }

    private fun startRingtoneAndVibration() {
        startRingtone()
        startVibration()
    }

    private fun startRingtone() {
        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: return

        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@FakeCallActivity, ringtoneUri)
                isLooping = true
                setOnPreparedListener { it.start() }
                prepareAsync()
            }
            mediaPlayer = player
        } catch (_: Exception) {
            mediaPlayer?.release()
            mediaPlayer = null
        }
    }

    private fun startVibration() {
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        if (!vib.hasVibrator()) return
        vibrator = vib

        try {
            val pattern = longArrayOf(0, 600, 600)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(pattern, 0)
            }
        } catch (_: Exception) {
        }
    }

    private fun stopRingtoneAndVibration() {
        val player = mediaPlayer
        mediaPlayer = null
        try {
            if (player?.isPlaying == true) {
                player.stop()
            }
        } catch (_: Exception) {
        } finally {
            try {
                player?.release()
            } catch (_: Exception) {
            }
        }

        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        vibrator = null
    }
}
