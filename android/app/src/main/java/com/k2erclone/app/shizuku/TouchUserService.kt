package com.k2erclone.app.shizuku

import android.annotation.SuppressLint
import android.hardware.input.InputManager
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import java.lang.reflect.Method
import kotlin.system.exitProcess

/**
 * Runs inside a privileged Shizuku UserService process (shell UID).
 * Uses InputManager.injectInputEvent to inject true multi-touch MotionEvents.
 */
class TouchUserService : ITouchService.Stub() {

    private val tag = "TouchUserService"
    private val maxPointers = 10
    private val activePointers = LinkedHashMap<Int, Pair<Float, Float>>()
    private var downTime = 0L

    private val inputManager: InputManager? by lazy {
        try {
            val method = InputManager::class.java.getDeclaredMethod("getInstance")
            method.invoke(null) as InputManager
        } catch (e: Exception) {
            Log.e(tag, "Failed to get InputManager instance", e)
            null
        }
    }

    private val injectMethod: Method? by lazy {
        try {
            InputManager::class.java.getDeclaredMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType
            ).apply { isAccessible = true }
        } catch (e: Exception) {
            Log.e(tag, "Failed to reflect injectInputEvent", e)
            null
        }
    }

    override fun destroy() {
        releaseAll()
        exitProcess(0)
    }

    @Synchronized
    override fun injectTouchDown(pointerId: Int, x: Float, y: Float): Boolean {
        if (activePointers.size >= maxPointers) return false
        val wasEmpty = activePointers.isEmpty()
        activePointers[pointerId] = x to y
        val now = SystemClock.uptimeMillis()
        if (wasEmpty) {
            downTime = now
            return dispatchEvent(MotionEvent.ACTION_DOWN, pointerId, now)
        }
        val index = activePointers.keys.indexOf(pointerId)
        val action = MotionEvent.ACTION_POINTER_DOWN or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        return dispatchEvent(action, pointerId, now)
    }

    @Synchronized
    override fun injectTouchMove(pointerId: Int, x: Float, y: Float): Boolean {
        if (!activePointers.containsKey(pointerId)) return false
        activePointers[pointerId] = x to y
        return dispatchEvent(MotionEvent.ACTION_MOVE, pointerId, SystemClock.uptimeMillis())
    }

    @Synchronized
    override fun injectTouchUp(pointerId: Int, x: Float, y: Float): Boolean {
        if (!activePointers.containsKey(pointerId)) return false
        activePointers[pointerId] = x to y
        val now = SystemClock.uptimeMillis()
        val index = activePointers.keys.indexOf(pointerId)
        val action = if (activePointers.size == 1) {
            MotionEvent.ACTION_UP
        } else {
            MotionEvent.ACTION_POINTER_UP or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        }
        val ok = dispatchEvent(action, pointerId, now)
        activePointers.remove(pointerId)
        return ok
    }

    @Synchronized
    override fun releaseAll() {
        val ids = activePointers.keys.toList()
        for (id in ids) {
            val pos = activePointers[id] ?: continue
            injectTouchUp(id, pos.first, pos.second)
        }
    }

    @SuppressLint("Recycle")
    private fun dispatchEvent(action: Int, @Suppress("UNUSED_PARAMETER") triggerId: Int, eventTime: Long): Boolean {
        val im = inputManager ?: return false
        val inject = injectMethod ?: return false
        val count = activePointers.size
        if (count == 0) return false

        val props = Array(count) { MotionEvent.PointerProperties() }
        val coords = Array(count) { MotionEvent.PointerCoords() }

        activePointers.entries.forEachIndexed { idx, entry ->
            props[idx].id = entry.key
            props[idx].toolType = MotionEvent.TOOL_TYPE_FINGER
            coords[idx].x = entry.value.first
            coords[idx].y = entry.value.second
            coords[idx].pressure = 1.0f
            coords[idx].size = 1.0f
        }

        val event = MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            count,
            props,
            coords,
            0,
            0,
            1.0f,
            1.0f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0
        )

        return try {
            // INJECT_INPUT_EVENT_MODE_ASYNC = 0
            inject.invoke(im, event, 0) as? Boolean ?: false
        } catch (e: Exception) {
            Log.e(tag, "injectInputEvent failed", e)
            false
        } finally {
            event.recycle()
        }
    }
}
