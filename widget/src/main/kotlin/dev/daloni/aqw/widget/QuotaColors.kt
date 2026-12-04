package dev.daloni.aqw.widget

import androidx.compose.ui.graphics.Color

/** Fixed blue/amber/red palette for remaining quota, independent of the dynamic (Material You) theme. */
enum class QuotaLevel(val day: Color, val night: Color) {
    PLENTY(Color(0xFF1565C0), Color(0xFF64B5F6)), // blue: more than 30% left
    LOW(Color(0xFFB26A00), Color(0xFFFFB300)),    // amber: 30% or less left
    CRITICAL(Color(0xFFC62828), Color(0xFFEF5350)); // red: 10% or less left

    companion object {
        fun of(remaining: Double): QuotaLevel = when {
            remaining <= 10 -> CRITICAL
            remaining <= 30 -> LOW
            else -> PLENTY
        }
    }
}
