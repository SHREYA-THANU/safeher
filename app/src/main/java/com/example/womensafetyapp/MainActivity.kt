
package com.example.womensafetyapp

import android.Manifest
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var btnLocation: Button
    private lateinit var btnSOS: Button
    private lateinit var btnSiren: Button
    private lateinit var sirenController: SirenController
    private var sosCountdownTimer: CountDownTimer? = null
    private var sosCountdownDialog: AlertDialog? = null

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchAndShareLocation()
        } else {
            Toast.makeText(
                this,
                "Location permission denied. Enable it in Settings to share your location.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val sosPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val smsGranted = permissions[Manifest.permission.SEND_SMS] == true ||
            SosManager.hasSmsPermission(this)
        if (smsGranted) {
            startSosCountdown()
        } else {
            Toast.makeText(
                this,
                "SMS permission denied. Enable it in Settings to send automatic SOS alerts.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnLocation = findViewById(R.id.btnLocation)
        btnSOS = findViewById(R.id.btnSOS)
        btnSiren = findViewById(R.id.btnSiren)
        sirenController = SirenController(this)

        findViewById<Button>(R.id.btnContacts).setOnClickListener {
            startActivity(Intent(this, ContactsActivity::class.java))
        }

        findViewById<Button>(R.id.btnCamera).setOnClickListener {
            startActivity(Intent(this, CameraActivity::class.java))
        }

        findViewById<Button>(R.id.btnVideo).setOnClickListener {
            startActivity(Intent(this, VideoActivity::class.java))
        }

        findViewById<Button>(R.id.btnEvidence).setOnClickListener {
            startActivity(Intent(this, EvidenceActivity::class.java))
        }

        btnLocation.setOnClickListener {
            if (LocationHelper.hasLocationPermission(this)) {
                fetchAndShareLocation()
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }

        btnSOS.setOnClickListener {
            handleSosClick()
        }

        btnSiren.setOnClickListener {
            toggleSiren()
        }
    }

    override fun onDestroy() {
        sirenController.stop()
        cancelSosCountdown()
        super.onDestroy()
    }

    private fun toggleSiren() {
        if (sirenController.isRunning) {
            sirenController.stop()
            btnSiren.text = "🔊 Start Siren"
            btnSiren.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#E65100"))
        } else {
            sirenController.start()
            btnSiren.text = "🔇 Stop Siren"
            btnSiren.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#B71C1C"))
            if (!sirenController.hasTorch) {
                Toast.makeText(this, "Siren started (no torch available on this device)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun handleSosClick() {
        val contacts = EmergencyContactsStore.getContacts(this)
        if (contacts.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("No Emergency Contacts")
                .setMessage("Please add at least one emergency contact before sending an SOS alert.")
                .setPositiveButton("Add Contact") { _, _ ->
                    startActivity(Intent(this, ContactsActivity::class.java))
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }

        val missingPermissions = mutableListOf<String>()
        if (!SosManager.hasSmsPermission(this)) {
            missingPermissions.add(Manifest.permission.SEND_SMS)
        }
        if (!LocationHelper.hasLocationPermission(this)) {
            missingPermissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
            missingPermissions.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }

        if (missingPermissions.isEmpty()) {
            startSosCountdown()
        } else {
            sosPermissionLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    private fun startSosCountdown() {
        cancelSosCountdown()

        val dialog = AlertDialog.Builder(this)
            .setTitle("Sending SOS Alert")
            .setMessage("Sending SOS in 3 seconds...")
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ ->
                cancelSosCountdown()
                Toast.makeText(this, "SOS cancelled", Toast.LENGTH_SHORT).show()
            }
            .create()

        sosCountdownDialog = dialog
        dialog.show()

        sosCountdownTimer = object : CountDownTimer(3000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsLeft = ((millisUntilFinished + 999L) / 1000L).toInt().coerceAtLeast(1)
                dialog.setMessage("Sending SOS in $secondsLeft second${if (secondsLeft == 1) "" else "s"}...")
            }

            override fun onFinish() {
                dialog.dismiss()
                sosCountdownDialog = null
                sosCountdownTimer = null
                executeSosAlert()
            }
        }.start()
    }

    private fun cancelSosCountdown() {
        sosCountdownTimer?.cancel()
        sosCountdownTimer = null
        sosCountdownDialog?.dismiss()
        sosCountdownDialog = null
    }

    private fun executeSosAlert() {
        val contacts = EmergencyContactsStore.getContacts(this)
        if (contacts.isEmpty()) return

        btnSOS.isEnabled = false
        val originalText = btnSOS.text
        btnSOS.text = "SENDING"

        LocationHelper.fetchCurrentLocationWithSource(this) { locationResult ->
            val message = SosManager.buildSosMessage(locationResult)
            SosManager.sendSosSms(this, contacts, message) { results ->
                btnSOS.isEnabled = true
                btnSOS.text = originalText
                if (!isFinishing && !isDestroyed) {
                    showSosResultDialog(results, locationResult)
                }
            }
        }
    }

    private fun showSosResultDialog(
        results: List<SmsSendResult>,
        locationResult: LocationFetchResult
    ) {
        val sentLines = results.filter { it.sent }
            .map { "• ${it.contact.name} (${it.contact.phone}): Sent" }
        val failedLines = results.filterNot { it.sent }
            .map { "• ${it.contact.name} (${it.contact.phone}): Failed - ${it.errorMessage ?: "Unknown error"}" }

        val locationNote = when {
            locationResult.location == null -> "Location: Unavailable (alert sent without location)."
            locationResult.isCached -> "Location: Used older cached location."
            else -> "Location: Current GPS location included."
        }

        val summary = buildString {
            appendLine(locationNote)
            appendLine()
            if (sentLines.isNotEmpty()) {
                appendLine("Sent:")
                sentLines.forEach { appendLine(it) }
            }
            if (failedLines.isNotEmpty()) {
                if (sentLines.isNotEmpty()) appendLine()
                appendLine("Failed:")
                failedLines.forEach { appendLine(it) }
            }
        }.trim()

        val title = when {
            failedLines.isEmpty() -> "SOS Sent"
            sentLines.isEmpty() -> "SOS Failed"
            else -> "SOS Partially Sent"
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(summary)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun fetchAndShareLocation() {
        btnLocation.isEnabled = false
        val originalText = btnLocation.text
        btnLocation.text = "Getting location..."

        LocationHelper.fetchCurrentLocation(this) { location ->
            btnLocation.isEnabled = true
            btnLocation.text = originalText

            if (location == null) {
                Toast.makeText(
                    this,
                    "Unable to get current location. Please turn on GPS/Location.",
                    Toast.LENGTH_LONG
                ).show()
                return@fetchCurrentLocation
            }

            val mapsUrl = LocationHelper.formatMapsUrl(location)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "My current location: $mapsUrl")
            }
            startActivity(Intent.createChooser(shareIntent, "Share Location via"))
        }
    }
}
