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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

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
                pushPlaylistToWeb()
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

    private fun getSavedSongsArray(): JSONArray {
        val prefs = getSharedPreferences("nsh_piano_prefs", MODE_PRIVATE)
        val raw = prefs.getString("saved_songs_json", "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun saveSongsArray(arr: JSONArray) {
        val prefs = getSharedPreferences("nsh_piano_prefs", MODE_PRIVATE)
        prefs.edit().putString("saved_songs_json", arr.toString()).apply()
    }

    private fun pushPlaylistToWeb() {
        if (!::webView.isInitialized) return
        val arr = getSavedSongsArray()
        webView.post {
            webView.evaluateJavascript("window.onPlaylistLoaded && window.onPlaylistLoaded($arr)", null)
        }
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

            // Lưu file MIDI vào bộ nhớ nội bộ của app để dùng vĩnh viễn trừ khi xóa
            val dir = File(filesDir, "saved_midis").apply { mkdirs() }
            val id = UUID.randomUUID().toString().take(8)
            val savedFile = File(dir, "${id}.mid")
            savedFile.writeBytes(bytes)

            val arr = getSavedSongsArray()
            val item = JSONObject().apply {
                put("id", id)
                put("title", song.title)
                put("sourceType", "midi")
                put("filePath", savedFile.absolutePath)
                put("noteCount", song.notes.size)
                put("durationSec", song.durationSec)
                put("suggestedTranspose", song.suggestedTranspose)
            }
            arr.put(item)
            saveSongsArray(arr)
            pushPlaylistToWeb()

            val json = JSONObject().apply {
                put("title", song.title)
                put("noteCount", song.notes.size)
                put("durationSec", song.durationSec)
                put("suggestedTranspose", song.suggestedTranspose)
            }
            webView.post {
                webView.evaluateJavascript("window.onSongLoaded && window.onSongLoaded($json)", null)
            }
            Toast.makeText(this, "Đã nạp & lưu: $name (${song.notes.size} nốt)", Toast.LENGTH_SHORT).show()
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
        fun loadSheetText(text: String, bpm: Int, title: String, saveToList: Boolean): String {
            val song = MusicEngine.parseTextSheet(text, bpm, title)
            if (song.notes.isEmpty()) {
                return JSONObject().put("success", false).toString()
            }
            PianoState.currentSong = song
            runOnUiThread { overlayManager.updateControlBar() }

            if (saveToList) {
                val arr = getSavedSongsArray()
                val id = UUID.randomUUID().toString().take(8)
                val item = JSONObject().apply {
                    put("id", id)
                    put("title", song.title)
                    put("sourceType", "sheet")
                    put("sheet", text)
                    put("bpm", bpm)
                    put("noteCount", song.notes.size)
                    put("durationSec", song.durationSec)
                    put("suggestedTranspose", song.suggestedTranspose)
                }
                arr.put(item)
                saveSongsArray(arr)
                runOnUiThread { pushPlaylistToWeb() }
            }

            return JSONObject().apply {
                put("success", true)
                put("title", song.title)
                put("noteCount", song.notes.size)
                put("durationSec", song.durationSec)
                put("suggestedTranspose", song.suggestedTranspose)
            }.toString()
        }

        @JavascriptInterface
        fun playSavedSong(id: String): String {
            val arr = getSavedSongsArray()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                if (obj.optString("id") == id) {
                    return try {
                        val song = if (obj.optString("sourceType") == "midi") {
                            val file = File(obj.optString("filePath"))
                            if (!file.exists()) {
                                return JSONObject().put("success", false).put("error", "Không tìm thấy file").toString()
                            }
                            MusicEngine.parseMidi(file.readBytes(), obj.optString("title"))
                        } else {
                            MusicEngine.parseTextSheet(
                                obj.optString("sheet"),
                                obj.optInt("bpm", 110),
                                obj.optString("title")
                            )
                        }
                        PianoState.currentSong = song
                        runOnUiThread { overlayManager.updateControlBar() }
                        JSONObject().apply {
                            put("success", true)
                            put("title", song.title)
                            put("noteCount", song.notes.size)
                            put("durationSec", song.durationSec)
                            put("suggestedTranspose", song.suggestedTranspose)
                        }.toString()
                    } catch (e: Exception) {
                        JSONObject().put("success", false).put("error", e.message).toString()
                    }
                }
            }
            return JSONObject().put("success", false).put("error", "Không tìm thấy bài hát").toString()
        }

        @JavascriptInterface
        fun removeSavedSong(id: String) {
            val arr = getSavedSongsArray()
            val next = JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                if (obj.optString("id") == id) {
                    val fp = obj.optString("filePath")
                    if (fp.isNotEmpty()) {
                        try { File(fp).delete() } catch (_: Exception) {}
                    }
                } else {
                    next.put(obj)
                }
            }
            saveSongsArray(next)
            runOnUiThread { pushPlaylistToWeb() }
        }

        @JavascriptInterface
        fun clearSavedSongs() {
            val dir = File(filesDir, "saved_midis")
            if (dir.exists()) {
                try { dir.deleteRecursively() } catch (_: Exception) {}
            }
            saveSongsArray(JSONArray())
            runOnUiThread { pushPlaylistToWeb() }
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
            runOnUiThread {
                pushStatusToWeb()
                pushPlaylistToWeb()
            }
        }

        @JavascriptInterface
        fun checkForUpdates() {
            val currentVer = "1.2.0"
            Thread {
                try {
                    val url = URL("https://api.github.com/repos/Boyythtb/NTH_Auto_Piano/releases/latest")
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 6000
                        readTimeout = 6000
                        setRequestProperty("User-Agent", "NTH-AutoPiano-Android")
                    }
                    val body = conn.inputStream.bufferedReader().readText()
                    val json = JSONObject(body)
                    val tag = json.optString("tag_name", "").trimStart('v', 'V')
                    var dlUrl = json.optString("html_url", "https://github.com/Boyythtb/NTH_Auto_Piano/releases")
                    val assets = json.optJSONArray("assets")
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            if (a.optString("name", "").endsWith(".apk", ignoreCase = true)) {
                                dlUrl = a.optString("browser_download_url", dlUrl)
                                break
                            }
                        }
                    }
                    val curParts = currentVer.split(".").mapNotNull { it.toIntOrNull() }
                    val newParts = tag.split(".").mapNotNull { it.toIntOrNull() }
                    val maxLen = maxOf(curParts.size, newParts.size)
                    var hasNew = false
                    for (i in 0 until maxLen) {
                        val n = newParts.getOrElse(i) { 0 }
                        val c = curParts.getOrElse(i) { 0 }
                        if (n != c) {
                            hasNew = n > c
                            break
                        }
                    }
                    runOnUiThread {
                        if (hasNew) {
                            Toast.makeText(this@MainActivity, "Có bản mới v$tag! Đang mở link tải...", Toast.LENGTH_LONG).show()
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dlUrl)))
                        } else {
                            Toast.makeText(this@MainActivity, "Bạn đang dùng bản mới nhất (v$currentVer)", Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (_: Exception) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "Chưa kiểm tra được bản cập nhật.", Toast.LENGTH_SHORT).show()
                    }
                }
            }.start()
        }
    }
}
