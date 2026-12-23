package com.tboystudio.nshautopiano

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.hypot

class FloatingOverlayManager(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var controlBarView: View? = null
    private var calibrationView: CalibrationOverlayView? = null
    private var controlTitleText: TextView? = null
    private var controlPlayBtn: Button? = null

    private val overlayType: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    fun showControlBar() {
        if (controlBarView != null) {
            updateControlBar()
            return
        }

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 16, 24, 16)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5FFFFFF"))
                cornerRadius = 40f
                setStroke(3, Color.parseColor("#0D9488"))
            }
            elevation = 16f
        }

        val dragHandle = TextView(context).apply {
            text = "琴"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(18, 8, 18, 8)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0D9488"))
                cornerRadius = 22f
            }
        }

        val titleView = TextView(context).apply {
            text = PianoState.currentSong?.title ?: "Chưa chọn bài"
            textSize = 13f
            setTextColor(Color.parseColor("#0F172A"))
            maxLines = 1
            setPadding(18, 0, 18, 0)
        }
        controlTitleText = titleView

        val btnPlay = Button(context).apply {
            text = if (PianoState.isPlaying) "⏹ Dừng" else "▶ Đánh"
            textSize = 12f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0284C7"))
                cornerRadius = 20f
            }
            setPadding(20, 6, 20, 6)
            setOnClickListener {
                AutoPianoAccessibilityService.instance?.togglePlayPause()
                updateControlBar()
            }
        }
        controlPlayBtn = btnPlay

        val btnCalibrate = Button(context).apply {
            text = "🎯 Căn chỉnh"
            textSize = 12f
            setTextColor(Color.parseColor("#B45309"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FEF3C7"))
                cornerRadius = 20f
            }
            setPadding(16, 6, 16, 6)
            setOnClickListener { toggleCalibration() }
        }

        val btnClose = TextView(context).apply {
            text = "✕"
            textSize = 16f
            setTextColor(Color.parseColor("#64748B"))
            setPadding(18, 6, 8, 6)
            setOnClickListener { hideControlBar() }
        }

        bar.addView(dragHandle)
        bar.addView(titleView)
        bar.addView(btnPlay)
        bar.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(12, 1) })
        bar.addView(btnCalibrate)
        bar.addView(btnClose)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 80
            y = 80
        }

        // Kéo thả thanh điều khiển bằng tay
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        dragHandle.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = ev.rawX
                    touchY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (ev.rawX - touchX).toInt()
                    params.y = initY + (ev.rawY - touchY).toInt()
                    wm.updateViewLayout(bar, params)
                    true
                }
                else -> false
            }
        }

        wm.addView(bar, params)
        controlBarView = bar
    }

    fun updateControlBar() {
        mainHandler.post {
            val song = PianoState.currentSong
            controlTitleText?.text = song?.title ?: "Chưa chọn bài"
            controlPlayBtn?.text = if (PianoState.isPlaying) "⏹ Dừng" else "▶ Đánh"
        }
    }

    fun hideControlBar() {
        hideCalibration()
        controlBarView?.let {
            wm.removeView(it)
            controlBarView = null
        }
    }

    private fun toggleCalibration() {
        if (calibrationView != null) {
            hideCalibration()
        } else {
            showCalibration()
        }
    }

    private fun showCalibration() {
        if (calibrationView != null) return
        val calView = CalibrationOverlayView(context) {
            saveCalibrationPrefs()
            hideCalibration()
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        wm.addView(calView, params)
        calibrationView = calView
    }

    private fun hideCalibration() {
        calibrationView?.let {
            wm.removeView(it)
            calibrationView = null
        }
    }

    private fun saveCalibrationPrefs() {
        val prefs = context.getSharedPreferences("nsh_piano_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putFloat("tl_x", PianoState.topLeftX)
            .putFloat("tl_y", PianoState.topLeftY)
            .putFloat("br_x", PianoState.bottomRightX)
            .putFloat("br_y", PianoState.bottomRightY)
            .apply()
    }
}

class CalibrationOverlayView(
    context: Context,
    private val onDone: () -> Unit
) : View(context) {

    private val bgPaint = Paint().apply { color = Color.argb(95, 15, 23, 42) }
    private val whiteDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val blueDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8") }
    private val anchorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F59E0B")
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 255, 255, 255)
        strokeWidth = 3f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 36f
        textAlign = Paint.Align.CENTER
    }
    private val btnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0D9488")
    }

    private var draggingAnchor = 0 // 0=none, 1=topLeft, 2=bottomRight
    private var saveBtnLeft = 0f
    private var saveBtnTop = 0f
    private var saveBtnRight = 0f
    private var saveBtnBottom = 0f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Vẽ 3 hàng dây đàn + 36 chấm nội suy
        for (row in 0..2) {
            val y = PianoState.topLeftY + (PianoState.bottomRightY - PianoState.topLeftY) * (row / 2f)
            canvas.drawLine(PianoState.topLeftX, y, PianoState.bottomRightX, y, linePaint)
            if (PianoState.mode36Keys) {
                for (pc in 0..11) {
                    val xRatio = MusicEngine.CHROMATIC_X_RATIO[pc].toFloat()
                    val x = PianoState.topLeftX + (PianoState.bottomRightX - PianoState.topLeftX) * xRatio
                    val isNat = MusicEngine.isNatural(60 + pc)
                    canvas.drawCircle(x, y, if (isNat) 16f else 12f, if (isNat) whiteDotPaint else blueDotPaint)
                }
            } else {
                for (pc in listOf(0, 2, 4, 5, 7, 9, 11)) {
                    val xRatio = (MusicEngine.NATURAL_X_RATIO[pc] ?: 0.0).toFloat()
                    val x = PianoState.topLeftX + (PianoState.bottomRightX - PianoState.topLeftX) * xRatio
                    canvas.drawCircle(x, y, 16f, whiteDotPaint)
                }
            }
        }

        // Vẽ 2 điểm neo kéo thả
        canvas.drawCircle(PianoState.topLeftX, PianoState.topLeftY, 34f, anchorPaint)
        canvas.drawCircle(PianoState.bottomRightX, PianoState.bottomRightY, 34f, anchorPaint)

        canvas.drawText(
            "Kéo 2 vòng cam khớp vào chấm [Cao-Đô] & [Thấp-Si] trên game",
            width / 2f,
            110f,
            textPaint
        )

        // Nút Lưu Tọa Độ ở góc trên giữa
        val bw = 340f
        val bh = 88f
        saveBtnLeft = (width - bw) / 2f
        saveBtnTop = 140f
        saveBtnRight = saveBtnLeft + bw
        saveBtnBottom = saveBtnTop + bh
        canvas.drawRoundRect(saveBtnLeft, saveBtnTop, saveBtnRight, saveBtnBottom, 24f, 24f, btnPaint)
        canvas.drawText("✓ Lưu Tọa Độ", width / 2f, saveBtnTop + 56f, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                if (x in saveBtnLeft..saveBtnRight && y in saveBtnTop..saveBtnBottom) {
                    onDone()
                    return true
                }
                val d1 = hypot(x - PianoState.topLeftX, y - PianoState.topLeftY)
                val d2 = hypot(x - PianoState.bottomRightX, y - PianoState.bottomRightY)
                draggingAnchor = when {
                    d1 < 90f -> 1
                    d2 < 90f -> 2
                    else -> 0
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingAnchor == 1) {
                    PianoState.topLeftX = x
                    PianoState.topLeftY = y
                    invalidate()
                } else if (draggingAnchor == 2) {
                    PianoState.bottomRightX = x
                    PianoState.bottomRightY = y
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                draggingAnchor = 0
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
