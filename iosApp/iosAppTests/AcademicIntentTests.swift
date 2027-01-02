import AppIntents
import FoundationModels
import SwiftUI
import Shared
import XCTest
@testable import kw_klas_plus

final class AcademicIntentTests: XCTestCase {
    func testSiriIntelligenceAvailability() {
        guard #available(iOS 26.0, *) else { return }
        XCTAssertTrue(SiriAcademicAvailability.isAvailable(.available))
        XCTAssertFalse(SiriAcademicAvailability.isAvailable(.unavailable(.deviceNotEligible)))
        XCTAssertFalse(SiriAcademicAvailability.isAvailable(.unavailable(.appleIntelligenceNotEnabled)))
        XCTAssertFalse(SiriAcademicAvailability.isAvailable(.unavailable(.modelNotReady)))
    }

    @MainActor
    func testSiriGuidePhrases() {
        let classic = SiriConnectionSheet.examples(calendarContext: false)
        let contextual = SiriConnectionSheet.examples(calendarContext: true)
        XCTAssertEqual(classic.count, 3)
        XCTAssertTrue(classic.allSatisfy { $0.contains("클라스 플러스") })
        XCTAssertTrue(contextual.contains("Siri야, 다음 수업 뭐야?"))
        XCTAssertTrue(contextual.contains("Siri야, 기말고사 언제야?"))
        XCTAssertTrue(contextual.contains("Siri야, 클라스 플러스에서 남은 할 일 알려줘"))
    }

    func testAllQueriesRequireLocalAuthentication() {
        for policy in [NextClassIntent.authenticationPolicy, TodayClassesIntent.authenticationPolicy,
                       TomorrowClassesIntent.authenticationPolicy, TodayEventsIntent.authenticationPolicy,
                       WeekEventsIntent.authenticationPolicy, UpcomingWorkIntent.authenticationPolicy] {
            guard case .requiresLocalDeviceAuthentication = policy else {
                XCTFail("기기 잠금 해제 필요")
                return
            }
        }
    }

    func testSnippetDoesNotReadRoomAloudAndSanitizesTitle() {
        let row = AcademicRow(title: "한국\n문화사", detail: "10:30 – 11:45", place: "N4")
        let answer = AcademicAnswer(rows: [row], total: 1, fetchedAt: 1_780_000_000_000)
        let content = AcademicSnippetContent(question: .next, title: "다음 수업", answer: answer)
        XCTAssertTrue(content.dialog.contains("10:30"))
        XCTAssertTrue(content.dialog.contains("한국 문화사"))
        XCTAssertFalse(content.dialog.contains("N4"))
        XCTAssertEqual(content.rows.first?.place, "N4")
        XCTAssertTrue(content.summary.contains("한국 문화사 (10:30 – 11:45, N4)"))
    }

    func testMissingDataDoesNotClaimEmpty() {
        let content = AcademicSnippetContent(question: .deadlines, title: "남은 할 일", answer: nil)
        XCTAssertTrue(content.rows.isEmpty)
        XCTAssertEqual(content.dialog, AcademicSnippetContent.unavailable.dialog)
        XCTAssertEqual(content.summary, AcademicSnippetContent.unavailable.dialog)
        XCTAssertTrue(content.footer.isEmpty)
    }

    func testCalendarEntitiesHideInSpotlightOnIos27AndLater() {
        if #available(iOS 27.0, *) {
            XCTAssertTrue(AcademicCalendarEntity.timetable.hideInSpotlight)
            XCTAssertTrue(AcademicCalendarEntity.academic.hideInSpotlight)
            let event = AcademicIndexedEvent(
                id: "cls_0123456789abcdef0123456789abcdef",
                kind: .timetable,
                title: "한국문화사",
                startAt: 1_780_000_000_000,
                endAt: 1_780_004_500_000,
                isAllDay: false,
                expiresAt: 1_780_086_400_000,
                weekday: KotlinInt(int: 0),
                place: "N4",
                keywords: ["수업", "시간표"]
            )
            let entity = AcademicCalendarEventEntity(event, now: Date(timeIntervalSince1970: 1_780_000_000))
            XCTAssertTrue(entity.hideInSpotlight)
            XCTAssertEqual(entity.calendar.id, AcademicCalendarEntity.timetableID)
            XCTAssertEqual(entity.location?.text, "N4")
            XCTAssertNotNil(entity.recurrence)
            XCTAssertEqual(entity.attributeSet.keywords, ["수업", "시간표"])
            guard case .requiresLocalDeviceAuthentication = OpenAcademicEventIntent.authenticationPolicy else {
                XCTFail("기기 잠금 해제 필요")
                return
            }
        }
    }

    func testPurgeFailurePersistsPendingPurgeAndBlocksNewIndexingUntilRetrySucceeds() async {
        guard #available(iOS 27.0, *) else { return }
        let suite = "siri.indexer.purge.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }

        let backend = MockSpotlightBackend()
        await backend.setFailDeleteEvents(true)
        let now = Date(timeIntervalSince1970: 1_780_000_000)
        let nowMs = Int64(now.timeIntervalSince1970 * 1000)
        let ctx = AcademicIndexContextSnapshot(owner: "ownerA", term: "2026-1", generation: 1, enabled: true, isDemo: false)
        let snapshot = Self.sampleSnapshot(owner: "ownerA", term: "2026-1", nowMs: nowMs)

        let indexer = AcademicSpotlightIndexer(
            backend: backend,
            defaults: defaults,
            contextProvider: { ctx },
            snapshotProvider: { _ in snapshot },
            protectedDataProvider: { true },
            clock: { now },
            bumpGeneration: {}
        )

        await indexer.clearAndWait()
        let countsAfterFail = await backend.counts()
        XCTAssertEqual(countsAfterFail.deleteEvents, 1)
        XCTAssertEqual(countsAfterFail.deleteCalendars, 1)
        XCTAssertEqual(countsAfterFail.deleteAll, 1)
        XCTAssertTrue(indexer.hasPendingPurge)

        await indexer.reindexNowForTesting()
        let countsWhileBlocked = await backend.counts()
        XCTAssertEqual(countsWhileBlocked.indexCalls, 0)
        XCTAssertTrue(indexer.hasPendingPurge)

        await backend.setFailDeleteEvents(false)
        await indexer.reconcileNowForTesting()
        let countsAfterRecover = await backend.counts()
        XCTAssertFalse(indexer.hasPendingPurge)
        XCTAssertEqual(countsAfterRecover.indexCalls, 1)
    }

    func testAccountSwitchDuringIndexingAbortsAndRollsBackStaleAccountData() async {
        guard #available(iOS 27.0, *) else { return }
        let suite = "siri.indexer.race.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }

        let state = RaceBox(context: AcademicIndexContextSnapshot(owner: "ownerA", term: "2026-1", generation: 1, enabled: true, isDemo: false))
        let now = Date(timeIntervalSince1970: 1_780_000_000)
        let nowMs = Int64(now.timeIntervalSince1970 * 1000)
        let snapshotA = Self.sampleSnapshot(owner: "ownerA", term: "2026-1", nowMs: nowMs)

        // 케이스 1: 삭제 단계 중 계정 B로 전환되면 A 색인을 시작하지 않아야 함
        let backendBeforeIndex = MockSpotlightBackend(onDeleteAll: {
            state.context = AcademicIndexContextSnapshot(owner: "ownerB", term: "2026-1", generation: 2, enabled: true, isDemo: false)
        })
        let indexer1 = AcademicSpotlightIndexer(
            backend: backendBeforeIndex,
            defaults: defaults,
            contextProvider: { state.context },
            snapshotProvider: { _ in snapshotA },
            protectedDataProvider: { true },
            clock: { now },
            bumpGeneration: {}
        )
        await indexer1.reindexNowForTesting()
        let c1 = await backendBeforeIndex.counts()
        XCTAssertEqual(c1.indexCalls, 0)

        // 케이스 2: A 색인 실행 중 계정 B로 전환되면 방금 쓴 A 색인을 즉시 제거해야 함
        state.context = AcademicIndexContextSnapshot(owner: "ownerA", term: "2026-1", generation: 3, enabled: true, isDemo: false)
        let backendDuringIndex = MockSpotlightBackend(onIndex: {
            state.context = AcademicIndexContextSnapshot(owner: "ownerB", term: "2026-1", generation: 4, enabled: true, isDemo: false)
        })
        let indexer2 = AcademicSpotlightIndexer(
            backend: backendDuringIndex,
            defaults: defaults,
            contextProvider: { state.context },
            snapshotProvider: { _ in snapshotA },
            protectedDataProvider: { true },
            clock: { now },
            bumpGeneration: {}
        )
        await indexer2.reindexNowForTesting()
        let c2 = await backendDuringIndex.counts()
        XCTAssertEqual(c2.indexCalls, 1)
        XCTAssertEqual(c2.deleteAll, 2)
        XCTAssertEqual(SpotlightIndexStateStore(defaults: defaults).indexedOwner, "")
    }

    func testExpiredIndexIsPurgedOnReconcile() async {
        guard #available(iOS 27.0, *) else { return }
        let suite = "siri.indexer.expiry.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }

        let clockBox = ClockBox(now: Date(timeIntervalSince1970: 1_780_000_000))
        let startMs = Int64(clockBox.now.timeIntervalSince1970 * 1000)
        let snapshot = Self.sampleSnapshot(owner: "ownerA", term: "2026-1", nowMs: startMs)
        let ctx = AcademicIndexContextSnapshot(owner: "ownerA", term: "2026-1", generation: 1, enabled: true, isDemo: false)
        let backend = MockSpotlightBackend()

        let indexer = AcademicSpotlightIndexer(
            backend: backend,
            defaults: defaults,
            contextProvider: { ctx },
            snapshotProvider: { nowMs in nowMs >= snapshot.expiresAt ? nil : snapshot },
            protectedDataProvider: { true },
            clock: { clockBox.now },
            bumpGeneration: {}
        )

        await indexer.reindexNowForTesting()
        let exp = await backend.lastCalendarExpiration()
        XCTAssertEqual(exp?.timeIntervalSince1970 ?? 0, Double(snapshot.expiresAt) / 1000, accuracy: 0.01)

        clockBox.now = Date(timeIntervalSince1970: Double(snapshot.expiresAt) / 1000 + 1)
        await indexer.reconcileNowForTesting()
        let counts = await backend.counts()
        XCTAssertEqual(counts.indexCalls, 1)
        XCTAssertEqual(counts.deleteAll, 2)
        XCTAssertEqual(SpotlightIndexStateStore(defaults: defaults).indexedExpiresAt, 0)
    }

    private static func sampleSnapshot(owner: String, term: String, nowMs: Int64) -> AcademicIndexSnapshot {
        let expiresAt = nowMs + 86_400_000
        let event = AcademicIndexedEvent(
            id: "cls_opaque_\(owner)",
            kind: .timetable,
            title: "한국문화사",
            startAt: nowMs + 3_600_000,
            endAt: nowMs + 7_200_000,
            isAllDay: false,
            expiresAt: expiresAt,
            weekday: KotlinInt(int: 0),
            place: "N4",
            keywords: ["수업"]
        )
        return AcademicIndexSnapshot(owner: owner, term: term, events: [event], expiresAt: expiresAt)
    }
}

private final class RaceBox: @unchecked Sendable {
    var context: AcademicIndexContextSnapshot
    init(context: AcademicIndexContextSnapshot) { self.context = context }
}

private final class ClockBox: @unchecked Sendable {
    var now: Date
    init(now: Date) { self.now = now }
}

@available(iOS 27.0, *)
private actor MockSpotlightBackend: SpotlightIndexBackend {
    struct Counts {
        var deleteEvents = 0
        var deleteCalendars = 0
        var deleteAll = 0
        var indexCalls = 0
    }

    private struct MockError: Error {}
    private var failDeleteEvents = false
    private var counters = Counts()
    private var calendarExpiration: Date?
    private let onDeleteAll: (@Sendable () -> Void)?
    private let onIndex: (@Sendable () -> Void)?

    init(onDeleteAll: (@Sendable () -> Void)? = nil, onIndex: (@Sendable () -> Void)? = nil) {
        self.onDeleteAll = onDeleteAll
        self.onIndex = onIndex
    }

    func setFailDeleteEvents(_ fail: Bool) { failDeleteEvents = fail }
    func counts() -> Counts { counters }
    func lastCalendarExpiration() -> Date? { calendarExpiration }

    func deleteEvents() async throws {
        counters.deleteEvents += 1
        if failDeleteEvents { throw MockError() }
    }

    func deleteCalendars() async throws {
        counters.deleteCalendars += 1
    }

    func deleteAllItems() async throws {
        counters.deleteAll += 1
        onDeleteAll?()
    }

    func index(calendars: [AcademicCalendarEntity], events: [AcademicCalendarEventEntity], calendarExpiration: Date) async throws {
        counters.indexCalls += 1
        self.calendarExpiration = calendarExpiration
        onIndex?()
    }
}

extension AcademicIntentTests {
    @MainActor
    func testConnectionSheetLayout() async throws {
        let host = UIHostingController(rootView: SiriConnectionSheet())
        let size = CGSize(width: 390, height: 488)
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let window = UIWindow(windowScene: scene)
        window.frame = CGRect(origin: .zero, size: size)
        window.rootViewController = host
        window.isHidden = false
        defer { window.isHidden = true }
        var previous: Data?
        for (name, delay) in [("Lens", 220_000_000), ("Wave", 2_500_000_000)] {
            try await Task.sleep(nanoseconds: UInt64(delay))
            host.view.layoutIfNeeded()
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1
            let image = UIGraphicsImageRenderer(size: size, format: format).image { _ in
                XCTAssertTrue(host.view.drawHierarchy(in: CGRect(origin: .zero, size: size), afterScreenUpdates: true))
            }
            let data = try XCTUnwrap(image.pngData())
            XCTAssertGreaterThan(data.count, 10_000)
            if !UIAccessibility.isReduceMotionEnabled { XCTAssertNotEqual(previous, data) }
            previous = data
            let attachment = XCTAttachment(image: image)
            attachment.name = "SiriConnectionSheet-\(name)"
            attachment.lifetime = .keepAlways
            add(attachment)
        }
    }
}
