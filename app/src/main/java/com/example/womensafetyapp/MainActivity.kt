
package com.example.womensafetyapp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var btnLocation: Button
    private lateinit var btnSOS: Button
    private lateinit var btnSiren: Button
    private lateinit var btnSafeTimer: Button
    private lateinit var layoutSafeTimerActive: LinearLayout
    private lateinit var tvSafeTimerCountdown: TextView
    private lateinit var sirenController: SirenController
    private var sosCountdownTimer: CountDownTimer? = null
    private var sosCountdownDialog: AlertDialog? = null
    private val fakeCallHandler = Handler(Looper.getMainLooper())
    private var fakeCallRunnable: Runnable? = null

    private val safeTimerListener: (SafeTimerState) -> Unit = { state ->
        runOnUiThread {
            updateSafeTimerUi(state)
        }
    }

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

    private val safeTimerPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val smsGranted = permissions[Manifest.permission.SEND_SMS] == true ||
            SosManager.hasSmsPermission(this)
        if (!smsGranted) {
            Toast.makeText(
                this,
                "SMS permission denied. Safe Timer needs SMS permission to send SOS.",
                Toast.LENGTH_LONG
            ).show()
            return@registerForActivityResult
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(
                this,
                "Notification permission denied; countdown notification may be hidden.",
                Toast.LENGTH_LONG
            ).show()
        }

        showSafeTimerDurationDialog()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!AuthStore.isLoggedIn(this)) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        setContentView(R.layout.activity_main)

        btnLocation = findViewById(R.id.btnLocation)
        btnSOS = findViewById(R.id.btnSOS)
        btnSiren = findViewById(R.id.btnSiren)
        btnSafeTimer = findViewById(R.id.btnSafeTimer)
        layoutSafeTimerActive = findViewById(R.id.layoutSafeTimerActive)
        tvSafeTimerCountdown = findViewById(R.id.tvSafeTimerCountdown)
        sirenController = SirenController(this)

        findViewById<Button>(R.id.btnContacts).setOnClickListener {
            startActivity(Intent(this, ContactsActivity::class.java))
        }

        findViewById<Button>(R.id.btnProfile).setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        findViewById<Button>(R.id.btnHomeLogout).setOnClickListener {
            AuthStore.logout(this)
            val intent = Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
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

        findViewById<Button>(R.id.btnFakeCall).setOnClickListener {
            showFakeCallSetupDialog()
        }

        btnSafeTimer.setOnClickListener {
            handleSafeTimerClick()
        }

        findViewById<Button>(R.id.btnImSafe).setOnClickListener {
            val cancelIntent = Intent(this, SafeTimerService::class.java).apply {
                action = SafeTimerService.ACTION_CANCEL
            }
            startService(cancelIntent)
            Toast.makeText(this, "Safe Timer cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onStart() {
        super.onStart()
        SafeTimerService.addListener(safeTimerListener)
    }

    override fun onStop() {
        SafeTimerService.removeListener(safeTimerListener)
        super.onStop()
    }

    override fun onDestroy() {
        sirenController.stop()
        cancelSosCountdown()
        cancelScheduledFakeCall()
        super.onDestroy()
    }

    private fun handleSafeTimerClick() {
        val contacts = EmergencyContactsStore.getContacts(this)
        if (contacts.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("No Emergency Contacts")
                .setMessage("Please add at least one emergency contact before starting the Safe Timer.")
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            missingPermissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (missingPermissions.isEmpty()) {
            showSafeTimerDurationDialog()
        } else {
            safeTimerPermissionLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    private fun showSafeTimerDurationDialog() {
        val options = arrayOf("1 minute", "15 minutes", "30 minutes")
        val durationsSeconds = longArrayOf(60L, 15L * 60L, 30L * 60L)

        AlertDialog.Builder(this)
            .setTitle("Start Safe Timer")
            .setItems(options) { _, which ->
                val intent = Intent(this, SafeTimerService::class.java).apply {
                    action = SafeTimerService.ACTION_START
                    putExtra(SafeTimerService.EXTRA_DURATION_SECONDS, durationsSeconds[which])
                }
                ContextCompat.startForegroundService(this, intent)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateSafeTimerUi(state: SafeTimerState) {
        if (state.isRunning) {
            btnSafeTimer.visibility = View.GONE
            layoutSafeTimerActive.visibility = View.VISIBLE
            val timeText = SafeTimerService.formatSeconds(state.remainingSeconds)
            if (state.isWarning) {
                layoutSafeTimerActive.setBackgroundColor(ContextCompat.getColor(this, R.color.warning_bg))
                tvSafeTimerCountdown.setTextColor(ContextCompat.getColor(this, R.color.warning_text))
                tvSafeTimerCountdown.text = "⚠️ Warning: $timeText left — Tap I'm safe!"
            } else {
                layoutSafeTimerActive.setBackgroundColor(ContextCompat.getColor(this, R.color.timer_bg))
                tvSafeTimerCountdown.setTextColor(ContextCompat.getColor(this, R.color.timer_text))
                tvSafeTimerCountdown.text = "Safe Timer: $timeText"
            }
        } else {
            btnSafeTimer.visibility = View.VISIBLE
            layoutSafeTimerActive.visibility = View.GONE
        }
    }

    private fun showFakeCallSetupDialog() {
        val paddingPx = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(paddingPx, paddingPx / 2, paddingPx, 0)
        }

        val etCallerName = EditText(this).apply {
            hint = "Caller name (default: Mom)"
        }
        container.addView(etCallerName)

        val radioGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(0, paddingPx / 2, 0, 0)
        }
        val rb5 = RadioButton(this).apply { text = "5 seconds"; id = android.view.View.generateViewId(); isChecked = true }
        val rb10 = RadioButton(this).apply { text = "10 seconds"; id = android.view.View.generateViewId() }
        val rb30 = RadioButton(this).apply { text = "30 seconds"; id = android.view.View.generateViewId() }
        radioGroup.addView(rb5)
        radioGroup.addView(rb10)
        radioGroup.addView(rb30)
        container.addView(radioGroup)

        AlertDialog.Builder(this)
            .setTitle("Schedule Fake Call")
            .setView(container)
            .setPositiveButton("Start") { _, _ ->
                val callerName = etCallerName.text.toString().trim().ifEmpty { "Mom" }
                val delaySeconds = when (radioGroup.checkedRadioButtonId) {
                    rb10.id -> 10
                    rb30.id -> 30
                    else -> 5
                }
                scheduleFakeCall(callerName, delaySeconds)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun scheduleFakeCall(callerName: String, delaySeconds: Int) {
        cancelScheduledFakeCall()
        val runnable = Runnable {
            fakeCallRunnable = null
            if (!isFinishing && !isDestroyed) {
                val intent = Intent(this, FakeCallActivity::class.java).apply {
                    putExtra(FakeCallActivity.EXTRA_CALLER_NAME, callerName)
                }
                startActivity(intent)
            }
        }
        fakeCallRunnable = runnable
        fakeCallHandler.postDelayed(runnable, delaySeconds * 1000L)
        Toast.makeText(
            this,
            "Fake call from $callerName in $delaySeconds seconds",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun cancelScheduledFakeCall() {
        fakeCallRunnable?.let { fakeCallHandler.removeCallbacks(it) }
        fakeCallRunnable = null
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
