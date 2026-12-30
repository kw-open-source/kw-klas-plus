import Foundation
import SwiftUI
import WidgetKit
import UIKit

struct AcademicCalendarBar {
    let event: AcademicWidgetEvent
    let week: Int
    let column: Int
    let span: Int
    let lane: Int
    let startsInBar: Bool
    let endsInBar: Bool
}

enum AcademicWidgetClassPhase {
    case current
    case upcoming
    case finished
}

struct AcademicWidgetClassFocus {
    let item: AcademicWidgetClass
    let phase: AcademicWidgetClassPhase
    let progress: Double?
    let minutesUntilStart: Int

    var label: String {
        switch phase {
        case .current: return "지금"
        case .upcoming: return "다음 수업"
        case .finished: return "종료"
        }
    }

    var detail: String {
        switch phase {
        case .current:
            return "\(AcademicWidgetLayoutPolicy.formattedTime(item.endTime))까지"
        case .upcoming:
            if minutesUntilStart >= 60 {
                return "\(minutesUntilStart / 60)시간 \(minutesUntilStart % 60)분 남음"
            }
            return "\(minutesUntilStart)분 남음"
        case .finished:
            return AcademicWidgetLayoutPolicy.formattedTime(item.startTime)
        }
    }
}

enum AcademicWidgetLayoutPolicy {
    static func minutes(_ time: String) -> Int {
        let parts = time.split(separator: ":")
        let hour = Int(parts.first ?? "0") ?? 0
        let minute = Int(parts.dropFirst().first ?? "0") ?? 0
        return hour * 60 + minute
    }

    static func formattedTime(_ time: String) -> String {
        let parts = time.split(separator: ":", omittingEmptySubsequences: false)
        guard parts.count == 2,
              let hour = Int(parts[0]), (0...23).contains(hour),
              let minute = Int(parts[1]), (0...59).contains(minute)
        else { return time }
        return String(format: "%02d:%02d", hour, minute)
    }

    static func weekdays(_ classes: [AcademicWidgetClass]) -> [AcademicWidgetClass] {
        classes.filter { $0.day >= 0 && $0.day <= 4 }
    }

    static func weekends(_ classes: [AcademicWidgetClass]) -> [AcademicWidgetClass] {
        classes.filter { $0.day >= 5 && $0.day <= 6 }
            .sorted {
                if $0.day != $1.day { return $0.day < $1.day }
                let left = minutes($0.startTime)
                let right = minutes($1.startTime)
                if left != right { return left < right }
                return $0.title < $1.title
            }
    }

    static func todayClasses(_ classes: [AcademicWidgetClass], at date: Date) -> [AcademicWidgetClass] {
        let calendar = Calendar.current
        let day = (calendar.component(.weekday, from: date) + 5) % 7
        let minute = calendar.component(.hour, from: date) * 60 + calendar.component(.minute, from: date)
        return classes.filter { $0.day == day }
            .sorted { left, right in
                func rank(_ item: AcademicWidgetClass) -> Int {
                    if minute < minutes(item.startTime) { return 1 }
                    if minute >= minutes(item.endTime) { return 2 }
                    return 0
                }
                let leftRank = rank(left)
                let rightRank = rank(right)
                if leftRank != rightRank { return leftRank < rightRank }
                let leftStart = minutes(left.startTime)
                let rightStart = minutes(right.startTime)
                if leftStart != rightStart { return leftStart < rightStart }
                return left.title < right.title
            }
    }

    static func focusClass(_ classes: [AcademicWidgetClass], at date: Date) -> AcademicWidgetClassFocus? {
        guard let item = todayClasses(classes, at: date).first else { return nil }
        let calendar = Calendar.current
        let minute = calendar.component(.hour, from: date) * 60 + calendar.component(.minute, from: date)
        let start = minutes(item.startTime)
        let end = minutes(item.endTime)
        if minute < start {
            return AcademicWidgetClassFocus(
                item: item,
                phase: .upcoming,
                progress: nil,
                minutesUntilStart: max(0, start - minute)
            )
        }
        if minute >= end {
            return AcademicWidgetClassFocus(
                item: item,
                phase: .finished,
                progress: nil,
                minutesUntilStart: 0
            )
        }
        let duration = max(1, end - start)
        let ratio = min(max(Double(minute - start) / Double(duration), 0), 1)
        return AcademicWidgetClassFocus(
            item: item,
            phase: .current,
            progress: ratio,
            minutesUntilStart: 0
        )
    }

    static func agenda(
        events: [AcademicWidgetEvent],
        today: String
    ) -> (date: String, todayCount: Int, events: [AcademicWidgetEvent]) {
        let month = String(today.prefix(7))
        let monthEvents = events.filter {
            String($0.start.prefix(7)) <= month && String($0.end.prefix(7)) >= month
        }
        func on(_ date: String) -> [AcademicWidgetEvent] {
            monthEvents.filter {
                String($0.start.prefix(10)) <= date && String($0.end.prefix(10)) >= date
            }
            .sorted {
                if $0.start != $1.start { return $0.start < $1.start }
                return $0.title < $1.title
            }
        }
        let current = on(today)
        if !current.isEmpty { return (today, current.count, current) }
        let upcoming = monthEvents
            .map { String($0.start.prefix(10)) }
            .filter { $0 > today }
            .min()
        let previous = monthEvents
            .map { String($0.end.prefix(10)) }
            .filter { $0 < today }
            .max()
        let date = upcoming ?? previous ?? today
        return (date, 0, on(date))
    }

    static func monthBars(
        events: [AcademicWidgetEvent],
        month: String,
        daysInMonth: Int,
        sundayOffset: Int
    ) -> [AcademicCalendarBar] {
        let first = "\(month)-01"
        let last = "\(month)-\(String(format: "%02d", daysInMonth))"
        var bars: [AcademicCalendarBar] = []
        var occupied: [String: Int] = [:]
        let filtered = events.filter {
            String($0.start.prefix(10)) <= last && String($0.end.prefix(10)) >= first
        }
        .sorted {
            if $0.start != $1.start { return $0.start < $1.start }
            if $0.end != $1.end { return $0.end < $1.end }
            return $0.id < $1.id
        }
        for event in filtered {
            let rawStart = String(event.start.prefix(10))
            let rawEnd = String(event.end.prefix(10))
            let fromDay = max(first, rawStart)
            let toDay = min(last, rawEnd)
            let from = (Int(fromDay.suffix(2)) ?? 1) - 1 + sundayOffset
            let to = (Int(toDay.suffix(2)) ?? 1) - 1 + sundayOffset
            guard to >= from else { continue }
            for week in (from / 7)...(to / 7) {
                let column = max(from, week * 7) % 7
                let endColumn = min(to, week * 7 + 6) % 7
                let mask = ((1 << (endColumn - column + 1)) - 1) << column
                var lane = 0
                while (occupied["\(week)-\(lane)"] ?? 0) & mask != 0 {
                    lane += 1
                }
                occupied["\(week)-\(lane)"] = (occupied["\(week)-\(lane)"] ?? 0) | mask
                let startsInBar = (week * 7 + column) == from && rawStart >= first
                let endsInBar = (week * 7 + endColumn) == to && rawEnd <= last
                bars.append(
                    AcademicCalendarBar(
                        event: event,
                        week: week,
                        column: column,
                        span: endColumn - column + 1,
                        lane: lane,
                        startsInBar: startsInBar,
                        endsInBar: endsInBar
                    )
                )
            }
        }
        return bars
    }

    static func eventTime(_ event: AcademicWidgetEvent) -> String {
        let start = timeOf(event.start)
        let end = timeOf(event.end)
        if start == "00:00" && end == "23:59" { return "종일" }
        return start
    }

    static func eventShortRangeOrTime(_ event: AcademicWidgetEvent) -> String {
        let startDate = String(event.start.prefix(10))
        let endDate = String(event.end.prefix(10))
        if startDate != endDate {
            return "\(shortDate(startDate)) – \(shortDate(endDate))"
        }
        return eventTime(event)
    }

    static func eventSubtitle(_ event: AcademicWidgetEvent) -> String {
        let startDate = String(event.start.prefix(10))
        let endDate = String(event.end.prefix(10))
        let startTime = timeOf(event.start)
        let endTime = timeOf(event.end)
        let timePart: String
        if startDate != endDate {
            timePart = "\(shortDate(startDate)) – \(shortDate(endDate))"
        } else if startTime == "00:00" && endTime == "23:59" {
            timePart = "종일"
        } else if !endTime.isEmpty && endTime != startTime {
            timePart = "\(startTime) – \(endTime)"
        } else {
            timePart = startTime.isEmpty ? "종일" : startTime
        }
        let kind = event.kind.trimmingCharacters(in: .whitespacesAndNewlines)
        return kind.isEmpty ? timePart : "\(timePart) · \(kind)"
    }

    private static func shortDate(_ yyyyMMdd: String) -> String {
        let parts = yyyyMMdd.split(separator: "-")
        guard parts.count >= 3, let m = Int(parts[1]), let d = Int(parts[2]) else { return yyyyMMdd }
        return "\(m).\(d)"
    }

    private static func timeOf(_ value: String) -> String {
        guard value.count >= 16 else { return value }
        return String(value.dropFirst(11).prefix(5))
    }
}

enum AcademicWidgetCopy {
    private static let korean: Locale = Locale(identifier: "ko_KR")

    static func monthTitle(_ date: Date) -> String {
        formatted(date, "yyyy년 M월")
    }

    static func shortMonthTitle(_ date: Date) -> String {
        formatted(date, "M월")
    }

    static func fullDate(_ date: Date) -> String {
        formatted(date, "M월 d일 EEEE")
    }

    static func shortDate(_ date: Date) -> String {
        formatted(date, "M/d (E)")
    }

    static func updated(_ millis: Int64) -> String {
        let date = Date(timeIntervalSince1970: TimeInterval(millis) / 1000)
        return "\(formatted(date, "M/d HH:mm")) 업데이트"
    }

    static func updatedTimeKorean(_ millis: Int64) -> String {
        let date = Date(timeIntervalSince1970: TimeInterval(millis) / 1000)
        return "업데이트 \(formatted(date, "a h시 mm분"))"
    }

    static func term(_ value: String) -> String {
        value.replacingOccurrences(of: ",", with: "년 ") + "학기"
    }

    static func date(from yyyyMMdd: String) -> Date? {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = .current
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.date(from: String(yyyyMMdd.prefix(10)))
    }

    static func todayString(from date: Date = Date()) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = .current
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    static func monthString(from date: Date = Date()) -> String {
        String(todayString(from: date).prefix(7))
    }

    private static func formatted(_ date: Date, _ format: String) -> String {
        let formatter = DateFormatter()
        formatter.locale = korean
        formatter.timeZone = .current
        formatter.dateFormat = format
        return formatter.string(from: date)
    }
}

enum AcademicWidgetPalette {
    static func background(_ scheme: ColorScheme) -> Color {
        let traits = UITraitCollection(traitsFrom: [
            UITraitCollection(userInterfaceStyle: scheme == .dark ? .dark : .light),
            UITraitCollection(userInterfaceLevel: .base)
        ])
        return Color(uiColor: UIColor.systemBackground.resolvedColor(with: traits))
    }

    static func text(_ scheme: ColorScheme) -> Color {
        WidgetDesignTokens.textPrimary(scheme)
    }

    static func secondary(_ scheme: ColorScheme) -> Color {
        WidgetDesignTokens.textSecondary(scheme)
    }

    static func sunday(_ scheme: ColorScheme) -> Color {
        WidgetDesignTokens.sunday(scheme)
    }

    static func saturday(_ scheme: ColorScheme) -> Color {
        WidgetDesignTokens.saturday(scheme)
    }

    static func event(_ value: String, seed: String, kind: String = "", scheme: ColorScheme = .light) -> Color {
        WidgetDesignTokens.resolveEventTone(colorHex: value, seed: seed, kind: kind, scheme: scheme).accent
    }

    static func fill(_ color: AcademicWidgetSubjectColor, dark: Bool) -> Color {
        Color(hex: dark ? color.dark.background : color.light.background)
    }

    static func ink(_ color: AcademicWidgetSubjectColor, dark: Bool) -> Color {
        Color(hex: dark ? color.dark.text : color.light.text)
    }
}

extension Color {
    init(hex: String) {
        var value = hex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
        if value.count == 6 { value = "FF" + value }
        var int: UInt64 = 0
        Scanner(string: value).scanHexInt64(&int)
        self.init(
            .sRGB,
            red: Double((int >> 16) & 0xFF) / 255,
            green: Double((int >> 8) & 0xFF) / 255,
            blue: Double(int & 0xFF) / 255,
            opacity: Double((int >> 24) & 0xFF) / 255
        )
    }
}

enum AcademicWidgetPlaceholder {
    static func calendar(load: AcademicWidgetStore.LoadResult, now: Date = Date()) -> String {
        switch load {
        case .unreadable:
            return "데이터를 열 수 없음"
        case .missing:
            return "앱을 열어 가져오기"
        case .ready(let display):
            if display.calendarStatus == .NEEDS_LOGIN {
                return "로그인 후 다시 확인해주세요"
            }
            if display.calendarStatus == .RETRY {
                return "일정을 불러오지 못했어요.\n앱을 열어 다시 확인해주세요."
            }
            if display.events == nil || display.month != AcademicWidgetCopy.monthString(from: now) {
                return "이번 달 일정을 불러오는 중이에요"
            }
            return ""
        }
    }

    static func timetable(load: AcademicWidgetStore.LoadResult) -> String {
        switch load {
        case .unreadable:
            return "데이터를 열 수 없음"
        case .missing:
            return "앱을 열어 가져오기"
        case .ready(let display):
            if display.classes == nil {
                return "앱에서 시간표를 불러와주세요"
            }
            return ""
        }
    }

    static func deadlines(load: AcademicWidgetStore.LoadResult) -> String {
        switch load {
        case .unreadable:
            return "데이터를 열 수 없음"
        case .missing:
            return "앱을 열어 가져오기"
        case .ready(let display):
            if display.deadlines == nil {
                return "앱을 열어 할 일을 불러와주세요"
            }
            return ""
        }
    }

    static func calendarStatus(_ display: AcademicWidgetDisplay, now: Date = Date()) -> String {
        let delayed = now.timeIntervalSince1970 * 1000 - Double(display.calendarFetchedAt) > 2 * 60 * 60 * 1000
        let label: String
        switch display.calendarStatus {
        case .NEEDS_LOGIN: label = "로그인 필요"
        case .RETRY: label = "갱신 지연"
        case .READY: label = delayed ? "갱신 지연" : ""
        }
        let updated = display.calendarFetchedAt > 0 ? AcademicWidgetCopy.updated(display.calendarFetchedAt) : ""
        return [label, updated].filter { !$0.isEmpty }.joined(separator: " ")
    }
}

enum AcademicWidgetTimeline {
    static func dates(now: Date, classes: [AcademicWidgetClass]?) -> [Date] {
        var dates = [now]
        let calendar = Calendar.current
        if let classes {
            let mondayBased = ((calendar.component(.weekday, from: now) + 5) % 7)
            let todayItems = classes.filter { $0.day == mondayBased }
            for item in todayItems {
                if let start = timeToday(item.startTime, now: now, calendar: calendar),
                   start > now {
                    dates.append(start)
                    let countdownStart = max(now, start.addingTimeInterval(-2 * 3600))
                    var tick = countdownStart.addingTimeInterval(600)
                    while tick < start {
                        dates.append(tick)
                        tick = tick.addingTimeInterval(600)
                    }
                }
                if let end = timeToday(item.endTime, now: now, calendar: calendar),
                   end > now {
                    dates.append(end)
                    if let start = timeToday(item.startTime, now: now, calendar: calendar) {
                        var tick = max(now, start).addingTimeInterval(300)
                        while tick < end {
                            dates.append(tick)
                            tick = tick.addingTimeInterval(300)
                        }
                    }
                }
            }
        }
        if let midnight = calendar.nextDate(
            after: now,
            matching: DateComponents(hour: 0, minute: 0, second: 0),
            matchingPolicy: .nextTime
        ) {
            dates.append(midnight)
        }
        return Array(Array(Set(dates)).sorted().prefix(48))
    }

    private static func timeToday(_ value: String, now: Date, calendar: Calendar) -> Date? {
        let minutes = AcademicWidgetLayoutPolicy.minutes(value)
        return calendar.date(bySettingHour: minutes / 60, minute: minutes % 60, second: 0, of: now)
    }
}

struct AcademicWidgetStyle {
    let colorScheme: ColorScheme
    let renderingMode: WidgetRenderingMode

    var isAccented: Bool { renderingMode == .accented }
    var text: Color { isAccented ? .white : WidgetDesignTokens.textPrimary(colorScheme) }
    var secondary: Color { isAccented ? .white.opacity(0.85) : WidgetDesignTokens.textSecondary(colorScheme) }
    var muted: Color { isAccented ? .white.opacity(0.45) : WidgetDesignTokens.textMuted(colorScheme) }
    var divider: Color { isAccented ? .white.opacity(0.25) : WidgetDesignTokens.divider(colorScheme) }
    var sunday: Color { isAccented ? .white : WidgetDesignTokens.sunday(colorScheme) }
    var saturday: Color { isAccented ? .white : WidgetDesignTokens.saturday(colorScheme) }
    var brandPrimary: Color { isAccented ? .white : WidgetDesignTokens.brandPrimary(colorScheme) }
    var brandOnPrimary: Color { isAccented ? .white : WidgetDesignTokens.brandOnPrimary(colorScheme) }
    var brandTint: Color { isAccented ? .clear : WidgetDesignTokens.brandTint(colorScheme) }
    var subtleContainer: Color { isAccented ? .clear : WidgetDesignTokens.subtleContainer(colorScheme) }
    var todayColumnTint: Color { isAccented ? .clear : WidgetDesignTokens.todayColumnTint(colorScheme) }

    func eventTone(_ event: AcademicWidgetEvent) -> WidgetEventToneSwift {
        if isAccented {
            return WidgetEventToneSwift(accent: .white, tint: .clear, text: .white)
        }
        return WidgetDesignTokens.resolveEventTone(
            colorHex: event.color,
            seed: event.id,
            kind: event.kind,
            scheme: colorScheme
        )
    }

    func subjectInk(_ color: AcademicWidgetSubjectColor) -> Color {
        isAccented ? .white : AcademicWidgetPalette.ink(color, dark: colorScheme == .dark)
    }
}

struct AcademicWidgetCard: ViewModifier {
    @Environment(\.widgetRenderingMode) private var renderingMode
    let fill: Color
    let cornerRadius: CGFloat
    var style: RoundedCornerStyle = .continuous

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: style)
        if renderingMode == .accented {
            content
                .clipShape(shape)
                .overlay {
                    shape.strokeBorder(.white, lineWidth: 1)
                        .widgetAccentable()
                        .accessibilityHidden(true)
                }
        } else {
            content.background(fill).clipShape(shape)
        }
    }
}

struct AcademicWidgetChrome: ViewModifier {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.widgetFamily) private var family

    func body(content: Content) -> some View {
        if family == .accessoryCircular || family == .accessoryRectangular || family == .accessoryInline {
            if #available(iOS 17.0, *) {
                content.containerBackground(for: .widget) { Color.clear }
            } else {
                content
            }
        } else if #available(iOS 17.0, *) {
            content.containerBackground(for: .widget) {
                AcademicWidgetPalette.background(colorScheme)
            }
        } else {
            content.background(AcademicWidgetPalette.background(colorScheme))
        }
    }
}
