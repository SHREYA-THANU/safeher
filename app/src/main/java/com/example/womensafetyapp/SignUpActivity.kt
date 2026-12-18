package com.example.womensafetyapp

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class SignUpActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sign_up)

        val etName = findViewById<EditText>(R.id.etSignUpName)
        val etPhone = findViewById<EditText>(R.id.etSignUpPhone)
        val etPassword = findViewById<EditText>(R.id.etSignUpPassword)

        findViewById<Button>(R.id.btnSignUp).setOnClickListener {
            val error = AuthStore.signUp(
                this,
                etName.text?.toString().orEmpty(),
                etPhone.text?.toString().orEmpty(),
                etPassword.text?.toString().orEmpty()
            )
            if (error == null) {
                Toast.makeText(this, "Account created!", Toast.LENGTH_SHORT).show()
                val intent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                startActivity(intent)
                finish()
            } else {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show()
            }
        }

        findViewById<Button>(R.id.btnGoToLogin).setOnClickListener {
            finish()
        }
    }
}
