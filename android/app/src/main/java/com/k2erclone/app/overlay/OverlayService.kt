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
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.k2erclone.app.model.Anchor
import com.k2erclone.app.model.BindingType
import com.k2erclone.app.model.KeyBinding
import com.k2erclone.app.model.ProfileStore
import com.k2erclone.app.shizuku.ShizukuTouchManager

/**
 * Floating overlay service using GameScrcpy v3 normalized `anchor` + `offset` coordinates.
 * Supports custom key creation, per-app profiles, and distinct visuals per control type.
 */
class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var rootViews = mutableListOf<View>()
    private var bindings = mutableListOf<KeyBinding>()
    private var editMode = true
    private var activePackage: String = ""

    private fun screenSize(): Pair<Float, Float> {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels.toFloat().coerceAtLeast(1f) to dm.heightPixels.toFloat().coerceAtLeast(1f)
    }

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
                val customLabel = intent.getStringExtra(EXTRA_KEY_LABEL)?.takeIf { it.isNotBlank() } ?: "K$nextId"
                val customInput = intent.getStringExtra(EXTRA_KEY_INPUT)?.takeIf { it.isNotBlank() } ?: "Key$customLabel"
                val customType = BindingType.fromWire(intent.getStringExtra(EXTRA_KEY_TYPE))
                bindings.add(
                    KeyBinding(
                        id = "custom_${customType.wireName}_$nextId",
                        label = customLabel,
                        type = customType,
                        inputs = mutableMapOf("press" to customInput),
                        anchor = Anchor.CENTER,
                        offsetX = 0f,
                        offsetY = 0f,
                        pointerId = nextId % 10
                    )
                )
                saveCurrentBindings()
                renderButtons()
            }
            ACTION_LOAD_FPS -> {
                val fps = ProfileStore.presetFps()
                activePackage = ""
                ProfileStore.setActiveProfileName(this, fps.name)
                bindings = fps.controls
                ProfileStore.save(this, bindings)
                renderButtons()
            }
            ACTION_LOAD_MOBA -> {
                val moba = ProfileStore.presetMoba()
                activePackage = ""
                ProfileStore.setActiveProfileName(this, moba.name)
                bindings = moba.controls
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
        val (sw, sh) = screenSize()
        for (binding in bindings) {
            val view = createButtonView(binding)
            val size = when (binding.type) {
                BindingType.JOYSTICK -> (binding.radius * sh * 1.15f).toInt().coerceIn(150, 280)
                BindingType.AIM_LOCK -> 160
                BindingType.MOBA_SKILL -> 130
                else -> 116
            }
            val px = binding.screenX(sw) - size / 2f
            val py = binding.screenY(sh) - size / 2f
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
                x = px.toInt()
                y = py.toInt()
            }

            if (editMode) {
                attachDragListener(view, lp, binding, size)
            } else {
                attachInjectTouchListener(view, binding)
            }

            windowManager.addView(view, lp)
            rootViews.add(view)
        }
    }

    private fun createButtonView(binding: KeyBinding): View {
        val fillColor = when {
            !editMode -> Color.argb(65, 255, 255, 255)
            binding.type == BindingType.JOYSTICK -> Color.argb(120, 16, 185, 129)
            binding.type == BindingType.AIM_LOCK -> Color.argb(120, 245, 158, 11)
            binding.type == BindingType.MOBA_SKILL -> Color.argb(160, 168, 85, 247)
            binding.type == BindingType.HOLD -> Color.argb(160, 239, 68, 68)
            binding.type == BindingType.BURST -> Color.argb(160, 236, 72, 153)
            binding.type == BindingType.DOUBLE_TAP -> Color.argb(160, 14, 165, 233)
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
                    textSize = 15f
                    gravity = Gravity.CENTER
                },
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
    }

    private fun attachDragListener(view: View, lp: WindowManager.LayoutParams, binding: KeyBinding, size: Int) {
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
                    val (sw, sh) = screenSize()
                    binding.setFromScreen(lp.x + size / 2f, lp.y + size / 2f, sw, sh)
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
            val (sw, sh) = screenSize()
            val x = binding.screenX(sw)
            val y = binding.screenY(sh)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> svc.injectTouchDown(binding.pointerId, x, y)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> svc.injectTouchUp(binding.pointerId, x, y)
                else -> false
            }
        }
    }

    private fun saveCurrentBindings() {
        if (activePackage.isNotBlank()) {
            ProfileStore.saveForPackage(this, activePackage, bindings)
        } else {
            ProfileStore.save(this, bindings)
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
            .setContentText(if (editMode) "Chế độ chỉnh vị trí nút (anchor+offset)" else "Đang ánh xạ phím qua Shizuku")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
    }

    override fun onDestroy() {
        clearViews()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_TOGGLE_EDIT = "com.k2erclone.app.TOGGLE_EDIT"
        const val ACTION_ADD_BUTTON = "com.k2erclone.app.ADD_BUTTON"
        const val ACTION_LOAD_FPS = "com.k2erclone.app.LOAD_FPS"
        const val ACTION_LOAD_MOBA = "com.k2erclone.app.LOAD_MOBA"
        const val ACTION_LOAD_PACKAGE = "com.k2erclone.app.LOAD_PACKAGE"
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val EXTRA_KEY_LABEL = "key_label"
        const val EXTRA_KEY_INPUT = "key_input"
        const val EXTRA_KEY_TYPE = "key_type"
        const val ACTION_STOP = "com.k2erclone.app.STOP_OVERLAY"
    }
}
