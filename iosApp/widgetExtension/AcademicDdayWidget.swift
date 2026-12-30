import AppIntents
import Foundation
import SwiftUI
import WidgetKit

// MARK: - Shared D-Day Models (matching shared/commonMain DdayWidgetModels.kt)

enum WidgetDdaySourceKind: String, Codable {
    case CALENDAR_EVENT
    case CUSTOM
}

struct WidgetDdayItem: Codable, Equatable, Identifiable {
    var id: String
    var title: String
    var targetDate: String
    var source: WidgetDdaySourceKind
    var calendarEventId: String?
    var colorPreset: WidgetDdayColorPreset
    var customColorHex: String?

    init(
        id: String,
        title: String,
        targetDate: String,
        source: WidgetDdaySourceKind,
        calendarEventId: String? = nil,
        colorPreset: WidgetDdayColorPreset = .BURGUNDY,
        customColorHex: String? = nil
    ) {
        self.id = id
        self.title = title
        self.targetDate = targetDate
        self.source = source
        self.calendarEventId = calendarEventId
        self.colorPreset = colorPreset
        self.customColorHex = customColorHex
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        title = try c.decode(String.self, forKey: .title)
        targetDate = try c.decode(String.self, forKey: .targetDate)
        source = try c.decodeIfPresent(WidgetDdaySourceKind.self, forKey: .source) ?? .CUSTOM
        calendarEventId = try c.decodeIfPresent(String.self, forKey: .calendarEventId)
        colorPreset = try c.decodeIfPresent(WidgetDdayColorPreset.self, forKey: .colorPreset) ?? .BURGUNDY
        customColorHex = try c.decodeIfPresent(String.self, forKey: .customColorHex)
    }
}

struct WidgetDdayStoreState: Codable, Equatable {
    var schemaVersion: Int
    var owner: String
    var customItems: [WidgetDdayItem]
    var primarySelection: WidgetDdayItem?

    init(
        schemaVersion: Int = 1,
        owner: String = "",
        customItems: [WidgetDdayItem] = [],
        primarySelection: WidgetDdayItem? = nil
    ) {
        self.schemaVersion = schemaVersion
        self.owner = owner
        self.customItems = customItems
        self.primarySelection = primarySelection
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        schemaVersion = try c.decodeIfPresent(Int.self, forKey: .schemaVersion) ?? 1
        owner = try c.decodeIfPresent(String.self, forKey: .owner) ?? ""
        customItems = try c.decodeIfPresent([WidgetDdayItem].self, forKey: .customItems) ?? []
        primarySelection = try c.decodeIfPresent(WidgetDdayItem.self, forKey: .primarySelection)
    }
}

enum WidgetDdayPolicySwift {
    static func daysRemaining(from today: Date, targetYyyyMmDd: String) -> Int? {
        guard let targetDate = AcademicWidgetCopy.date(from: targetYyyyMmDd) else { return nil }
        let cal = Calendar.current
        let startToday = cal.startOfDay(for: today)
        let startTarget = cal.startOfDay(for: targetDate)
        return cal.dateComponents([.day], from: startToday, to: startTarget).day
    }

    static func badge(days: Int) -> String {
        if days > 0 { return "D-\(days)" }
        if days == 0 { return "D-Day" }
        return "D+\(-days)"
    }

    static func formattedDate(_ yyyyMmDd: String) -> String {
        let parts = yyyyMmDd.prefix(10).split(separator: "-")
        guard parts.count == 3 else { return yyyyMmDd }
        return "\(parts[0]).\(parts[1]).\(parts[2])"
    }

    static func partitionedSelectableItems(today: Date = Date()) -> (upcoming: [WidgetDdayItem], past: [WidgetDdayItem]) {
        let todayStr = AcademicWidgetCopy.todayString(from: today)
        let state = AcademicWidgetStore.loadDdayState()
        var results = state.customItems
        if case .ready(let display) = AcademicWidgetStore.load(), let events = display.events {
            let calendarItems: [WidgetDdayItem] = events.compactMap { event in
                let start = String(event.start.prefix(10))
                guard !event.title.isEmpty, AcademicWidgetCopy.date(from: start) != nil else { return nil }
                return WidgetDdayItem(
                    id: "calendar:\(event.id)",
                    title: event.title,
                    targetDate: start,
                    source: .CALENDAR_EVENT,
                    calendarEventId: event.id,
                    colorPreset: preset(for: event)
                )
            }
            results.append(contentsOf: calendarItems)
        }
        var seen = Set<String>()
        let unique = results.filter { seen.insert($0.id).inserted }
        let upcoming = unique.filter { $0.targetDate >= todayStr }
            .sorted { $0.targetDate == $1.targetDate ? $0.title < $1.title : $0.targetDate < $1.targetDate }
        let past = unique.filter { $0.targetDate < todayStr }
            .sorted { $0.targetDate == $1.targetDate ? $0.title < $1.title : $0.targetDate > $1.targetDate }
        return (upcoming, past)
    }

    static func allSelectableItems(today: Date = Date()) -> [WidgetDdayItem] {
        let parts = partitionedSelectableItems(today: today)
        return parts.upcoming + parts.past
    }

    static func resolve(_ item: WidgetDdayItem, expectedOwner: String? = nil) -> WidgetDdayItem? {
        guard item.source == .CALENDAR_EVENT else { return item }
        guard case .ready(let display) = AcademicWidgetStore.load() else { return nil }
        if let expectedOwner, !expectedOwner.isEmpty, display.owner != expectedOwner {
            return nil
        }
        guard let events = display.events,
              let match = events.first(where: { $0.id == item.calendarEventId })
        else { return item }
        let start = String(match.start.prefix(10))
        guard AcademicWidgetCopy.date(from: start) != nil else { return item }
        return WidgetDdayItem(
            id: item.id,
            title: match.title,
            targetDate: start,
            source: .CALENDAR_EVENT,
            calendarEventId: match.id,
            colorPreset: item.colorPreset
        )
    }

    private static func preset(for event: AcademicWidgetEvent) -> WidgetDdayColorPreset {
        switch event.kind {
        case "학사일정": return .BURGUNDY
        case "과제": return .COBALT
        default: return .AMBER
        }
    }
}

// MARK: - iOS 17+ AppIntentConfiguration (캘린더 선택 + 위젯 편집에서 직접 추가 지원)

@available(iOS 17.0, *)
enum DdayInputMode: String, AppEnum {
    case calendarEvent
    case directInput

    static var typeDisplayRepresentation: TypeDisplayRepresentation = "설정 방식"
    static var caseDisplayRepresentations: [DdayInputMode: DisplayRepresentation] = [
        .calendarEvent: "캘린더 일정에서 선택",
        .directInput: "직접 추가",
    ]
}

@available(iOS 17.0, *)
enum DdayColorOption: String, AppEnum {
    case auto
    case burgundy
    case cobalt
    case emerald
    case amber
    case indigo
    case charcoal

    static var typeDisplayRepresentation: TypeDisplayRepresentation = "강조 색상"
    static var caseDisplayRepresentations: [DdayColorOption: DisplayRepresentation] = [
        .auto: "자동",
        .burgundy: "광운 버건디",
        .cobalt: "코발트 블루",
        .emerald: "포레스트 그린",
        .amber: "웜 앰버",
        .indigo: "인디고",
        .charcoal: "미니멀 슬레이트",
    ]

    var preset: WidgetDdayColorPreset? {
        switch self {
        case .auto: return nil
        case .burgundy: return .BURGUNDY
        case .cobalt: return .COBALT
        case .emerald: return .EMERALD
        case .amber: return .AMBER
        case .indigo: return .INDIGO
        case .charcoal: return .CHARCOAL
        }
    }
}

@available(iOS 17.0, *)
struct DdayTargetEntity: AppEntity {
    let id: String
    let title: String
    let targetDate: String
    let source: WidgetDdaySourceKind
    let calendarEventId: String?
    let colorPreset: WidgetDdayColorPreset
    let ownerHash: String?

    static var typeDisplayRepresentation: TypeDisplayRepresentation = "디데이 항목"
    static var defaultQuery = DdayTargetQuery()

    var displayRepresentation: DisplayRepresentation {
        let formatted = WidgetDdayPolicySwift.formattedDate(targetDate)
        let badge = WidgetDdayPolicySwift.daysRemaining(from: Date(), targetYyyyMmDd: targetDate)
            .map { $0 == 0 ? "오늘 (D-Day)" : WidgetDdayPolicySwift.badge(days: $0) }
        let subtitle = badge.map { "\($0) · \(formatted)" } ?? formatted
        return DisplayRepresentation(title: "\(title)", subtitle: "\(subtitle)")
    }

    init(item: WidgetDdayItem, ownerHash: String? = nil) {
        self.id = item.id
        self.title = item.title
        self.targetDate = item.targetDate
        self.source = item.source
        self.calendarEventId = item.calendarEventId
        self.colorPreset = item.colorPreset
        if let ownerHash {
            self.ownerHash = ownerHash
        } else if item.source == .CALENDAR_EVENT, case .ready(let display) = AcademicWidgetStore.load() {
            self.ownerHash = display.owner
        } else {
            self.ownerHash = nil
        }
    }

    var asItem: WidgetDdayItem {
        WidgetDdayItem(
            id: id,
            title: title,
            targetDate: targetDate,
            source: source,
            calendarEventId: calendarEventId,
            colorPreset: colorPreset
        )
    }
}

@available(iOS 17.0, *)
struct DdayTargetQuery: EntityStringQuery {
    func entities(for identifiers: [String]) async throws -> [DdayTargetEntity] {
        let all = WidgetDdayPolicySwift.allSelectableItems()
        return identifiers.compactMap { id in
            all.first(where: { $0.id == id }).map { DdayTargetEntity(item: $0) }
        }
    }

    func entities(matching string: String) async throws -> IntentItemCollection<DdayTargetEntity> {
        let query = string.trimmingCharacters(in: .whitespacesAndNewlines)
        let parts = WidgetDdayPolicySwift.partitionedSelectableItems()
        func matches(_ item: WidgetDdayItem) -> Bool {
            query.isEmpty || item.title.localizedCaseInsensitiveContains(query) || item.targetDate.contains(query)
        }
        return makeCollection(
            upcoming: parts.upcoming.filter(matches),
            past: parts.past.filter(matches)
        )
    }

    func suggestedEntities() async throws -> IntentItemCollection<DdayTargetEntity> {
        let parts = WidgetDdayPolicySwift.partitionedSelectableItems()
        return makeCollection(upcoming: parts.upcoming, past: parts.past)
    }

    func defaultResult() async -> DdayTargetEntity? {
        if let primary = AcademicWidgetStore.loadDdayState().primarySelection {
            return DdayTargetEntity(item: primary)
        }
        return WidgetDdayPolicySwift.allSelectableItems().first.map { DdayTargetEntity(item: $0) }
    }

    private func makeCollection(
        upcoming: [WidgetDdayItem],
        past: [WidgetDdayItem]
    ) -> IntentItemCollection<DdayTargetEntity> {
        var sections: [IntentItemSection<DdayTargetEntity>] = []
        if !upcoming.isEmpty {
            sections.append(IntentItemSection("다가오는 일정", items: upcoming.map { DdayTargetEntity(item: $0) }))
        }
        if !past.isEmpty {
            sections.append(IntentItemSection("지난 일정", items: past.map { DdayTargetEntity(item: $0) }))
        }
        return IntentItemCollection(sections: sections)
    }
}

private enum DdayCalendarDateHelper {
    private static let weekdays = ["일", "월", "화", "수", "목", "금", "토"]

    static func daysInMonth(year: Int, month: Int) -> Int {
        var comps = DateComponents()
        comps.year = year
        comps.month = month
        comps.day = 1
        let cal = Calendar(identifier: .gregorian)
        guard let date = cal.date(from: comps),
              let range = cal.range(of: .day, in: .month, for: date)
        else { return 31 }
        return range.count
    }

    static func weekdayText(year: Int, month: Int, day: Int) -> String? {
        var comps = DateComponents()
        comps.year = year
        comps.month = month
        comps.day = day
        let cal = Calendar(identifier: .gregorian)
        guard let date = cal.date(from: comps) else { return nil }
        let idx = cal.component(.weekday, from: date) - 1
        guard weekdays.indices.contains(idx) else { return nil }
        return weekdays[idx]
    }

    static func dateString(year: Int, month: Int, day: Int) -> String {
        String(format: "%04d-%02d-%02d", year, month, day)
    }
}

@available(iOS 17.0, *)
struct DdayYearEntity: AppEntity {
    let id: String
    let year: Int

    static var typeDisplayRepresentation: TypeDisplayRepresentation = "연도"
    static var defaultQuery = DdayYearQuery()

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(String(year))년")
    }

    init(year: Int) {
        self.id = "\(year)"
        self.year = year
    }
}

@available(iOS 17.0, *)
struct DdayYearQuery: EntityQuery {
    func entities(for identifiers: [String]) async throws -> [DdayYearEntity] {
        identifiers.compactMap { Int($0).map(DdayYearEntity.init(year:)) }
    }

    func suggestedEntities() async throws -> [DdayYearEntity] {
        let currentYear = Calendar.current.component(.year, from: Date())
        return ((currentYear - 1)...(currentYear + 5)).map(DdayYearEntity.init(year:))
    }

    func defaultResult() async -> DdayYearEntity? {
        DdayYearEntity(year: Calendar.current.component(.year, from: Date()))
    }
}

@available(iOS 17.0, *)
struct DdayMonthEntity: AppEntity {
    let id: String
    let month: Int

    static var typeDisplayRepresentation: TypeDisplayRepresentation = "월"
    static var defaultQuery = DdayMonthQuery()

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(month)월")
    }

    init(month: Int) {
        self.id = "\(month)"
        self.month = month
    }
}

@available(iOS 17.0, *)
struct DdayMonthQuery: EntityQuery {
    func entities(for identifiers: [String]) async throws -> [DdayMonthEntity] {
        identifiers.compactMap { id in
            guard let m = Int(id), (1...12).contains(m) else { return nil }
            return DdayMonthEntity(month: m)
        }
    }

    func suggestedEntities() async throws -> [DdayMonthEntity] {
        (1...12).map(DdayMonthEntity.init(month:))
    }

    func defaultResult() async -> DdayMonthEntity? {
        DdayMonthEntity(month: Calendar.current.component(.month, from: Date()))
    }
}

@available(iOS 17.0, *)
struct DdayDayEntity: AppEntity {
    let id: String
    let day: Int
    let weekday: String?
    let badgeSubtitle: String?

    static var typeDisplayRepresentation: TypeDisplayRepresentation = "일"
    static var defaultQuery = DdayDayQuery()

    var displayRepresentation: DisplayRepresentation {
        let label = weekday.map { "\(day)일 (\($0))" } ?? "\(day)일"
        if let badgeSubtitle {
            return DisplayRepresentation(title: "\(label)", subtitle: "\(badgeSubtitle)")
        }
        return DisplayRepresentation(title: "\(label)")
    }

    init(day: Int, weekday: String? = nil, badgeSubtitle: String? = nil) {
        self.id = "\(day)"
        self.day = day
        self.weekday = weekday
        self.badgeSubtitle = badgeSubtitle
    }
}

@available(iOS 17.0, *)
struct DdayDayQuery: EntityQuery {
    func entities(for identifiers: [String]) async throws -> [DdayDayEntity] {
        identifiers.compactMap { id in
            guard let d = Int(id), (1...31).contains(d) else { return nil }
            return DdayDayEntity(day: d)
        }
    }

    func suggestedEntities() async throws -> [DdayDayEntity] {
        let now = Date()
        let cal = Calendar.current
        let year = cal.component(.year, from: now)
        let month = cal.component(.month, from: now)
        return Self.days(year: year, month: month, today: now)
    }

    func defaultResult() async -> DdayDayEntity? {
        let now = Date()
        let cal = Calendar.current
        let year = cal.component(.year, from: now)
        let month = cal.component(.month, from: now)
        let day = cal.component(.day, from: now)
        let target = DdayCalendarDateHelper.dateString(year: year, month: month, day: day)
        let badge = WidgetDdayPolicySwift.daysRemaining(from: now, targetYyyyMmDd: target).map(WidgetDdayPolicySwift.badge(days:))
        return DdayDayEntity(day: day, weekday: DdayCalendarDateHelper.weekdayText(year: year, month: month, day: day), badgeSubtitle: badge)
    }

    static func days(year: Int, month: Int, today: Date) -> [DdayDayEntity] {
        let count = DdayCalendarDateHelper.daysInMonth(year: year, month: month)
        return (1...count).map { day in
            let target = DdayCalendarDateHelper.dateString(year: year, month: month, day: day)
            let badge = WidgetDdayPolicySwift.daysRemaining(from: today, targetYyyyMmDd: target)
                .map { $0 == 0 ? "오늘 (D-Day)" : WidgetDdayPolicySwift.badge(days: $0) }
            return DdayDayEntity(
                day: day,
                weekday: DdayCalendarDateHelper.weekdayText(year: year, month: month, day: day),
                badgeSubtitle: badge
            )
        }
    }
}

@available(iOS 17.0, *)
struct DdayDayOptionsProvider: DynamicOptionsProvider {
    @ParameterDependency(\SelectDdayWidgetIntent.$customYear, \SelectDdayWidgetIntent.$customMonth)
    var parent

    func results() async throws -> [DdayDayEntity] {
        let now = Date()
        let cal = Calendar.current
        let year = parent?.customYear.year ?? cal.component(.year, from: now)
        let month = parent?.customMonth.month ?? cal.component(.month, from: now)
        return DdayDayQuery.days(year: year, month: month, today: now)
    }

    func defaultResult() async -> DdayDayEntity? {
        let now = Date()
        let cal = Calendar.current
        let year = parent?.customYear.year ?? cal.component(.year, from: now)
        let month = parent?.customMonth.month ?? cal.component(.month, from: now)
        let maxDay = DdayCalendarDateHelper.daysInMonth(year: year, month: month)
        let day = min(cal.component(.day, from: now), maxDay)
        let target = DdayCalendarDateHelper.dateString(year: year, month: month, day: day)
        let badge = WidgetDdayPolicySwift.daysRemaining(from: now, targetYyyyMmDd: target)
            .map { $0 == 0 ? "오늘 (D-Day)" : WidgetDdayPolicySwift.badge(days: $0) }
        return DdayDayEntity(day: day, weekday: DdayCalendarDateHelper.weekdayText(year: year, month: month, day: day), badgeSubtitle: badge)
    }
}

@available(iOS 17.0, *)
struct SelectDdayWidgetIntent: WidgetConfigurationIntent {
    static var title: LocalizedStringResource = "디데이 설정"
    static var description = IntentDescription("캘린더 일정에서 선택하거나 디데이 날짜를 직접 추가해요.")

    @Parameter(title: "설정 방식", default: .calendarEvent)
    var mode: DdayInputMode

    @Parameter(title: "디데이 항목")
    var target: DdayTargetEntity?

    @Parameter(title: "디데이 제목", default: "")
    var customTitle: String

    @Parameter(title: "연도")
    var customYear: DdayYearEntity?

    @Parameter(title: "월")
    var customMonth: DdayMonthEntity?

    @Parameter(title: "일", optionsProvider: DdayDayOptionsProvider())
    var customDay: DdayDayEntity?

    @Parameter(title: "강조 색상", default: .auto)
    var colorOption: DdayColorOption

    static var parameterSummary: some ParameterSummary {
        When(\.$mode, .equalTo, .directInput) {
            Summary {
                \.$mode
                \.$customTitle
                \.$customYear
                \.$customMonth
                \.$customDay
                \.$colorOption
            }
        } otherwise: {
            Summary {
                \.$mode
                \.$target
                \.$colorOption
            }
        }
    }
}

// MARK: - Timeline Entry & Providers

struct AcademicDdayEntry: TimelineEntry {
    let date: Date
    let item: WidgetDdayItem?
}

@available(iOS 17.0, *)
struct AcademicDdayIntentProvider: AppIntentTimelineProvider {
    func placeholder(in context: Context) -> AcademicDdayEntry {
        let now = Date()
        return AcademicDdayEntry(date: now, item: AcademicDdayPreview.sample(at: now))
    }

    func snapshot(for configuration: SelectDdayWidgetIntent, in context: Context) async -> AcademicDdayEntry {
        let now = Date()
        if context.isPreview {
            return AcademicDdayEntry(date: now, item: AcademicDdayPreview.sample(at: now))
        }
        return AcademicDdayEntry(date: now, item: resolvedItem(for: configuration))
    }

    func timeline(for configuration: SelectDdayWidgetIntent, in context: Context) async -> Timeline<AcademicDdayEntry> {
        let now = Date()
        let item = context.isPreview ? AcademicDdayPreview.sample(at: now) : resolvedItem(for: configuration)
        let midnight = Calendar.current.nextDate(
            after: now,
            matching: DateComponents(hour: 0, minute: 0, second: 0),
            matchingPolicy: .nextTime
        ) ?? now.addingTimeInterval(86_400)
        return Timeline(
            entries: [
                AcademicDdayEntry(date: now, item: item),
                AcademicDdayEntry(date: midnight, item: item),
            ],
            policy: .after(midnight)
        )
    }

    private func resolvedItem(for configuration: SelectDdayWidgetIntent) -> WidgetDdayItem? {
        if configuration.mode == .directInput {
            let now = Date()
            let cal = Calendar.current
            let year = configuration.customYear?.year ?? cal.component(.year, from: now)
            let month = configuration.customMonth?.month ?? cal.component(.month, from: now)
            let maxDay = DdayCalendarDateHelper.daysInMonth(year: year, month: month)
            let day = min(max(configuration.customDay?.day ?? cal.component(.day, from: now), 1), maxDay)
            let dateString = DdayCalendarDateHelper.dateString(year: year, month: month, day: day)
            let cleanTitle = String(configuration.customTitle.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40))
            return WidgetDdayItem(
                id: "direct:\(dateString):\(cleanTitle)",
                title: cleanTitle.isEmpty ? "디데이" : cleanTitle,
                targetDate: dateString,
                source: .CUSTOM,
                calendarEventId: nil,
                colorPreset: configuration.colorOption.preset ?? .BURGUNDY
            )
        }
        if let target = configuration.target,
           var resolved = WidgetDdayPolicySwift.resolve(target.asItem, expectedOwner: target.ownerHash) {
            if let overrideColor = configuration.colorOption.preset {
                resolved.colorPreset = overrideColor
            }
            return resolved
        }
        let ddayState = AcademicWidgetStore.loadDdayState()
        if let primary = ddayState.primarySelection,
           var resolved = WidgetDdayPolicySwift.resolve(primary, expectedOwner: ddayState.owner) {
            if let overrideColor = configuration.colorOption.preset {
                resolved.colorPreset = overrideColor
            }
            return resolved
        }
        return nil
    }
}

struct AcademicDdayLegacyProvider: TimelineProvider {
    func placeholder(in context: Context) -> AcademicDdayEntry {
        let now = Date()
        return AcademicDdayEntry(date: now, item: AcademicDdayPreview.sample(at: now))
    }

    func getSnapshot(in context: Context, completion: @escaping (AcademicDdayEntry) -> Void) {
        let now = Date()
        if context.isPreview {
            completion(AcademicDdayEntry(date: now, item: AcademicDdayPreview.sample(at: now)))
            return
        }
        let ddayState = AcademicWidgetStore.loadDdayState()
        let candidate = ddayState.primarySelection ?? WidgetDdayPolicySwift.allSelectableItems(today: now).first
        let item = candidate.flatMap { WidgetDdayPolicySwift.resolve($0, expectedOwner: ddayState.owner.isEmpty ? nil : ddayState.owner) }
        completion(AcademicDdayEntry(date: now, item: item))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<AcademicDdayEntry>) -> Void) {
        let now = Date()
        let ddayState = AcademicWidgetStore.loadDdayState()
        let item: WidgetDdayItem? = context.isPreview
            ? AcademicDdayPreview.sample(at: now)
            : (ddayState.primarySelection ?? WidgetDdayPolicySwift.allSelectableItems(today: now).first)
                .flatMap { WidgetDdayPolicySwift.resolve($0, expectedOwner: ddayState.owner.isEmpty ? nil : ddayState.owner) }
        let midnight = Calendar.current.nextDate(
            after: now,
            matching: DateComponents(hour: 0, minute: 0, second: 0),
            matchingPolicy: .nextTime
        ) ?? now.addingTimeInterval(86_400)
        completion(Timeline(
            entries: [AcademicDdayEntry(date: now, item: item), AcademicDdayEntry(date: midnight, item: item)],
            policy: .after(midnight)
        ))
    }
}

// MARK: - View

struct AcademicDdayWidgetView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.widgetRenderingMode) private var renderingMode
    @Environment(\.widgetFamily) private var family
    let entry: AcademicDdayEntry

    private var style: AcademicWidgetStyle {
        AcademicWidgetStyle(colorScheme: colorScheme, renderingMode: renderingMode)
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
            case .systemMedium:
                mediumView
            default:
                smallView
            }
        }
        .widgetURL(entry.item?.source == .CALENDAR_EVENT ? AcademicWidgetURL.calendar : nil)
        .modifier(AcademicWidgetChrome())
    }

    private func accentColor(for item: WidgetDdayItem?) -> Color {
        guard !style.isAccented else { return .white }
        return WidgetDesignTokens.ddayColors(item?.colorPreset ?? .BURGUNDY, scheme: colorScheme).accent
    }

    private func tintColor(for item: WidgetDdayItem?) -> Color {
        guard !style.isAccented else { return .clear }
        return WidgetDesignTokens.ddayColors(item?.colorPreset ?? .BURGUNDY, scheme: colorScheme).tint
    }

    private var smallView: some View {
        let accent = accentColor(for: entry.item)
        return VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 5) {
                Circle()
                    .fill(accent)
                    .widgetAccentable()
                    .frame(width: 7, height: 7)
                Text(entry.item?.source == .CALENDAR_EVENT ? "캘린더" : "D-Day")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundStyle(accent)
                    .lineLimit(1)
                Spacer(minLength: 0)
            }

            if let item = entry.item,
               let days = WidgetDdayPolicySwift.daysRemaining(from: entry.date, targetYyyyMmDd: item.targetDate) {
                Text(item.title)
                    .font(.system(size: 14, weight: .bold))
                    .foregroundStyle(style.text)
                    .lineLimit(2)
                    .padding(.top, 2)

                Spacer(minLength: 4)

                Text(WidgetDdayPolicySwift.badge(days: days))
                    .font(.system(size: 32, weight: .heavy))
                    .monospacedDigit()
                    .foregroundStyle(accent)
                    .minimumScaleFactor(0.65)
                    .lineLimit(1)
                    .widgetAccentable()

                Text(WidgetDdayPolicySwift.formattedDate(item.targetDate))
                    .font(.system(size: 11, weight: .medium))
                    .monospacedDigit()
                    .foregroundStyle(style.secondary)
            } else {
                Text("디데이를 설정해보세요")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundStyle(style.text)
                    .padding(.top, 4)
                Spacer(minLength: 0)
                Text("D-?")
                    .font(.system(size: 30, weight: .heavy))
                    .foregroundStyle(accent)
                    .widgetAccentable()
                Text("길게 눌러 위젯 편집")
                    .font(.system(size: 10.5))
                    .foregroundStyle(style.secondary)
                    .lineLimit(1)
            }
        }
        .padding(15)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private var mediumView: some View {
        let accent = accentColor(for: entry.item)
        let tint = tintColor(for: entry.item)
        return HStack(alignment: .center, spacing: 14) {
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 5) {
                    Circle()
                        .fill(accent)
                        .widgetAccentable()
                        .frame(width: 7, height: 7)
                    Text(entry.item?.source == .CALENDAR_EVENT ? "캘린더 일정" : "디데이")
                        .font(.system(size: 11.5, weight: .bold))
                        .foregroundStyle(accent)
                }

                if let item = entry.item {
                    Text(item.title)
                        .font(.system(size: 17, weight: .bold))
                        .foregroundStyle(style.text)
                        .lineLimit(2)
                    Spacer(minLength: 0)
                    Text(WidgetDdayPolicySwift.formattedDate(item.targetDate))
                        .font(.system(size: 12, weight: .medium))
                        .monospacedDigit()
                        .foregroundStyle(style.secondary)
                } else {
                    Text("디데이를 설정해보세요")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(style.text)
                    Spacer(minLength: 0)
                    Text("길게 눌러 '위젯 편집'에서 설정")
                        .font(.system(size: 11.5))
                        .foregroundStyle(style.secondary)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)

            VStack(alignment: .center, spacing: 2) {
                if let item = entry.item,
                   let days = WidgetDdayPolicySwift.daysRemaining(from: entry.date, targetYyyyMmDd: item.targetDate) {
                    Text(WidgetDdayPolicySwift.badge(days: days))
                        .font(.system(size: 28, weight: .heavy))
                        .monospacedDigit()
                        .foregroundStyle(accent)
                        .minimumScaleFactor(0.7)
                        .lineLimit(1)
                        .widgetAccentable()
                    Text(days > 0 ? "남음" : (days == 0 ? "오늘" : "지남"))
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(accent.opacity(0.85))
                } else {
                    Text("D-?")
                        .font(.system(size: 28, weight: .heavy))
                        .foregroundStyle(accent)
                        .widgetAccentable()
                }
            }
            .frame(width: 108)
            .frame(maxHeight: .infinity)
            .padding(.horizontal, 8)
            .modifier(AcademicWidgetCard(fill: tint, cornerRadius: 14))
        }
        .padding(16)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    // MARK: - Lock Screen Accessories (iOS 16+)

    private var lockInlineView: some View {
        let label: String = {
            guard let item = entry.item,
                  let days = WidgetDdayPolicySwift.daysRemaining(from: entry.date, targetYyyyMmDd: item.targetDate)
            else { return "디데이 설정" }
            return "\(item.title) \(WidgetDdayPolicySwift.badge(days: days))"
        }()
        return Label(label, systemImage: "flag.fill")
    }

    private var lockRectangularView: some View {
        VStack(alignment: .leading, spacing: 2) {
            if let item = entry.item,
               let days = WidgetDdayPolicySwift.daysRemaining(from: entry.date, targetYyyyMmDd: item.targetDate) {
                Text(WidgetDdayPolicySwift.formattedDate(item.targetDate))
                    .font(.system(size: 10, weight: .semibold))
                    .monospacedDigit()
                    .foregroundStyle(.secondary)
                Text(item.title)
                    .font(.system(size: 13, weight: .bold))
                    .lineLimit(1)
                Text(WidgetDdayPolicySwift.badge(days: days))
                    .font(.system(size: 15, weight: .heavy))
                    .monospacedDigit()
            } else {
                Text("D-Day")
                    .font(.system(size: 10.5, weight: .bold))
                    .foregroundStyle(.secondary)
                Text("길게 눌러 위젯 편집")
                    .font(.system(size: 12, weight: .semibold))
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }

    private var lockCircularView: some View {
        ZStack {
            AccessoryWidgetBackground()
            if let item = entry.item,
               let days = WidgetDdayPolicySwift.daysRemaining(from: entry.date, targetYyyyMmDd: item.targetDate) {
                VStack(spacing: 1) {
                    Text(item.title)
                        .font(.system(size: 8.5, weight: .semibold))
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                        .padding(.horizontal, 4)
                    Text(WidgetDdayPolicySwift.badge(days: days))
                        .font(.system(size: 14, weight: .heavy))
                        .monospacedDigit()
                        .minimumScaleFactor(0.65)
                        .lineLimit(1)
                }
            } else {
                Text("D-?")
                    .font(.system(size: 16, weight: .heavy))
            }
        }
    }
}

private extension WidgetConfiguration {
    func promptsForUserConfigurationIfAvailable() -> some WidgetConfiguration {
        if #available(iOS 18.0, *) {
            return promptsForUserConfiguration()
        } else {
            return self
        }
    }
}

@available(iOS 17.0, *)
struct AcademicDdayWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(
            kind: AcademicWidgetKindID.dday,
            intent: SelectDdayWidgetIntent.self,
            provider: AcademicDdayIntentProvider()
        ) { entry in
            AcademicDdayWidgetView(entry: entry)
        }
        .configurationDisplayName("디데이")
        .description("캘린더 일정에서 선택하거나 디데이를 직접 추가해 확인해보세요.")
        .supportedFamilies([
            .systemSmall, .systemMedium,
            .accessoryCircular, .accessoryRectangular, .accessoryInline,
        ])
        .contentMarginsDisabled()
        .promptsForUserConfigurationIfAvailable()
    }
}

struct AcademicDdayLegacyWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: AcademicWidgetKindID.dday, provider: AcademicDdayLegacyProvider()) { entry in
            AcademicDdayWidgetView(entry: entry)
        }
        .configurationDisplayName("디데이")
        .description("캘린더 일정이나 직접 추가한 목표의 디데이를 확인해보세요.")
        .supportedFamilies([
            .systemSmall, .systemMedium,
            .accessoryCircular, .accessoryRectangular, .accessoryInline,
        ])
        .contentMarginsDisabled()
    }
}

enum AcademicDdayPreview {
    static func sample(at date: Date = Date()) -> WidgetDdayItem {
        WidgetDdayItem(
            id: "preview",
            title: "1학기 기말고사",
            targetDate: AcademicWidgetCopy.todayString(from: date.addingTimeInterval(12 * 86_400)),
            source: .CALENDAR_EVENT,
            calendarEventId: "preview-exam",
            colorPreset: .BURGUNDY
        )
    }
}
