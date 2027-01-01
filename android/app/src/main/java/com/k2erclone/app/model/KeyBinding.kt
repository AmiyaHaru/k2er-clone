package com.k2erclone.app.model

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * 9-point anchor matching GameScrcpy v3 profile format so controls stay
 * aligned across different screen resolutions and aspect ratios.
 */
enum class Anchor(val wireName: String) {
    TOP_LEFT("topLeft"),
    TOP("top"),
    TOP_RIGHT("topRight"),
    LEFT("left"),
    CENTER("center"),
    RIGHT("right"),
    BOTTOM_LEFT("bottomLeft"),
    BOTTOM("bottom"),
    BOTTOM_RIGHT("bottomRight");

    fun basePoint(screenW: Float, screenH: Float): Pair<Float, Float> = when (this) {
        TOP_LEFT -> 0f to 0f
        TOP -> (screenW / 2f) to 0f
        TOP_RIGHT -> screenW to 0f
        LEFT -> 0f to (screenH / 2f)
        CENTER -> (screenW / 2f) to (screenH / 2f)
        RIGHT -> screenW to (screenH / 2f)
        BOTTOM_LEFT -> 0f to screenH
        BOTTOM -> (screenW / 2f) to screenH
        BOTTOM_RIGHT -> screenW to screenH
    }

    companion object {
        fun fromWire(value: String?): Anchor =
            entries.firstOrNull { it.wireName == value } ?: CENTER

        fun nearest(px: Float, py: Float, screenW: Float, screenH: Float): Anchor {
            val col = when {
                px < screenW * 0.33f -> 0
                px > screenW * 0.67f -> 2
                else -> 1
            }
            val row = when {
                py < screenH * 0.33f -> 0
                py > screenH * 0.67f -> 2
                else -> 1
            }
            return when (row * 3 + col) {
                0 -> TOP_LEFT
                1 -> TOP
                2 -> TOP_RIGHT
                3 -> LEFT
                4 -> CENTER
                5 -> RIGHT
                6 -> BOTTOM_LEFT
                7 -> BOTTOM
                else -> BOTTOM_RIGHT
            }
        }
    }
}

enum class BindingType(val wireName: String) {
    TAP("tap"),
    HOLD("hold"),
    JOYSTICK("wasd"),
    AIM_LOCK("camera"),
    MOBA_SKILL("moba_skill"),
    BURST("burst"),
    DOUBLE_TAP("double_tap"),
    SWIPE("swipe");

    companion object {
        fun fromWire(value: String?): BindingType =
            entries.firstOrNull { it.wireName == value } ?: TAP
    }
}

/**
 * GameScrcpy v3-compatible control entry.
 * Position is stored as `anchor` + normalized `offset` relative to screenW/screenH.
 */
data class KeyBinding(
    val id: String,
    val label: String,
    val type: BindingType = BindingType.TAP,
    val inputs: MutableMap<String, String> = mutableMapOf(),
    var anchor: Anchor = Anchor.CENTER,
    var offsetX: Float = 0f,
    var offsetY: Float = 0f,
    var endOffsetX: Float = 0f,
    var endOffsetY: Float = 0f,
    var radius: Float = 0.12f,
    var sprintScale: Float = 3.0f,
    var lockKey: String = "KeyE",
    var sensitivity: Float = 1.6f,
    var burstIntervalMs: Long = 80L,
    val pointerId: Int = 0
) {
    fun screenX(screenW: Float): Float = anchor.basePoint(screenW, 0f).first + offsetX * screenW
    fun screenY(screenH: Float): Float = anchor.basePoint(0f, screenH).second + offsetY * screenH

    fun setFromScreen(px: Float, py: Float, screenW: Float, screenH: Float) {
        val nearest = Anchor.nearest(px, py, screenW, screenH)
        val base = nearest.basePoint(screenW, screenH)
        anchor = nearest
        offsetX = (px - base.first) / screenW.coerceAtLeast(1f)
        offsetY = (py - base.second) / screenH.coerceAtLeast(1f)
    }

    val primaryInput: String
        get() = inputs["press"] ?: inputs["look"] ?: inputs["up"] ?: label
}

data class ProfileMeta(
    val name: String,
    val app: String = ""
)

data class KeyProfile(
    val format: String = "gamescrcpy.profile",
    val version: Int = 3,
    val meta: ProfileMeta,
    val controls: MutableList<KeyBinding>
) {
    val name: String get() = meta.name
    val packageName: String get() = meta.app
}

object ProfileStore {
    private const val PREFS = "k2erclone_profiles_v3"
    private const val KEY_PROFILES = "all_profiles_v3"
    private const val KEY_ACTIVE = "active_profile_v3"
    private val gson = Gson()

    fun presetFps(): KeyProfile = KeyProfile(
        meta = ProfileMeta(name = "FPS (PUBG / Delta Force / CODM)"),
        controls = mutableListOf(
            KeyBinding(
                id = "moveWASD",
                label = "WASD",
                type = BindingType.JOYSTICK,
                inputs = mutableMapOf(
                    "up" to "KeyW", "down" to "KeyS", "left" to "KeyA", "right" to "KeyD", "sprint" to "ShiftLeft"
                ),
                anchor = Anchor.BOTTOM_LEFT,
                offsetX = 0.16f, offsetY = -0.22f,
                radius = 0.12f, sprintScale = 3.0f, pointerId = 0
            ),
            KeyBinding(
                id = "look",
                label = "AIM",
                type = BindingType.AIM_LOCK,
                inputs = mutableMapOf("look" to "Mouse.Move"),
                anchor = Anchor.CENTER,
                offsetX = 0.22f, offsetY = -0.10f,
                radius = 0.28f, lockKey = "KeyE", sensitivity = 1.8f, pointerId = 1
            ),
            KeyBinding(
                id = "holdMouseLeft",
                label = "FIRE",
                type = BindingType.HOLD,
                inputs = mutableMapOf("press" to "Mouse.Left"),
                anchor = Anchor.BOTTOM_RIGHT,
                offsetX = -0.12f, offsetY = -0.28f, pointerId = 2
            ),
            KeyBinding(
                id = "tapMouseRight",
                label = "ADS",
                type = BindingType.TAP,
                inputs = mutableMapOf("press" to "Mouse.Right"),
                anchor = Anchor.RIGHT,
                offsetX = -0.10f, offsetY = 0.03f, pointerId = 3
            ),
            KeyBinding(
                id = "tapSpace",
                label = "Space",
                type = BindingType.TAP,
                inputs = mutableMapOf("press" to "Space"),
                anchor = Anchor.BOTTOM_RIGHT,
                offsetX = -0.18f, offsetY = -0.33f, pointerId = 4
            ),
            KeyBinding(
                id = "tapR",
                label = "R",
                type = BindingType.TAP,
                inputs = mutableMapOf("press" to "KeyR"),
                anchor = Anchor.BOTTOM_RIGHT,
                offsetX = -0.28f, offsetY = -0.16f, pointerId = 5
            ),
            KeyBinding(
                id = "tapC",
                label = "C",
                type = BindingType.TAP,
                inputs = mutableMapOf("press" to "KeyC"),
                anchor = Anchor.BOTTOM_RIGHT,
                offsetX = -0.22f, offsetY = -0.12f, pointerId = 6
            )
        )
    )

    fun presetMoba(): KeyProfile = KeyProfile(
        meta = ProfileMeta(name = "MOBA (Liên Quân / Tốc Chiến)"),
        controls = mutableListOf(
            KeyBinding(
                id = "moveWASD",
                label = "WASD",
                type = BindingType.JOYSTICK,
                inputs = mutableMapOf("up" to "KeyW", "down" to "KeyS", "left" to "KeyA", "right" to "KeyD"),
                anchor = Anchor.BOTTOM_LEFT,
                offsetX = 0.16f, offsetY = -0.22f,
                radius = 0.12f, pointerId = 0
            ),
            KeyBinding(
                id = "tapAtk",
                label = "ATK",
                type = BindingType.TAP,
                inputs = mutableMapOf("press" to "Space"),
                anchor = Anchor.BOTTOM_RIGHT,
                offsetX = -0.10f, offsetY = -0.18f, pointerId = 1
            ),
            KeyBinding(
                id = "skillQ",
                label = "Q",
                type = BindingType.MOBA_SKILL,
                inputs = mutableMapOf("press" to "KeyQ"),
                anchor = Anchor.BOTTOM_RIGHT,
                offsetX = -0.22f, offsetY = -0.16f,
                radius = 0.10f, pointerId = 2
            ),
            KeyBinding(
                id = "skillE",
                label = "E",
                type = BindingType.MOBA_SKILL,
                inputs = mutableMapOf("press" to "KeyE"),
                anchor = Anchor.BOTTOM_RIGHT,
                offsetX = -0.18f, offsetY = -0.32f,
                radius = 0.10f, pointerId = 3
            ),
            KeyBinding(
                id = "skillR",
                label = "R",
                type = BindingType.MOBA_SKILL,
                inputs = mutableMapOf("press" to "KeyR"),
                anchor = Anchor.BOTTOM_RIGHT,
                offsetX = -0.09f, offsetY = -0.40f,
                radius = 0.11f, pointerId = 4
            )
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
        if (existing != null) return existing.controls
        val copy = presetFps().copy(meta = ProfileMeta(name = packageName, app = packageName))
        all.add(copy)
        saveAll(context, all)
        return copy.controls
    }

    fun saveForPackage(context: Context, packageName: String, controls: List<KeyBinding>) {
        val all = loadAll(context)
        val idx = all.indexOfFirst { it.packageName == packageName }
        if (idx >= 0) {
            all[idx].controls.clear()
            all[idx].controls.addAll(controls)
        } else {
            all.add(KeyProfile(meta = ProfileMeta(name = packageName, app = packageName), controls = controls.toMutableList()))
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
        return (all.firstOrNull { it.name == activeName } ?: all.first()).controls
    }

    fun save(context: Context, controls: List<KeyBinding>) {
        val activeName = getActiveProfileName(context)
        val all = loadAll(context)
        val idx = all.indexOfFirst { it.name == activeName }
        if (idx >= 0) {
            all[idx].controls.clear()
            all[idx].controls.addAll(controls)
        } else {
            all.add(KeyProfile(meta = ProfileMeta(name = activeName), controls = controls.toMutableList()))
        }
        saveAll(context, all)
    }

    fun exportActiveJson(context: Context): String {
        val activeName = getActiveProfileName(context)
        val all = loadAll(context)
        val profile = all.firstOrNull { it.name == activeName } ?: all.first()
        return gson.toJson(profile)
    }
}
