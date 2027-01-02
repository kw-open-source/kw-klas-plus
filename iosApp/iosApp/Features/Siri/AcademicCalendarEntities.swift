import AppIntents
import CoreSpotlight
import Foundation
import GeoToolbox
import Shared
import UIKit

@available(iOS 27.0, *)
@AppEntity(schema: .calendar.attendee)
struct AcademicEventAttendeeEntity: TransientAppEntity {
    var person: IntentPerson
    var status: AcademicAttendeeStatus?
    var isAttendanceOptional: Bool
    var type: AcademicAttendeeType?

    init() {
        person = IntentPerson(identifier: .unknown, name: .unknown, handle: nil)
        status = nil
        isAttendanceOptional = false
        type = nil
    }

    var displayRepresentation: DisplayRepresentation {
        switch person.name {
        case .displayName(let name): DisplayRepresentation(title: "\(name)")
        case .components(let components): DisplayRepresentation(title: "\(components.formatted())")
        default: "참석자"
        }
    }
}

@available(iOS 27.0, *)
@AppEnum(schema: .calendar.eventStatus)
enum AcademicEventStatus: String {
    case confirmed
    case tentative
    case cancelled

    static let caseDisplayRepresentations: [Self: DisplayRepresentation] = [
        .confirmed: "확정",
        .tentative: "미정",
        .cancelled: "취소",
    ]
}

@available(iOS 27.0, *)
@AppEnum(schema: .calendar.eventSpan)
enum AcademicEventSpan: String {
    case this
    case future
    case all

    static let caseDisplayRepresentations: [Self: DisplayRepresentation] = [
        .this: "이 일정만",
        .future: "이후 일정",
        .all: "모든 일정",
    ]
}

@available(iOS 27.0, *)
@AppEnum(schema: .calendar.attendeeStatus)
enum AcademicAttendeeStatus: String {
    case accepted
    case declined
    case tentative

    static let caseDisplayRepresentations: [Self: DisplayRepresentation] = [
        .accepted: "수락",
        .declined: "거절",
        .tentative: "미정",
    ]
}

@available(iOS 27.0, *)
@AppEnum(schema: .calendar.attendeeType)
enum AcademicAttendeeType: String {
    case person

    static let caseDisplayRepresentations: [Self: DisplayRepresentation] = [
        .person: "사람",
    ]
}

@available(iOS 27.0, *)
@UnionValue
enum AcademicEventLocation {
    case place(PlaceDescriptor)
    case address(String)

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "위치"
    static let caseDisplayRepresentations: [Cases: DisplayRepresentation] = [
        .place: "장소",
        .address: "강의실",
    ]

    var text: String? {
        switch self {
        case .place(let place): place.commonName
        case .address(let address): address
        }
    }
}

@available(iOS 27.0, *)
@UnionValue
enum AcademicEventAlarm {
    case duration(Duration)
    case date(Date)

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "알림"
    static let caseDisplayRepresentations: [Cases: DisplayRepresentation] = [
        .duration: "시간 전",
        .date: "시각",
    ]
}

@available(iOS 27.0, *)
@AppEntity(schema: .calendar.calendar)
struct AcademicCalendarEntity: IndexedEntity, SyncableEntity {
    static let defaultQuery = AcademicCalendarQuery()
    static let timetableID = "timetable"
    static let academicID = "academic"

    let id: String
    var title: String

    init(id: String, title: String) {
        self.id = id
        self.title = title
    }

    var hideInSpotlight: Bool { true }

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(
            title: "\(title)",
            image: .init(systemName: id == Self.academicID ? "graduationcap" : "calendar")
        )
    }

    static var timetable: AcademicCalendarEntity {
        AcademicCalendarEntity(id: timetableID, title: "KLAS+ 시간표")
    }

    static var academic: AcademicCalendarEntity {
        AcademicCalendarEntity(id: academicID, title: "광운대 학사일정")
    }
}

@available(iOS 27.0, *)
struct AcademicCalendarQuery: EnumerableEntityQuery {
    @MainActor
    func entities(for identifiers: [String]) async throws -> [AcademicCalendarEntity] {
        allCalendars().filter { identifiers.contains($0.id) }
    }

    @MainActor
    func allEntities() async throws -> [AcademicCalendarEntity] {
        allCalendars()
    }

    @MainActor
    private func allCalendars() -> [AcademicCalendarEntity] {
        guard UIApplication.shared.isProtectedDataAvailable,
              SiriAcademicAvailability.calendarContextAvailable,
              !AcademicSpotlightIndexer.shared.hasPendingPurge else {
            return []
        }
        let ctx = IosAcademicQueries.shared.currentIndexContext()
        guard ctx.enabled, !ctx.isDemo, !ctx.owner.isEmpty, !ctx.term.isEmpty else {
            return []
        }
        return [.timetable, .academic]
    }
}

@available(iOS 27.0, *)
@AppEntity(schema: .calendar.event)
struct AcademicCalendarEventEntity: IndexedEntity, SyncableEntity {
    static let defaultQuery = AcademicCalendarEventQuery()

    let id: String
    var calendar: AcademicCalendarEntity
    var title: String
    var startDate: Date
    var endDate: Date
    var isAllDay: Bool
    var recurrence: Calendar.RecurrenceRule?
    var note: AttributedString?
    var travelTime: Duration?
    var location: AcademicEventLocation?
    var virtualLocation: URL?
    var status: AcademicEventStatus?
    var alarms: [AcademicEventAlarm]
    var organizers: [IntentPerson]
    var attendees: [AcademicEventAttendeeEntity]
    private let searchKeywords: [String]
    let expiresAt: Date

    var hideInSpotlight: Bool { true }

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(
            title: "\(title)",
            subtitle: "\(Self.subtitle(startDate: startDate, endDate: endDate, isAllDay: isAllDay, location: location?.text))",
            image: .init(systemName: calendar.id == AcademicCalendarEntity.academicID ? "graduationcap" : "book")
        )
    }

    var attributeSet: CSSearchableItemAttributeSet {
        let attributes = defaultAttributeSet
        attributes.keywords = searchKeywords
        attributes.alternateNames = searchKeywords
        return attributes
    }

    init(_ item: AcademicIndexedEvent, now: Date) {
        let isAcademic = item.kind == .academic
        id = item.id
        searchKeywords = item.keywords
        expiresAt = item.expiresAt > 0
            ? Date(timeIntervalSince1970: Double(item.expiresAt) / 1000)
            : now.addingTimeInterval(86_400)
        calendar = isAcademic ? .academic : .timetable
        title = item.title
        startDate = Date(timeIntervalSince1970: Double(item.startAt) / 1000)
        endDate = Date(timeIntervalSince1970: Double(item.endAt) / 1000)
        isAllDay = item.isAllDay
        recurrence = Self.weeklyRecurrence(weekday: item.weekday?.intValue, now: now)
        note = nil
        travelTime = nil
        location = item.place.isEmpty ? nil : .address(item.place)
        virtualLocation = nil
        status = nil
        alarms = []
        organizers = []
        attendees = []
    }

    private static var seoulCalendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = Locale(identifier: "ko_KR")
        calendar.timeZone = TimeZone(identifier: "Asia/Seoul") ?? .current
        return calendar
    }

    private static func weeklyRecurrence(weekday: Int?, now: Date) -> Calendar.RecurrenceRule? {
        guard let weekday, let localeWeekday = mapWeekday(weekday) else { return nil }
        let seoul = seoulCalendar
        guard let until = seoul.date(byAdding: .weekOfYear, value: 16, to: now) else { return nil }
        return Calendar.RecurrenceRule.weekly(
            calendar: seoul,
            end: .afterDate(until),
            weekdays: [.every(localeWeekday)]
        )
    }

    private static func mapWeekday(_ value: Int) -> Locale.Weekday? {
        switch value {
        case 0: .monday
        case 1: .tuesday
        case 2: .wednesday
        case 3: .thursday
        case 4: .friday
        case 5: .saturday
        case 6: .sunday
        default: nil
        }
    }

    static func subtitle(startDate: Date, endDate: Date, isAllDay: Bool, location: String?) -> String {
        let timeZone = TimeZone(identifier: "Asia/Seoul") ?? .current
        let when: String
        if isAllDay {
            let formatter = DateFormatter()
            formatter.locale = Locale(identifier: "ko_KR")
            formatter.timeZone = timeZone
            formatter.dateFormat = "M월 d일"
            when = formatter.string(from: startDate)
        } else {
            let dayFormatter = DateFormatter()
            dayFormatter.locale = Locale(identifier: "ko_KR")
            dayFormatter.timeZone = timeZone
            dayFormatter.dateFormat = "E HH:mm"
            let endFormatter = DateFormatter()
            endFormatter.locale = Locale(identifier: "ko_KR")
            endFormatter.timeZone = timeZone
            endFormatter.dateFormat = "HH:mm"
            when = "\(dayFormatter.string(from: startDate)) – \(endFormatter.string(from: endDate))"
        }
        guard let location, !location.isEmpty else { return when }
        return "\(when) · \(location)"
    }
}

@available(iOS 27.0, *)
struct AcademicCalendarEventQuery: EnumerableEntityQuery, IndexedEntityQuery {
    @MainActor
    func entities(for identifiers: [String]) async throws -> [AcademicCalendarEventEntity] {
        loadAll().filter { identifiers.contains($0.id) }
    }

    @MainActor
    func allEntities() async throws -> [AcademicCalendarEventEntity] {
        loadAll()
    }

    func reindexEntities(for identifiers: [String], indexDescription: CSSearchableIndexDescription) async throws {
        AcademicSpotlightIndexer.shared.scheduleReindex()
    }

    func reindexAllEntities(indexDescription: CSSearchableIndexDescription) async throws {
        AcademicSpotlightIndexer.shared.scheduleReindex()
    }

    @MainActor
    private func loadAll() -> [AcademicCalendarEventEntity] {
        guard UIApplication.shared.isProtectedDataAvailable,
              SiriAcademicAvailability.calendarContextAvailable,
              !AcademicSpotlightIndexer.shared.hasPendingPurge else {
            return []
        }
        let now = Date()
        let nowMs = Int64(now.timeIntervalSince1970 * 1000)
        guard let snapshot = IosAcademicQueries.shared.indexSnapshot(now: nowMs) else {
            return []
        }
        return snapshot.events.map { AcademicCalendarEventEntity($0, now: now) }
    }
}

@available(iOS 27.0, *)
@AppIntent(schema: .system.open)
struct OpenAcademicEventIntent {
    static let openAppWhenRun = true
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    var target: AcademicCalendarEventEntity

    @MainActor
    func perform() async throws -> some IntentResult {
        let url = target.calendar.id == AcademicCalendarEntity.academicID
            ? AcademicWidgetRouter.calendarURL
            : AcademicWidgetRouter.timetableURL
        await UIApplication.shared.open(url)
        return .result()
    }
}

struct AcademicIndexContextSnapshot: Equatable, Sendable {
    let owner: String
    let term: String
    let generation: Int64
    let enabled: Bool
    let isDemo: Bool

    var isEligibleForIndexing: Bool {
        enabled && !isDemo && !owner.isEmpty && !term.isEmpty
    }

    init(owner: String, term: String, generation: Int64, enabled: Bool, isDemo: Bool) {
        self.owner = owner
        self.term = term
        self.generation = generation
        self.enabled = enabled
        self.isDemo = isDemo
    }

    init(_ source: AcademicIndexContext) {
        owner = source.owner
        term = source.term
        generation = source.generation
        enabled = source.enabled && SiriAcademicAvailability.calendarContextAvailable
        isDemo = source.isDemo
    }
}

@available(iOS 27.0, *)
protocol SpotlightIndexBackend: Sendable {
    func deleteEvents() async throws
    func deleteCalendars() async throws
    func deleteAllItems() async throws
    func index(calendars: [AcademicCalendarEntity], events: [AcademicCalendarEventEntity], calendarExpiration: Date) async throws
}

@available(iOS 27.0, *)
private struct CoreSpotlightIndexBackend: SpotlightIndexBackend {
    private var target: CSSearchableIndex {
        CSSearchableIndex(name: "com.icecream.kwklasplus.academic", protectionClass: .complete)
    }

    func deleteEvents() async throws {
        try await target.deleteAppEntities(ofType: AcademicCalendarEventEntity.self)
    }

    func deleteCalendars() async throws {
        try await target.deleteAppEntities(ofType: AcademicCalendarEntity.self)
    }

    func deleteAllItems() async throws {
        try await target.deleteAllSearchableItems()
    }

    func index(calendars: [AcademicCalendarEntity], events: [AcademicCalendarEventEntity], calendarExpiration: Date) async throws {
        var items: [CSSearchableItem] = []
        items.reserveCapacity(calendars.count + events.count)
        for calendar in calendars {
            let item = await CSSearchableItem(appEntity: calendar)
            item.expirationDate = calendarExpiration
            items.append(item)
        }
        for event in events {
            let item = await CSSearchableItem(appEntity: event)
            item.expirationDate = event.expiresAt
            items.append(item)
        }
        try await target.indexSearchableItems(items)
    }
}

final class SpotlightIndexStateStore: @unchecked Sendable {
    private static let pendingPurgeKey = "siri_spotlight_pending_purge_v1"
    private static let indexedExpiresAtKey = "siri_spotlight_indexed_expires_at_v1"
    private static let indexedOwnerKey = "siri_spotlight_indexed_owner_v1"
    private static let indexedTermKey = "siri_spotlight_indexed_term_v1"
    private static let indexedGenerationKey = "siri_spotlight_indexed_gen_v1"

    private let defaults: UserDefaults
    private let lock = NSLock()

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    var pendingPurge: Bool {
        lock.withLock { defaults.bool(forKey: Self.pendingPurgeKey) }
    }

    func setPendingPurge(_ pending: Bool) {
        lock.withLock {
            defaults.set(pending, forKey: Self.pendingPurgeKey)
            defaults.synchronize()
        }
    }

    var indexedExpiresAt: Int64 {
        lock.withLock { Int64(defaults.integer(forKey: Self.indexedExpiresAtKey)) }
    }

    var indexedOwner: String {
        lock.withLock { defaults.string(forKey: Self.indexedOwnerKey) ?? "" }
    }

    var indexedTerm: String {
        lock.withLock { defaults.string(forKey: Self.indexedTermKey) ?? "" }
    }

    var indexedGeneration: Int64 {
        lock.withLock { Int64(defaults.integer(forKey: Self.indexedGenerationKey)) }
    }

    var hasIndexedRecords: Bool {
        lock.withLock {
            Int64(defaults.integer(forKey: Self.indexedExpiresAtKey)) > 0 ||
                !(defaults.string(forKey: Self.indexedOwnerKey) ?? "").isEmpty
        }
    }

    func recordIndexed(context: AcademicIndexContextSnapshot, expiresAt: Int64) {
        lock.withLock {
            defaults.set(false, forKey: Self.pendingPurgeKey)
            defaults.set(NSNumber(value: expiresAt), forKey: Self.indexedExpiresAtKey)
            defaults.set(context.owner, forKey: Self.indexedOwnerKey)
            defaults.set(context.term, forKey: Self.indexedTermKey)
            defaults.set(NSNumber(value: context.generation), forKey: Self.indexedGenerationKey)
            defaults.synchronize()
        }
    }

    func clearIndexedMetadata() {
        lock.withLock {
            defaults.removeObject(forKey: Self.indexedExpiresAtKey)
            defaults.removeObject(forKey: Self.indexedOwnerKey)
            defaults.removeObject(forKey: Self.indexedTermKey)
            defaults.removeObject(forKey: Self.indexedGenerationKey)
            defaults.synchronize()
        }
    }
}

final class AcademicSpotlightIndexer: @unchecked Sendable {
    static let shared = AcademicSpotlightIndexer()

    private let stateStore: SpotlightIndexStateStore
    private let bumpGeneration: @Sendable () -> Void
    private let runner: AnyObject?
    private var protectedDataObserver: NSObjectProtocol?

    private init() {
        let store = SpotlightIndexStateStore()
        stateStore = store
        bumpGeneration = { _ = IosAcademicQueries.shared.bumpIndexGeneration() }
        if #available(iOS 27.0, *) {
            runner = IndexerState(
                backend: CoreSpotlightIndexBackend(),
                stateStore: store,
                contextProvider: { AcademicIndexContextSnapshot(IosAcademicQueries.shared.currentIndexContext()) },
                snapshotProvider: { nowMs in IosAcademicQueries.shared.indexSnapshot(now: nowMs) },
                protectedDataProvider: { UIApplication.shared.isProtectedDataAvailable },
                clock: { Date() },
                debounceNanoseconds: 500_000_000
            )
        } else {
            runner = nil
        }
    }

    @available(iOS 27.0, *)
    internal init(
        backend: any SpotlightIndexBackend,
        defaults: UserDefaults,
        contextProvider: @escaping @MainActor @Sendable () -> AcademicIndexContextSnapshot,
        snapshotProvider: @escaping @MainActor @Sendable (Int64) -> AcademicIndexSnapshot?,
        protectedDataProvider: @escaping @MainActor @Sendable () -> Bool,
        clock: @escaping @Sendable () -> Date,
        bumpGeneration: @escaping @Sendable () -> Void,
        debounceNanoseconds: UInt64 = 0
    ) {
        let store = SpotlightIndexStateStore(defaults: defaults)
        stateStore = store
        self.bumpGeneration = bumpGeneration
        runner = IndexerState(
            backend: backend,
            stateStore: store,
            contextProvider: contextProvider,
            snapshotProvider: snapshotProvider,
            protectedDataProvider: protectedDataProvider,
            clock: clock,
            debounceNanoseconds: debounceNanoseconds
        )
    }

    var hasPendingPurge: Bool { stateStore.pendingPurge }

    func installObservers() {
        guard #available(iOS 27.0, *), protectedDataObserver == nil else { return }
        protectedDataObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.protectedDataDidBecomeAvailableNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.reconcileIfNeeded()
        }
    }

    func scheduleReindex() {
        guard #available(iOS 27.0, *), let state = runner as? IndexerState else { return }
        Task { await state.scheduleReindex() }
    }

    func reconcileIfNeeded() {
        guard #available(iOS 27.0, *), let state = runner as? IndexerState else { return }
        Task { await state.reconcileIfNeeded() }
    }

    func clear() {
        bumpGeneration()
        stateStore.setPendingPurge(true)
        guard #available(iOS 27.0, *), let state = runner as? IndexerState else { return }
        Task { await state.clear() }
    }

    func clearAndWait() async {
        bumpGeneration()
        stateStore.setPendingPurge(true)
        guard #available(iOS 27.0, *), let state = runner as? IndexerState else { return }
        await state.clear()
    }

    @available(iOS 27.0, *)
    internal func reindexNowForTesting() async {
        guard let state = runner as? IndexerState else { return }
        await state.reindexNow()
    }

    @available(iOS 27.0, *)
    internal func reconcileNowForTesting() async {
        guard let state = runner as? IndexerState else { return }
        await state.reconcileIfNeeded()
    }
}

@available(iOS 27.0, *)
private actor IndexerState {
    private let backend: any SpotlightIndexBackend
    private let stateStore: SpotlightIndexStateStore
    private let contextProvider: @MainActor @Sendable () -> AcademicIndexContextSnapshot
    private let snapshotProvider: @MainActor @Sendable (Int64) -> AcademicIndexSnapshot?
    private let protectedDataProvider: @MainActor @Sendable () -> Bool
    private let clock: @Sendable () -> Date
    private let debounceNanoseconds: UInt64

    private var debounceTask: Task<Void, Never>?
    private var tail: Task<Void, Never> = Task {}

    init(
        backend: any SpotlightIndexBackend,
        stateStore: SpotlightIndexStateStore,
        contextProvider: @escaping @MainActor @Sendable () -> AcademicIndexContextSnapshot,
        snapshotProvider: @escaping @MainActor @Sendable (Int64) -> AcademicIndexSnapshot?,
        protectedDataProvider: @escaping @MainActor @Sendable () -> Bool,
        clock: @escaping @Sendable () -> Date,
        debounceNanoseconds: UInt64
    ) {
        self.backend = backend
        self.stateStore = stateStore
        self.contextProvider = contextProvider
        self.snapshotProvider = snapshotProvider
        self.protectedDataProvider = protectedDataProvider
        self.clock = clock
        self.debounceNanoseconds = debounceNanoseconds
    }

    func scheduleReindex() {
        debounceTask?.cancel()
        let delay = debounceNanoseconds
        debounceTask = Task { [weak self] in
            if delay > 0 {
                try? await Task.sleep(nanoseconds: delay)
            }
            guard !Task.isCancelled, let self else { return }
            await self.enqueue { await self.performReindex() }
        }
    }

    func reindexNow() async {
        debounceTask?.cancel()
        debounceTask = nil
        await enqueue { await self.performReindex() }
    }

    func reconcileIfNeeded() async {
        await enqueue { await self.performReconcile() }
    }

    func clear() async {
        debounceTask?.cancel()
        debounceTask = nil
        stateStore.setPendingPurge(true)
        await enqueue { _ = await self.performPurge() }
    }

    private func enqueue(_ operation: @escaping @Sendable () async -> Void) async {
        let previous = tail
        let next = Task {
            await previous.value
            await operation()
        }
        tail = next
        await next.value
    }

    private func performReconcile() async {
        let protected = await MainActor.run { protectedDataProvider() }
        guard protected else { return }
        if stateStore.pendingPurge {
            guard await performPurge() else { return }
        }
        let nowMs = Int64(clock().timeIntervalSince1970 * 1000)
        let ctx = await MainActor.run { contextProvider() }
        let expired = stateStore.indexedExpiresAt > 0 && nowMs >= stateStore.indexedExpiresAt
        let mismatch = stateStore.hasIndexedRecords && (
            !ctx.isEligibleForIndexing ||
                ctx.owner != stateStore.indexedOwner ||
                ctx.term != stateStore.indexedTerm ||
                ctx.generation != stateStore.indexedGeneration
        )
        if expired || mismatch || (!stateStore.hasIndexedRecords && ctx.isEligibleForIndexing) {
            await performReindex()
        }
    }

    private func performReindex() async {
        let activity = IndexerBackgroundActivity(reason: "KLAS+ Siri Spotlight reindex")
        defer { activity.end() }

        let protected = await MainActor.run { protectedDataProvider() }
        guard protected else { return }

        if stateStore.pendingPurge {
            guard await performPurge() else { return }
        }

        let now = clock()
        let nowMs = Int64(now.timeIntervalSince1970 * 1000)
        let readResult: (protected: Bool, context: AcademicIndexContextSnapshot, snapshot: AcademicIndexSnapshot?) = await MainActor.run {
            let isProtected = protectedDataProvider()
            let ctx = contextProvider()
            guard isProtected, ctx.isEligibleForIndexing else {
                return (isProtected, ctx, nil)
            }
            return (true, ctx, snapshotProvider(nowMs))
        }

        guard readResult.protected else { return }
        let initialContext = readResult.context
        guard initialContext.isEligibleForIndexing,
              let snapshot = readResult.snapshot,
              !snapshot.events.isEmpty else {
            if stateStore.hasIndexedRecords || stateStore.pendingPurge {
                stateStore.setPendingPurge(true)
                _ = await performPurge()
            }
            return
        }

        // 기존 색인을 완전히 제거한 뒤에만 신규 색인을 허용한다.
        stateStore.setPendingPurge(true)
        guard await performPurge() else { return }

        // 삭제 완료 직후 신규 색인 전에 신원·세대·권한을 다시 검증한다.
        let beforeIndexValid = await MainActor.run {
            protectedDataProvider() && contextProvider() == initialContext
        }
        guard beforeIndexValid else { return }

        let entities = snapshot.events.map { AcademicCalendarEventEntity($0, now: now) }
        let calendarExpiration = snapshot.expiresAt > 0
            ? Date(timeIntervalSince1970: Double(snapshot.expiresAt) / 1000)
            : now.addingTimeInterval(86_400)
        do {
            try await backend.index(
                calendars: [.timetable, .academic],
                events: entities,
                calendarExpiration: calendarExpiration
            )
        } catch {
            stateStore.setPendingPurge(true)
            _ = await performPurge()
            return
        }

        // 신규 색인 완료 직후 신원·세대·권한이 바뀌었다면 방금 생성한 색인까지 즉시 제거한다.
        let afterIndexValid = await MainActor.run {
            protectedDataProvider() && contextProvider() == initialContext
        }
        if !afterIndexValid {
            stateStore.setPendingPurge(true)
            _ = await performPurge()
            return
        }

        stateStore.recordIndexed(context: initialContext, expiresAt: snapshot.expiresAt)
    }

    // 각 삭제 API의 실패를 독립 처리해 첫 실패가 후속 삭제를 막지 않도록 한다.
    @discardableResult
    private func performPurge() async -> Bool {
        let activity = IndexerBackgroundActivity(reason: "KLAS+ Siri Spotlight purge")
        defer { activity.end() }

        let protected = await MainActor.run { protectedDataProvider() }
        guard protected else {
            stateStore.setPendingPurge(true)
            return false
        }

        var allSucceeded = true
        do {
            try await backend.deleteEvents()
        } catch {
            allSucceeded = false
        }
        do {
            try await backend.deleteCalendars()
        } catch {
            allSucceeded = false
        }
        do {
            try await backend.deleteAllItems()
        } catch {
            allSucceeded = false
        }

        if allSucceeded {
            stateStore.clearIndexedMetadata()
            stateStore.setPendingPurge(false)
        } else {
            stateStore.setPendingPurge(true)
        }
        return allSucceeded
    }
}

private final class IndexerBackgroundActivity: @unchecked Sendable {
    private let finished = DispatchSemaphore(value: 0)

    init(reason: String) {
        ProcessInfo.processInfo.performExpiringActivity(withReason: reason) { [finished] expired in
            if expired { finished.signal() } else { finished.wait() }
        }
    }

    func end() { finished.signal() }
}
