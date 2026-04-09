package com.echonav.data.model

/**
 * EchoNav operating modes.
 *
 * - NAVIGATE:   Full guidance — voice + haptic for safe walking (default).
 * - EXPLORE:    Announces more objects with optional names — for exploring spaces.
 * - SILENT:     Haptic-only feedback — vibrations guide the user without voice.
 * - ULTRA_LITE: Lower FPS, lower resolution, minimal speech — battery saver.
 */
enum class AppMode {
    NAVIGATE,
    EXPLORE,
    SILENT,
    ULTRA_LITE;

    /** Returns the next mode in a cycle */
    fun next(): AppMode = when (this) {
        NAVIGATE   -> EXPLORE
        EXPLORE    -> SILENT
        SILENT     -> ULTRA_LITE
        ULTRA_LITE -> NAVIGATE
    }

    /** Human-readable announcement for TTS */
    fun announcement(): String = when (this) {
        NAVIGATE   -> "Navigation mode. Safe walking guidance."
        EXPLORE    -> "Explore mode. Object details included."
        SILENT     -> "Silent mode. Haptic feedback only."
        ULTRA_LITE -> "Ultra lite mode. Battery saver active."
    }
}
