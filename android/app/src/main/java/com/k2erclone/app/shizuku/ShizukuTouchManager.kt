package com.k2erclone.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import rikka.shizuku.Shizuku

/**
 * Manages Shizuku lifecycle, permission requests, and binding to TouchUserService.
 */
object ShizukuTouchManager {

    const val REQUEST_CODE_SHIZUKU = 1001

    @Volatile
    var touchService: ITouchService? = null
        private set

    var onStatusChanged: ((connected: Boolean, message: String) -> Unit)? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            touchService = ITouchService.Stub.asInterface(service)
            onStatusChanged?.invoke(true, "Đã kết nối Shizuku TouchService")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            touchService = null
            onStatusChanged?.invoke(false, "Mất kết nối Shizuku TouchService")
        }
    }

    fun isShizukuRunning(): Boolean = Shizuku.pingBinder()

    fun hasPermission(): Boolean {
        if (!isShizukuRunning()) return false
        return if (Shizuku.isPreV11()) {
            false
        } else {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requestPermission() {
        if (isShizukuRunning() && !hasPermission()) {
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
        }
    }

    fun bind(context: Context) {
        if (!hasPermission() || touchService != null) return
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, TouchUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("touch")
            .debuggable(false)
            .version(1)
        Shizuku.bindUserService(args, connection)
    }

    fun unbind(context: Context) {
        try {
            val args = Shizuku.UserServiceArgs(
                ComponentName(context.packageName, TouchUserService::class.java.name)
            )
            Shizuku.unbindUserService(args, connection, true)
        } catch (_: Exception) {
        }
        touchService = null
    }
}
