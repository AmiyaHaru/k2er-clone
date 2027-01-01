package com.k2erclone.app.input

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import com.k2erclone.app.model.BindingType
import com.k2erclone.app.model.KeyBinding
import com.k2erclone.app.shizuku.ShizukuTouchManager
import kotlin.math.hypot

/**
 * Multi-touch input engine modeled after GameScrcpy v3:
 * - Normalized `anchor` + `offset` converted to actual screen pixels on the fly
 * - Supports `tap`, `hold`, `wasd` (with `sprint` + `sprintScale`),
 *   `camera` (with `lockKey` toggle), `moba_skill`, `burst`, and `double_tap`.
 */
class InputEngine(
    private var bindings: List<KeyBinding>,
    private var screenW: Float = 2400f,
    private var screenH: Float = 1080f
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pressedInputs = mutableSetOf<String>()
    private var joystickDown = false
    private var cameraLocked = true
    private var aimDown = false
    private var aimX = 0f
    private var aimY = 0f
    private val activeSkills = mutableMapOf<Int, KeyBinding>()
    private val burstRunnables = mutableMapOf<String, Runnable>()

    fun updateScreenSize(w: Float, h: Float) {
        screenW = w.coerceAtLeast(1f)
        screenH = h.coerceAtLeast(1f)
    }

    fun updateBindings(newBindings: List<KeyBinding>) {
        releaseAll()
        bindings = newBindings
    }

    fun releaseAll() {
        pressedInputs.clear()
        joystickDown = false
        aimDown = false
        activeSkills.clear()
        burstRunnables.values.forEach { mainHandler.removeCallbacks(it) }
        burstRunnables.clear()
        ShizukuTouchManager.touchService?.releaseAll()
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        val inputName = keyCodeToWireName(event.keyCode) ?: return false
        return if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            onInputDown(inputName)
        } else if (event.action == KeyEvent.ACTION_UP) {
            onInputUp(inputName)
        } else {
            false
        }
    }

    fun onInputDown(inputName: String): Boolean {
        val svc = ShizukuTouchManager.touchService ?: return false
        pressedInputs.add(inputName)

        // Toggle FPS camera lock key (e.g. KeyE)
        val cam = bindings.firstOrNull { it.type == BindingType.AIM_LOCK }
        if (cam != null && cam.lockKey == inputName) {
            cameraLocked = !cameraLocked
            if (!cameraLocked && aimDown) {
                svc.injectTouchUp(cam.pointerId, aimX, aimY)
                aimDown = false
            }
            return true
        }

        // Check WASD / sprint joystick
        val joy = bindings.firstOrNull { it.type == BindingType.JOYSTICK }
        if (joy != null && joy.inputs.values.contains(inputName)) {
            updateWasdJoystick(joy)
            return true
        }

        // Match press binding
        val b = bindings.firstOrNull { it.inputs["press"] == inputName } ?: return false
        val x = b.screenX(screenW)
        val y = b.screenY(screenH)

        return when (b.type) {
            BindingType.TAP, BindingType.HOLD -> {
                svc.injectTouchDown(b.pointerId, x, y)
                true
            }
            BindingType.MOBA_SKILL -> {
                activeSkills[b.pointerId] = b
                svc.injectTouchDown(b.pointerId, x, y)
                true
            }
            BindingType.DOUBLE_TAP -> {
                svc.injectTouchDown(b.pointerId, x, y)
                svc.injectTouchUp(b.pointerId, x, y)
                mainHandler.postDelayed({
                    svc.injectTouchDown(b.pointerId, x, y)
                    svc.injectTouchUp(b.pointerId, x, y)
                }, 60L)
                true
            }
            BindingType.BURST -> {
                startBurst(b, x, y)
                true
            }
            BindingType.SWIPE -> {
                val ex = b.anchor.basePoint(screenW, screenH).first + b.endOffsetX * screenW
                val ey = b.anchor.basePoint(screenW, screenH).second + b.endOffsetY * screenH
                svc.injectTouchDown(b.pointerId, x, y)
                svc.injectTouchMove(b.pointerId, ex, ey)
                svc.injectTouchUp(b.pointerId, ex, ey)
                true
            }
            else -> false
        }
    }

    fun onInputUp(inputName: String): Boolean {
        val svc = ShizukuTouchManager.touchService ?: return false
        pressedInputs.remove(inputName)

        val joy = bindings.firstOrNull { it.type == BindingType.JOYSTICK }
        if (joy != null && joy.inputs.values.contains(inputName)) {
            updateWasdJoystick(joy)
            return true
        }

        val b = bindings.firstOrNull { it.inputs["press"] == inputName } ?: return false
        val x = b.screenX(screenW)
        val y = b.screenY(screenH)

        return when (b.type) {
            BindingType.TAP, BindingType.HOLD -> {
                svc.injectTouchUp(b.pointerId, x, y)
                true
            }
            BindingType.MOBA_SKILL -> {
                activeSkills.remove(b.pointerId)
                svc.injectTouchUp(b.pointerId, x, y)
                true
            }
            BindingType.BURST -> {
                stopBurst(b.id)
                true
            }
            else -> false
        }
    }

    fun handleMouseDelta(dx: Float, dy: Float): Boolean {
        val svc = ShizukuTouchManager.touchService ?: return false
        if (activeSkills.isNotEmpty()) {
            activeSkills.values.forEach { skill ->
                val sx = skill.screenX(screenW)
                val sy = skill.screenY(screenH)
                val r = skill.radius * screenH
                val len = hypot(dx, dy).coerceAtLeast(1f)
                svc.injectTouchMove(skill.pointerId, sx + (dx / len) * r, sy + (dy / len) * r)
            }
            return true
        }

        if (!cameraLocked) return false
        val cam = bindings.firstOrNull { it.type == BindingType.AIM_LOCK } ?: return false
        val cx = cam.screenX(screenW)
        val cy = cam.screenY(screenH)
        val zoneRadius = cam.radius * screenH

        if (!aimDown) {
            aimX = cx
            aimY = cy
            svc.injectTouchDown(cam.pointerId, aimX, aimY)
            aimDown = true
        }
        aimX += dx * cam.sensitivity
        aimY += dy * cam.sensitivity

        if (hypot(aimX - cx, aimY - cy) > zoneRadius) {
            svc.injectTouchUp(cam.pointerId, aimX, aimY)
            aimX = cx
            aimY = cy
            svc.injectTouchDown(cam.pointerId, aimX, aimY)
        } else {
            svc.injectTouchMove(cam.pointerId, aimX, aimY)
        }
        return true
    }

    private fun updateWasdJoystick(joy: KeyBinding) {
        val svc = ShizukuTouchManager.touchService ?: return
        var dx = 0f
        var dy = 0f
        if (joy.inputs["up"] in pressedInputs) dy -= 1f
        if (joy.inputs["down"] in pressedInputs) dy += 1f
        if (joy.inputs["left"] in pressedInputs) dx -= 1f
        if (joy.inputs["right"] in pressedInputs) dx += 1f

        val cx = joy.screenX(screenW)
        val cy = joy.screenY(screenH)

        if (dx == 0f && dy == 0f) {
            if (joystickDown) {
                svc.injectTouchUp(joy.pointerId, cx, cy)
                joystickDown = false
            }
            return
        }

        val sprintKey = joy.inputs["sprint"]
        val isSprinting = sprintKey != null && sprintKey in pressedInputs
        val r = joy.radius * screenH * (if (isSprinting) joy.sprintScale else 1.0f)

        val len = hypot(dx, dy)
        val tx = cx + (dx / len) * r
        val ty = cy + (dy / len) * r
        if (!joystickDown) {
            svc.injectTouchDown(joy.pointerId, cx, cy)
            joystickDown = true
        }
        svc.injectTouchMove(joy.pointerId, tx, ty)
    }

    private fun startBurst(b: KeyBinding, x: Float, y: Float) {
        stopBurst(b.id)
        val runnable = object : Runnable {
            override fun run() {
                val svc = ShizukuTouchManager.touchService ?: return
                svc.injectTouchDown(b.pointerId, x, y)
                svc.injectTouchUp(b.pointerId, x, y)
                mainHandler.postDelayed(this, b.burstIntervalMs.coerceAtLeast(20L))
            }
        }
        burstRunnables[b.id] = runnable
        mainHandler.post(runnable)
    }

    private fun stopBurst(id: String) {
        burstRunnables.remove(id)?.let { mainHandler.removeCallbacks(it) }
    }

    private fun keyCodeToWireName(keyCode: Int): String? = when (keyCode) {
        KeyEvent.KEYCODE_W -> "KeyW"
        KeyEvent.KEYCODE_A -> "KeyA"
        KeyEvent.KEYCODE_S -> "KeyS"
        KeyEvent.KEYCODE_D -> "KeyD"
        KeyEvent.KEYCODE_E -> "KeyE"
        KeyEvent.KEYCODE_Q -> "KeyQ"
        KeyEvent.KEYCODE_R -> "KeyR"
        KeyEvent.KEYCODE_C -> "KeyC"
        KeyEvent.KEYCODE_Z -> "KeyZ"
        KeyEvent.KEYCODE_F -> "KeyF"
        KeyEvent.KEYCODE_G -> "KeyG"
        KeyEvent.KEYCODE_H -> "KeyH"
        KeyEvent.KEYCODE_M -> "KeyM"
        KeyEvent.KEYCODE_SPACE -> "Space"
        KeyEvent.KEYCODE_TAB -> "Tab"
        KeyEvent.KEYCODE_CTRL_LEFT -> "ControlLeft"
        KeyEvent.KEYCODE_SHIFT_LEFT -> "ShiftLeft"
        KeyEvent.KEYCODE_1 -> "Digit1"
        KeyEvent.KEYCODE_2 -> "Digit2"
        KeyEvent.KEYCODE_3 -> "Digit3"
        KeyEvent.KEYCODE_4 -> "Digit4"
        else -> null
    }
}
