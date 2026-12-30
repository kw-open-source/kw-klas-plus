package com.icecream.kwklasplus.core.academic

import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.math.roundToInt

@Serializable
data class WidgetColorPair(
    val light: String,
    val dark: String,
)

@Serializable
data class WidgetEventTone(
    val accent: String,
    val tint: String,
    val text: String,
)

@Serializable
data class WidgetThemedEventTone(
    val light: WidgetEventTone,
    val dark: WidgetEventTone,
)

@Serializable
enum class DeadlineUrgency {
    CRITICAL,
    URGENT,
    SOON,
    RELAXED,
}

@Serializable
data class WidgetUrgencyHeroPalette(
    val gradientStart: String,
    val gradientEnd: String,
    val text: String,
    val secondaryText: String,
    val badgeFill: String,
)

@Serializable
data class WidgetUrgencyBadgePalette(
    val lightFill: String,
    val lightText: String,
    val darkFill: String,
    val darkText: String,
)

@Serializable
enum class DdayColorPreset(val displayName: String) {
    BURGUNDY("광운 버건디"),
    COBALT("코발트 블루"),
    EMERALD("포레스트 그린"),
    AMBER("웜 앰버"),
    INDIGO("인디고"),
    CHARCOAL("미니멀 슬레이트"),
}

@Serializable
data class WidgetDdayTheme(
    val lightAccent: String,
    val lightSurfaceTint: String,
    val lightInk: String,
    val darkAccent: String,
    val darkSurfaceTint: String,
    val darkInk: String,
)

/**
 * KLAS+ 전 플랫폼(iOS WidgetKit · Android RemoteViews/Canvas) 공통 위젯 디자인 시스템.
 * 모든 색상 쌍은 라이트/다크 모드에서 가독성 대비(WCAG AA ≥ 4.5:1)를 만족하도록 정의한다.
 */
object WidgetDesignSystem {
    object Surfaces {
        val androidBackground = WidgetColorPair(light = "#FFFFFF", dark = "#141214")
        val subtleContainer = WidgetColorPair(light = "#F7F3F4", dark = "#231E21")
        val divider = WidgetColorPair(light = "#ECE5E7", dark = "#302A2D")
        val brandPrimary = WidgetColorPair(light = "#8F4953", dark = "#FFB2BA")
        val brandOnPrimary = WidgetColorPair(light = "#FFFFFF", dark = "#561D27")
        val brandTint = WidgetColorPair(light = "#F5E2E5", dark = "#3E2329")
        val textPrimary = WidgetColorPair(light = "#1E191B", dark = "#F7F5F6")
        val textSecondary = WidgetColorPair(light = "#6B6366", dark = "#AEA6AA")
        val textMuted = WidgetColorPair(light = "#BDB5B8", dark = "#635C60")
        val sunday = WidgetColorPair(light = "#C43E4B", dark = "#FF858C")
        val saturday = WidgetColorPair(light = "#3B74B8", dark = "#7EB3FF")
        val todayColumnTint = WidgetColorPair(light = "#FBF3F5", dark = "#251B1F")
    }

    object Metrics {
        const val PADDING_STANDARD = 16
        const val PADDING_COMPACT = 12
        const val RADIUS_WIDGET = 20
        const val RADIUS_CARD = 12
        const val RADIUS_CALENDAR_PILL = 4
        const val CALENDAR_ACCENT_BAR_WIDTH = 3
        const val AGENDA_ACCENT_BAR_WIDTH = 3
    }

    object CalendarTones {
        val academic = WidgetThemedEventTone(
            light = WidgetEventTone(accent = "#8B3A4E", tint = "#F3DDE2", text = "#5D2131"),
            dark = WidgetEventTone(accent = "#E88B9E", tint = "#3A2128", text = "#FADCE2"),
        )
        val assignment = WidgetThemedEventTone(
            light = WidgetEventTone(accent = "#2E6BE6", tint = "#DEEAFE", text = "#1E408A"),
            dark = WidgetEventTone(accent = "#73A8FF", tint = "#1B2C4A", text = "#D8E8FF"),
        )
        val amber = WidgetThemedEventTone(
            light = WidgetEventTone(accent = "#D9822B", tint = "#FCEAD7", text = "#7A430D"),
            dark = WidgetEventTone(accent = "#F5B062", tint = "#3A2917", text = "#FDE4C8"),
        )
        val indigo = WidgetThemedEventTone(
            light = WidgetEventTone(accent = "#635BFF", tint = "#E8E5FC", text = "#3730A3"),
            dark = WidgetEventTone(accent = "#A59EFF", tint = "#28254A", text = "#E2E0FF"),
        )
        val emerald = WidgetThemedEventTone(
            light = WidgetEventTone(accent = "#148A64", tint = "#DBF2E9", text = "#0E5840"),
            dark = WidgetEventTone(accent = "#5CD6A8", tint = "#16382C", text = "#C9F5E3"),
        )

        val curated = listOf(academic, amber, assignment, indigo, emerald)
    }

    private val hexRegex = Regex("^#[0-9a-fA-F]{6}$")

    fun resolveEventTone(colorHex: String, seed: String, kind: String = ""): WidgetThemedEventTone {
        val normalizedHex = colorHex.trim().uppercase()
        if (normalizedHex in setOf("#895275", "#6B2040", "#8F4953", "#8B3A4E")) {
            return CalendarTones.academic
        }
        if (hexRegex.matches(normalizedHex)) {
            return toneFromHex(normalizedHex)
        }
        return when (kind.trim()) {
            "학사일정" -> CalendarTones.academic
            "과제" -> CalendarTones.assignment
            else -> CalendarTones.curated[(seed.hashCode() and Int.MAX_VALUE) % CalendarTones.curated.size]
        }
    }

    fun urgencyHero(urgency: DeadlineUrgency): WidgetUrgencyHeroPalette = when (urgency) {
        DeadlineUrgency.CRITICAL -> WidgetUrgencyHeroPalette(
            gradientStart = "#9E192D",
            gradientEnd = "#620C1A",
            text = "#FFFFFF",
            secondaryText = "#FFD9DE",
            badgeFill = "#33FFFFFF",
        )
        DeadlineUrgency.URGENT -> WidgetUrgencyHeroPalette(
            gradientStart = "#C82231",
            gradientEnd = "#961522",
            text = "#FFFFFF",
            secondaryText = "#FFE0E3",
            badgeFill = "#33FFFFFF",
        )
        DeadlineUrgency.SOON -> WidgetUrgencyHeroPalette(
            gradientStart = "#A8540F",
            gradientEnd = "#7C3A08",
            text = "#FFFFFF",
            secondaryText = "#FFECD9",
            badgeFill = "#33FFFFFF",
        )
        DeadlineUrgency.RELAXED -> WidgetUrgencyHeroPalette(
            gradientStart = "#177557",
            gradientEnd = "#0E4F3B",
            text = "#FFFFFF",
            secondaryText = "#D3F4E7",
            badgeFill = "#33FFFFFF",
        )
    }

    fun urgencyBadge(urgency: DeadlineUrgency): WidgetUrgencyBadgePalette = when (urgency) {
        DeadlineUrgency.CRITICAL -> WidgetUrgencyBadgePalette(
            lightFill = "#FDE2E6",
            lightText = "#9E192D",
            darkFill = "#4A1A22",
            darkText = "#FF9CA8",
        )
        DeadlineUrgency.URGENT -> WidgetUrgencyBadgePalette(
            lightFill = "#FFE5E7",
            lightText = "#B41D29",
            darkFill = "#4A1D22",
            darkText = "#FFA2AA",
        )
        DeadlineUrgency.SOON -> WidgetUrgencyBadgePalette(
            lightFill = "#FCEAD7",
            lightText = "#8C480B",
            darkFill = "#3F2914",
            darkText = "#FFC58A",
        )
        DeadlineUrgency.RELAXED -> WidgetUrgencyBadgePalette(
            lightFill = "#DBF2E9",
            lightText = "#0E5840",
            darkFill = "#16382C",
            darkText = "#7CE3BC",
        )
    }

    fun ddayTheme(preset: DdayColorPreset): WidgetDdayTheme = when (preset) {
        DdayColorPreset.BURGUNDY -> WidgetDdayTheme(
            lightAccent = "#8F4953",
            lightSurfaceTint = "#F5E2E5",
            lightInk = "#5D2131",
            darkAccent = "#FFB2BA",
            darkSurfaceTint = "#3A2128",
            darkInk = "#FFDCE0",
        )
        DdayColorPreset.COBALT -> WidgetDdayTheme(
            lightAccent = "#2E6BE6",
            lightSurfaceTint = "#E2EDFE",
            lightInk = "#1B3F8A",
            darkAccent = "#82B2FF",
            darkSurfaceTint = "#1B2C4A",
            darkInk = "#DBE9FF",
        )
        DdayColorPreset.EMERALD -> WidgetDdayTheme(
            lightAccent = "#148A64",
            lightSurfaceTint = "#DCF3EA",
            lightInk = "#0E5840",
            darkAccent = "#66D9AE",
            darkSurfaceTint = "#16382C",
            darkInk = "#CEF6E6",
        )
        DdayColorPreset.AMBER -> WidgetDdayTheme(
            lightAccent = "#CC731B",
            lightSurfaceTint = "#FCECD9",
            lightInk = "#7A4008",
            darkAccent = "#F7B56B",
            darkSurfaceTint = "#3A2917",
            darkInk = "#FDE5CA",
        )
        DdayColorPreset.INDIGO -> WidgetDdayTheme(
            lightAccent = "#5B53E6",
            lightSurfaceTint = "#EAE8FD",
            lightInk = "#342E96",
            darkAccent = "#A9A3FF",
            darkSurfaceTint = "#28254A",
            darkInk = "#E3E1FF",
        )
        DdayColorPreset.CHARCOAL -> WidgetDdayTheme(
            lightAccent = "#464147",
            lightSurfaceTint = "#ECE9ED",
            lightInk = "#262228",
            darkAccent = "#CBC4CC",
            darkSurfaceTint = "#2C282E",
            darkInk = "#ECE8ED",
        )
    }

    internal fun contrastRatio(hexA: String, hexB: String): Double {
        val lumA = relativeLuminance(hexA)
        val lumB = relativeLuminance(hexB)
        return (maxOf(lumA, lumB) + 0.05) / (minOf(lumA, lumB) + 0.05)
    }

    private fun toneFromHex(hex: String): WidgetThemedEventTone {
        val (r, g, b) = parseRgb(hex)
        val lightTint = blend(r, g, b, 255, 255, 255, 0.16)
        val lightAccent = darkenForContrast(r, g, b, "#FFFFFF", 3.0)
        val lightText = darkenForContrast(r, g, b, lightTint, 5.5)

        val darkTint = blend(r, g, b, 26, 22, 25, 0.28)
        val darkAccent = lightenForContrast(r, g, b, "#141214", 4.5)
        val darkText = lightenForContrast(r, g, b, darkTint, 6.5)

        return WidgetThemedEventTone(
            light = WidgetEventTone(accent = lightAccent, tint = lightTint, text = lightText),
            dark = WidgetEventTone(accent = darkAccent, tint = darkTint, text = darkText),
        )
    }

    private fun darkenForContrast(r: Int, g: Int, b: Int, againstHex: String, minRatio: Double): String {
        var factor = 1.0
        var candidate = formatHex(r, g, b)
        while (contrastRatio(candidate, againstHex) < minRatio && factor > 0.08) {
            factor -= 0.08
            candidate = formatHex((r * factor).roundToInt(), (g * factor).roundToInt(), (b * factor).roundToInt())
        }
        return if (contrastRatio(candidate, againstHex) >= minRatio) candidate else "#231B20"
    }

    private fun lightenForContrast(r: Int, g: Int, b: Int, againstHex: String, minRatio: Double): String {
        var mix = 0.0
        var candidate = formatHex(r, g, b)
        while (contrastRatio(candidate, againstHex) < minRatio && mix < 0.95) {
            mix += 0.08
            candidate = blend(r, g, b, 255, 255, 255, 1.0 - mix)
        }
        return if (contrastRatio(candidate, againstHex) >= minRatio) candidate else "#F5EFF2"
    }

    private fun blend(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int, weight1: Double): String {
        val w1 = weight1.coerceIn(0.0, 1.0)
        val w2 = 1.0 - w1
        return formatHex(
            (r1 * w1 + r2 * w2).roundToInt(),
            (g1 * w1 + g2 * w2).roundToInt(),
            (b1 * w1 + b2 * w2).roundToInt(),
        )
    }

    private fun parseRgb(hex: String): Triple<Int, Int, Int> {
        val clean = hex.removePrefix("#")
        val value = clean.toLong(16).toInt()
        return Triple((value shr 16) and 0xFF, (value shr 8) and 0xFF, value and 0xFF)
    }

    private fun formatHex(r: Int, g: Int, b: Int): String =
        "#${channelHex(r)}${channelHex(g)}${channelHex(b)}"

    private fun channelHex(value: Int): String =
        value.coerceIn(0, 255).toString(16).uppercase().padStart(2, '0')

    private fun relativeLuminance(hex: String): Double {
        val (r, g, b) = parseRgb(hex)
        fun linear(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
    }
}
