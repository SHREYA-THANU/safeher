package com.example.womensafetyapp

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class LoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (AuthStore.isLoggedIn(this)) {
            openHome()
            return
        }

        setContentView(R.layout.activity_login)

        val etPhone = findViewById<EditText>(R.id.etLoginPhone)
        val etPassword = findViewById<EditText>(R.id.etLoginPassword)

        findViewById<Button>(R.id.btnLogin).setOnClickListener {
            val error = AuthStore.login(
                this,
                etPhone.text?.toString().orEmpty(),
                etPassword.text?.toString().orEmpty()
            )
            if (error == null) {
                openHome()
            } else {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show()
            }
        }

        findViewById<Button>(R.id.btnGoToSignUp).setOnClickListener {
            startActivity(Intent(this, SignUpActivity::class.java))
        }
    }

    private fun openHome() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }
}
