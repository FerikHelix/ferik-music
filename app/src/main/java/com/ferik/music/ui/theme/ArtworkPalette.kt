package com.ferik.music.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure colour maths for artwork-derived player theming (unit-tested on the
 * JVM; no Android APIs involved). The seed is adjusted into Material-style
 * tonal steps so text on the result stays contrast-safe.
 */
object ArtworkPalette {

    data class Hsl(val h: Float, val s: Float, val l: Float) // h: 0..360, s/l: 0..1

    fun Color.toHsl(): Hsl {
        val r = red; val g = green; val b = blue
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
        val l = (mx + mn) / 2f
        if (mx == mn) return Hsl(0f, 0f, l)
        val d = mx - mn
        val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
        val h = when (mx) {
            r -> ((g - b) / d + if (g < b) 6f else 0f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        } * 60f
        return Hsl(h, s, l)
    }

    fun hslToColor(h: Float, s: Float, l: Float): Color {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
        val m = l - c / 2f
        val (r, g, b) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(r + m, g + m, b + m, 1f)
    }

    /** WCAG relative luminance of a colour. */
    fun luminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    fun contrastRatio(a: Color, b: Color): Double {
        val la = luminance(a); val lb = luminance(b)
        val lighter = max(la, lb); val darker = min(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /** Picks white or near-black text, whichever contrasts better on [background]. */
    fun bestOnColor(background: Color): Color {
        val white = Color.White
        val black = Color(0xFF111111)
        return if (contrastRatio(white, background) >= contrastRatio(black, background)) white else black
    }

    /**
     * Builds a player colour scheme from an artwork [seed]: saturation is
     * clamped and lightness snapped to a Material tonal step, and the
     * surface becomes a deep tint of the seed — solid surfaces only, no blur.
     */
    fun schemeForSeed(seed: Color, dark: Boolean): ColorScheme {
        val hsl = seed.toHsl()
        val sat = hsl.s.coerceIn(0.35f, 0.85f)
        val primary = hslToColor(hsl.h, sat, if (dark) 0.78f else 0.42f)
        val container = hslToColor(hsl.h, sat * 0.75f, if (dark) 0.34f else 0.90f)
        val surface = hslToColor(hsl.h, sat * 0.35f, if (dark) 0.10f else 0.97f)
        val base = if (dark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary = primary,
            onPrimary = bestOnColor(primary),
            primaryContainer = container,
            onPrimaryContainer = bestOnColor(container),
            secondary = hslToColor((hsl.h + 40f) % 360f, sat * 0.7f, if (dark) 0.72f else 0.48f),
            surface = surface,
            onSurface = bestOnColor(surface),
            surfaceContainer = hslToColor(hsl.h, sat * 0.4f, if (dark) 0.16f else 0.94f),
            onSurfaceVariant = bestOnColor(surface),
            background = surface,
            onBackground = bestOnColor(surface),
        )
    }
}
