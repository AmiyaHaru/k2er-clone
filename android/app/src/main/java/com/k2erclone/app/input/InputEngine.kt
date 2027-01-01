package com.k2erclone.app.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.k2erclone.app.model.BindingType
import com.k2erclone.app.model.KeyBinding
import com.k2erclone.app.shizuku.ShizukuTouchManager
import kotlin.math.hypot

/**
 * Translates physical keyboard, mouse, and gamepad events into multi-touch
 * coordinates injected via Shizuku's ITouchService.
 *
 * Supports:
 * - TAP: instant press/release
 * - JOYSTICK: WASD or left analog stick -> virtual thumbstick
 * - AIM_LOCK: FPS camera pan with auto-recenter when reaching zone boundary
 * - MOBA_SKILL: hold skill button, aim with direction vector, release to cast
 * - SWIPE: quick down -> move -> up
 */
class InputEngine(private var bindings: List<KeyBinding>) {

    private val pressedWasd = mutableSetOf<Int>()
    private var joystickDown = false

    // FPS camera state
    private var aimDown = false
    private var aimX = 0f
    private var aimY = 0f

    // MOBA active skill state (pointerId -> current aim vector)
    private val activeSkills = mutableMapOf<Int, KeyBinding>()

    fun updateBindings(newBindings: List<KeyBinding>) {
        releaseAll()
        bindings = newBindings
    }

    fun releaseAll() {
        pressedWasd.clear()
        joystickDown = false
        aimDown = false
        activeSkills.clear()
        ShizukuTouchManager.touchService?.releaseAll()
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        val svc = ShizukuTouchManager.touchService ?: return false
        val code = event.keyCode
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isUp = event.action == KeyEvent.ACTION_UP

        // 1. Check WASD -> JOYSTICK
        if (code == KeyEvent.KEYCODE_W || code == KeyEvent.KEYCODE_A ||
            code == KeyEvent.KEYCODE_S || code == KeyEvent.KEYCODE_D
        ) {
            val joy = bindings.firstOrNull { it.type == BindingType.JOYSTICK } ?: return false
            if (isDown) pressedWasd.add(code)
            if (isUp) pressedWasd.remove(code)
            updateWasdJoystick(joy)
            return true
        }

        // 2. Match mapped buttons (TAP, MOBA_SKILL, SWIPE)
        val binding = bindings.firstOrNull { it.keyCode == code } ?: return false
        return when (binding.type) {
            BindingType.TAP -> {
                if (isDown && event.repeatCount == 0) {
                    svc.injectTouchDown(binding.pointerId, binding.x, binding.y)
                } else if (isUp) {
                    svc.injectTouchUp(binding.pointerId, binding.x, binding.y)
                }
                true
            }
            BindingType.MOBA_SKILL -> {
                if (isDown && event.repeatCount == 0) {
                    activeSkills[binding.pointerId] = binding
                    svc.injectTouchDown(binding.pointerId, binding.x, binding.y)
                } else if (isUp) {
                    activeSkills.remove(binding.pointerId)
                    svc.injectTouchUp(binding.pointerId, binding.x, binding.y)
                }
                true
            }
            BindingType.SWIPE -> {
                if (isDown && event.repeatCount == 0) {
                    svc.injectTouchDown(binding.pointerId, binding.x, binding.y)
                    svc.injectTouchMove(binding.pointerId, binding.endX, binding.endY)
                    svc.injectTouchUp(binding.pointerId, binding.endX, binding.endY)
                }
                true
            }
            else -> false
        }
    }

    fun handleMotionEvent(event: MotionEvent): Boolean {
        val svc = ShizukuTouchManager.touchService ?: return false
        val src = event.source

        // Gamepad analog sticks
        if (src and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK) {
            val joy = bindings.firstOrNull { it.type == BindingType.JOYSTICK }
            if (joy != null) {
                val lx = deadzone(event.getAxisValue(MotionEvent.AXIS_X))
                val ly = deadzone(event.getAxisValue(MotionEvent.AXIS_Y))
                if (lx == 0f && ly == 0f) {
                    if (joystickDown) {
                        svc.injectTouchUp(joy.pointerId, joy.x, joy.y)
                        joystickDown = false
                    }
                } else {
                    val tx = joy.x + lx * joy.radius
                    val ty = joy.y + ly * joy.radius
                    if (!joystickDown) {
                        svc.injectTouchDown(joy.pointerId, joy.x, joy.y)
                        joystickDown = true
                    }
                    svc.injectTouchMove(joy.pointerId, tx, ty)
                }
            }

            // Right stick -> AIM_LOCK (FPS camera) or active MOBA skill aim
            val rx = deadzone(event.getAxisValue(MotionEvent.AXIS_Z))
            val ry = deadzone(event.getAxisValue(MotionEvent.AXIS_RZ))
            if (activeSkills.isNotEmpty()) {
                activeSkills.values.forEach { skill ->
                    svc.injectTouchMove(
                        skill.pointerId,
                        skill.x + rx * skill.radius,
                        skill.y + ry * skill.radius
                    )
                }
            } else {
                val aim = bindings.firstOrNull { it.type == BindingType.AIM_LOCK }
                if (aim != null && (rx != 0f || ry != 0f)) {
                    applyAimDelta(aim, rx * aim.sensitivity * 14f, ry * aim.sensitivity * 14f)
                }
            }
            return true
        }

        return false
    }

    fun handleMouseDelta(dx: Float, dy: Float): Boolean {
        if (activeSkills.isNotEmpty()) {
            val svc = ShizukuTouchManager.touchService ?: return false
            activeSkills.values.forEach { skill ->
                val len = hypot(dx, dy).coerceAtLeast(1f)
                val sx = (dx / len) * skill.radius
                val sy = (dy / len) * skill.radius
                svc.injectTouchMove(skill.pointerId, skill.x + sx, skill.y + sy)
            }
            return true
        }
        val aim = bindings.firstOrNull { it.type == BindingType.AIM_LOCK } ?: return false
        applyAimDelta(aim, dx * aim.sensitivity, dy * aim.sensitivity)
        return true
    }

    private fun applyAimDelta(aim: KeyBinding, dx: Float, dy: Float) {
        val svc = ShizukuTouchManager.touchService ?: return
        if (!aimDown) {
            aimX = aim.x
            aimY = aim.y
            svc.injectTouchDown(aim.pointerId, aimX, aimY)
            aimDown = true
        }
        aimX += dx
        aimY += dy

        // Auto-recenter when dragging past camera zone radius (just like K2er FPS mode)
        if (hypot(aimX - aim.x, aimY - aim.y) > aim.radius) {
            svc.injectTouchUp(aim.pointerId, aimX, aimY)
            aimX = aim.x
            aimY = aim.y
            svc.injectTouchDown(aim.pointerId, aimX, aimY)
        } else {
            svc.injectTouchMove(aim.pointerId, aimX, aimY)
        }
    }

    private fun updateWasdJoystick(joy: KeyBinding) {
        val svc = ShizukuTouchManager.touchService ?: return
        var dx = 0f
        var dy = 0f
        if (KeyEvent.KEYCODE_W in pressedWasd) dy -= 1f
        if (KeyEvent.KEYCODE_S in pressedWasd) dy += 1f
        if (KeyEvent.KEYCODE_A in pressedWasd) dx -= 1f
        if (KeyEvent.KEYCODE_D in pressedWasd) dx += 1f

        if (dx == 0f && dy == 0f) {
            if (joystickDown) {
                svc.injectTouchUp(joy.pointerId, joy.x, joy.y)
                joystickDown = false
            }
            return
        }

        val len = hypot(dx, dy)
        val tx = joy.x + (dx / len) * joy.radius
        val ty = joy.y + (dy / len) * joy.radius
        if (!joystickDown) {
            svc.injectTouchDown(joy.pointerId, joy.x, joy.y)
            joystickDown = true
        }
        svc.injectTouchMove(joy.pointerId, tx, ty)
    }

    private fun deadzone(v: Float, threshold: Float = 0.12f): Float {
        return if (kotlin.math.abs(v) < threshold) 0f else v
    }
}
