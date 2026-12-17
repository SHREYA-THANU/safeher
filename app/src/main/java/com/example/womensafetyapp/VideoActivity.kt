package com.example.womensafetyapp

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class VideoActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var tvRecordingIndicator: TextView
    private lateinit var btnRecord: Button

    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null

    private val videoPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val cameraGranted = permissions[Manifest.permission.CAMERA] == true || hasCameraPermission()
        if (!cameraGranted) {
            btnRecord.isEnabled = false
            Toast.makeText(
                this,
                "Camera permission denied. Enable it in Settings to record video.",
                Toast.LENGTH_LONG
            ).show()
            finish()
            return@registerForActivityResult
        }

        if (!hasAudioPermission()) {
            Toast.makeText(
                this,
                "Microphone permission denied; video will be recorded without audio.",
                Toast.LENGTH_LONG
            ).show()
        }
        startCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_video)

        previewView = findViewById(R.id.videoPreview)
        tvRecordingIndicator = findViewById(R.id.tvRecordingIndicator)
        btnRecord = findViewById(R.id.btnRecord)
        btnRecord.isEnabled = false

        btnRecord.setOnClickListener {
            toggleRecording()
        }

        val missing = mutableListOf<String>()
        if (!hasCameraPermission()) missing.add(Manifest.permission.CAMERA)
        if (!hasAudioPermission()) missing.add(Manifest.permission.RECORD_AUDIO)

        if (missing.isEmpty()) {
            startCamera()
        } else {
            videoPermissionLauncher.launch(missing.toTypedArray())
        }
    }

    override fun onDestroy() {
        activeRecording?.stop()
        activeRecording = null
        super.onDestroy()
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = try {
                cameraProviderFuture.get()
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    "Unable to initialize camera: ${e.localizedMessage ?: "Unknown error"}",
                    Toast.LENGTH_LONG
                ).show()
                return@addListener
            }

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            val recorder = Recorder.Builder().build()
            val capture = VideoCapture.withOutput(recorder)

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture
                )
                videoCapture = capture
                btnRecord.isEnabled = true
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    "Unable to start video camera: ${e.localizedMessage ?: "Unknown error"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @SuppressLint("MissingPermission")
    private fun toggleRecording() {
        val currentRecording = activeRecording
        if (currentRecording != null) {
            btnRecord.isEnabled = false
            currentRecording.stop()
            activeRecording = null
            return
        }

        val capture = videoCapture ?: return
        val evidenceDir = File(filesDir, "evidence").apply { mkdirs() }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val videoFile = File(evidenceDir, "VID_$timestamp.mp4")

        val outputOptions = FileOutputOptions.Builder(videoFile).build()
        var pendingRecording = capture.output.prepareRecording(this, outputOptions)
        if (hasAudioPermission()) {
            pendingRecording = pendingRecording.withAudioEnabled()
        }

        btnRecord.isEnabled = false
        activeRecording = pendingRecording.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    btnRecord.isEnabled = true
                    btnRecord.text = "Stop Recording"
                    tvRecordingIndicator.text = "● REC 00:00"
                    tvRecordingIndicator.visibility = View.VISIBLE
                }

                is VideoRecordEvent.Status -> {
                    val totalSeconds = TimeUnit.NANOSECONDS.toSeconds(
                        event.recordingStats.recordedDurationNanos
                    )
                    val minutes = totalSeconds / 60
                    val seconds = totalSeconds % 60
                    tvRecordingIndicator.text = String.format(
                        Locale.US,
                        "● REC %02d:%02d",
                        minutes,
                        seconds
                    )
                }

                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    btnRecord.isEnabled = true
                    btnRecord.text = "Start Recording"
                    tvRecordingIndicator.visibility = View.GONE

                    if (!event.hasError()) {
                        Toast.makeText(
                            this,
                            "Video saved privately: ${videoFile.name}",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        if (videoFile.exists()) {
                            videoFile.delete()
                        }
                        Toast.makeText(
                            this,
                            "Failed to save video (error ${event.error})",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }
}
