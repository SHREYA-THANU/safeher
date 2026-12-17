package com.example.womensafetyapp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.os.CountDownTimer
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet

data class SafeTimerState(
    val isRunning: Boolean = false,
    val remainingSeconds: Long = 0L,
    val isWarning: Boolean = false
)

/**
 * Foreground service that runs the Safe Timer countdown with the screen off,
 * warns 30 seconds before expiry, and triggers the existing SOS SMS if not cancelled.
 */
class SafeTimerService : Service() {

    private var countDownTimer: CountDownTimer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var warningTriggered = false
    private var sosInFlight = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelTimerAndStop()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val durationSeconds = intent.getLongExtra(EXTRA_DURATION_SECONDS, 60L)
                    .coerceAtLeast(1L)
                startTimer(durationSeconds)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        countDownTimer?.cancel()
        countDownTimer = null
        releaseWakeLock()
        if (!sosInFlight) {
            updateState(SafeTimerState(isRunning = false, remainingSeconds = 0L, isWarning = false))
        }
        super.onDestroy()
    }

    private fun startTimer(durationSeconds: Long) {
        createNotificationChannels()
        countDownTimer?.cancel()
        warningTriggered = false
        sosInFlight = false

        acquireWakeLock((durationSeconds + 45L) * 1000L)

        val initialState = SafeTimerState(
            isRunning = true,
            remainingSeconds = durationSeconds,
            isWarning = durationSeconds <= WARNING_THRESHOLD_SECONDS
        )
        updateState(initialState)
        startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(initialState))

        countDownTimer = object : CountDownTimer(durationSeconds * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsLeft = ((millisUntilFinished + 999L) / 1000L).coerceAtLeast(1L)
                val isWarning = secondsLeft <= WARNING_THRESHOLD_SECONDS

                if (isWarning && !warningTriggered) {
                    warningTriggered = true
                    triggerThirtySecondWarning(secondsLeft)
                }

                val state = SafeTimerState(
                    isRunning = true,
                    remainingSeconds = secondsLeft,
                    isWarning = isWarning
                )
                updateState(state)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(state))
            }

            override fun onFinish() {
                countDownTimer = null
                triggerSosOnExpiry()
            }
        }.start()
    }

    private fun cancelTimerAndStop() {
        countDownTimer?.cancel()
        countDownTimer = null
        sosInFlight = false
        updateState(SafeTimerState(isRunning = false, remainingSeconds = 0L, isWarning = false))
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun triggerThirtySecondWarning(secondsLeft: Long) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val warningNotification = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Safe Timer Ending Soon")
            .setContentText("SOS will be sent in ${formatSeconds(secondsLeft)} unless you tap \"I'm safe\".")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(createOpenAppIntent())
            .addAction(0, "I'm safe", createCancelPendingIntent())
            .build()
        nm.notify(NOTIFICATION_ID_ALERT, warningNotification)

        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            if (uri != null) {
                RingtoneManager.getRingtone(applicationContext, uri)?.play()
            }
        } catch (_: Exception) {
        }

        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vib?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(VibrationEffect.createOneShot(600L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(600L)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun triggerSosOnExpiry() {
        sosInFlight = true
        updateState(SafeTimerState(isRunning = false, remainingSeconds = 0L, isWarning = false))

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID_ALERT)

        val contacts = EmergencyContactsStore.getContacts(this)
        if (contacts.isEmpty()) {
            postResultNotification("Safe Timer Expired", "No emergency contacts saved; SOS was not sent.")
            finishAfterSos()
            return
        }

        val sendingNotification = NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Safe Timer Expired")
            .setContentText("Sending SOS SMS to ${contacts.size} contact(s)...")
            .setOngoing(true)
            .build()
        nm.notify(NOTIFICATION_ID_ONGOING, sendingNotification)

        LocationHelper.fetchCurrentLocationWithSource(this) { locationResult ->
            val message = SosManager.buildSosMessage(locationResult)
            SosManager.sendSosSms(this, contacts, message) { results ->
                val sentCount = results.count { it.sent }
                val failedCount = results.size - sentCount
                val title = when {
                    failedCount == 0 -> "Safe Timer: SOS Sent"
                    sentCount == 0 -> "Safe Timer: SOS Failed"
                    else -> "Safe Timer: SOS Partially Sent"
                }
                val detail = "Sent: $sentCount, Failed: $failedCount"
                postResultNotification(title, detail)
                finishAfterSos()
            }
        }
    }

    private fun finishAfterSos() {
        sosInFlight = false
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun postResultNotification(title: String, text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(createOpenAppIntent())
            .build()
        nm.notify(NOTIFICATION_ID_ALERT, notification)
    }

    private fun buildOngoingNotification(state: SafeTimerState): Notification {
        val formatted = formatSeconds(state.remainingSeconds)
        val title = if (state.isWarning) {
            "⚠️ Safe Timer Warning ($formatted)"
        } else {
            "Safe Timer Active ($formatted)"
        }
        val text = if (state.isWarning) {
            "Tap \"I'm safe\" now or SOS SMS will be sent."
        } else {
            "Tap \"I'm safe\" to cancel SOS."
        }

        return NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(createOpenAppIntent())
            .addAction(0, "I'm safe", createCancelPendingIntent())
            .build()
    }

    private fun createOpenAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createCancelPendingIntent(): PendingIntent {
        val intent = Intent(this, SafeTimerService::class.java).apply {
            action = ACTION_CANCEL
        }
        return PendingIntent.getService(
            this,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val ongoingChannel = NotificationChannel(
            CHANNEL_ONGOING,
            "Safe Timer Countdown",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows the active Safe Timer countdown"
        }
        val alertChannel = NotificationChannel(
            CHANNEL_ALERT,
            "Safe Timer Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "30-second warning and SOS alerts"
        }
        nm.createNotificationChannel(ongoingChannel)
        nm.createNotificationChannel(alertChannel)
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        releaseWakeLock()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WomenSafetyApp:SafeTimer")
            .apply {
                setReferenceCounted(false)
                acquire(timeoutMs)
            }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    companion object {
        const val ACTION_START = "com.example.womensafetyapp.SAFE_TIMER_START"
        const val ACTION_CANCEL = "com.example.womensafetyapp.SAFE_TIMER_CANCEL"
        const val EXTRA_DURATION_SECONDS = "extra_duration_seconds"

        private const val CHANNEL_ONGOING = "safe_timer_ongoing"
        private const val CHANNEL_ALERT = "safe_timer_alert"
        private const val NOTIFICATION_ID_ONGOING = 2001
        private const val NOTIFICATION_ID_ALERT = 2002
        private const val WARNING_THRESHOLD_SECONDS = 30L

        @Volatile
        var currentState: SafeTimerState = SafeTimerState()
            private set

        private val listeners = CopyOnWriteArraySet<(SafeTimerState) -> Unit>()

        fun addListener(listener: (SafeTimerState) -> Unit) {
            listeners.add(listener)
            listener(currentState)
        }

        fun removeListener(listener: (SafeTimerState) -> Unit) {
            listeners.remove(listener)
        }

        private fun updateState(state: SafeTimerState) {
            currentState = state
            for (listener in listeners) {
                listener(state)
            }
        }

        fun formatSeconds(totalSeconds: Long): String {
            val mins = totalSeconds / 60
            val secs = totalSeconds % 60
            return String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
