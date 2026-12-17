package com.example.womensafetyapp

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.util.Locale

class EvidenceViewerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FILE_PATH = "extra_file_path"
    }

    private var currentFile: File? = null
    private lateinit var videoView: VideoView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_evidence_viewer)

        val btnBack = findViewById<Button>(R.id.btnBackViewer)
        val btnDelete = findViewById<Button>(R.id.btnDeleteViewer)
        val tvTitle = findViewById<TextView>(R.id.tvViewerTitle)
        val imageView = findViewById<ImageView>(R.id.ivEvidencePhoto)
        videoView = findViewById(R.id.vvEvidenceVideo)

        btnBack.setOnClickListener { finish() }

        val path = intent.getStringExtra(EXTRA_FILE_PATH)
        val evidenceDir = File(filesDir, "evidence").canonicalFile
        val file = path?.let { File(it).canonicalFile }

        if (file == null || !file.exists() || !file.isFile || file.parentFile != evidenceDir) {
            Toast.makeText(this, "Evidence file not found.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        currentFile = file
        tvTitle.text = file.name

        btnDelete.setOnClickListener {
            confirmDelete(file)
        }

        val isVideo = file.extension.lowercase(Locale.US) == "mp4"
        if (isVideo) {
            imageView.visibility = View.GONE
            videoView.visibility = View.VISIBLE
            val controller = MediaController(this)
            controller.setAnchorView(videoView)
            videoView.setMediaController(controller)
            videoView.setVideoURI(Uri.fromFile(file))
            videoView.setOnPreparedListener { mediaPlayer ->
                mediaPlayer.isLooping = false
                videoView.start()
            }
            videoView.setOnErrorListener { _, _, _ ->
                Toast.makeText(this, "Unable to play this video.", Toast.LENGTH_LONG).show()
                true
            }
        } else {
            videoView.visibility = View.GONE
            imageView.visibility = View.VISIBLE
            imageView.setImageURI(Uri.fromFile(file))
        }
    }

    override fun onPause() {
        super.onPause()
        if (::videoView.isInitialized && videoView.isPlaying) {
            videoView.pause()
        }
    }

    override fun onDestroy() {
        if (::videoView.isInitialized) {
            videoView.stopPlayback()
        }
        super.onDestroy()
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle("Delete Evidence")
            .setMessage("Are you sure you want to delete ${file.name}? This cannot be undone.")
            .setPositiveButton("Delete") { _, _ ->
                if (::videoView.isInitialized) {
                    videoView.stopPlayback()
                }
                if (file.delete()) {
                    Toast.makeText(this, "Deleted ${file.name}", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    Toast.makeText(this, "Failed to delete ${file.name}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
