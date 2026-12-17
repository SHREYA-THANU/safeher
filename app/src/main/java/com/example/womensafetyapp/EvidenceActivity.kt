package com.example.womensafetyapp

import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class EvidenceActivity : AppCompatActivity() {

    private lateinit var tvEmpty: TextView
    private lateinit var lvEvidence: ListView
    private val evidenceFiles = mutableListOf<File>()
    private lateinit var adapter: EvidenceAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_evidence)

        tvEmpty = findViewById(R.id.tvEmptyEvidence)
        lvEvidence = findViewById(R.id.lvEvidence)

        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }

        adapter = EvidenceAdapter()
        lvEvidence.adapter = adapter
        lvEvidence.setOnItemClickListener { _, _, position, _ ->
            val file = evidenceFiles.getOrNull(position) ?: return@setOnItemClickListener
            val intent = Intent(this, EvidenceViewerActivity::class.java).apply {
                putExtra(EvidenceViewerActivity.EXTRA_FILE_PATH, file.absolutePath)
            }
            startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshEvidenceList()
    }

    private fun refreshEvidenceList() {
        val evidenceDir = File(filesDir, "evidence")
        val files = evidenceDir.listFiles()
            ?.filter { it.isFile && isSupportedMedia(it) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

        evidenceFiles.clear()
        evidenceFiles.addAll(files)
        adapter.notifyDataSetChanged()

        tvEmpty.visibility = if (evidenceFiles.isEmpty()) View.VISIBLE else View.GONE
        lvEvidence.visibility = if (evidenceFiles.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun isSupportedMedia(file: File): Boolean {
        val ext = file.extension.lowercase(Locale.US)
        return ext == "jpg" || ext == "jpeg" || ext == "png" || ext == "mp4"
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle("Delete Evidence")
            .setMessage("Are you sure you want to delete ${file.name}? This cannot be undone.")
            .setPositiveButton("Delete") { _, _ ->
                if (file.delete()) {
                    Toast.makeText(this, "Deleted ${file.name}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Failed to delete ${file.name}", Toast.LENGTH_SHORT).show()
                }
                refreshEvidenceList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private inner class EvidenceAdapter :
        ArrayAdapter<File>(this, R.layout.item_evidence, evidenceFiles) {

        private val dateFormat = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(context)
                .inflate(R.layout.item_evidence, parent, false)

            val file = evidenceFiles[position]
            val isVideo = file.extension.lowercase(Locale.US) == "mp4"
            val label = if (isVideo) "🎥 Video" else "📷 Photo"
            val sizeText = Formatter.formatShortFileSize(context, file.length())
            val timeText = dateFormat.format(Date(file.lastModified()))

            view.findViewById<TextView>(R.id.tvEvidenceTitle).text = "$label  •  ${file.name}"
            view.findViewById<TextView>(R.id.tvEvidenceMeta).text = "$timeText  •  $sizeText"
            view.findViewById<Button>(R.id.btnDeleteEvidence).setOnClickListener {
                confirmDelete(file)
            }
            return view
        }
    }
}
