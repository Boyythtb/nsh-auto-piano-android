package com.tboystudio.nshautopiano

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var overlayManager: FloatingOverlayManager

    private lateinit var tvHeaderStatus: TextView
    private lateinit var tvAccStatus: TextView
    private lateinit var tvOverlayStatus: TextView
    private lateinit var tvCalibInfo: TextView
    private lateinit var tvSongTitle: TextView
    private lateinit var tvSongMeta: TextView
    private lateinit var tvSpeedVal: TextView
    private lateinit var tvTransposeVal: TextView
    private lateinit var seekTranspose: SeekBar

    private lateinit var tabPlayer: LinearLayout
    private lateinit var tabSheet: LinearLayout
    private lateinit var tabSettings: LinearLayout

    private lateinit var navPlayer: TextView
    private lateinit var navSheet: TextView
    private lateinit var navSettings: TextView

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

        tvHeaderStatus = findViewById(R.id.tvHeaderStatus)
        tvAccStatus = findViewById(R.id.tvAccStatus)
        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        tvCalibInfo = findViewById(R.id.tvCalibInfo)
        tvSongTitle = findViewById(R.id.tvSongTitle)
        tvSongMeta = findViewById(R.id.tvSongMeta)
        tvSpeedVal = findViewById(R.id.tvSpeedVal)
        tvTransposeVal = findViewById(R.id.tvTransposeVal)
        seekTranspose = findViewById(R.id.seekTranspose)

        tabPlayer = findViewById(R.id.tabPlayer)
        tabSheet = findViewById(R.id.tabSheet)
        tabSettings = findViewById(R.id.tabSettings)

        navPlayer = findViewById(R.id.navPlayer)
        navSheet = findViewById(R.id.navSheet)
        navSettings = findViewById(R.id.navSettings)

        // Chuyển Tab
        navPlayer.setOnClickListener { switchTab(0) }
        navSheet.setOnClickListener { switchTab(1) }
        navSettings.setOnClickListener { switchTab(2) }

        // Quyền hệ thống
        findViewById<View>(R.id.btnEnableAcc).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<View>(R.id.btnEnableOverlay).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        // Mở file MIDI
        findViewById<View>(R.id.btnOpenMidi).setOnClickListener {
            pickMidiLauncher.launch(arrayOf("audio/midi", "audio/x-midi", "*/*"))
        }

        // Tab Sheet & Bài mẫu
        val etSheet = findViewById<EditText>(R.id.etSheet)
        val etBpm = findViewById<EditText>(R.id.etBpm)
        findViewById<View>(R.id.btnLoadSheet).setOnClickListener {
            val text = etSheet.text.toString()
            val bpm = etBpm.text.toString().toIntOrNull() ?: 110
            loadSheetAndSwitch(text, bpm, "Sheet Tự Nhập")
        }

        findViewById<View>(R.id.btnSample1).setOnClickListener {
            val s = "Z X C V B N M A S D F G H J Q W E R T Y U"
            etBpm.setText("140")
            etSheet.setText(s)
            loadSheetAndSwitch(s, 140, "Kiểm Tra 21 Phím")
        }

        findViewById<View>(R.id.btnSample2).setOnClickListener {
            val s = "5. 1 3 5 1' - 7 6 5 - 3 4 5 6 5 - - - 5. 1 3 5 1' - 7 6 5 - 2 3 4 2 1 -"
            etBpm.setText("96")
            etSheet.setText(s)
            loadSheetAndSwitch(s, 96, "Ánh Trăng Nói Hộ Lòng Tôi")
        }

        findViewById<View>(R.id.btnSample3).setOnClickListener {
            val s = "(Z G) D S A G. - S D G H G - (X H) G D S A - G. A S D S - (C J) Q W E Q - H G D S A -"
            etBpm.setText("108")
            etSheet.setText(s)
            loadSheetAndSwitch(s, 108, "Thanh Phong Ngâm")
        }

        // Điều chỉnh Speed & Transpose
        findViewById<View>(R.id.btnAutoTranspose).setOnClickListener {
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

        // Bật Thanh Điều Khiển Nổi
        findViewById<View>(R.id.btnShowOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Hãy cấp quyền Hiển thị trên app khác ở tab Cài Đặt!", Toast.LENGTH_SHORT).show()
                switchTab(2)
                return@setOnClickListener
            }
            if (AutoPianoAccessibilityService.instance == null) {
                Toast.makeText(this, "Hãy bật Quyền Trợ Năng ở tab Cài Đặt trước!", Toast.LENGTH_SHORT).show()
                switchTab(2)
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
        loadSavedCalibration()
        refreshPermissionBadges()
    }

    private fun switchTab(idx: Int) {
        tabPlayer.visibility = if (idx == 0) View.VISIBLE else View.GONE
        tabSheet.visibility = if (idx == 1) View.VISIBLE else View.GONE
        tabSettings.visibility = if (idx == 2) View.VISIBLE else View.GONE

        val navs = listOf(navPlayer, navSheet, navSettings)
        navs.forEachIndexed { i, tv ->
            if (i == idx) {
                tv.setBackgroundResource(R.drawable.bg_tab_active)
                tv.setTextColor(Color.parseColor("#0D9488"))
            } else {
                tv.background = null
                tv.setTextColor(Color.parseColor("#64748B"))
            }
        }
    }

    private fun loadSheetAndSwitch(text: String, bpm: Int, title: String) {
        val song = MusicEngine.parseTextSheet(text, bpm, title)
        if (song.notes.isEmpty()) {
            Toast.makeText(this, "Không tìm thấy nốt hợp lệ trong Sheet", Toast.LENGTH_SHORT).show()
            return
        }
        PianoState.currentSong = song
        updateSongUi()
        overlayManager.updateControlBar()
        switchTab(0)
        Toast.makeText(this, "Đã nạp ${song.notes.size} nốt!", Toast.LENGTH_SHORT).show()
    }

    private fun refreshPermissionBadges() {
        val accOk = AutoPianoAccessibilityService.instance != null
        val ovOk = Settings.canDrawOverlays(this)

        if (accOk && ovOk) {
            tvHeaderStatus.text = "✓ Sẵn sàng"
            tvHeaderStatus.setBackgroundResource(R.drawable.bg_pill_ok)
            tvHeaderStatus.setTextColor(Color.parseColor("#047857"))
        } else {
            tvHeaderStatus.text = "Chưa đủ quyền"
            tvHeaderStatus.setBackgroundResource(R.drawable.bg_pill_warn)
            tvHeaderStatus.setTextColor(Color.parseColor("#B45309"))
        }

        if (accOk) {
            tvAccStatus.text = "✓ Trợ năng (Tự chạm): Đã bật"
            tvAccStatus.setBackgroundResource(R.drawable.bg_pill_ok)
            tvAccStatus.setTextColor(Color.parseColor("#047857"))
        } else {
            tvAccStatus.text = "⚠ Trợ năng (Tự chạm): Chưa bật"
            tvAccStatus.setBackgroundResource(R.drawable.bg_pill_warn)
            tvAccStatus.setTextColor(Color.parseColor("#B45309"))
        }

        if (ovOk) {
            tvOverlayStatus.text = "✓ Cửa sổ nổi: Đã cấp quyền"
            tvOverlayStatus.setBackgroundResource(R.drawable.bg_pill_ok)
            tvOverlayStatus.setTextColor(Color.parseColor("#047857"))
        } else {
            tvOverlayStatus.text = "⚠ Cửa sổ nổi: Chưa cấp quyền"
            tvOverlayStatus.setBackgroundResource(R.drawable.bg_pill_warn)
            tvOverlayStatus.setTextColor(Color.parseColor("#B45309"))
        }

        tvCalibInfo.text = "Cao-Đô: (${PianoState.topLeftX.toInt()}, ${PianoState.topLeftY.toInt()}) • " +
            "Thấp-Si: (${PianoState.bottomRightX.toInt()}, ${PianoState.bottomRightY.toInt()})"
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
