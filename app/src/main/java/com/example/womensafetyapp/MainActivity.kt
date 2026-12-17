
package com.example.womensafetyapp

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var btnLocation: Button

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnLocation = findViewById(R.id.btnLocation)

        findViewById<Button>(R.id.btnContacts).setOnClickListener {
            startActivity(Intent(this, ContactsActivity::class.java))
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
