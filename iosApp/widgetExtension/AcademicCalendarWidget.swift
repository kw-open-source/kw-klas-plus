import SwiftUI
import WidgetKit
import AppIntents

struct AcademicWidgetEntry: TimelineEntry {
    let date: Date
    let load: AcademicWidgetStore.LoadResult
}

struct AcademicCalendarProvider: TimelineProvider {
    func placeholder(in context: Context) -> AcademicWidgetEntry {
        AcademicWidgetEntry(date: AcademicWidgetPreview.calendarDate, load: .ready(AcademicWidgetPreview.calendar))
    }

    func getSnapshot(in context: Context, completion: @escaping (AcademicWidgetEntry) -> Void) {
        if context.isPreview {
            completion(AcademicWidgetEntry(date: AcademicWidgetPreview.calendarDate, load: .ready(AcademicWidgetPreview.calendar)))
            return
        }
        completion(AcademicWidgetEntry(date: Date(), load: AcademicWidgetStore.load()))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<AcademicWidgetEntry>) -> Void) {
        if context.isPreview {
            completion(Timeline(
                entries: [AcademicWidgetEntry(date: AcademicWidgetPreview.calendarDate, load: .ready(AcademicWidgetPreview.calendar))],
                policy: .never
            ))
            return
        }
        let load = AcademicWidgetStore.load()
        let now = Date()
        let dates = AcademicWidgetTimeline.dates(now: now, classes: nil)
        let entries = dates.map { AcademicWidgetEntry(date: $0, load: load) }
        let policy: TimelineReloadPolicy
        if case .ready(let display) = load, display.events != nil {
            policy = .after(dates.last ?? now)
        } else {
            policy = .never
        }
        completion(Timeline(entries: entries, policy: policy))
    }
}

struct AcademicCalendarWidgetView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.widgetRenderingMode) private var renderingMode
    @Environment(\.widgetFamily) private var family
    let entry: AcademicWidgetEntry

    private var style: AcademicWidgetStyle {
        AcademicWidgetStyle(colorScheme: colorScheme, renderingMode: renderingMode)
    }

    var body: some View {
        let placeholder = AcademicWidgetPlaceholder.calendar(load: entry.load, now: entry.date)
        Group {
            switch family {
            case .accessoryInline:
                lockInlineView(placeholder: placeholder)
            case .accessoryRectangular:
                lockRectangularView(placeholder: placeholder)
            case .accessoryCircular:
                lockCircularView(placeholder: placeholder)
            default:
                homeScreenBody(placeholder: placeholder)
            }
        }
        .widgetURL(AcademicWidgetURL.calendar)
        .modifier(AcademicWidgetChrome())
    }

    @ViewBuilder
    private func homeScreenBody(placeholder: String) -> some View {
        Group {
            if placeholder.isEmpty, case .ready(let display) = entry.load {
                if family == .systemLarge || family == .systemExtraLarge {
                    monthView(display)
                } else {
                    agendaView(display)
                }
            } else {
                placeholderView(placeholder.isEmpty ? "앱을 열어 가져오기" : placeholder)
            }
        }
        .padding(family == .systemSmall ? 14 : 16)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private func placeholderView(_ text: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(AcademicWidgetCopy.monthTitle(entry.date))
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(style.text)
                Spacer(minLength: 0)
                refreshControl
            }
            Spacer()
            Text(text)
                .font(.system(size: 13))
                .foregroundStyle(style.secondary)
                .multilineTextAlignment(.leading)
            Spacer()
        }
    }

    // MARK: - Compact / Medium Agenda View (Image 1 "이달의 일정" 스타일)

    private func agendaView(_ display: AcademicWidgetDisplay) -> some View {
        let today = AcademicWidgetCopy.todayString(from: entry.date)
        let agenda = AcademicWidgetLayoutPolicy.agenda(events: display.events ?? [], today: today)
        let isSmall = family == .systemSmall
        let maxCount = isSmall ? 2 : 3
        let status = AcademicWidgetPlaceholder.calendarStatus(display, now: entry.date)

        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .center, spacing: 6) {
                Text(isSmall ? AcademicWidgetCopy.shortDate(entry.date) : AcademicWidgetCopy.fullDate(entry.date))
                    .font(.system(size: isSmall ? 14 : 15, weight: .bold))
                    .foregroundStyle(style.text)
                    .lineLimit(1)
                if agenda.todayCount > 0 {
                    Text("\(agenda.todayCount)")
                        .font(.system(size: 11, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(style.brandPrimary)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 1.5)
                        .modifier(AcademicWidgetCard(fill: style.brandTint, cornerRadius: 99))
                }
                Spacer(minLength: 0)
                refreshControl
            }

            if agenda.todayCount == 0 {
                if agenda.date != today, let next = AcademicWidgetCopy.date(from: agenda.date) {
                    HStack(spacing: 4) {
                        Text("다가오는 일정")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(style.brandPrimary)
                        Text("· \(AcademicWidgetCopy.shortDate(next))")
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(style.secondary)
                    }
                } else {
                    Spacer(minLength: 0)
                    Text("오늘 일정이 없어요")
                        .font(.system(size: 13))
                        .foregroundStyle(style.secondary)
                    Spacer(minLength: 0)
                }
            }

            if !agenda.events.isEmpty {
                VStack(alignment: .leading, spacing: isSmall ? 6 : 8) {
                    ForEach(agenda.events.prefix(maxCount), id: \.id) { event in
                        let tone = style.eventTone(event)
                        HStack(alignment: .center, spacing: 9) {
                            Capsule()
                                .fill(tone.accent)
                                .widgetAccentable()
                                .frame(width: 3, height: isSmall ? 26 : 30)
                            VStack(alignment: .leading, spacing: 1.5) {
                                Text(event.title)
                                    .font(.system(size: isSmall ? 12.5 : 13.5, weight: .semibold))
                                    .foregroundStyle(style.text)
                                    .lineLimit(1)
                                Text(isSmall ? AcademicWidgetLayoutPolicy.eventShortRangeOrTime(event) : AcademicWidgetLayoutPolicy.eventSubtitle(event))
                                    .font(.system(size: 11, weight: .medium))
                                    .monospacedDigit()
                                    .foregroundStyle(style.secondary)
                                    .lineLimit(1)
                            }
                            Spacer(minLength: 0)
                        }
                    }
                }
            }

            Spacer(minLength: 0)
            if !status.isEmpty && !isSmall {
                Text(status)
                    .font(.system(size: 9.5))
                    .foregroundStyle(style.secondary)
                    .lineLimit(1)
            }
        }
    }

    // MARK: - Large / ExtraLarge Month Grid View (Image 1 캘린더 디자인)

    private func monthView(_ display: AcademicWidgetDisplay) -> some View {
        let month = AcademicWidgetCopy.monthString(from: entry.date)
        let calendar = Calendar.current
        let days = calendar.range(of: .day, in: .month, for: entry.date)?.count ?? 30
        let first = calendar.date(from: calendar.dateComponents([.year, .month], from: entry.date)) ?? entry.date
        let prevMonthDate = calendar.date(byAdding: .month, value: -1, to: first) ?? first
        let prevDays = calendar.range(of: .day, in: .month, for: prevMonthDate)?.count ?? 30
        let sundayOffset = calendar.component(.weekday, from: first) - 1
        let bars = AcademicWidgetLayoutPolicy.monthBars(
            events: display.events ?? [],
            month: month,
            daysInMonth: days,
            sundayOffset: sundayOffset
        )
        let weeks = Int(ceil(Double(days + sundayOffset) / 7.0))
        let totalSlots = weeks * 7
        let todayDay = calendar.component(.day, from: entry.date)
        let weekdayLabels = ["일", "월", "화", "수", "목", "금", "토"]
        let status = AcademicWidgetPlaceholder.calendarStatus(display, now: entry.date)

        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .center, spacing: 6) {
                Text(AcademicWidgetCopy.monthTitle(entry.date))
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(style.text)
                Spacer(minLength: 0)
                if !status.isEmpty {
                    Text(status)
                        .font(.system(size: 9.5))
                        .foregroundStyle(style.secondary)
                        .lineLimit(1)
                }
                refreshControl
            }

            HStack(spacing: 0) {
                ForEach(Array(weekdayLabels.enumerated()), id: \.offset) { index, label in
                    Text(label)
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(
                            index == 0 ? style.sunday : (index == 6 ? style.saturday : style.secondary)
                        )
                        .frame(maxWidth: .infinity)
                }
            }

            GeometryReader { proxy in
                let cellW = proxy.size.width / 7
                let cellH = proxy.size.height / CGFloat(max(weeks, 1))
                let barTopOffset: CGFloat = 22
                let barH: CGFloat = 13.5
                let barGap: CGFloat = 2
                let maxLanes = max(0, Int((cellH - barTopOffset - 1) / (barH + barGap)))

                ZStack(alignment: .topLeading) {
                    // 주간 수평 헤어라인 구분선 (이미지 1)
                    ForEach(0..<weeks, id: \.self) { week in
                        Rectangle()
                            .fill(style.divider)
                            .frame(width: proxy.size.width, height: 0.6)
                            .offset(y: CGFloat(week) * cellH)
                    }

                    // 날짜 숫자 (인접 달은 muted gray, 중앙 정렬)
                    ForEach(0..<totalSlots, id: \.self) { slot in
                        let col = slot % 7
                        let week = slot / 7
                        let dayOffset = slot - sundayOffset
                        let isCurrentMonth = dayOffset >= 0 && dayOffset < days
                        let displayDay: Int = {
                            if dayOffset < 0 { return prevDays + dayOffset + 1 }
                            if dayOffset >= days { return dayOffset - days + 1 }
                            return dayOffset + 1
                        }()
                        let isToday = isCurrentMonth && displayDay == todayDay
                        let dayColor: Color = {
                            if isToday { return style.brandOnPrimary }
                            if !isCurrentMonth { return style.muted }
                            if col == 0 { return style.sunday }
                            if col == 6 { return style.saturday }
                            return style.text
                        }()

                        Text("\(displayDay)")
                            .font(.system(size: 11, weight: isToday ? .bold : (isCurrentMonth ? .semibold : .regular)))
                            .monospacedDigit()
                            .foregroundStyle(dayColor)
                            .frame(width: 19, height: 19)
                            .background {
                                if isToday && !style.isAccented {
                                    Circle().fill(style.brandPrimary)
                                }
                            }
                            .overlay {
                                if isToday && style.isAccented {
                                    Circle()
                                        .strokeBorder(.white, lineWidth: 1.5)
                                        .widgetAccentable()
                                        .accessibilityHidden(true)
                                }
                            }
                            .accessibilityLabel(isToday ? "오늘, \(displayDay)일" : "\(displayDay)일")
                            .position(
                                x: CGFloat(col) * cellW + cellW / 2,
                                y: CGFloat(week) * cellH + 11.5
                            )
                    }

                    // 이미지 1 이벤트 바 (연한 틴트 배경 + 시작 세그먼트 좌측 라운드 강조 바 + 고대비 텍스트)
                    ForEach(Array(bars.enumerated()), id: \.offset) { _, bar in
                        if bar.lane < maxLanes {
                            let tone = style.eventTone(bar.event)
                            let leadInset: CGFloat = bar.startsInBar ? 1.5 : 0
                            let trailInset: CGFloat = bar.endsInBar ? 1.5 : 0
                            let width = max(cellW * CGFloat(bar.span) - leadInset - trailInset, 4)
                            let x = CGFloat(bar.column) * cellW + leadInset
                            let y = CGFloat(bar.week) * cellH + barTopOffset + CGFloat(bar.lane) * (barH + barGap)

                            HStack(spacing: 0) {
                                if bar.startsInBar {
                                    Capsule()
                                        .fill(tone.accent)
                                        .widgetAccentable()
                                        .frame(width: 2.5)
                                        .padding(.vertical, 0.5)
                                }
                                Text(bar.event.title)
                                    .font(.system(size: 9.5, weight: .semibold))
                                    .foregroundStyle(tone.text)
                                    .lineLimit(1)
                                    .padding(.leading, bar.startsInBar ? 3.5 : 4)
                                    .padding(.trailing, 3)
                                Spacer(minLength: 0)
                            }
                            .frame(width: width, height: barH, alignment: .leading)
                            .modifier(AcademicWidgetCard(
                                fill: tone.tint,
                                cornerRadius: bar.startsInBar || bar.endsInBar ? 3.5 : 0
                            ))
                            .offset(x: x, y: y)
                        }
                    }
                }
            }
        }
    }

    // MARK: - Lock Screen Accessories (iOS 16+)

    private func lockInlineView(placeholder: String) -> some View {
        let label: String = {
            guard placeholder.isEmpty, case .ready(let display) = entry.load else {
                return "캘린더 확인"
            }
            let agenda = AcademicWidgetLayoutPolicy.agenda(
                events: display.events ?? [],
                today: AcademicWidgetCopy.todayString(from: entry.date)
            )
            guard let first = agenda.events.first else { return "오늘 일정 없음" }
            let prefix = agenda.todayCount > 0 ? "오늘" : AcademicWidgetCopy.shortDate(AcademicWidgetCopy.date(from: agenda.date) ?? entry.date)
            return "\(prefix) · \(first.title)"
        }()
        return Label(label, systemImage: "calendar")
    }

    private func lockRectangularView(placeholder: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 4) {
                Image(systemName: "calendar")
                    .font(.system(size: 10, weight: .semibold))
                Text(AcademicWidgetCopy.shortDate(entry.date))
                    .font(.system(size: 11, weight: .bold))
                Spacer(minLength: 0)
            }
            .foregroundStyle(.secondary)

            if placeholder.isEmpty, case .ready(let display) = entry.load {
                let agenda = AcademicWidgetLayoutPolicy.agenda(
                    events: display.events ?? [],
                    today: AcademicWidgetCopy.todayString(from: entry.date)
                )
                if agenda.events.isEmpty {
                    Text("예정된 일정이 없어요")
                        .font(.system(size: 12))
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(agenda.events.prefix(2), id: \.id) { event in
                        HStack(spacing: 4) {
                            Text(AcademicWidgetLayoutPolicy.eventTime(event))
                                .font(.system(size: 10, weight: .medium))
                                .monospacedDigit()
                                .foregroundStyle(.secondary)
                            Text(event.title)
                                .font(.system(size: 12, weight: .semibold))
                                .lineLimit(1)
                        }
                    }
                }
            } else {
                Text(placeholder.isEmpty ? "앱을 열어 확인" : placeholder)
                    .font(.system(size: 11))
                    .lineLimit(2)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }

    private func lockCircularView(placeholder: String) -> some View {
        let day = Calendar.current.component(.day, from: entry.date)
        let count: Int = {
            guard placeholder.isEmpty, case .ready(let display) = entry.load else { return 0 }
            return AcademicWidgetLayoutPolicy.agenda(
                events: display.events ?? [],
                today: AcademicWidgetCopy.todayString(from: entry.date)
            ).todayCount
        }()
        return ZStack {
            AccessoryWidgetBackground()
            VStack(spacing: 0) {
                Text(AcademicWidgetCopy.shortMonthTitle(entry.date))
                    .font(.system(size: 9, weight: .semibold))
                    .foregroundStyle(.secondary)
                Text("\(day)")
                    .font(.system(size: 20, weight: .bold))
                    .monospacedDigit()
                if count > 0 {
                    Text("\(count)건")
                        .font(.system(size: 8.5, weight: .semibold))
                        .foregroundStyle(.secondary)
                }
            }
        }
    }

    @ViewBuilder
    private var refreshControl: some View {
        if #available(iOS 17.0, *) {
            Button(intent: AcademicCalendarRefreshIntent()) {
                refreshIcon
            }
            .buttonStyle(.plain)
            .invalidatableContent()
            .accessibilityLabel("새로고침")
        } else {
            Link(destination: AcademicWidgetURL.calendar) {
                refreshIcon
            }
            .accessibilityLabel("앱에서 새로고침")
        }
    }

    private var refreshIcon: some View {
        Image(systemName: "arrow.clockwise")
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(style.secondary)
            .widgetAccentable()
            .frame(width: 22, height: 22)
    }
}

struct AcademicCalendarWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: AcademicWidgetKindID.calendar, provider: AcademicCalendarProvider()) { entry in
            AcademicCalendarWidgetView(entry: entry)
        }
        .configurationDisplayName("캘린더")
        .description("이번 달 일정이 표시된 달력과 다가오는 일정을 확인해보세요.")
        .supportedFamilies([
            .systemSmall, .systemMedium, .systemLarge, .systemExtraLarge,
            .accessoryCircular, .accessoryRectangular, .accessoryInline,
        ])
        .contentMarginsDisabled()
    }
}

enum AcademicWidgetPreview {
    static let calendarDate: Date = {
        var components = DateComponents()
        components.year = 2026
        components.month = 6
        components.day = 9
        components.hour = 14
        components.minute = 47
        return Calendar.current.date(from: components) ?? Date()
    }()

    static let calendar = AcademicWidgetDisplay(
        schemaVersion: 1,
        owner: "preview",
        term: "2026,1",
        month: "2026-06",
        classes: nil,
        timetableFetchedAt: 0,
        events: [
            previewEvent("1학기 강의평가 / 장학금 신청기간", start: "2026-06-02", end: "2026-06-15", color: "#8B3A4E", kind: "학사일정"),
            previewEvent("스터디", start: "2026-06-06", end: "2026-06-06", color: "#D9822B", kind: "개인일정"),
            previewEvent("[과제] 알고리즘 보고서", start: "2026-06-08", end: "2026-06-08", color: "#2E6BE6", kind: "과제"),
            previewEvent("1학기 기말고사", start: "2026-06-09", end: "2026-06-15", color: "#8B3A4E", kind: "학사일정"),
            previewEvent("팀플 회의", start: "2026-06-17", end: "2026-06-17", color: "#635BFF", kind: "개인일정"),
            previewEvent("동아리 정기모임", start: "2026-06-20", end: "2026-06-20", color: "#148A64", kind: "개인일정"),
        ],
        calendarFetchedAt: Int64(calendarDate.timeIntervalSince1970 * 1000),
        calendarStatus: .READY
    )

    static func deadlines(at referenceDate: Date) -> AcademicWidgetDisplay {
        let nowMs = Int64(referenceDate.timeIntervalSince1970 * 1000)
        let hour: Int64 = 3_600_000
        let day: Int64 = 86_400_000
        return AcademicWidgetDisplay(
            schemaVersion: 1,
            owner: "preview",
            term: "2026,1",
            month: AcademicWidgetCopy.monthString(from: referenceDate),
            classes: nil,
            timetableFetchedAt: 0,
            events: nil,
            calendarFetchedAt: 0,
            calendarStatus: .READY,
            deadlines: [
                AcademicWidgetDeadline(id: "p1", subjectId: "S1", subjectName: "벤처중소기업경영사례연구", title: "퀴즈", kind: "task", startEpochMillis: nowMs - day, dueEpochMillis: nowMs + 12 * hour + 43 * 60_000 + 29_000),
                AcademicWidgetDeadline(id: "p2", subjectId: "S2", subjectName: "운영체제", title: "6주차 온라인 강의", kind: "onlineLecture", startEpochMillis: nowMs - day, dueEpochMillis: nowMs + day + 5 * hour),
                AcademicWidgetDeadline(id: "p3", subjectId: "S3", subjectName: "자료구조", title: "팀 프로젝트 발표자료", kind: "teamTask", startEpochMillis: nowMs - day, dueEpochMillis: nowMs + 3 * day),
                AcademicWidgetDeadline(id: "p4", subjectId: "S4", subjectName: "컴퓨터네트워크", title: "실습 보고서 제출", kind: "task", startEpochMillis: nowMs - day, dueEpochMillis: nowMs + 12 * day),
            ],
            deadlinesFetchedAt: nowMs,
            deadlinesStatus: .READY
        )
    }

    private static func previewEvent(
        _ title: String,
        start: String,
        end: String,
        color: String,
        kind: String = ""
    ) -> AcademicWidgetEvent {
        AcademicWidgetEvent(
            id: "\(start)|\(end)|\(title)",
            title: title,
            start: "\(start)T00:00",
            end: "\(end)T23:59",
            color: color,
            kind: kind
        )
    }

    static let timetableDate: Date = {
        var components = DateComponents()
        components.year = 2026
        components.month = 6
        components.day = 8
        components.hour = 13
        components.minute = 45
        return Calendar.current.date(from: components) ?? Date()
    }()

    static let timetable = AcademicWidgetDisplay(
        schemaVersion: 1,
        owner: "preview",
        term: "2026,2",
        month: AcademicWidgetCopy.monthString(),
        classes: [
            previewClass("자료구조", day: 0, start: "12:0", end: "13:0", slot: 7),
            previewClass("운영체제", day: 0, start: "13:0", end: "15:0", slot: 3),
            previewClass("컴퓨터네트워크", day: 0, start: "16:0", end: "18:0", slot: 1),
            previewClass("인공지능개론", day: 1, start: "9:0", end: "10:30", slot: 3),
            previewClass("대학영어", day: 1, start: "12:0", end: "13:0", info: "새빛301", slot: 5),
            previewClass("웹프로그래밍", day: 1, start: "15:0", end: "16:0", slot: 4),
            previewClass("선형대수", day: 2, start: "12:0", end: "13:0", slot: 6),
            previewClass("데이터베이스", day: 2, start: "15:0", end: "16:0", slot: 1),
            previewClass("컴퓨터네트워크", day: 3, start: "10:30", end: "12:0", slot: 3),
            previewClass("모바일프로그래밍", day: 3, start: "12:0", end: "13:30", slot: 0),
            previewClass("캡스톤디자인", day: 3, start: "13:30", end: "15:0", info: "새빛204", slot: 5),
            previewClass("알고리즘", day: 3, start: "16:0", end: "18:0", slot: 4),
        ],
        timetableFetchedAt: Int64(Date().timeIntervalSince1970 * 1000),
        events: nil,
        calendarFetchedAt: 0,
        calendarStatus: .READY
    )

    private static func previewClass(
        _ title: String,
        day: Int,
        start: String,
        end: String,
        info: String = "",
        slot: Int
    ) -> AcademicWidgetClass {
        AcademicWidgetClass(
            title: title,
            day: day,
            startTime: start,
            endTime: end,
            info: info,
            color: paletteColor(slot)
        )
    }

    private static func paletteColor(_ slot: Int) -> AcademicWidgetSubjectColor {
        let light = [
            ("#E0F4E8", "#16633D"),
            ("#E5EEFC", "#28569A"),
            ("#FFEFCF", "#805000"),
            ("#F2E6FC", "#713D92"),
            ("#FCE6EC", "#9C344B"),
            ("#DDF3F4", "#00656E"),
            ("#E8EAFB", "#3949AB"),
            ("#F3E9E2", "#7A4328"),
        ]
        let dark = [
            ("#103822", "#54E995"),
            ("#192C48", "#91B9FF"),
            ("#3B2C12", "#FFC773"),
            ("#31203F", "#D3A7F5"),
            ("#41222B", "#FF9EB4"),
            ("#16383C", "#78DBE4"),
            ("#292B55", "#B8C0FF"),
            ("#3A2921", "#F2B58E"),
        ]
        let index = min(max(slot, 0), light.count - 1)
        return AcademicWidgetSubjectColor(
            palette: "default-v1",
            slot: index,
            light: AcademicWidgetThemeColor(background: light[index].0, text: light[index].1),
            dark: AcademicWidgetThemeColor(background: dark[index].0, text: dark[index].1)
        )
    }
}
