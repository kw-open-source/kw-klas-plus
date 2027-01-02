import SwiftUI
import UIKit

struct WidgetEventToneSwift {
    let accent: Color
    let tint: Color
    let text: Color
}

enum WidgetDeadlineUrgency: String {
    case critical = "CRITICAL"
    case urgent = "URGENT"
    case soon = "SOON"
    case relaxed = "RELAXED"
}

enum WidgetDdayColorPreset: String, Codable, CaseIterable {
    case BURGUNDY
    case COBALT
    case EMERALD
    case AMBER
    case INDIGO
    case CHARCOAL

    var displayName: String {
        switch self {
        case .BURGUNDY: return "광운 버건디"
        case .COBALT: return "코발트 블루"
        case .EMERALD: return "포레스트 그린"
        case .AMBER: return "웜 앰버"
        case .INDIGO: return "인디고"
        case .CHARCOAL: return "미니멀 슬레이트"
        }
    }
}

/// shared/commonMain WidgetDesignSystem.kt와 1:1 대응하는 iOS 위젯 디자인 토큰
enum WidgetDesignTokens {
    static func brandPrimary(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#FFB2BA" : "#8F4953")
    }

    static func brandOnPrimary(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#561D27" : "#FFFFFF")
    }

    static func brandTint(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#3E2329" : "#F5E2E5")
    }

    static func subtleContainer(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#231E21" : "#F7F3F4")
    }

    static func divider(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#302A2D" : "#ECE5E7")
    }

    static func textPrimary(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#F7F5F6" : "#1E191B")
    }

    static func textSecondary(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#AEA6AA" : "#6B6366")
    }

    static func textMuted(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#635C60" : "#BDB5B8")
    }

    static func sunday(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#FF858C" : "#C43E4B")
    }

    static func saturday(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#7EB3FF" : "#3B74B8")
    }

    static func todayColumnTint(_ scheme: ColorScheme) -> Color {
        Color(hex: scheme == .dark ? "#251B1F" : "#FBF3F5")
    }

    static func resolveEventTone(
        colorHex: String,
        seed: String,
        kind: String = "",
        scheme: ColorScheme
    ) -> WidgetEventToneSwift {
        let dark = scheme == .dark
        let normalized = colorHex.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if ["#895275", "#6B2040", "#8F4953", "#8B3A4E"].contains(normalized) {
            return academicTone(dark: dark)
        }
        if normalized.range(of: "^#[0-9A-F]{6}$", options: .regularExpression) != nil {
            return toneFromHex(normalized, dark: dark)
        }
        switch kind.trimmingCharacters(in: .whitespacesAndNewlines) {
        case "학사일정":
            return academicTone(dark: dark)
        case "과제":
            return assignmentTone(dark: dark)
        default:
            let curated = [
                academicTone(dark: dark),
                amberTone(dark: dark),
                assignmentTone(dark: dark),
                indigoTone(dark: dark),
                emeraldTone(dark: dark),
            ]
            let idx = abs(stableHash(seed)) % curated.count
            return curated[idx]
        }
    }

    static func urgencyHeroGradient(_ urgency: WidgetDeadlineUrgency) -> LinearGradient {
        let colors: [Color]
        switch urgency {
        case .critical:
            colors = [Color(hex: "#9E192D"), Color(hex: "#620C1A")]
        case .urgent:
            colors = [Color(hex: "#C82231"), Color(hex: "#961522")]
        case .soon:
            colors = [Color(hex: "#A8540F"), Color(hex: "#7C3A08")]
        case .relaxed:
            colors = [Color(hex: "#177557"), Color(hex: "#0E4F3B")]
        }
        return LinearGradient(colors: colors, startPoint: .topLeading, endPoint: .bottomTrailing)
    }

    static func urgencyBadge(_ urgency: WidgetDeadlineUrgency, scheme: ColorScheme) -> (fill: Color, text: Color) {
        let dark = scheme == .dark
        switch urgency {
        case .critical:
            return (Color(hex: dark ? "#4A1A22" : "#FDE2E6"), Color(hex: dark ? "#FF9CA8" : "#9E192D"))
        case .urgent:
            return (Color(hex: dark ? "#4A1D22" : "#FFE5E7"), Color(hex: dark ? "#FFA2AA" : "#B41D29"))
        case .soon:
            return (Color(hex: dark ? "#3F2914" : "#FCEAD7"), Color(hex: dark ? "#FFC58A" : "#8C480B"))
        case .relaxed:
            return (Color(hex: dark ? "#16382C" : "#DBF2E9"), Color(hex: dark ? "#7CE3BC" : "#0E5840"))
        }
    }

    static func ddayColors(_ preset: WidgetDdayColorPreset, scheme: ColorScheme) -> (accent: Color, tint: Color, ink: Color) {
        let dark = scheme == .dark
        switch preset {
        case .BURGUNDY:
            return (Color(hex: dark ? "#FFB2BA" : "#8F4953"), Color(hex: dark ? "#3A2128" : "#F5E2E5"), Color(hex: dark ? "#FFDCE0" : "#5D2131"))
        case .COBALT:
            return (Color(hex: dark ? "#82B2FF" : "#2E6BE6"), Color(hex: dark ? "#1B2C4A" : "#E2EDFE"), Color(hex: dark ? "#DBE9FF" : "#1B3F8A"))
        case .EMERALD:
            return (Color(hex: dark ? "#66D9AE" : "#148A64"), Color(hex: dark ? "#16382C" : "#DCF3EA"), Color(hex: dark ? "#CEF6E6" : "#0E5840"))
        case .AMBER:
            return (Color(hex: dark ? "#F7B56B" : "#CC731B"), Color(hex: dark ? "#3A2917" : "#FCECD9"), Color(hex: dark ? "#FDE5CA" : "#7A4008"))
        case .INDIGO:
            return (Color(hex: dark ? "#A9A3FF" : "#5B53E6"), Color(hex: dark ? "#28254A" : "#EAE8FD"), Color(hex: dark ? "#E3E1FF" : "#342E96"))
        case .CHARCOAL:
            return (Color(hex: dark ? "#CBC4CC" : "#464147"), Color(hex: dark ? "#2C282E" : "#ECE9ED"), Color(hex: dark ? "#ECE8ED" : "#262228"))
        }
    }

    private static func academicTone(dark: Bool) -> WidgetEventToneSwift {
        dark
            ? WidgetEventToneSwift(accent: Color(hex: "#E88B9E"), tint: Color(hex: "#3A2128"), text: Color(hex: "#FADCE2"))
            : WidgetEventToneSwift(accent: Color(hex: "#8B3A4E"), tint: Color(hex: "#F3DDE2"), text: Color(hex: "#5D2131"))
    }

    private static func assignmentTone(dark: Bool) -> WidgetEventToneSwift {
        dark
            ? WidgetEventToneSwift(accent: Color(hex: "#73A8FF"), tint: Color(hex: "#1B2C4A"), text: Color(hex: "#D8E8FF"))
            : WidgetEventToneSwift(accent: Color(hex: "#2E6BE6"), tint: Color(hex: "#DEEAFE"), text: Color(hex: "#1E408A"))
    }

    private static func amberTone(dark: Bool) -> WidgetEventToneSwift {
        dark
            ? WidgetEventToneSwift(accent: Color(hex: "#F5B062"), tint: Color(hex: "#3A2917"), text: Color(hex: "#FDE4C8"))
            : WidgetEventToneSwift(accent: Color(hex: "#D9822B"), tint: Color(hex: "#FCEAD7"), text: Color(hex: "#7A430D"))
    }

    private static func indigoTone(dark: Bool) -> WidgetEventToneSwift {
        dark
            ? WidgetEventToneSwift(accent: Color(hex: "#A59EFF"), tint: Color(hex: "#28254A"), text: Color(hex: "#E2E0FF"))
            : WidgetEventToneSwift(accent: Color(hex: "#635BFF"), tint: Color(hex: "#E8E5FC"), text: Color(hex: "#3730A3"))
    }

    private static func emeraldTone(dark: Bool) -> WidgetEventToneSwift {
        dark
            ? WidgetEventToneSwift(accent: Color(hex: "#5CD6A8"), tint: Color(hex: "#16382C"), text: Color(hex: "#C9F5E3"))
            : WidgetEventToneSwift(accent: Color(hex: "#148A64"), tint: Color(hex: "#DBF2E9"), text: Color(hex: "#0E5840"))
    }

    private static func toneFromHex(_ hex: String, dark: Bool) -> WidgetEventToneSwift {
        let rgb = parseRgb(hex)
        if dark {
            let tintHex = blend(rgb, (26, 22, 25), weight1: 0.28)
            let accentHex = lighten(rgb, against: "#141214", minRatio: 4.5)
            let textHex = lighten(rgb, against: tintHex, minRatio: 6.5)
            return WidgetEventToneSwift(accent: Color(hex: accentHex), tint: Color(hex: tintHex), text: Color(hex: textHex))
        } else {
            let tintHex = blend(rgb, (255, 255, 255), weight1: 0.16)
            let accentHex = darken(rgb, against: "#FFFFFF", minRatio: 3.0)
            let textHex = darken(rgb, against: tintHex, minRatio: 5.5)
            return WidgetEventToneSwift(accent: Color(hex: accentHex), tint: Color(hex: tintHex), text: Color(hex: textHex))
        }
    }

    private static func parseRgb(_ hex: String) -> (Int, Int, Int) {
        let clean = hex.trimmingCharacters(in: CharacterSet(charactersIn: "#"))
        var value: UInt64 = 0
        Scanner(string: clean).scanHexInt64(&value)
        return (Int((value >> 16) & 0xFF), Int((value >> 8) & 0xFF), Int(value & 0xFF))
    }

    private static func formatHex(_ r: Int, _ g: Int, _ b: Int) -> String {
        String(format: "#%02X%02X%02X", max(0, min(255, r)), max(0, min(255, g)), max(0, min(255, b)))
    }

    private static func blend(_ a: (Int, Int, Int), _ b: (Int, Int, Int), weight1: Double) -> String {
        let w1 = max(0.0, min(1.0, weight1))
        let w2 = 1.0 - w1
        return formatHex(
            Int((Double(a.0) * w1 + Double(b.0) * w2).rounded()),
            Int((Double(a.1) * w1 + Double(b.1) * w2).rounded()),
            Int((Double(a.2) * w1 + Double(b.2) * w2).rounded())
        )
    }

    private static func contrast(_ a: String, _ b: String) -> Double {
        let la = luminance(a)
        let lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private static func luminance(_ hex: String) -> Double {
        let (r, g, b) = parseRgb(hex)
        func linear(_ v: Int) -> Double {
            let s = Double(v) / 255.0
            return s <= 0.04045 ? s / 12.92 : pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
    }

    private static func darken(_ rgb: (Int, Int, Int), against: String, minRatio: Double) -> String {
        var factor = 1.0
        var candidate = formatHex(rgb.0, rgb.1, rgb.2)
        while contrast(candidate, against) < minRatio && factor > 0.08 {
            factor -= 0.08
            candidate = formatHex(Int((Double(rgb.0) * factor).rounded()), Int((Double(rgb.1) * factor).rounded()), Int((Double(rgb.2) * factor).rounded()))
        }
        return contrast(candidate, against) >= minRatio ? candidate : "#231B20"
    }

    private static func lighten(_ rgb: (Int, Int, Int), against: String, minRatio: Double) -> String {
        var mix = 0.0
        var candidate = formatHex(rgb.0, rgb.1, rgb.2)
        while contrast(candidate, against) < minRatio && mix < 0.95 {
            mix += 0.08
            candidate = blend(rgb, (255, 255, 255), weight1: 1.0 - mix)
        }
        return contrast(candidate, against) >= minRatio ? candidate : "#F5EFF2"
    }

    private static func stableHash(_ text: String) -> Int {
        var h: Int32 = 0
        for scalar in text.utf16 {
            h = h &* 31 &+ Int32(scalar)
        }
        return Int(h & 0x7FFFFFFF)
    }
}
