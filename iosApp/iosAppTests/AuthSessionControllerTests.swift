import Foundation
import Shared
import XCTest
@testable import kw_klas_plus

@MainActor
final class AuthSessionControllerTests: XCTestCase {
    func testGateCancellationPreventsPendingAndRepeatedStartup() async {
        let controller = makeController(networkPath: FakeNetworkPathChecker(satisfied: false))
        controller.start()
        controller.cancelStartup()
        controller.start()
        await Task.yield()
        await Task.yield()
        XCTAssertEqual(controller.phase, .checkingNetwork)
    }

    func testDemoSessionRestoresUntilExplicitLogout() {
        let suite = "com.icecream.kwklasplus.test.demo.restore.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let first = IosAuthRuntime.companion.createForTests(defaults: defaults, secureStore: DemoSecureStore())
        first.endDemo()
        XCTAssertTrue(first.beginDemo(accountId: "0000000000", password: "KlasplusDemo!123"))
        DemoSession.shared.end()
        let restarted = IosAuthRuntime.companion.createForTests(defaults: defaults, secureStore: DemoSecureStore())
        XCTAssertTrue(restarted.restoreDemo())
        XCTAssertTrue(DemoSession.shared.active)
        XCTAssertEqual(restarted.dependencies.stringPreference(key: "kwID"), "0000000000")
        restarted.endDemo()
        XCTAssertFalse(first.restoreDemo())
    }

    func testDemoLoginPreservesRealPreferencesAndLogoutRestoresDependencies() async {
        let suite = "com.icecream.kwklasplus.test.demo.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.set("2020123456", forKey: "kwID")
        defaults.set("not_started", forKey: "login_funnel_status")
        let runtime = IosAuthRuntime.companion.createForTests(defaults: defaults, secureStore: DemoSecureStore())
        defer {
            runtime.endDemo()
            defaults.removePersistentDomain(forName: suite)
        }
        let controller = AuthSessionController(authRuntime: runtime, networkPath: FakeNetworkPathChecker(satisfied: false))
        controller.loginState.studentId = "0000000000"
        controller.loginState.password = "KlasplusDemo!123"
        controller.submitLogin()
        await waitUntil { controller.phase == .authenticated }
        XCTAssertEqual(controller.phase, .authenticated)
        XCTAssertTrue(DemoSession.shared.active)
        XCTAssertTrue(controller.loginState.password.isEmpty)
        XCTAssertEqual(runtime.dependencies.stringPreference(key: "kwID"), "0000000000")
        XCTAssertEqual(defaults.string(forKey: "kwID"), "2020123456")
        XCTAssertEqual(defaults.string(forKey: "login_funnel_status"), "not_started")
        controller.handleHomeLogout()
        XCTAssertFalse(DemoSession.shared.active)
        XCTAssertEqual(runtime.dependencies.stringPreference(key: "kwID"), "2020123456")
        XCTAssertEqual(controller.phase, .needsCredentials)
    }

    func testWrongDemoPasswordDoesNotBeginRealAuthentication() {
        DemoSession.shared.end()
        let store = FakeFunnelStatusStore(value: "not_started")
        let controller = makeController(networkPath: FakeNetworkPathChecker(satisfied: false), funnelStatusStore: store)
        controller.loginState.studentId = "0000000000"
        controller.loginState.password = "wrong"
        controller.submitLogin()
        XCTAssertFalse(DemoSession.shared.active)
        XCTAssertEqual(store.read(), "not_started")
        XCTAssertEqual(controller.loginState.password, "wrong")
        XCTAssertNotNil(controller.loginState.error)
    }

    func testAuthenticationRequiresOnlyAgreementsRegardlessOfRetainedPin() {
        for hasPin in [true, false] {
            let store = FakeFunnelStatusStore(value: "authenticating")
            let controller = makeController(networkPath: FakeNetworkPathChecker(satisfied: true), funnelStatusStore: store, hasAppLockPassword: { hasPin })
            controller.enterAuthenticated(initialDelayMillis: 0)
            XCTAssertEqual(controller.loginState.step, .agreements)
            XCTAssertEqual(controller.phase, .setup)
            controller.finishFunnel()
            XCTAssertEqual(store.read(), "setup")
            controller.continueFunnel()
            XCTAssertEqual(controller.loginState.step, .complete)
            controller.continueFunnel()
            XCTAssertEqual(store.read(), "setup")
            controller.finishFunnel()
            XCTAssertEqual(store.read(), "complete")
            XCTAssertEqual(controller.phase, .authenticated)
        }
    }

    func testInterruptedSetupResumesAgreementsWithoutOptionalSteps() {
        let store = FakeFunnelStatusStore(value: "setup")
        let controller = makeController(networkPath: FakeNetworkPathChecker(satisfied: true), funnelStatusStore: store)
        controller.enterAuthenticated(initialDelayMillis: 0)
        controller.backFunnel()
        XCTAssertEqual(controller.loginState.step, .agreements)
        XCTAssertEqual(controller.phase, .setup)
    }

    func testLegacySetupCanCompleteWithoutSeparateConsent() {
        let store = FakeFunnelStatusStore(value: "setup")
        let controller = makeController(networkPath: FakeNetworkPathChecker(satisfied: true), funnelStatusStore: store)
        controller.enterAuthenticated(initialDelayMillis: 0)

        controller.finishFunnel()
        XCTAssertEqual(store.read(), "setup")
        controller.continueFunnel()
        controller.finishFunnel()

        XCTAssertEqual(store.read(), "complete")
        XCTAssertEqual(controller.phase, .authenticated)
    }

    func testBackFromPasswordStillReturnsToStudentId() {
        let controller = makeController(networkPath: FakeNetworkPathChecker(satisfied: true))
        controller.loginState.step = .password
        controller.backFunnel()
        XCTAssertEqual(controller.loginState.step, .studentId)
        controller.beginFunnelFromOnboarding()
        controller.backFunnel()
        XCTAssertTrue(controller.loginState.onboardingVisible)
    }

    func testCompletedStudentIdDoesNotAutoAdvanceAgainAfterBack() {
        let controller = makeController(networkPath: FakeNetworkPathChecker(satisfied: true))
        controller.loginState.onboardingVisible = false
        controller.updateStudentId("202012345")
        controller.updateStudentId("2020123456")
        XCTAssertEqual(controller.loginState.step, .password)
        XCTAssertNil(controller.loginState.error)

        controller.backFunnel()
        controller.updateStudentId("2020123456")
        XCTAssertEqual(controller.loginState.step, .studentId)
        XCTAssertNil(controller.loginState.error)
    }

    func testInterruptedManualLoginReturnsToPasswordBeforeHome() async {
        let suite = "com.icecream.kwklasplus.test.auth.funnel.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.set("authenticating", forKey: "login_funnel_status")
        defer { defaults.removePersistentDomain(forName: suite) }
        let controller = AuthSessionController(
            authRuntime: IosAuthRuntime.companion.create(defaults: defaults),
            networkPath: FakeNetworkPathChecker(satisfied: true)
        )

        controller.start()
        await waitUntil { controller.phase == .needsCredentials }

        XCTAssertEqual(controller.loginState.step, .password)
        XCTAssertFalse(controller.loginState.onboardingVisible)
    }

    func testFunnelCannotFinishBeforeAuthentication() {
        let controller = makeController(networkPath: FakeNetworkPathChecker(satisfied: true))
        controller.loginState.step = .complete

        controller.finishFunnel()

        XCTAssertEqual(controller.phase, .checkingNetwork)
        XCTAssertNotNil(controller.toastMessage)
    }

    func testFailedLibraryStorageKeepsSetupStepAndShowsError() async {
        let store = FakeFunnelStatusStore(value: "authenticating")
        let controller = makeController(
            networkPath: FakeNetworkPathChecker(satisfied: true),
            funnelStatusStore: store,
            saveLibraryCredentials: { _, _, _, onResult in onResult(false) }
        )
        controller.enterAuthenticated(initialDelayMillis: 0)
        controller.loginState.studentId = "2020123456"
        controller.loginState.libraryPhone = "01012345678"
        controller.loginState.libraryPassword = "lib-pass"
        controller.loginState.step = .library

        controller.saveLibrary()
        await waitUntil { controller.loginState.error != nil }

        XCTAssertEqual(controller.phase, .setup)
        XCTAssertEqual(controller.loginState.step, .library)
        XCTAssertEqual(controller.loginState.libraryPassword, "lib-pass")
        XCTAssertEqual(store.read(), "setup")
    }

    func testFailedAuthenticatingStatusWriteKeepsLoginBeforeCredentialPreparation() {
        let store = FakeFunnelStatusStore(rejectedValues: ["authenticating"])
        let controller = makeController(
            networkPath: FakeNetworkPathChecker(satisfied: true),
            funnelStatusStore: store
        )
        controller.loginState.studentId = "2020123456"
        controller.loginState.password = "secret"
        controller.loginState.step = .password

        controller.submitLogin()

        XCTAssertEqual(controller.phase, .checkingNetwork)
        XCTAssertEqual(controller.loginState.step, .password)
        XCTAssertEqual(controller.loginState.password, "secret")
        XCTAssertNil(controller.loginState.error)
        XCTAssertEqual(controller.loginFailureNotice?.title, "로그인하지 못했어요")
        XCTAssertNil(store.read())
    }

    func testFailedSetupStatusWriteBlocksHome() {
        let store = FakeFunnelStatusStore(value: "authenticating", rejectedValues: ["setup"])
        let controller = makeController(
            networkPath: FakeNetworkPathChecker(satisfied: true),
            funnelStatusStore: store
        )

        controller.loginState.password = "volatile-input"
        controller.enterAuthenticated(initialDelayMillis: 0)

        XCTAssertEqual(controller.phase, .blocked(.storageFailure))
        XCTAssertTrue(controller.loginState.password.isEmpty)
        XCTAssertEqual(store.read(), "authenticating")
    }

    func testFailedCompleteStatusWriteKeepsSetupScreen() {
        let store = FakeFunnelStatusStore(value: "authenticating", rejectedValues: ["complete"])
        let controller = makeController(
            networkPath: FakeNetworkPathChecker(satisfied: true),
            funnelStatusStore: store
        )
        controller.enterAuthenticated(initialDelayMillis: 0)
        XCTAssertEqual(controller.phase, .setup)
        XCTAssertEqual(controller.loginState.step, .agreements)
        controller.continueFunnel()

        controller.finishFunnel()

        XCTAssertEqual(controller.phase, .setup)
        XCTAssertEqual(store.read(), "setup")
        XCTAssertNotNil(controller.toastMessage)
    }

    func testStaleSetupStatusBlocksCompletionWithFeedback() {
        let store = FakeFunnelStatusStore(value: "authenticating")
        let controller = makeController(
            networkPath: FakeNetworkPathChecker(satisfied: true),
            funnelStatusStore: store
        )
        controller.enterAuthenticated(initialDelayMillis: 0)
        controller.loginState.step = .complete
        XCTAssertTrue(store.write("not_started"))

        controller.finishFunnel()

        XCTAssertEqual(controller.phase, .setup)
        XCTAssertEqual(store.read(), "not_started")
        XCTAssertNotNil(controller.toastMessage)
    }

    func testFailedLegacyMigrationStatusWriteBlocksHome() {
        let store = FakeFunnelStatusStore(rejectedValues: ["complete"])
        let controller = makeController(
            networkPath: FakeNetworkPathChecker(satisfied: true),
            funnelStatusStore: store
        )

        controller.enterAuthenticated(initialDelayMillis: 0)

        XCTAssertEqual(controller.phase, .blocked(.storageFailure))
    }

    func testPersistedStatusAdvancesFromAuthenticationThroughCompletion() {
        let suite = "com.icecream.kwklasplus.test.auth.status.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        defer { defaults.removePersistentDomain(forName: suite) }
        defaults.set("authenticating", forKey: "login_funnel_status")
        let controller = AuthSessionController(
            authRuntime: IosAuthRuntime.companion.create(defaults: defaults),
            networkPath: FakeNetworkPathChecker(satisfied: true)
        )

        controller.enterAuthenticated(initialDelayMillis: 0)
        XCTAssertEqual(controller.phase, .setup)
        XCTAssertEqual(defaults.string(forKey: "login_funnel_status"), "setup")

        controller.continueFunnel()
        controller.finishFunnel()

        XCTAssertEqual(controller.phase, .authenticated)
        XCTAssertEqual(defaults.string(forKey: "login_funnel_status"), "complete")
    }

    func testStartStaysInCheckingPhaseUntilNetworkProbeCompletes() async {
        let checker = ControlledNetworkPathChecker()
        let controller = makeController(networkPath: checker)

        controller.start()
        XCTAssertEqual(controller.phase, .checkingNetwork)

        checker.complete(with: false)
        await waitUntil { controller.phase == .blocked(.noNetwork) }
    }

    func testStartBlocksWhenNetworkUnsatisfied() async {
        let checker = FakeNetworkPathChecker(satisfied: false)
        let controller = makeController(networkPath: checker)

        controller.start()
        await waitUntil { controller.phase == .blocked(.noNetwork) }

        XCTAssertEqual(controller.phase, .blocked(.noNetwork))
    }

    func testStartBootstrapsWhenNetworkSatisfied() async {
        let checker = FakeNetworkPathChecker(satisfied: true)
        let controller = makeController(networkPath: checker)

        controller.start()
        await waitUntil {
            switch controller.phase {
            case .needsCredentials, .authenticating, .authenticated:
                return true
            default:
                return false
            }
        }

        if case .blocked = controller.phase {
            XCTFail("phase=\(controller.phase)")
        }
    }

    func testStartPrefillsRetainedAccountIdWithoutPassword() async {
        let suite = "com.icecream.kwklasplus.test.auth.prefill.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        defaults.set("2020123456", forKey: "kwID")
        defer { defaults.removePersistentDomain(forName: suite) }

        let keychain = IosKeychainSecureStore(
            service: "com.icecream.kwklasplus.test.auth.prefill.keychain.\(UUID().uuidString)"
        )
        let controller = AuthSessionController(
            authRuntime: IosAuthRuntime.companion.createForTests(defaults: defaults, secureStore: keychain),
            networkPath: FakeNetworkPathChecker(satisfied: true)
        )

        controller.start()
        await waitUntil { controller.phase == .needsCredentials }

        XCTAssertEqual(controller.phase, .needsCredentials)
        XCTAssertEqual(controller.loginState.studentId, "2020123456")
        XCTAssertEqual(controller.loginState.password, "")
        XCTAssertFalse(controller.loginState.onboardingVisible)
    }

    func testFeedPublishesRestoredTokenBeforeRequestAndReportsSameTokenOnFailure() async {
        let suite = UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        let keychain = IosKeychainSecureStore(service: suite)
        let runtime = IosAuthRuntime.companion.createForTests(defaults: defaults, secureStore: keychain)
        defer {
            keychain.removeNow(key: .sessionToken)
            defaults.removePersistentDomain(forName: suite)
        }
        defaults.set("2026,1", forKey: "yearHakgi")
        let observed = expectation(description: "session observed")
        runtime.observeSessionToken(token: "replacement") { _ in observed.fulfill() }
        await fulfillment(of: [observed], timeout: 5)
        let home = IosHomeRuntime.companion.create(dependencies: runtime.dependencies)
        let completed = expectation(description: "feed failed before network")
        var restored: String?
        home.refreshFeed(yearHakgi: "2026,1", userAgent: "", onSession: { token in
            restored = token.reveal()
        }) { status, _, requestToken in
            XCTAssertEqual(status, "FAILED")
            XCTAssertEqual(restored, "replacement")
            XCTAssertEqual(requestToken?.reveal(), restored)
            completed.fulfill()
        }
        await fulfillment(of: [completed], timeout: 5)
    }

    func testHomeAdoptsReplacementOnForegroundAndWhileAwaitingExpiryConfirmation() async {
        let suite = UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        let keychain = IosKeychainSecureStore(service: suite)
        let runtime = IosAuthRuntime.companion.createForTests(defaults: defaults, secureStore: keychain)
        let home = HomeCoordinator(authRuntime: runtime, onLogout: {})
        defer {
            home.dispose()
            keychain.removeNow(key: .sessionToken)
            defaults.removePersistentDomain(forName: suite)
        }
        home.handleBootstrap(HomeBootstrapResultReady(
            sessionToken: SecretValue.companion.of(value: "first"),
            yearHakgi: "2026,1", yearHakgiListJoined: "2026,1",
            timetableJson: "{}", deadlineJson: "[]", promptYearHakgiChange: false
        ))
        let feedVersion = home.deadlineInjectionVersion
        home.applyForegroundSession(SecretValue.companion.of(value: "first"))
        XCTAssertEqual(home.deadlineInjectionVersion, feedVersion)
        home.switchToTab("menu")
        let second = SecretValue.companion.of(value: "second")
        let observed = expectation(description: "session replaced")
        runtime.observeSessionToken(token: "second") { result in
            XCTAssertTrue(result is SessionResultActive)
            observed.fulfill()
        }
        await fulfillment(of: [observed], timeout: 5)
        home.onForeground()
        await waitUntil { home.sessionToken?.reveal() == "second" }
        home.handleRefresh(HomeBootstrapResultSessionExpired(requestToken: second))
        await waitUntil { home.bootstrapPhase == .sessionExpired }
        keychain.writeNow(key: .sessionToken, value: SecretValue.companion.of(value: "third"))
        home.confirmSessionExpiry { XCTFail("새 세션으로 재로그인을 시도함") }
        await waitUntil { home.bootstrapPhase == .ready && home.sessionToken?.reveal() == "third" }
        XCTAssertEqual(keychain.readNow(key: .sessionToken)?.reveal(), "third")
    }

    func testHomeSessionExpiredClearsSessionBeforeReturningToLogin() async {
        let suite = "com.icecream.kwklasplus.test.auth.expired.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        defer { defaults.removePersistentDomain(forName: suite) }
        let keychain = IosKeychainSecureStore(
            service: "com.icecream.kwklasplus.test.auth.expired.keychain.\(UUID().uuidString)"
        )
        let runtime = IosAuthRuntime.companion.createForTests(defaults: defaults, secureStore: keychain)
        let observed = expectation(description: "session observed")
        runtime.observeSessionToken(token: "session-expired") { result in
            XCTAssertTrue(result is SessionResultActive)
            observed.fulfill()
        }
        await fulfillment(of: [observed], timeout: 5)

        let controller = AuthSessionController(
            authRuntime: runtime,
            networkPath: FakeNetworkPathChecker(satisfied: false)
        )
        let home = HomeCoordinator(authRuntime: runtime, onLogout: {})
        defer { home.dispose() }
        home.handleBootstrap(HomeBootstrapResultSessionExpired(requestToken: SecretValue.companion.of(value: "session-expired")))
        await waitUntil { home.bootstrapPhase == .sessionExpired }
        home.confirmSessionExpiry { controller.handleHomeSessionExpired() }
        await waitUntil { controller.phase == .needsCredentials }

        XCTAssertEqual(controller.phase, .needsCredentials)
        let restored = expectation(description: "session expired")
        runtime.restoreSession { result in
            XCTAssertFalse(result is SessionResultActive)
            restored.fulfill()
        }
        await fulfillment(of: [restored], timeout: 5)
        let removed = expectation(description: "remove test session")
        keychain.remove(key: SecureKey.sessionToken) { error in
            XCTAssertNil(error)
            removed.fulfill()
        }
        await fulfillment(of: [removed], timeout: 5)
    }

    private func makeController(
        networkPath: NetworkPathChecking,
        funnelStatusStore: FunnelStatusStoring? = nil,
        saveLibraryCredentials: ((String, String, String, @escaping (Bool) -> Void) -> Void)? = nil,
        hasAppLockPassword: @escaping () -> Bool = { false }
    ) -> AuthSessionController {
        let suite = "com.icecream.kwklasplus.test.auth.network.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        return AuthSessionController(
            authRuntime: IosAuthRuntime.companion.create(defaults: defaults),
            networkPath: networkPath,
            funnelStatusStore: funnelStatusStore,
            saveLibraryCredentials: saveLibraryCredentials,
            hasAppLockPassword: hasAppLockPassword
        )
    }

    private func waitUntil(
        timeout: TimeInterval = 3,
        predicate: @escaping () -> Bool,
        file: StaticString = #filePath,
        line: UInt = #line
    ) async {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if predicate() { return }
            try? await Task.sleep(nanoseconds: 20_000_000)
        }
        XCTAssertTrue(predicate(), "waitUntil timed out", file: file, line: line)
    }
}

private final class FakeFunnelStatusStore: FunnelStatusStoring {
    private var value: String?
    private let rejectedValues: Set<String>

    init(value: String? = nil, rejectedValues: Set<String> = []) {
        self.value = value
        self.rejectedValues = rejectedValues
    }

    func read() -> String? { value }

    func write(_ value: String) -> Bool {
        guard !rejectedValues.contains(value) else { return false }
        self.value = value
        return read() == value
    }
}

private final class ControlledNetworkPathChecker: NetworkPathChecking {
    private let result = AsyncStream<Bool>.makeStream(bufferingPolicy: .bufferingNewest(1))

    func isSatisfied() async -> Bool {
        var iterator = result.stream.makeAsyncIterator()
        return await iterator.next() ?? false
    }

    func complete(with satisfied: Bool) {
        result.continuation.yield(satisfied)
        result.continuation.finish()
    }
}

private final class FakeNetworkPathChecker: NetworkPathChecking, @unchecked Sendable {
    let satisfied: Bool

    init(satisfied: Bool) {
        self.satisfied = satisfied
    }

    func isSatisfied() async -> Bool { satisfied }
}
