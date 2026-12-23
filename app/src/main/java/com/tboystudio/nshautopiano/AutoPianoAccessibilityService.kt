package com.tboystudio.nshautopiano

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.PointF
import android.view.accessibility.AccessibilityEvent
import kotlin.math.abs

object PianoState {
    var currentSong: ParsedSong? = null
    var speed: Double = 1.0
    var transpose: Int = 0
    var autoFold: Boolean = true
    var mode36Keys: Boolean = true

    @Volatile
    var isPlaying: Boolean = false
    @Volatile
    var currentTimeSec: Double = 0.0

    // Tọa độ 2 điểm neo (Cao-Đô [Q] ở góc trên-trái, Thấp-Si [M] ở góc dưới-phải)
    var topLeftX: Float = 320f
    var topLeftY: Float = 520f
    var bottomRightX: Float = 1980f
    var bottomRightY: Float = 860f

    var onStateChanged: (() -> Unit)? = null

    fun getPointForMidi(midi: Int): PointF {
        val rowIdx = when {
            midi >= 72 -> 0 // Cao
            midi >= 60 -> 1 // Vừa
            else -> 2       // Thấp
        }
        val pc = midi % 12
        val xRatio = MusicEngine.CHROMATIC_X_RATIO[pc].toFloat()
        val yRatio = rowIdx / 2.0f

        val x = topLeftX + (bottomRightX - topLeftX) * xRatio
        val y = topLeftY + (bottomRightY - topLeftY) * yRatio
        return PointF(x, y)
    }
}

class AutoPianoAccessibilityService : AccessibilityService() {

    companion object {
        var instance: AutoPianoAccessibilityService? = null
            private set
    }

    private var playThread: Thread? = null
    @Volatile
    private var stopRequested = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        PianoState.onStateChanged?.invoke()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Không cần xử lý sự kiện giao diện
    }

    override fun onInterrupt() {
        stopPlayback()
    }

    override fun onDestroy() {
        stopPlayback()
        instance = null
        PianoState.onStateChanged?.invoke()
        super.onDestroy()
    }

    fun togglePlayPause() {
        if (PianoState.isPlaying) {
            stopPlayback()
        } else {
            startPlayback()
        }
    }

    fun startPlayback() {
        val song = PianoState.currentSong ?: return
        if (song.notes.isEmpty() || PianoState.isPlaying) return

        stopRequested = false
        PianoState.isPlaying = true
        PianoState.currentTimeSec = 0.0
        PianoState.onStateChanged?.invoke()

        playThread = Thread {
            val groups = mutableListOf<Pair<Double, MutableList<Int>>>()
            for (n in song.notes) {
                if (groups.isNotEmpty() && abs(n.timeSec - groups.last().first) <= 0.014) {
                    groups.last().second.add(n.midi)
                } else {
                    groups.add(n.timeSec to mutableListOf(n.midi))
                }
            }

            var idx = 0
            var lastNs = System.nanoTime()
            var lastUiNs = 0L

            while (idx < groups.size && !stopRequested) {
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs) / 1_000_000_000.0) * PianoState.speed
                lastNs = nowNs
                PianoState.currentTimeSec += dt

                val (targetSec, midis) = groups[idx]
                if (PianoState.currentTimeSec >= targetSec) {
                    val nextGap = if (idx + 1 < groups.size) groups[idx + 1].first - targetSec else 1.0
                    val limit = if (nextGap < 0.14) 1 else 2

                    // Ưu tiên nốt cao nhất (giai điệu), đoạn chạy nhanh chỉ giữ 1 nốt để không bị loạn
                    val points = midis.distinct().sortedDescending().mapNotNull { rawMidi ->
                        var m = rawMidi + PianoState.transpose
                        if (PianoState.autoFold) m = MusicEngine.foldToRange(m)
                        if (m !in 48..83) return@mapNotNull null
                        if (!PianoState.mode36Keys) m = MusicEngine.roundToNatural21(m)
                        PianoState.getPointForMidi(m)
                    }.distinctBy { "${it.x.toInt()}_${it.y.toInt()}" }.take(limit)

                    if (points.isNotEmpty()) {
                        dispatchMultiTouch(points)
                    }

                    idx++
                    PianoState.onStateChanged?.invoke()
                    lastUiNs = nowNs
                } else {
                    if (nowNs - lastUiNs > 150_000_000L) {
                        PianoState.onStateChanged?.invoke()
                        lastUiNs = nowNs
                    }
                    val sleepMs = (((targetSec - PianoState.currentTimeSec) / PianoState.speed) * 600.0)
                        .toLong().coerceIn(1L, 14L)
                    try {
                        Thread.sleep(sleepMs)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }

            PianoState.isPlaying = false
            PianoState.currentTimeSec = 0.0
            PianoState.onStateChanged?.invoke()
        }.apply { start() }
    }

    fun stopPlayback() {
        stopRequested = true
        playThread?.interrupt()
        playThread = null
        PianoState.isPlaying = false
        PianoState.currentTimeSec = 0.0
        PianoState.onStateChanged?.invoke()
    }

    private fun dispatchMultiTouch(points: List<PointF>) {
        // Android hỗ trợ tối đa ~10 ngón tay cùng lúc
        val builder = GestureDescription.Builder()
        for (pt in points.take(8)) {
            val path = Path().apply {
                moveTo(pt.x.coerceAtLeast(1f), pt.y.coerceAtLeast(1f))
            }
            builder.addStroke(GestureDescription.StrokeDescription(path, 0L, 28L))
        }
        dispatchGesture(builder.build(), null, null)
    }
}
