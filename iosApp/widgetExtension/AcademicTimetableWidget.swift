import SwiftUI
import WidgetKit

struct AcademicTimetableProvider: TimelineProvider {
    func placeholder(in context: Context) -> AcademicWidgetEntry {
        AcademicWidgetEntry(date: AcademicWidgetPreview.timetableDate, load: .ready(AcademicWidgetPreview.timetable))
    }

    func getSnapshot(in context: Context, completion: @escaping (AcademicWidgetEntry) -> Void) {
        if context.isPreview {
            completion(AcademicWidgetEntry(date: AcademicWidgetPreview.timetableDate, load: .ready(AcademicWidgetPreview.timetable)))
            return
        }
        completion(AcademicWidgetEntry(date: Date(), load: AcademicWidgetStore.load()))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<AcademicWidgetEntry>) -> Void) {
        if context.isPreview {
            completion(Timeline(
                entries: [AcademicWidgetEntry(date: AcademicWidgetPreview.timetableDate, load: .ready(AcademicWidgetPreview.timetable))],
                policy: .never
            ))
            return
        }
        let load = AcademicWidgetStore.load()
        let now = Date()
        let classes: [AcademicWidgetClass]?
        if case .ready(let display) = load {
            classes = display.classes
        } else {
            classes = nil
        }
        let dates = AcademicWidgetTimeline.dates(now: now, classes: classes)
        let entries = dates.map { AcademicWidgetEntry(date: $0, load: load) }
        let policy: TimelineReloadPolicy
        if classes != nil {
            policy = .after(dates.last ?? now)
        } else {
            policy = .never
        }
        completion(Timeline(entries: entries, policy: policy))
    }
}

struct AcademicTimetableWidgetView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.widgetRenderingMode) private var renderingMode
    @Environment(\.widgetFamily) private var family
    let entry: AcademicWidgetEntry

    private var style: AcademicWidgetStyle {
        AcademicWidgetStyle(colorScheme: colorScheme, renderingMode: renderingMode)
    }

    var body: some View {
        let placeholder = AcademicWidgetPlaceholder.timetable(load: entry.load)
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
        .widgetURL(AcademicWidgetURL.timetable)
        .modifier(AcademicWidgetChrome())
    }

    @ViewBuilder
    private func homeScreenBody(placeholder: String) -> some View {
        Group {
            if placeholder.isEmpty, case .ready(let display) = entry.load, let classes = display.classes {
                if family == .systemLarge || family == .systemExtraLarge {
                    timetableView(display, classes: classes)
                } else {
                    compactView(classes)
                }
            } else {
                placeholderView(placeholder.isEmpty ? "앱을 열어 가져오기" : placeholder)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    // MARK: - Small Focus View & Medium Compact Today View

    private func compactView(_ classes: [AcademicWidgetClass]) -> some View {
        let today = AcademicWidgetLayoutPolicy.todayClasses(classes, at: entry.date)
        let small = family == .systemSmall
        let weekdayIndex = Calendar.current.component(.weekday, from: entry.date) - 1
        let weekdayLabel = ["일요일", "월요일", "화요일", "수요일", "목요일", "금요일", "토요일"][weekdayIndex]
        return Group {
            if small {
                focusSmallView(classes)
            } else {
                HStack(alignment: .top, spacing: 14) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(weekdayLabel)
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(style.brandPrimary)
                        Text("\(Calendar.current.component(.day, from: entry.date))")
                            .font(.system(size: 32, weight: .bold))
                            .monospacedDigit()
                            .foregroundStyle(style.text)
                        Spacer(minLength: 0)
                        if !today.isEmpty {
                            Text("수업 \(today.count)개")
                                .font(.system(size: 10.5, weight: .semibold))
                                .foregroundStyle(style.secondary)
                        }
                    }
                    .frame(width: 52, alignment: .leading)
                    compactRows(today)
                }
            }
        }
    }

    private func focusSmallView(_ classes: [AcademicWidgetClass]) -> some View {
        let focus = AcademicWidgetLayoutPolicy.focusClass(classes, at: entry.date)
        let labelColor: Color = {
            guard let focus, focus.phase == .current else { return style.secondary }
            return style.subjectInk(focus.item.color)
        }()
        return VStack(alignment: .leading, spacing: 0) {
            Text(focus?.label ?? "오늘")
                .font(.system(size: 12, weight: .bold))
                .foregroundStyle(labelColor)
                .lineLimit(1)

            Text(focus?.item.title ?? "오늘 수업이 없어요")
                .font(.system(size: 19, weight: .bold))
                .foregroundStyle(focus == nil ? style.secondary : style.text)
                .lineLimit(3)
                .minimumScaleFactor(0.65)
                .padding(.top, 5)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)

            if let focus {
                Text(focus.detail)
                    .font(.system(size: 12, weight: .medium))
                    .monospacedDigit()
                    .foregroundStyle(style.secondary)
                    .lineLimit(1)

                if let progress = focus.progress {
                    let fill = style.isAccented ? Color.white.opacity(0.25) : AcademicWidgetPalette.fill(focus.item.color, dark: colorScheme == .dark)
                    let accent = style.subjectInk(focus.item.color)
                    GeometryReader { proxy in
                        ZStack(alignment: .leading) {
                            Capsule()
                                .fill(fill)
                            Capsule()
                                .fill(accent)
                                .widgetAccentable()
                                .frame(width: max(proxy.size.width * CGFloat(progress), 5))
                        }
                    }
                    .frame(height: 5)
                    .padding(.top, 10)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private func compactRows(_ today: [AcademicWidgetClass]) -> some View {
        VStack(alignment: .leading, spacing: 5.5) {
            if today.isEmpty {
                Spacer(minLength: 0)
                Text("오늘 수업이 없어요")
                    .font(.system(size: 13))
                    .foregroundStyle(style.secondary)
                Spacer(minLength: 0)
            } else {
                ForEach(Array(today.prefix(3).enumerated()), id: \.offset) { _, item in
                    compactRow(item)
                }
                Spacer(minLength: 0)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private func compactRow(_ item: AcademicWidgetClass) -> some View {
        let minute = Calendar.current.component(.hour, from: entry.date) * 60
            + Calendar.current.component(.minute, from: entry.date)
        let start = AcademicWidgetLayoutPolicy.minutes(item.startTime)
        let end = AcademicWidgetLayoutPolicy.minutes(item.endTime)
        let status = minute < start ? "예정" : (minute < end ? "수업 중" : "종료")
        let ink = style.subjectInk(item.color)
        let room = item.info.split(separator: "/").first.map(String.init)?.trimmingCharacters(in: .whitespaces) ?? ""

        return HStack(spacing: 7) {
            Capsule()
                .fill(ink.opacity(style.isAccented ? 1.0 : 0.65))
                .widgetAccentable()
                .frame(width: 3, height: 20)
            VStack(alignment: .leading, spacing: 1.5) {
                HStack(spacing: 4) {
                    Text(item.title)
                        .font(.system(size: 12.5, weight: .bold))
                        .lineLimit(1)
                    Spacer(minLength: 0)
                    Text(status)
                        .font(.system(size: 10, weight: .semibold))
                        .lineLimit(1)
                }
                HStack(spacing: 4) {
                    Text("\(AcademicWidgetLayoutPolicy.formattedTime(item.startTime))–\(AcademicWidgetLayoutPolicy.formattedTime(item.endTime))")
                        .font(.system(size: 10, weight: .medium))
                        .monospacedDigit()
                        .opacity(0.85)
                    if !room.isEmpty {
                        Text("· \(room)")
                            .font(.system(size: 10))
                            .opacity(0.8)
                            .lineLimit(1)
                    }
                }
            }
        }
        .foregroundStyle(ink)
        .padding(.horizontal, 8)
        .frame(maxWidth: .infinity, minHeight: 36, maxHeight: 36, alignment: .leading)
        .modifier(AcademicWidgetCard(
            fill: AcademicWidgetPalette.fill(item.color, dark: colorScheme == .dark),
            cornerRadius: 10,
            style: .continuous
        ))
    }

    private func placeholderView(_ text: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("시간표")
                .font(.system(size: 17, weight: .bold))
                .foregroundStyle(style.text)
            Spacer()
            Text(text)
                .font(.system(size: 13))
                .foregroundStyle(style.secondary)
            Spacer()
        }
    }

    // MARK: - Large / ExtraLarge Weekly Grid View

    private func timetableView(_ display: AcademicWidgetDisplay, classes: [AcademicWidgetClass]) -> some View {
        let weekdays = AcademicWidgetLayoutPolicy.weekdays(classes)
        let weekends = AcademicWidgetLayoutPolicy.weekends(classes)
        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center) {
                Text("시간표")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(style.text)
                Spacer(minLength: 0)
                if !display.term.isEmpty {
                    Text(AcademicWidgetCopy.term(display.term))
                        .font(.system(size: 10.5, weight: .semibold))
                        .foregroundStyle(style.brandPrimary)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .modifier(AcademicWidgetCard(fill: style.brandTint, cornerRadius: 99))
                }
            }
            if weekdays.isEmpty {
                Spacer()
                Text("평일 수업이 없어요.")
                    .font(.system(size: 13))
                    .foregroundStyle(style.secondary)
                    .frame(maxWidth: .infinity)
                Spacer()
            } else {
                grid(weekdays)
            }
            if !weekends.isEmpty {
                HStack(spacing: 6) {
                    Text("주말")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundStyle(style.secondary)
                    Text(weekends.prefix(3).map(\.title).joined(separator: " · "))
                        .font(.system(size: 10.5, weight: .medium))
                        .foregroundStyle(style.secondary)
                        .lineLimit(1)
                }
                .padding(.top, 2)
            }
        }
    }

    private func grid(_ entries: [AcademicWidgetClass]) -> some View {
        let firstHour = max(0, min(23, (entries.map { AcademicWidgetLayoutPolicy.minutes($0.startTime) / 60 }.min() ?? 9)))
        let lastHour = max(firstHour + 1, min(24, (entries.map { (AcademicWidgetLayoutPolicy.minutes($0.endTime) + 59) / 60 }.max() ?? 17)))
        let labels = ["월", "화", "수", "목", "금"]
        let todayWeekday = (Calendar.current.component(.weekday, from: entry.date) + 5) % 7
        let dark = colorScheme == .dark

        return GeometryReader { proxy in
            let left: CGFloat = 20
            let top: CGFloat = 18
            let cellW = (proxy.size.width - left) / 5
            let minuteH = (proxy.size.height - top) / CGFloat((lastHour - firstHour) * 60)

            ZStack(alignment: .topLeading) {
                // 오늘 요일 컬럼 은은한 배경 하이라이트
                if todayWeekday >= 0 && todayWeekday < 5 && !style.isAccented {
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .fill(style.todayColumnTint)
                        .frame(width: cellW - 2, height: max(0, proxy.size.height - top))
                        .offset(x: left + CGFloat(todayWeekday) * cellW + 1, y: top)
                }

                // 요일 헤더 (중앙 정렬, 오늘 버건디 강조)
                ForEach(Array(labels.enumerated()), id: \.offset) { index, label in
                    let isToday = index == todayWeekday
                    Text(label)
                        .font(.system(size: 11, weight: isToday ? .bold : .semibold))
                        .foregroundStyle(isToday ? style.brandPrimary : style.secondary)
                        .frame(width: cellW, alignment: .center)
                        .offset(x: left + CGFloat(index) * cellW, y: 0)
                }

                // 수평 시간 구분선
                ForEach(firstHour...lastHour, id: \.self) { hour in
                    let y = top + CGFloat((hour - firstHour) * 60) * minuteH
                    Rectangle()
                        .fill(style.divider)
                        .frame(width: proxy.size.width - left, height: 0.5)
                        .offset(x: left, y: y)
                    if y < proxy.size.height - 10 {
                        Text("\(hour)")
                            .font(.system(size: 9, weight: .medium))
                            .monospacedDigit()
                            .foregroundStyle(style.secondary)
                            .frame(width: left - 4, alignment: .trailing)
                            .offset(x: 0, y: y - 4)
                    }
                }

                // 수업 블록
                ForEach(Array(entries.enumerated()), id: \.offset) { _, item in
                    let x = left + CGFloat(item.day) * cellW + 1.5
                    let y = top + CGFloat(AcademicWidgetLayoutPolicy.minutes(item.startTime) - firstHour * 60) * minuteH + 1
                    let end = top + CGFloat(AcademicWidgetLayoutPolicy.minutes(item.endTime) - firstHour * 60) * minuteH - 1
                    let height = max(end - y, 14)
                    let ink = style.subjectInk(item.color)
                    let room = item.info.split(separator: "/").first.map(String.init)?.trimmingCharacters(in: .whitespaces) ?? ""

                    HStack(alignment: .top, spacing: 3.5) {
                        Capsule()
                            .fill(ink.opacity(style.isAccented ? 1.0 : 0.55))
                            .widgetAccentable()
                            .frame(width: 2.2)
                            .padding(.vertical, 2)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(item.title)
                                .font(.system(size: 9.8, weight: .bold))
                                .lineLimit(height >= 32 ? 2 : 1)
                            if height >= 28 && !room.isEmpty {
                                Text(room)
                                    .font(.system(size: 8.5, weight: .medium))
                                    .opacity(0.8)
                                    .lineLimit(1)
                            }
                        }
                        Spacer(minLength: 0)
                    }
                    .foregroundStyle(ink)
                    .padding(.horizontal, 3.5)
                    .padding(.vertical, 3)
                    .frame(width: cellW - 3, height: height, alignment: .topLeading)
                    .modifier(AcademicWidgetCard(
                        fill: AcademicWidgetPalette.fill(item.color, dark: dark),
                        cornerRadius: 6
                    ))
                    .offset(x: x, y: y)
                }
            }
        }
    }

    // MARK: - Lock Screen Accessories (iOS 16+)

    private func lockInlineView(placeholder: String) -> some View {
        let label: String = {
            guard placeholder.isEmpty, case .ready(let display) = entry.load, let classes = display.classes else {
                return "시간표 확인"
            }
            let today = AcademicWidgetLayoutPolicy.todayClasses(classes, at: entry.date)
            guard let first = today.first else { return "오늘 수업 없음" }
            let minute = Calendar.current.component(.hour, from: entry.date) * 60 + Calendar.current.component(.minute, from: entry.date)
            let start = AcademicWidgetLayoutPolicy.minutes(first.startTime)
            let end = AcademicWidgetLayoutPolicy.minutes(first.endTime)
            if minute >= start && minute < end {
                return "수업 중 · \(first.title)"
            } else if minute < start {
                return "\(AcademicWidgetLayoutPolicy.formattedTime(first.startTime)) \(first.title)"
            } else {
                return "오늘 수업 종료"
            }
        }()
        return Label(label, systemImage: "clock")
    }

    private func lockRectangularView(placeholder: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            if placeholder.isEmpty, case .ready(let display) = entry.load, let classes = display.classes {
                let today = AcademicWidgetLayoutPolicy.todayClasses(classes, at: entry.date)
                if let first = today.first {
                    let minute = Calendar.current.component(.hour, from: entry.date) * 60 + Calendar.current.component(.minute, from: entry.date)
                    let start = AcademicWidgetLayoutPolicy.minutes(first.startTime)
                    let end = AcademicWidgetLayoutPolicy.minutes(first.endTime)
                    let status = minute < start ? "다음 수업" : (minute < end ? "수업 중" : "수업 종료")
                    let room = first.info.split(separator: "/").first.map(String.init)?.trimmingCharacters(in: .whitespaces) ?? ""
                    HStack(spacing: 4) {
                        Text(status)
                            .font(.system(size: 10.5, weight: .bold))
                        Spacer(minLength: 0)
                        if today.count > 1 {
                            Text("외 \(today.count - 1)")
                                .font(.system(size: 10))
                        }
                    }
                    .foregroundStyle(.secondary)
                    Text(first.title)
                        .font(.system(size: 13.5, weight: .bold))
                        .lineLimit(1)
                    Text("\(AcademicWidgetLayoutPolicy.formattedTime(first.startTime))–\(AcademicWidgetLayoutPolicy.formattedTime(first.endTime))\(room.isEmpty ? "" : " · \(room)")")
                        .font(.system(size: 11))
                        .monospacedDigit()
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                } else {
                    Text("오늘 시간표")
                        .font(.system(size: 10.5, weight: .bold))
                        .foregroundStyle(.secondary)
                    Text("오늘 예정된 수업이 없어요")
                        .font(.system(size: 12, weight: .semibold))
                }
            } else {
                Text("시간표")
                    .font(.system(size: 10.5, weight: .bold))
                    .foregroundStyle(.secondary)
                Text(placeholder.isEmpty ? "앱을 열어 확인" : placeholder)
                    .font(.system(size: 11))
                    .lineLimit(2)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }

    private func lockCircularView(placeholder: String) -> some View {
        ZStack {
            AccessoryWidgetBackground()
            if placeholder.isEmpty, case .ready(let display) = entry.load, let classes = display.classes {
                let today = AcademicWidgetLayoutPolicy.todayClasses(classes, at: entry.date)
                if let first = today.first {
                    let minute = Calendar.current.component(.hour, from: entry.date) * 60 + Calendar.current.component(.minute, from: entry.date)
                    let start = AcademicWidgetLayoutPolicy.minutes(first.startTime)
                    let end = AcademicWidgetLayoutPolicy.minutes(first.endTime)
                    VStack(spacing: 1) {
                        Text(minute >= start && minute < end ? "수업 중" : "다음")
                            .font(.system(size: 9, weight: .semibold))
                            .foregroundStyle(.secondary)
                        Text(AcademicWidgetLayoutPolicy.formattedTime(minute >= start && minute < end ? first.endTime : first.startTime))
                            .font(.system(size: 13, weight: .bold))
                            .monospacedDigit()
                        Text(first.title)
                            .font(.system(size: 8.5, weight: .medium))
                            .lineLimit(1)
                            .padding(.horizontal, 4)
                    }
                } else {
                    VStack(spacing: 2) {
                        Image(systemName: "checkmark")
                            .font(.system(size: 14, weight: .bold))
                        Text("휴강")
                            .font(.system(size: 9.5, weight: .semibold))
                    }
                }
            } else {
                Image(systemName: "clock")
                    .font(.system(size: 20, weight: .semibold))
            }
        }
    }
}

struct AcademicTimetableWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: AcademicWidgetKindID.timetable, provider: AcademicTimetableProvider()) { entry in
            AcademicTimetableWidgetView(entry: entry)
        }
        .configurationDisplayName("시간표")
        .description("크기에 따라 오늘 수업 목록이나 주간 시간표를 확인해보세요.")
        .supportedFamilies([
            .systemSmall, .systemMedium, .systemLarge, .systemExtraLarge,
            .accessoryCircular, .accessoryRectangular, .accessoryInline,
        ])
        .contentMarginsDisabled()
    }
}
