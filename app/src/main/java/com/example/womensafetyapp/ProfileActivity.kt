package com.example.womensafetyapp

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class ProfileActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)

        val etName = findViewById<EditText>(R.id.etProfileName)
        val etPhone = findViewById<EditText>(R.id.etProfilePhone)

        AuthStore.getProfile(this)?.let { profile ->
            etName.setText(profile.name)
            etPhone.setText(profile.phone)
        }

        findViewById<Button>(R.id.btnBackProfile).setOnClickListener { finish() }

        findViewById<Button>(R.id.btnSaveProfile).setOnClickListener {
            val error = AuthStore.updateProfile(
                this,
                etName.text?.toString().orEmpty(),
                etPhone.text?.toString().orEmpty()
            )
            if (error == null) {
                Toast.makeText(this, "Profile updated", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show()
            }
        }

        findViewById<Button>(R.id.btnLogout).setOnClickListener {
            AuthStore.logout(this)
            val intent = Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
        }
    }
}
