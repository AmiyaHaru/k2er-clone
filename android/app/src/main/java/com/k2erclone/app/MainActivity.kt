package com.k2erclone.app

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.k2erclone.app.overlay.OverlayService
import com.k2erclone.app.shizuku.ShizukuTouchManager
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var btnRequestShizuku: Button
    private lateinit var btnOverlayPerm: Button
    private lateinit var btnStartOverlay: Button
    private lateinit var btnToggleEdit: Button
    private lateinit var btnAddKey: Button
    private lateinit var btnStopOverlay: Button

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == ShizukuTouchManager.REQUEST_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    ShizukuTouchManager.bind(this)
                }
                refreshStatus()
            }
        }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
        if (ShizukuTouchManager.hasPermission()) {
            ShizukuTouchManager.bind(this)
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        refreshStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        btnRequestShizuku = findViewById(R.id.btnRequestShizuku)
        btnOverlayPerm = findViewById(R.id.btnOverlayPerm)
        btnStartOverlay = findViewById(R.id.btnStartOverlay)
        btnToggleEdit = findViewById(R.id.btnToggleEdit)
        btnAddKey = findViewById(R.id.btnAddKey)
        btnStopOverlay = findViewById(R.id.btnStopOverlay)

        ShizukuTouchManager.onStatusChanged = { _, msg ->
            runOnUiThread { tvStatus.text = msg }
        }

        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)

        btnRequestShizuku.setOnClickListener {
            if (ShizukuTouchManager.hasPermission()) {
                ShizukuTouchManager.bind(this)
            } else {
                ShizukuTouchManager.requestPermission()
            }
            refreshStatus()
        }

        btnOverlayPerm.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        }

        btnStartOverlay.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                tvStatus.text = "Chưa có quyền vẽ trên ứng dụng khác (Overlay)"
                return@setOnClickListener
            }
            val intent = Intent(this, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }

        btnToggleEdit.setOnClickListener {
            startService(Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_TOGGLE_EDIT
            })
        }

        btnAddKey.setOnClickListener {
            startService(Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_ADD_BUTTON
            })
        }

        btnStopOverlay.setOnClickListener {
            startService(Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_STOP
            })
        }

        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val shizukuRunning = ShizukuTouchManager.isShizukuRunning()
        val hasShizukuPerm = ShizukuTouchManager.hasPermission()
        val serviceConnected = ShizukuTouchManager.touchService != null
        val hasOverlay = Settings.canDrawOverlays(this)

        tvStatus.text = buildString {
            appendLine("Shizuku đang chạy: ${if (shizukuRunning) "CÓ" else "CHƯA (hãy bật bằng PC Activator)"}")
            appendLine("Quyền Shizuku: ${if (hasShizukuPerm) "ĐÃ CẤP" else "CHƯA CẤP"}")
            appendLine("TouchUserService: ${if (serviceConnected) "ĐÃ KẾT NỐI" else "CHƯA KẾT NỐI"}")
            append("Quyền Overlay: ${if (hasOverlay) "ĐÃ CẤP" else "CHƯA CẤP"}")
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        super.onDestroy()
    }
}
