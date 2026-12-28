import Shared
import SwiftUI
import UIKit

@MainActor
final class AppLockController: ObservableObject {
    enum Mode: String, Identifiable {
        case unlock
        case set
        case change
        case verify

        var id: String { rawValue }
    }

    @Published var mode: Mode?
    @Published private(set) var title = ""
    @Published private(set) var description = ""
    @Published private(set) var enteredDigits = 0
    @Published private(set) var biometricVisible = false
    @Published var toastMessage: String?
    var isLibraryQrExempt = false

    let store: IosAppLockStore

    private let policy = AppLockPolicy()
    private let canUseBiometrics: () -> Bool
    private let isAppInBackgroundOverride: (() -> Bool)?
    private let authenticateBiometrics: (BiometricPurpose, String?) async -> PlatformActionResult
    private var input = ""
    private var firstNewPassword: String?
    private var oldPasswordVerified = false
    private var disabling = false
    private var settingsCompletion: ((Bool) -> Void)?
    private var toastTask: Task<Void, Never>?
    private var didAutoPromptBiometric = false
    private var isBiometricPromptActive = false
    private var backgroundSince: ContinuousClock.Instant?
    private var passwordUpdate: Task<Void, Never>?
    private var updatingPassword: Bool { passwordUpdate != nil }
    private var backgroundLockTask: Task<Void, Never>?
    private let backgroundLockDelayNanos: UInt64

    init(
        store: IosAppLockStore,
        canUseBiometrics: @escaping () -> Bool = { IosBiometricAvailability.canAuthenticate() },
        isAppInBackground: (() -> Bool)? = nil,
        backgroundLockDelayNanos: UInt64 = UInt64(AppLockPolicy.companion.BACKGROUND_LOCK_DELAY_MS) * 1_000_000,
        authenticateBiometrics: ((BiometricPurpose, String?) async -> PlatformActionResult)? = nil
    ) {
        self.store = store
        self.canUseBiometrics = canUseBiometrics
        self.isAppInBackgroundOverride = isAppInBackground
        self.backgroundLockDelayNanos = backgroundLockDelayNanos
        let biometrics = IosBiometrics()
        self.authenticateBiometrics = authenticateBiometrics ?? { purpose, reason in
            await biometrics.authenticate(purpose: purpose, localizedReason: reason)
        }
    }

    var canCancel: Bool { mode != .unlock }

    private func isProcessInBackground() -> Bool {
        isAppInBackgroundOverride?() ?? (UIApplication.shared.applicationState == .background)
    }

    func reconcileBackgroundLock() {
        backgroundLockTask?.cancel()
        backgroundLockTask = nil
        if let start = backgroundSince, start.duration(to: .now) >= .nanoseconds(backgroundLockDelayNanos) {
            lockAfterBackground()
        }
        backgroundSince = nil
    }

    func handleScenePhase(_ phase: ScenePhase) {
        switch phase {
        case .background:
            guard !isBiometricPromptActive, isProcessInBackground() else { return }
            if backgroundSince == nil { backgroundSince = .now }
            scheduleBackgroundLock()
        case .active:
            reconcileBackgroundLock()
            guard !isBiometricPromptActive, !isLibraryQrExempt else { return }
            requestUnlockIfNeeded()
        default:
            break
        }
    }

    private func lockAfterBackground() {
        store.isUnlocked = policy.reduce(
            state: store.currentState(),
            event: AppLockEventEnteredBackground.shared
        ).unlocked
        if (mode == .set || mode == .change || mode == .verify) && !store.isUnlocked {
            oldPasswordVerified = false
            firstNewPassword = nil
            clearInput()
            finishSettings(success: false)
        }
    }

    private func scheduleBackgroundLock() {
        backgroundLockTask?.cancel()
        backgroundLockTask = Task { @MainActor in
            do {
                if backgroundLockDelayNanos > 0 {
                    try await Task.sleep(nanoseconds: backgroundLockDelayNanos)
                } else if Task.isCancelled {
                    return
                }
                guard !isBiometricPromptActive, isProcessInBackground() else { return }
                lockAfterBackground()
                backgroundSince = nil
            } catch {
                return
            }
        }
    }

    func requestUnlockIfNeeded() {
        let exempt = mode != nil || isLibraryQrExempt
        if policy.shouldRequestUnlock(state: store.currentState(), isExemptHost: exempt) {
            present(.unlock, disabling: false, completion: nil)
        }
    }

    func dismissUnlockCover() {
        guard mode == .unlock else { return }
        mode = nil
        didAutoPromptBiometric = false
    }

    func presentUnlock(completion: @escaping (Bool) -> Void) {
        if !store.isEnabled() || store.isUnlocked {
            completion(true)
            return
        }
        present(.unlock, disabling: false, completion: completion)
    }

    private func existingPin() -> Bool? {
        let state = store.passwordState()
        if state == .present { return true }
        if state == .absent && !store.isEnabled() { return false }
        ToastBanner.show("앱 잠금 정보를 확인하지 못했어요. 잠시 후 다시 시도해 주세요.")
        return nil
    }

    func presentPasswordSetup(completion: @escaping (Bool) -> Void) {
        guard let exists = existingPin() else { completion(false); return }
        present(exists ? .change : .set, disabling: false, completion: completion)
    }

    func presentContextualPasswordSetup(completion: @escaping (Bool) -> Void) {
        guard let exists = existingPin() else { completion(false); return }
        guard exists else {
            present(.set, disabling: false, completion: completion)
            return
        }
        present(.verify, disabling: false) { [weak self] success in
            guard let self, success else { completion(false); return }
            guard self.store.trySetEnabled(enabled: true) else { completion(false); return }
            self.store.isUnlocked = true
            completion(true)
        }
    }

    func presentOnboardingPasswordSetup(completion: @escaping (Bool) -> Void) {
        guard let exists = existingPin() else { completion(false); return }
        if exists {
            completion(true)
            return
        }
        guard !store.isEnabled() else {
            completion(false)
            return
        }
        present(.set, disabling: false, completion: completion)
    }

    func presentVerifyToDisable(completion: @escaping (Bool) -> Void) {
        present(.verify, disabling: true, completion: completion)
    }

    func cancel() {
        guard !updatingPassword, canCancel else { return }
        finishSettings(success: false)
    }

    func appendDigit(_ digit: Int) {
        guard !updatingPassword, input.count < LockScreenMetrics.pinLength else { return }
        input.append(String(digit))
        enteredDigits = input.count
        if input.count == LockScreenMetrics.pinLength {
            confirmInput()
        }
    }

    func deleteDigit() {
        guard !updatingPassword, !input.isEmpty else { return }
        input.removeLast()
        enteredDigits = input.count
    }

    func promptUnlockBiometricIfNeeded() {
        guard mode == .unlock, biometricVisible, !didAutoPromptBiometric else { return }
        didAutoPromptBiometric = true
        Task {
            guard mode == .unlock, !NoticePresentation.shared.isReading else {
                didAutoPromptBiometric = false
                return
            }
            await authenticateUnlock()
        }
    }

    func requestUnlockBiometric() {
        Task { await authenticateUnlock() }
    }

    func authenticateEnableBiometrics() async -> PlatformActionResult {
        guard !isBiometricPromptActive else { return PlatformActionResultCancelled() }
        return await runBiometricPrompt { await authenticateBiometrics(.enableBiometrics, nil) }
    }

    private func present(_ mode: Mode, disabling: Bool, completion: ((Bool) -> Void)?) {
        passwordUpdate?.cancel()
        passwordUpdate = nil
        self.disabling = disabling
        settingsCompletion = completion
        firstNewPassword = nil
        oldPasswordVerified = false
        didAutoPromptBiometric = false
        self.mode = mode
        refreshChrome()
    }

    private func refreshChrome() {
        switch mode {
        case .unlock:
            title = "앱 잠금"
            description = "비밀번호 6자리를 입력해주세요."
            biometricVisible = store.isBiometricEnabled() && canUseBiometrics()
        case .set:
            title = "비밀번호 설정"
            description = firstNewPassword == nil
                ? "새로운 비밀번호 6자리를 입력해주세요."
                : "다시 한번 입력해주세요."
            biometricVisible = false
        case .change:
            title = "비밀번호 변경"
            if !oldPasswordVerified {
                description = "현재 비밀번호를 입력해주세요."
            } else if firstNewPassword == nil {
                description = "새로운 비밀번호 6자리를 입력해주세요."
            } else {
                description = "다시 한번 입력해주세요."
            }
            biometricVisible = false
        case .verify:
            title = "비밀번호 확인"
            description = "기존 비밀번호를 입력해주세요."
            biometricVisible = false
        case nil:
            title = ""
            description = ""
            biometricVisible = false
        }
        clearInput()
    }

    private func confirmInput() {
        guard input.count == LockScreenMetrics.pinLength else {
            showToast("비밀번호 6자리를 입력해주세요.")
            return
        }
        switch mode {
        case .unlock:
            verifyUnlock(input)
        case .set:
            setPassword(input)
        case .change:
            changePassword(input)
        case .verify:
            verifyExisting(input)
        case nil:
            break
        }
    }

    private func verifyUnlock(_ value: String) {
        if store.verifyPassword(input: value) {
            unlockSuccess()
        } else {
            showToast("비밀번호가 일치하지 않습니다.")
            clearInput()
        }
    }

    private func setPassword(_ value: String) {
        if firstNewPassword == nil {
            firstNewPassword = value
            refreshChrome()
            return
        }
        if value != firstNewPassword {
            showToast("비밀번호가 일치하지 않습니다. 처음부터 다시 시도해주세요.")
            firstNewPassword = nil
            refreshChrome()
            return
        }
        guard store.tryCreatePassword(password: value) else {
            showToast("앱 잠금 설정을 저장하지 못했어요.")
            firstNewPassword = nil
            refreshChrome()
            return
        }
        guard store.trySetEnabled(enabled: true) else {
            finishSettings(success: false)
            ToastBanner.show("앱 잠금을 켜지 못했어요. 설정에서 저장한 비밀번호를 확인해 주세요.")
            return
        }
        firstNewPassword = nil
        store.isUnlocked = true
        showToast("비밀번호가 설정되었습니다.")
        passwordUpdate = Task { await completePasswordUpdate() }
    }

    private func changePassword(_ value: String) {
        if !oldPasswordVerified {
            if store.verifyPassword(input: value) {
                oldPasswordVerified = true
                refreshChrome()
            } else {
                showToast("현재 비밀번호가 일치하지 않습니다.")
                clearInput()
            }
            return
        }
        if firstNewPassword == nil {
            firstNewPassword = value
            refreshChrome()
            return
        }
        if value != firstNewPassword {
            showToast("비밀번호가 일치하지 않습니다. 새로운 비밀번호부터 다시 입력해주세요.")
            firstNewPassword = nil
            refreshChrome()
            return
        }
        guard store.trySavePassword(password: value) else {
            showToast("앱 잠금 설정을 저장하지 못했어요.")
            firstNewPassword = nil
            refreshChrome()
            return
        }
        oldPasswordVerified = false
        firstNewPassword = nil
        showToast("비밀번호가 변경되었습니다.")
        passwordUpdate = Task { await completePasswordUpdate() }
    }

    private func verifyExisting(_ value: String) {
        if store.verifyPassword(input: value) {
            if disabling {
                guard store.trySetEnabled(enabled: false) else {
                    showToast("앱 잠금 설정을 변경하지 못했어요.")
                    clearInput()
                    return
                }
            }
            finishSettings(success: true)
        } else {
            showToast("비밀번호가 일치하지 않습니다.")
            clearInput()
        }
    }

    private func completePasswordUpdate() async {
        guard !Task.isCancelled, mode == .set || mode == .change else { return }
        if canUseBiometrics() {
            let result = await runBiometricPrompt {
                await authenticateBiometrics(
                    .enableBiometrics,
                    "생체인증을 사용하려면 인증이 필요합니다."
                )
            }
            guard !Task.isCancelled, mode == .set || mode == .change else { return }
            if result is PlatformActionResultSuccess {
                store.setBiometricEnabled(enabled: true)
                showToast("생체인증이 활성화되었습니다.")
            }
        }
        finishSettings(success: true)
    }

    private func authenticateUnlock() async {
        guard mode == .unlock, !isBiometricPromptActive, !isLibraryQrExempt else { return }
        let result = await runBiometricPrompt { await authenticateBiometrics(.unlockApp, nil) }
        guard mode == .unlock, !isLibraryQrExempt else { return }
        if result is PlatformActionResultSuccess {
            unlockSuccess()
        }
    }

    private func runBiometricPrompt(
        _ body: () async -> PlatformActionResult
    ) async -> PlatformActionResult {
        isBiometricPromptActive = true
        defer { isBiometricPromptActive = false }
        return await body()
    }

    private(set) var coverVisible = false
    private var afterUnlockDismissal: ((Bool) -> Void)?
    private var afterCoverDismiss: (() -> Void)?

    func runAfterCoverDismiss(_ action: @escaping () -> Void) {
        if coverVisible {
            afterCoverDismiss = action
        } else {
            action()
        }
    }

    func coverDidAppear() { coverVisible = true }

    func coverDidDismiss() {
        coverVisible = false
        let onDismiss = afterCoverDismiss
        afterCoverDismiss = nil
        onDismiss?()
        guard mode == nil else { return }
        let completion = afterUnlockDismissal
        afterUnlockDismissal = nil
        completion?(store.isUnlocked)
    }

    private func unlockSuccess() {
        store.isUnlocked = true
        let completion = settingsCompletion
        settingsCompletion = nil
        mode = nil
        disabling = false
        if coverVisible {
            afterUnlockDismissal = completion
        } else {
            completion?(true)
        }
    }

    private func finishSettings(success: Bool) {
        passwordUpdate?.cancel()
        passwordUpdate = nil
        oldPasswordVerified = false
        firstNewPassword = nil
        let completion = settingsCompletion
        settingsCompletion = nil
        disabling = false
        mode = nil
        completion?(success)
    }

    private func clearInput() {
        input = ""
        enteredDigits = 0
    }

    func showToast(_ message: String) {
        toastMessage = message
        UIAccessibility.post(notification: .announcement, argument: message)
        toastTask?.cancel()
        toastTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 2_500_000_000)
            if toastMessage == message {
                toastMessage = nil
            }
        }
    }
}

enum AppLockCoverPolicy {
    static func coverMode(
        isSessionAuthenticated: Bool,
        isQrBypassActive: Bool,
        mode: AppLockController.Mode?,
        allowsOnboardingSetup: Bool = false
    ) -> AppLockController.Mode? {
        guard !isQrBypassActive else { return nil }
        if isSessionAuthenticated { return mode }
        if allowsOnboardingSetup, mode == .set || mode == .change { return mode }
        return nil
    }

    static func assignedMode(
        isQrBypassActive: Bool,
        current: AppLockController.Mode?,
        proposed: AppLockController.Mode?
    ) -> AppLockController.Mode? {
        if isQrBypassActive, proposed == nil {
            return current
        }
        return proposed
    }
}

enum LockScreenMetrics {
    static let pinLength = 6

    static func useTwoPane(width: CGFloat, height: CGFloat) -> Bool {
        let widthClass = AppWindowWidthClass.classify(width: width)
        return widthClass == .expanded || (widthClass == .medium && height < 600)
    }
}

struct ProtectedHomeContentModifier: ViewModifier {
    let isHidden: Bool

    func body(content: Content) -> some View {
        content
            .opacity(isHidden ? 0 : 1)
            .allowsHitTesting(!isHidden)
            .accessibilityHidden(isHidden)
            .overlay {
                if isHidden {
                    Color(uiColor: .systemBackground)
                        .ignoresSafeArea()
                        .accessibilityIdentifier("protected_home_cover")
                }
            }
    }
}

extension View {
    func protectedHomeContent(isHidden: Bool) -> some View {
        modifier(ProtectedHomeContentModifier(isHidden: isHidden))
    }
}
