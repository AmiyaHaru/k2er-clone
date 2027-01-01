package com.k2erclone.app.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.k2erclone.app.model.BindingType
import com.k2erclone.app.model.KeyBinding
import com.k2erclone.app.model.ProfileStore
import com.k2erclone.app.shizuku.ShizukuTouchManager

/**
 * Floating overlay service that renders virtual mapped buttons.
 * Users can drag buttons to match game controls; positions are saved automatically.
 */
class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var rootViews = mutableListOf<View>()
    private var bindings = mutableListOf<KeyBinding>()
    private var editMode = true
    private var activePackage: String = ""

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(1, buildNotification())
        bindings = ProfileStore.load(this)
        renderButtons()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_EDIT -> {
                editMode = !editMode
                renderButtons()
            }
            ACTION_ADD_BUTTON -> {
                val nextId = bindings.size
                bindings.add(
                    KeyBinding(
                        id = "btn_$nextId",
                        label = "K$nextId",
                        type = BindingType.TAP,
                        keyCode = 0,
                        x = 500f,
                        y = 500f,
                        pointerId = nextId % 10
                    )
                )
                ProfileStore.save(this, bindings)
                renderButtons()
            }
            ACTION_LOAD_FPS -> {
                val fps = ProfileStore.presetFps()
                ProfileStore.setActiveProfileName(this, fps.name)
                bindings = fps.bindings
                ProfileStore.save(this, bindings)
                renderButtons()
            }
            ACTION_LOAD_MOBA -> {
                val moba = ProfileStore.presetMoba()
                activePackage = ""
                ProfileStore.setActiveProfileName(this, moba.name)
                bindings = moba.bindings
                ProfileStore.save(this, bindings)
                renderButtons()
            }
            ACTION_LOAD_PACKAGE -> {
                val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
                if (pkg.isNotBlank()) {
                    activePackage = pkg
                    bindings = ProfileStore.loadForPackage(this, pkg)
                    renderButtons()
                }
            }
            ACTION_STOP -> stopSelf()
        }
        return START_STICKY
    }

    private fun renderButtons() {
        clearViews()
        for (binding in bindings) {
            val view = createButtonView(binding)
            val size = when (binding.type) {
                BindingType.JOYSTICK -> (binding.radius * 1.4f).toInt().coerceAtLeast(180)
                BindingType.AIM_LOCK -> 160
                BindingType.MOBA_SKILL -> 130
                else -> 120
            }
            val lp = WindowManager.LayoutParams(
                size,
                size,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else
                    @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = binding.x.toInt()
                y = binding.y.toInt()
            }

            if (editMode) {
                attachDragListener(view, lp, binding)
            } else {
                attachInjectTouchListener(view, binding)
            }

            windowManager.addView(view, lp)
            rootViews.add(view)
        }
    }

    private fun createButtonView(binding: KeyBinding): View {
        val fillColor = when {
            !editMode -> Color.argb(70, 255, 255, 255)
            binding.type == BindingType.JOYSTICK -> Color.argb(120, 16, 185, 129)
            binding.type == BindingType.AIM_LOCK -> Color.argb(120, 245, 158, 11)
            binding.type == BindingType.MOBA_SKILL -> Color.argb(160, 168, 85, 247)
            else -> Color.argb(180, 33, 150, 243)
        }
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            setStroke(4, Color.WHITE)
        }
        return FrameLayout(this).apply {
            background = bg
            addView(
                TextView(this@OverlayService).apply {
                    text = binding.label
                    setTextColor(Color.WHITE)
                    textSize = 18f
                    gravity = Gravity.CENTER
                },
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
    }

    private fun attachDragListener(view: View, lp: WindowManager.LayoutParams, binding: KeyBinding) {
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = lp.x
                    initY = lp.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = initX + (event.rawX - touchX).toInt()
                    lp.y = initY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(view, lp)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    binding.x = lp.x.toFloat()
                    binding.y = lp.y.toFloat()
                    saveCurrentBindings()
                    true
                }
                else -> false
            }
        }
    }

    private fun attachInjectTouchListener(view: View, binding: KeyBinding) {
        view.setOnTouchListener { _, event ->
            val svc = ShizukuTouchManager.touchService ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> svc.injectTouchDown(binding.pointerId, binding.x, binding.y)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> svc.injectTouchUp(binding.pointerId, binding.x, binding.y)
                else -> false
            }
        }
    }

    private fun clearViews() {
        rootViews.forEach {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        rootViews.clear()
    }

    private fun buildNotification(): Notification {
        val channelId = "k2er_overlay"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, "K2er Clone Overlay", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("K2er Clone đang chạy")
            .setContentText(if (editMode) "Chế độ chỉnh vị trí nút" else "Đang ánh xạ phím qua Shizuku")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
    }

    override fun onDestroy() {
        clearViews()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun saveCurrentBindings() {
        if (activePackage.isNotBlank()) {
            ProfileStore.saveForPackage(this, activePackage, bindings)
        } else {
            ProfileStore.save(this, bindings)
        }
    }

    companion object {
        const val ACTION_TOGGLE_EDIT = "com.k2erclone.app.TOGGLE_EDIT"
        const val ACTION_ADD_BUTTON = "com.k2erclone.app.ADD_BUTTON"
        const val ACTION_LOAD_FPS = "com.k2erclone.app.LOAD_FPS"
        const val ACTION_LOAD_MOBA = "com.k2erclone.app.LOAD_MOBA"
        const val ACTION_LOAD_PACKAGE = "com.k2erclone.app.LOAD_PACKAGE"
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val ACTION_STOP = "com.k2erclone.app.STOP_OVERLAY"
    }
}
