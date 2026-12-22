package com.tboystudio.nshautopiano

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var overlayManager: FloatingOverlayManager

    private val pickMidiLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) loadMidiFromUri(uri)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        overlayManager = FloatingOverlayManager(this)
        loadSavedCalibration()

        webView = findViewById(R.id.webView)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                pushStatusToWeb()
            }
        }
        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")
        webView.loadUrl("file:///android_asset/ui/index.html")

        PianoState.onStateChanged = {
            runOnUiThread {
                pushStatusToWeb()
                overlayManager.updateControlBar()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        loadSavedCalibration()
        pushStatusToWeb()
    }

    private fun pushStatusToWeb() {
        if (!::webView.isInitialized) return
        val accOk = AutoPianoAccessibilityService.instance != null
        val ovOk = Settings.canDrawOverlays(this)
        val json = JSONObject().apply {
            put("accOk", accOk)
            put("ovOk", ovOk)
            put("tlX", PianoState.topLeftX.toInt())
            put("tlY", PianoState.topLeftY.toInt())
            put("brX", PianoState.bottomRightX.toInt())
            put("brY", PianoState.bottomRightY.toInt())
        }
        webView.post {
            webView.evaluateJavascript("window.onStatusUpdate && window.onStatusUpdate($json)", null)
        }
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
            overlayManager.updateControlBar()

            val json = JSONObject().apply {
                put("title", song.title)
                put("noteCount", song.notes.size)
                put("durationSec", song.durationSec)
                put("suggestedTranspose", song.suggestedTranspose)
            }
            webView.post {
                webView.evaluateJavascript("window.onSongLoaded && window.onSongLoaded($json)", null)
            }
            Toast.makeText(this, "Đã nạp MIDI: $name (${song.notes.size} nốt)", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Lỗi đọc MIDI: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun getFileName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) return cursor.getString(idx)
        }
        return "Bai_Nhac.mid"
    }

    inner class AndroidBridge {
        @JavascriptInterface
        fun openMidiPicker() {
            runOnUiThread {
                pickMidiLauncher.launch(arrayOf("audio/midi", "audio/x-midi", "*/*"))
            }
        }

        @JavascriptInterface
        fun openAccessibilitySettings() {
            runOnUiThread {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        @JavascriptInterface
        fun openOverlaySettings() {
            runOnUiThread {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        @JavascriptInterface
        fun launchFloatingOverlay() {
            runOnUiThread {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Hãy cấp quyền Hiển thị trên ứng dụng khác trước!", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                if (AutoPianoAccessibilityService.instance == null) {
                    Toast.makeText(this@MainActivity, "Hãy bật Quyền Trợ Năng (Accessibility) trước!", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                overlayManager.showControlBar()
                Toast.makeText(this@MainActivity, "Đã bật thanh nổi! Mở game và bấm 🎯 Căn chỉnh.", Toast.LENGTH_LONG).show()
            }
        }

        @JavascriptInterface
        fun loadSheetText(text: String, bpm: Int, title: String): String {
            val song = MusicEngine.parseTextSheet(text, bpm, title)
            if (song.notes.isEmpty()) {
                return JSONObject().put("success", false).toString()
            }
            PianoState.currentSong = song
            runOnUiThread { overlayManager.updateControlBar() }
            return JSONObject().apply {
                put("success", true)
                put("title", song.title)
                put("noteCount", song.notes.size)
                put("durationSec", song.durationSec)
                put("suggestedTranspose", song.suggestedTranspose)
            }.toString()
        }

        @JavascriptInterface
        fun setSpeed(speed: Double) {
            PianoState.speed = speed.coerceIn(0.4, 2.5)
        }

        @JavascriptInterface
        fun setTranspose(tr: Int) {
            PianoState.transpose = tr.coerceIn(-24, 24)
        }

        @JavascriptInterface
        fun setMode36(enabled: Boolean) {
            PianoState.mode36Keys = enabled
        }

        @JavascriptInterface
        fun setAutoFold(enabled: Boolean) {
            PianoState.autoFold = enabled
        }

        @JavascriptInterface
        fun requestStatus() {
            runOnUiThread { pushStatusToWeb() }
        }
    }
}
