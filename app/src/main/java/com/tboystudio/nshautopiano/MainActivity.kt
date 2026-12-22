package com.tboystudio.nshautopiano

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var overlayManager: FloatingOverlayManager

    private lateinit var tvAccStatus: TextView
    private lateinit var tvOverlayStatus: TextView
    private lateinit var tvSongTitle: TextView
    private lateinit var tvSongMeta: TextView
    private lateinit var tvSpeedVal: TextView
    private lateinit var tvTransposeVal: TextView
    private lateinit var seekTranspose: SeekBar

    private val pickMidiLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) loadMidiFromUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        overlayManager = FloatingOverlayManager(this)
        loadSavedCalibration()

        tvAccStatus = findViewById(R.id.tvAccStatus)
        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        tvSongTitle = findViewById(R.id.tvSongTitle)
        tvSongMeta = findViewById(R.id.tvSongMeta)
        tvSpeedVal = findViewById(R.id.tvSpeedVal)
        tvTransposeVal = findViewById(R.id.tvTransposeVal)
        seekTranspose = findViewById(R.id.seekTranspose)

        findViewById<Button>(R.id.btnEnableAcc).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnEnableOverlay).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        findViewById<Button>(R.id.btnOpenMidi).setOnClickListener {
            pickMidiLauncher.launch(arrayOf("audio/midi", "audio/x-midi", "*/*"))
        }

        val etSheet = findViewById<EditText>(R.id.etSheet)
        val etBpm = findViewById<EditText>(R.id.etBpm)
        findViewById<Button>(R.id.btnLoadSheet).setOnClickListener {
            val text = etSheet.text.toString()
            val bpm = etBpm.text.toString().toIntOrNull() ?: 110
            val song = MusicEngine.parseTextSheet(text, bpm, "Sheet Tự Nhập")
            if (song.notes.isEmpty()) {
                Toast.makeText(this, "Không tìm thấy nốt hợp lệ trong Sheet", Toast.LENGTH_SHORT).show()
            } else {
                PianoState.currentSong = song
                updateSongUi()
                overlayManager.updateControlBar()
                Toast.makeText(this, "Đã nạp ${song.notes.size} nốt!", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnAutoTranspose).setOnClickListener {
            val sug = PianoState.currentSong?.suggestedTranspose ?: 0
            PianoState.transpose = sug
            seekTranspose.progress = sug + 12
            tvTransposeVal.text = if (sug >= 0) "+$sug" else "$sug"
        }

        findViewById<SeekBar>(R.id.seekSpeed).setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val sp = 0.5 + (progress * 0.05)
                PianoState.speed = sp
                tvSpeedVal.text = String.format("%.2fx", sp)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        seekTranspose.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val tr = progress - 12
                PianoState.transpose = tr
                tvTransposeVal.text = if (tr >= 0) "+$tr" else "$tr"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        findViewById<CheckBox>(R.id.chkMode36).setOnCheckedChangeListener { _, isChecked ->
            PianoState.mode36Keys = isChecked
        }

        findViewById<CheckBox>(R.id.chkAutoFold).setOnCheckedChangeListener { _, isChecked ->
            PianoState.autoFold = isChecked
        }

        findViewById<Button>(R.id.btnShowOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Hãy cấp quyền Hiển thị trên ứng dụng khác trước!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            overlayManager.showControlBar()
            Toast.makeText(this, "Đã bật thanh nổi! Mở game Nghịch Thủy Hàn và bấm 🎯 Căn chỉnh.", Toast.LENGTH_LONG).show()
        }

        PianoState.onStateChanged = {
            runOnUiThread {
                refreshPermissionBadges()
                overlayManager.updateControlBar()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionBadges()
    }

    private fun refreshPermissionBadges() {
        val accOk = AutoPianoAccessibilityService.instance != null
        val ovOk = Settings.canDrawOverlays(this)
        tvAccStatus.text = if (accOk) "✓ Trợ năng (Tự chạm): Đã bật" else "⚠ Trợ năng (Tự chạm): Chưa bật"
        tvOverlayStatus.text = if (ovOk) "✓ Cửa sổ nổi: Đã cấp quyền" else "⚠ Cửa sổ nổi: Chưa cấp quyền"
    }

    private fun loadSavedCalibration() {
        val prefs = getSharedPreferences("nsh_piano_prefs", MODE_PRIVATE)
        PianoState.topLeftX = prefs.getFloat("tl_x", 320f)
        PianoState.topLeftY = prefs.getFloat("tl_y", 520f)
        PianoState.bottomRightX = prefs.getFloat("br_x", 1980f)
        PianoState.bottomRightY = prefs.getFloat("br_y", 860f)
    }

    private fun loadMidiFromUri(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
            val name = getFileName(uri).substringBeforeLast(".")
            val song = MusicEngine.parseMidi(bytes, name)
            PianoState.currentSong = song
            updateSongUi()
            overlayManager.updateControlBar()
            Toast.makeText(this, "Đã nạp MIDI: $name (${song.notes.size} nốt)", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Lỗi đọc MIDI: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateSongUi() {
        val s = PianoState.currentSong ?: return
        tvSongTitle.text = s.title
        val trStr = if (s.suggestedTranspose >= 0) "+${s.suggestedTranspose}" else "${s.suggestedTranspose}"
        tvSongMeta.text = "${s.notes.size} nốt • ${s.durationSec.toInt()}s • Gợi ý Transpose: $trStr"
    }

    private fun getFileName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) return cursor.getString(idx)
        }
        return "Bai_Nhac.mid"
    }
}
