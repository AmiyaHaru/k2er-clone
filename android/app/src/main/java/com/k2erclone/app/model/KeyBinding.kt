package com.k2erclone.app.model

import android.content.Context
import android.view.KeyEvent
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

enum class BindingType {
    TAP,         // Chạm đơn (bắn, nhảy, hồi máu, nút skill thường)
    JOYSTICK,    // Di chuyển 8 hướng (WASD hoặc Left Stick)
    AIM_LOCK,    // Xoay camera FPS (chuột hoặc Right Stick)
    MOBA_SKILL,  // Nhấn giữ skill -> kéo hướng theo chuột/stick -> thả để tung chiêu
    SWIPE        // Vuốt nhanh từ (x, y) tới (endX, endY)
}

data class KeyBinding(
    val id: String,
    val label: String,
    val type: BindingType = BindingType.TAP,
    val keyCode: Int = 0,
    var x: Float,
    var y: Float,
    var endX: Float = 0f,
    var endY: Float = 0f,
    var radius: Float = 140f,
    var sensitivity: Float = 1.6f,
    val pointerId: Int = 0
)

data class KeyProfile(
    val name: String,
    val bindings: MutableList<KeyBinding>,
    val packageName: String = ""
)

object ProfileStore {
    private const val PREFS = "k2erclone_profiles"
    private const val KEY_PROFILES = "all_profiles"
    private const val KEY_ACTIVE = "active_profile"
    private val gson = Gson()

    fun presetFps(): KeyProfile = KeyProfile(
        name = "FPS (PUBG / CODM)",
        bindings = mutableListOf(
            KeyBinding("joy_move", "WASD", BindingType.JOYSTICK, 0, 320f, 760f, radius = 160f, pointerId = 0),
            KeyBinding("aim_cam", "AIM", BindingType.AIM_LOCK, 0, 1450f, 540f, radius = 320f, sensitivity = 1.8f, pointerId = 1),
            KeyBinding("btn_fire", "FIRE", BindingType.TAP, KeyEvent.KEYCODE_SPACE, 1720f, 680f, pointerId = 2),
            KeyBinding("btn_ads", "ADS", BindingType.TAP, KeyEvent.KEYCODE_Q, 1720f, 460f, pointerId = 3),
            KeyBinding("btn_jump", "JMP", BindingType.TAP, KeyEvent.KEYCODE_E, 1840f, 540f, pointerId = 4),
            KeyBinding("btn_crouch", "C", BindingType.TAP, KeyEvent.KEYCODE_C, 1560f, 840f, pointerId = 5),
            KeyBinding("btn_reload", "R", BindingType.TAP, KeyEvent.KEYCODE_R, 1420f, 840f, pointerId = 6)
        )
    )

    fun presetMoba(): KeyProfile = KeyProfile(
        name = "MOBA (Liên Quân / Tốc Chiến)",
        bindings = mutableListOf(
            KeyBinding("joy_move", "WASD", BindingType.JOYSTICK, 0, 300f, 780f, radius = 150f, pointerId = 0),
            KeyBinding("btn_atk", "ATK", BindingType.TAP, KeyEvent.KEYCODE_SPACE, 1760f, 820f, pointerId = 1),
            KeyBinding("skill_1", "S1", BindingType.MOBA_SKILL, KeyEvent.KEYCODE_Q, 1540f, 840f, radius = 120f, pointerId = 2),
            KeyBinding("skill_2", "S2", BindingType.MOBA_SKILL, KeyEvent.KEYCODE_E, 1620f, 660f, radius = 120f, pointerId = 3),
            KeyBinding("skill_3", "ULT", BindingType.MOBA_SKILL, KeyEvent.KEYCODE_R, 1780f, 580f, radius = 130f, pointerId = 4),
            KeyBinding("btn_heal", "H", BindingType.TAP, KeyEvent.KEYCODE_F, 1360f, 860f, pointerId = 5)
        )
    )

    fun loadAll(context: Context): MutableList<KeyProfile> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROFILES, null)
        if (raw.isNullOrBlank()) {
            return mutableListOf(presetFps(), presetMoba())
        }
        val type = object : TypeToken<MutableList<KeyProfile>>() {}.type
        return gson.fromJson(raw, type)
    }

    fun saveAll(context: Context, profiles: List<KeyProfile>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILES, gson.toJson(profiles))
            .apply()
    }

    fun getActiveProfileName(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE, presetFps().name) ?: presetFps().name
    }

    fun setActiveProfileName(context: Context, name: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE, name)
            .apply()
    }

    fun loadForPackage(context: Context, packageName: String): MutableList<KeyBinding> {
        val all = loadAll(context)
        val existing = all.firstOrNull { it.packageName == packageName }
        if (existing != null) return existing.bindings
        // Fallback: copy default FPS preset for this new app
        val copy = presetFps().copy(name = packageName, packageName = packageName)
        all.add(copy)
        saveAll(context, all)
        return copy.bindings
    }

    fun saveForPackage(context: Context, packageName: String, bindings: List<KeyBinding>) {
        val all = loadAll(context)
        val idx = all.indexOfFirst { it.packageName == packageName }
        if (idx >= 0) {
            all[idx].bindings.clear()
            all[idx].bindings.addAll(bindings)
        } else {
            all.add(KeyProfile(name = packageName, bindings = bindings.toMutableList(), packageName = packageName))
        }
        saveAll(context, all)
    }

    fun listPackagesWithProfiles(context: Context): List<String> {
        return loadAll(context)
            .map { it.packageName }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun load(context: Context): MutableList<KeyBinding> {
        val activeName = getActiveProfileName(context)
        val all = loadAll(context)
        return (all.firstOrNull { it.name == activeName } ?: all.first()).bindings
    }

    fun save(context: Context, bindings: List<KeyBinding>) {
        val activeName = getActiveProfileName(context)
        val all = loadAll(context)
        val idx = all.indexOfFirst { it.name == activeName }
        if (idx >= 0) {
            all[idx].bindings.clear()
            all[idx].bindings.addAll(bindings)
        } else {
            all.add(KeyProfile(activeName, bindings.toMutableList()))
        }
        saveAll(context, all)
    }
}
