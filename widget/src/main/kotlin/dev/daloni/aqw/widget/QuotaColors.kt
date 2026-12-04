package dev.daloni.aqw.widget

import androidx.compose.ui.graphics.Color

/** Fixed traffic-light palette for remaining quota, independent of the dynamic (Material You) theme. */
enum class QuotaLevel(val day: Color, val night: Color) {
    PLENTY(Color(0xFF2E7D32), Color(0xFF66BB6A)), // green: more than 30% left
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
