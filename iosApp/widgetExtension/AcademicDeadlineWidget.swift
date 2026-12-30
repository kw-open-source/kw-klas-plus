import SwiftUI
import WidgetKit

struct AcademicDeadlineEntry: TimelineEntry {
    let date: Date
    let load: AcademicWidgetStore.LoadResult
    let isPreview: Bool

    init(date: Date, load: AcademicWidgetStore.LoadResult, isPreview: Bool = false) {
        self.date = date
        self.load = load
        self.isPreview = isPreview
    }
}

struct DeadlineWidgetPresentationSwift: Identifiable {
    let item: AcademicWidgetDeadline
    let kindLabel: String
    let shortKindLabel: String
    let urgency: WidgetDeadlineUrgency
    let isUnder24Hours: Bool
    let daysRemaining: Int
    let dueDate: Date
    let countdownText: String
    let dueShortText: String

    var id: String { item.id }
}

enum DeadlineWidgetPolicySwift {
    private static let seoulTimeZone = TimeZone(secondsFromGMT: 9 * 3600) ?? .current

    static func upcoming(_ items: [AcademicWidgetDeadline], at now: Date) -> [AcademicWidgetDeadline] {
        let nowMs = Int64(now.timeIntervalSince1970 * 1000)
        return items
            .filter { $0.dueEpochMillis > nowMs }
            .sorted {
                if $0.dueEpochMillis != $1.dueEpochMillis { return $0.dueEpochMillis < $1.dueEpochMillis }
                if $0.subjectName != $1.subjectName { return $0.subjectName < $1.subjectName }
                return $0.title < $1.title
            }
    }

    static func present(_ item: AcademicWidgetDeadline, at now: Date) -> DeadlineWidgetPresentationSwift {
        let dueDate = Date(timeIntervalSince1970: TimeInterval(item.dueEpochMillis) / 1000.0)
        let remainingSec = max(0, dueDate.timeIntervalSince(now))
        let under24h = remainingSec < 86_400

        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = seoulTimeZone
        let startToday = cal.startOfDay(for: now)
        let startDue = cal.startOfDay(for: dueDate)
        let daysRemaining = max(0, cal.dateComponents([.day], from: startToday, to: startDue).day ?? 0)

        let urgency: WidgetDeadlineUrgency = {
            if under24h { return .critical }
            if daysRemaining <= 1 { return .urgent }
            if daysRemaining <= 3 { return .soon }
            return .relaxed
        }()

        let kindLabel: String
        let shortKindLabel: String
        switch item.kind {
        case "onlineLecture":
            kindLabel = "온라인 강의"
            shortKindLabel = "강의"
        case "task":
            kindLabel = "과제"
            shortKindLabel = "과제"
        case "teamTask":
            kindLabel = "팀플"
            shortKindLabel = "팀플"
        default:
            kindLabel = "할 일"
            shortKindLabel = "할 일"
        }

        let countdownText: String
        if under24h {
            let total = Int(remainingSec)
            countdownText = String(format: "%02d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
        } else {
            countdownText = "D-\(daysRemaining)"
        }

        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = seoulTimeZone
        formatter.dateFormat = "M/d HH:mm"

        return DeadlineWidgetPresentationSwift(
            item: item,
            kindLabel: kindLabel,
            shortKindLabel: shortKindLabel,
            urgency: urgency,
            isUnder24Hours: under24h,
            daysRemaining: daysRemaining,
            dueDate: dueDate,
            countdownText: countdownText,
            dueShortText: formatter.string(from: dueDate)
        )
    }

    static func timelineDates(now: Date, deadlines: [AcademicWidgetDeadline]?) -> [Date] {
        var dates = [now]
        let calendar = Calendar.current
        if let midnight = calendar.nextDate(
            after: now,
            matching: DateComponents(hour: 0, minute: 0, second: 0),
            matchingPolicy: .nextTime
        ) {
            dates.append(midnight)
        }
        if let deadlines {
            let horizon = now.addingTimeInterval(48 * 3600)
            let upcomingItems = upcoming(deadlines, at: now)
            for item in upcomingItems.prefix(6) {
                let due = Date(timeIntervalSince1970: TimeInterval(item.dueEpochMillis) / 1000.0)
                let under24hPoint = due.addingTimeInterval(-86_400)
                if under24hPoint > now && under24hPoint <= horizon {
                    dates.append(under24hPoint)
                }
                if due > now && due <= horizon {
                    dates.append(due.addingTimeInterval(1))
                }
            }
            // 잠금화면 원형 위젯의 24시간 미만 시간·분 카운트다운이 정체되지 않도록 시간 경계 엔트리를 추가한다.
            if let mostUrgent = upcomingItems.first {
                let due = Date(timeIntervalSince1970: TimeInterval(mostUrgent.dueEpochMillis) / 1000.0)
                if due > now && due <= horizon {
                    for hourOffset in 1...23 {
                        let boundary = due.addingTimeInterval(-TimeInterval(hourOffset * 3600))
                        if boundary > now && boundary <= horizon {
                            dates.append(boundary)
                        }
                    }
                    for minuteOffset in [45, 30, 15, 5] {
                        let boundary = due.addingTimeInterval(-TimeInterval(minuteOffset * 60))
                        if boundary > now && boundary <= horizon {
                            dates.append(boundary)
                        }
                    }
                }
            }
        }
        return Array(Set(dates)).sorted()
    }
}

struct AcademicDeadlineProvider: TimelineProvider {
    func placeholder(in context: Context) -> AcademicDeadlineEntry {
        let date = AcademicWidgetPreview.calendarDate
        return AcademicDeadlineEntry(
            date: date,
            load: .ready(AcademicWidgetPreview.deadlines(at: date)),
            isPreview: true
        )
    }

    func getSnapshot(in context: Context, completion: @escaping (AcademicDeadlineEntry) -> Void) {
        if context.isPreview {
            let date = AcademicWidgetPreview.calendarDate
            completion(AcademicDeadlineEntry(
                date: date,
                load: .ready(AcademicWidgetPreview.deadlines(at: date)),
                isPreview: true
            ))
            return
        }
        completion(AcademicDeadlineEntry(date: Date(), load: AcademicWidgetStore.load(), isPreview: false))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<AcademicDeadlineEntry>) -> Void) {
        if context.isPreview {
            let date = AcademicWidgetPreview.calendarDate
            completion(Timeline(
                entries: [AcademicDeadlineEntry(
                    date: date,
                    load: .ready(AcademicWidgetPreview.deadlines(at: date)),
                    isPreview: true
                )],
                policy: .never
            ))
            return
        }
        let load = AcademicWidgetStore.load()
        let now = Date()
        let deadlines: [AcademicWidgetDeadline]?
        if case .ready(let display) = load {
            deadlines = display.deadlines
        } else {
            deadlines = nil
        }
        let dates = DeadlineWidgetPolicySwift.timelineDates(now: now, deadlines: deadlines)
        let entries = dates.map { AcademicDeadlineEntry(date: $0, load: load, isPreview: false) }
        let policy: TimelineReloadPolicy = deadlines != nil ? .after(dates.last ?? now.addingTimeInterval(3600)) : .never
        completion(Timeline(entries: entries, policy: policy))
    }
}

struct AcademicDeadlineWidgetView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.widgetRenderingMode) private var renderingMode
    @Environment(\.widgetFamily) private var family
    let entry: AcademicDeadlineEntry

    private var style: AcademicWidgetStyle {
        AcademicWidgetStyle(colorScheme: colorScheme, renderingMode: renderingMode)
    }

    private var loadedItems: [DeadlineWidgetPresentationSwift] {
        guard case .ready(let display) = entry.load, let raw = display.deadlines else { return [] }
        return DeadlineWidgetPolicySwift.upcoming(raw, at: entry.date)
            .map { DeadlineWidgetPolicySwift.present($0, at: entry.date) }
    }

    private var placeholderText: String {
        AcademicWidgetPlaceholder.deadlines(load: entry.load)
    }

    private var updatedLabel: String {
        guard case .ready(let display) = entry.load, display.deadlinesFetchedAt > 0 else { return "" }
        return AcademicWidgetCopy.updatedTimeKorean(display.deadlinesFetchedAt)
    }

    var body: some View {
        Group {
            switch family {
            case .accessoryInline:
                lockInlineView
            case .accessoryRectangular:
                lockRectangularView
            case .accessoryCircular:
                lockCircularView
            case .systemSmall:
                compactHeroView
            default:
                expandedListView
            }
        }
        .widgetURL(AcademicWidgetURL.deadlines)
        .modifier(DeadlineWidgetChrome(family: family, firstUrgency: loadedItems.first?.urgency, hasData: placeholderText.isEmpty))
    }

    // MARK: - Small Compact Hero View (이미지 2 레퍼런스, 배경 일러스트 제외)

    private var compactHeroView: some View {
        let first = loadedItems.first
        return VStack(alignment: .leading, spacing: 3) {
            if !placeholderText.isEmpty {
                Text("남은 할 일")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(Color.white.opacity(0.9))
                Spacer(minLength: 0)
                Text(placeholderText)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
            } else if let first {
                HStack(alignment: .center, spacing: 4) {
                    Text(first.item.subjectName)
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(Color.white.opacity(0.88))
                        .lineLimit(1)
                    Spacer(minLength: 0)
                    if loadedItems.count > 1 {
                        Text("+\(loadedItems.count - 1)")
                            .font(.system(size: 10, weight: .bold))
                            .monospacedDigit()
                            .foregroundStyle(.white)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 1.5)
                            .background(style.isAccented ? Color.clear : Color.white.opacity(0.22), in: Capsule())
                            .overlay {
                                if style.isAccented {
                                    Capsule().strokeBorder(.white, lineWidth: 1).widgetAccentable()
                                }
                            }
                    }
                }

                Text(compactTaskTitle(first))
                    .font(.system(size: 15, weight: .heavy))
                    .foregroundStyle(.white)
                    .lineLimit(2)

                Spacer(minLength: 4)

                Text("마감까지")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(Color.white.opacity(0.82))

                if first.isUnder24Hours && !entry.isPreview {
                    Text(first.dueDate, style: .timer)
                        .font(.system(size: 27, weight: .heavy))
                        .monospacedDigit()
                        .foregroundStyle(.white)
                        .minimumScaleFactor(0.65)
                        .lineLimit(1)
                        .widgetAccentable()
                } else {
                    Text(first.countdownText)
                        .font(.system(size: first.isUnder24Hours ? 27 : 30, weight: .heavy))
                        .monospacedDigit()
                        .foregroundStyle(.white)
                        .minimumScaleFactor(0.7)
                        .lineLimit(1)
                        .widgetAccentable()
                }

                if !updatedLabel.isEmpty {
                    Text(updatedLabel)
                        .font(.system(size: 9.5, weight: .medium))
                        .foregroundStyle(Color.white.opacity(0.72))
                        .lineLimit(1)
                        .padding(.top, 1)
                }
            } else {
                HStack {
                    Text("남은 할 일")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(Color.white.opacity(0.88))
                    Spacer(minLength: 0)
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 15))
                        .foregroundStyle(.white)
                        .widgetAccentable()
                }
                Spacer(minLength: 0)
                Text("완료")
                    .font(.system(size: 28, weight: .heavy))
                    .foregroundStyle(.white)
                Text("남은 과제와 강의가 없어요")
                    .font(.system(size: 11.5, weight: .medium))
                    .foregroundStyle(Color.white.opacity(0.85))
                    .lineLimit(2)
                if !updatedLabel.isEmpty {
                    Text(updatedLabel)
                        .font(.system(size: 9.5))
                        .foregroundStyle(Color.white.opacity(0.68))
                        .padding(.top, 2)
                }
            }
        }
        .padding(15)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    // MARK: - Medium / Large / ExtraLarge List View

    private var expandedListView: some View {
        let isMedium = family == .systemMedium
        let maxRows = isMedium ? 3 : 6
        return VStack(alignment: .leading, spacing: isMedium ? 6 : 8) {
            HStack(alignment: .center, spacing: 6) {
                Text("남은 할 일")
                    .font(.system(size: isMedium ? 15 : 16, weight: .bold))
                    .foregroundStyle(style.text)
                if placeholderText.isEmpty && !loadedItems.isEmpty {
                    Text("\(loadedItems.count)")
                        .font(.system(size: 11, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(style.brandPrimary)
                        .padding(.horizontal, 6.5)
                        .padding(.vertical, 1.5)
                        .modifier(AcademicWidgetCard(fill: style.brandTint, cornerRadius: 99))
                }
                Spacer(minLength: 0)
                if !updatedLabel.isEmpty {
                    Text(updatedLabel)
                        .font(.system(size: 9.5))
                        .foregroundStyle(style.secondary)
                        .lineLimit(1)
                }
            }

            if !placeholderText.isEmpty {
                Spacer(minLength: 0)
                Text(placeholderText)
                    .font(.system(size: 13))
                    .foregroundStyle(style.secondary)
                Spacer(minLength: 0)
            } else if loadedItems.isEmpty {
                Spacer(minLength: 0)
                HStack(spacing: 8) {
                    Image(systemName: "checkmark.seal.fill")
                        .font(.system(size: 20))
                        .foregroundStyle(style.isAccented ? .white : Color(hex: "#177557"))
                        .widgetAccentable()
                    VStack(alignment: .leading, spacing: 2) {
                        Text("남은 할 일이 없어요")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundStyle(style.text)
                        Text("예정된 과제와 온라인 강의를 모두 마쳤어요")
                            .font(.system(size: 11.5))
                            .foregroundStyle(style.secondary)
                    }
                }
                Spacer(minLength: 0)
            } else {
                VStack(alignment: .leading, spacing: isMedium ? 5 : 7) {
                    ForEach(Array(loadedItems.prefix(maxRows))) { item in
                        deadlineRow(item, compact: isMedium)
                    }
                }
                Spacer(minLength: 0)
                if !isMedium && loadedItems.count > maxRows {
                    Text("외 \(loadedItems.count - maxRows)개 더 보기")
                        .font(.system(size: 10.5, weight: .semibold))
                        .foregroundStyle(style.secondary)
                }
            }
        }
        .padding(isMedium ? 13 : 15)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private func deadlineRow(_ item: DeadlineWidgetPresentationSwift, compact: Bool = false) -> some View {
        let badge = WidgetDesignTokens.urgencyBadge(item.urgency, scheme: colorScheme)
        let accentColor = style.isAccented ? Color.white : badge.text
        let pillFill = style.isAccented ? Color.clear : badge.fill

        return HStack(alignment: .center, spacing: 9) {
            Capsule()
                .fill(accentColor)
                .widgetAccentable()
                .frame(width: 3, height: compact ? 23 : 28)

            VStack(alignment: .leading, spacing: compact ? 1 : 1.5) {
                Text(item.item.subjectName)
                    .font(.system(size: compact ? 12 : 12.5, weight: .bold))
                    .foregroundStyle(style.text)
                    .lineLimit(1)
                Text("\(compactTaskTitle(item)) · \(item.dueShortText)")
                    .font(.system(size: compact ? 10 : 10.5, weight: .medium))
                    .monospacedDigit()
                    .foregroundStyle(style.secondary)
                    .lineLimit(1)
            }
            .layoutPriority(1)

            Spacer(minLength: 4)

            if item.isUnder24Hours && !entry.isPreview {
                Text(item.dueDate, style: .timer)
                    .font(.system(size: compact ? 10.5 : 11, weight: .bold))
                    .monospacedDigit()
                    .foregroundStyle(accentColor)
                    .multilineTextAlignment(.center)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                    .frame(width: 56, alignment: .center)
                    .padding(.horizontal, 6)
                    .padding(.vertical, compact ? 3 : 4)
                    .modifier(AcademicWidgetCard(fill: pillFill, cornerRadius: 99))
            } else {
                Text(item.countdownText)
                    .font(.system(size: compact ? 10.5 : 11, weight: .bold))
                    .monospacedDigit()
                    .foregroundStyle(accentColor)
                    .lineLimit(1)
                    .padding(.horizontal, 8)
                    .padding(.vertical, compact ? 3 : 4)
                    .modifier(AcademicWidgetCard(fill: pillFill, cornerRadius: 99))
            }
        }
        .padding(.horizontal, 9)
        .padding(.vertical, compact ? 4.5 : 6)
        .modifier(AcademicWidgetCard(fill: style.subtleContainer, cornerRadius: 11))
    }

    private func compactTaskTitle(_ item: DeadlineWidgetPresentationSwift) -> String {
        let cleanTitle = item.item.title.trimmingCharacters(in: .whitespacesAndNewlines)
        if cleanTitle.isEmpty || cleanTitle == item.kindLabel {
            return item.kindLabel
        }
        if cleanTitle.contains(item.kindLabel) {
            return cleanTitle
        }
        return "\(item.kindLabel) · \(cleanTitle)"
    }

    // MARK: - Lock Screen Accessories (iOS 16+)

    @ViewBuilder
    private var lockInlineView: some View {
        if !placeholderText.isEmpty {
            Label("남은 할 일 확인", systemImage: "checklist")
        } else if let first = loadedItems.first {
            if first.isUnder24Hours && !entry.isPreview {
                Label {
                    Text("\(first.shortKindLabel) \(first.dueDate, style: .timer) · \(first.item.subjectName)")
                } icon: {
                    Image(systemName: "checklist")
                }
            } else {
                Label("\(first.shortKindLabel) \(first.countdownText) · \(first.item.subjectName)", systemImage: "checklist")
            }
        } else {
            Label("남은 할 일 없음", systemImage: "checklist")
        }
    }

    private var lockRectangularView: some View {
        VStack(alignment: .leading, spacing: 2) {
            if !placeholderText.isEmpty {
                Text("남은 할 일")
                    .font(.system(size: 10.5, weight: .bold))
                    .foregroundStyle(.secondary)
                Text(placeholderText)
                    .font(.system(size: 11))
                    .lineLimit(2)
            } else if let first = loadedItems.first {
                HStack(spacing: 4) {
                    Text(first.item.subjectName)
                        .font(.system(size: 11, weight: .bold))
                        .lineLimit(1)
                    Spacer(minLength: 0)
                    if loadedItems.count > 1 {
                        Text("+\(loadedItems.count - 1)")
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(.secondary)
                    }
                }
                Text(compactTaskTitle(first))
                    .font(.system(size: 11))
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                HStack(spacing: 4) {
                    Text("마감")
                        .font(.system(size: 10.5, weight: .medium))
                        .foregroundStyle(.secondary)
                    if first.isUnder24Hours && !entry.isPreview {
                        Text(first.dueDate, style: .timer)
                            .font(.system(size: 13, weight: .heavy))
                            .monospacedDigit()
                            .lineLimit(1)
                    } else {
                        Text(first.countdownText)
                            .font(.system(size: 13, weight: .heavy))
                            .monospacedDigit()
                            .lineLimit(1)
                    }
                }
            } else {
                Text("남은 할 일")
                    .font(.system(size: 10.5, weight: .bold))
                    .foregroundStyle(.secondary)
                Text("모든 할 일을 완료했어요")
                    .font(.system(size: 12, weight: .semibold))
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }

    private var lockCircularView: some View {
        ZStack {
            AccessoryWidgetBackground()
            if !placeholderText.isEmpty {
                Image(systemName: "checklist")
                    .font(.system(size: 18, weight: .semibold))
            } else if let first = loadedItems.first {
                VStack(spacing: 1) {
                    Text(first.shortKindLabel)
                        .font(.system(size: 9, weight: .semibold))
                        .foregroundStyle(.secondary)
                    if first.isUnder24Hours {
                        let remainingSeconds = max(0, first.dueDate.timeIntervalSince(entry.date))
                        if remainingSeconds >= 3600 {
                            let hours = Int(remainingSeconds / 3600)
                            Text("\(hours)h")
                                .font(.system(size: 16, weight: .heavy))
                                .monospacedDigit()
                        } else {
                            let minutes = max(1, Int(ceil(remainingSeconds / 60)))
                            Text("\(minutes)m")
                                .font(.system(size: 15, weight: .heavy))
                                .monospacedDigit()
                        }
                    } else {
                        Text(first.countdownText)
                            .font(.system(size: 14, weight: .heavy))
                            .monospacedDigit()
                            .minimumScaleFactor(0.7)
                            .lineLimit(1)
                    }
                }
            } else {
                VStack(spacing: 2) {
                    Image(systemName: "checkmark")
                        .font(.system(size: 15, weight: .bold))
                    Text("완료")
                        .font(.system(size: 9, weight: .semibold))
                }
            }
        }
    }
}

private struct DeadlineWidgetChrome: ViewModifier {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.widgetRenderingMode) private var renderingMode
    let family: WidgetFamily
    let firstUrgency: WidgetDeadlineUrgency?
    let hasData: Bool

    func body(content: Content) -> some View {
        let isAccessory = family == .accessoryCircular || family == .accessoryRectangular || family == .accessoryInline
        if #available(iOS 17.0, *) {
            content.containerBackground(for: .widget) {
                if isAccessory {
                    Color.clear
                } else if family == .systemSmall {
                    if renderingMode == .accented {
                        Color.clear
                    } else {
                        WidgetDesignTokens.urgencyHeroGradient(hasData ? (firstUrgency ?? .relaxed) : .relaxed)
                    }
                } else {
                    AcademicWidgetPalette.background(colorScheme)
                }
            }
        } else if isAccessory {
            content
        } else if family == .systemSmall {
            content.background(WidgetDesignTokens.urgencyHeroGradient(hasData ? (firstUrgency ?? .relaxed) : .relaxed))
        } else {
            content.background(AcademicWidgetPalette.background(colorScheme))
        }
    }
}

struct AcademicDeadlineWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: AcademicWidgetKindID.deadlines, provider: AcademicDeadlineProvider()) { entry in
            AcademicDeadlineWidgetView(entry: entry)
        }
        .configurationDisplayName("남은 할 일")
        .description("축소형에서는 가장 마감이 임박한 1개를, 확장형에서는 남은 할 일 목록을 보여드려요.")
        .supportedFamilies([
            .systemSmall, .systemMedium, .systemLarge, .systemExtraLarge,
            .accessoryCircular, .accessoryRectangular, .accessoryInline,
        ])
        .contentMarginsDisabled()
    }
}
