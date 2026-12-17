package com.example.womensafetyapp

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean

data class SmsSendResult(
    val contact: EmergencyContact,
    val sent: Boolean,
    val errorMessage: String? = null
)

/**
 * Sends SOS SMS messages via [SmsManager] and reports actual per-contact send results.
 */
object SosManager {

    private const val ACTION_SMS_SENT = "com.example.womensafetyapp.ACTION_SOS_SMS_SENT"
    private const val EXTRA_INDEX = "extra_index"
    private const val SEND_TIMEOUT_MS = 15_000L

    fun hasSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun buildSosMessage(locationResult: LocationFetchResult): String {
        val location = locationResult.location
        return when {
            location == null ->
                "SOS! I need help! Current location is unavailable."
            locationResult.isCached ->
                "SOS! I need help! Last known (cached) location: ${LocationHelper.formatMapsUrl(location)}"
            else ->
                "SOS! I need help! My current location: ${LocationHelper.formatMapsUrl(location)}"
        }
    }

    fun sendSosSms(
        context: Context,
        contacts: List<EmergencyContact>,
        message: String,
        onComplete: (List<SmsSendResult>) -> Unit
    ) {
        if (contacts.isEmpty()) {
            onComplete(emptyList())
            return
        }

        if (!hasSmsPermission(context)) {
            onComplete(contacts.map { SmsSendResult(it, sent = false, errorMessage = "SMS permission denied") })
            return
        }

        val smsManager = getSmsManager(context)
        if (smsManager == null) {
            onComplete(contacts.map { SmsSendResult(it, sent = false, errorMessage = "SMS service unavailable on this device") })
            return
        }

        val appContext = context.applicationContext
        val results = arrayOfNulls<SmsSendResult>(contacts.size)
        val completed = AtomicBoolean(false)
        val handler = Handler(Looper.getMainLooper())
        val baseRequestCode = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
        val action = "$ACTION_SMS_SENT.$baseRequestCode"

        var receiver: BroadcastReceiver? = null

        fun finishIfReady(force: Boolean = false) {
            if (!force && results.any { it == null }) return
            if (completed.compareAndSet(false, true)) {
                handler.removeCallbacksAndMessages(null)
                receiver?.let {
                    try {
                        appContext.unregisterReceiver(it)
                    } catch (_: IllegalArgumentException) {
                    }
                }
                val finalResults = contacts.mapIndexed { idx, contact ->
                    results[idx] ?: SmsSendResult(
                        contact = contact,
                        sent = false,
                        errorMessage = "Timed out waiting for SMS confirmation"
                    )
                }
                onComplete(finalResults)
            }
        }

        receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val index = intent?.getIntExtra(EXTRA_INDEX, -1) ?: -1
                if (index !in contacts.indices || results[index] != null) return

                results[index] = if (resultCode == Activity.RESULT_OK) {
                    SmsSendResult(contacts[index], sent = true)
                } else {
                    SmsSendResult(contacts[index], sent = false, errorMessage = describeSmsError(resultCode))
                }
                finishIfReady()
            }
        }

        ContextCompat.registerReceiver(
            appContext,
            receiver,
            IntentFilter(action),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        handler.postDelayed({ finishIfReady(force = true) }, SEND_TIMEOUT_MS)

        for ((index, contact) in contacts.withIndex()) {
            val sentIntent = Intent(action).apply {
                setPackage(appContext.packageName)
                putExtra(EXTRA_INDEX, index)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                baseRequestCode + index,
                sentIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            try {
                smsManager.sendTextMessage(contact.phone, null, message, pendingIntent, null)
            } catch (e: Exception) {
                results[index] = SmsSendResult(
                    contact = contact,
                    sent = false,
                    errorMessage = e.localizedMessage ?: "Failed to send SMS"
                )
            }
        }

        finishIfReady()
    }

    private fun getSmsManager(context: Context): SmsManager? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
    }

    private fun describeSmsError(resultCode: Int): String {
        return when (resultCode) {
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "Generic SMS failure"
            SmsManager.RESULT_ERROR_NO_SERVICE -> "No cellular service"
            SmsManager.RESULT_ERROR_NULL_PDU -> "Invalid SMS PDU"
            SmsManager.RESULT_ERROR_RADIO_OFF -> "Cellular radio is off"
            else -> "SMS failed (code $resultCode)"
        }
    }
}
