package com.mrsohn.mrsohnlogcat.component

import androidx.compose.ui.graphics.Color

/**
 * Stable per-tag colouring, the way Android Studio's Logcat tints tag names: the same tag always
 * gets the same colour, so a tag can be picked out of a fast-scrolling stream by hue alone.
 *
 * The two palettes are index-aligned - a tag keeps its hue family when the theme flips, only the
 * lightness changes to stay readable against the background.
 */
private val DARK_TAG_COLORS = listOf(
    Color(0xFFEF9A9A), // red
    Color(0xFFF48FB1), // pink
    Color(0xFFCE93D8), // purple
    Color(0xFFB39DDB), // deep purple
    Color(0xFF9FA8DA), // indigo
    Color(0xFF90CAF9), // blue
    Color(0xFF81D4FA), // light blue
    Color(0xFF80DEEA), // cyan
    Color(0xFF80CBC4), // teal
    Color(0xFFA5D6A7), // green
    Color(0xFFC5E1A5), // light green
    Color(0xFFE6EE9C), // lime
    Color(0xFFFFF59D), // yellow
    Color(0xFFFFE082), // amber
    Color(0xFFFFCC80), // orange
    Color(0xFFFFAB91)  // deep orange
)

private val LIGHT_TAG_COLORS = listOf(
    Color(0xFFC62828), // red
    Color(0xFFAD1457), // pink
    Color(0xFF6A1B9A), // purple
    Color(0xFF4527A0), // deep purple
    Color(0xFF283593), // indigo
    Color(0xFF1565C0), // blue
    Color(0xFF0277BD), // light blue
    Color(0xFF00838F), // cyan
    Color(0xFF00695C), // teal
    Color(0xFF2E7D32), // green
    Color(0xFF558B2F), // light green
    Color(0xFF827717), // lime
    Color(0xFF8D6E00), // yellow, darkened - the usual yellow is unreadable on white
    Color(0xFFFF8F00), // amber
    Color(0xFFEF6C00), // orange
    Color(0xFFD84315)  // deep orange
)

/**
 * Avalanche step (murmur3's finaliser). `String.hashCode` multiplies by 31, which leaves the low
 * bits correlated with the trailing characters - and the low bits are exactly what the palette
 * index reads. Without mixing, families like `ActivityManager` / `PackageManager` tend to collide.
 */
private fun mix(value: Int): Int {
    var h = value
    h = h xor (h ushr 16)
    h *= 0x85ebca6b.toInt()
    h = h xor (h ushr 13)
    return h
}

/** The colour for [tag], stable for the lifetime of the tag name. */
fun tagColor(tag: String, isDark: Boolean): Color {
    val palette = if (isDark) DARK_TAG_COLORS else LIGHT_TAG_COLORS
    val index = (mix(tag.hashCode()) % palette.size + palette.size) % palette.size
    return palette[index]
}
