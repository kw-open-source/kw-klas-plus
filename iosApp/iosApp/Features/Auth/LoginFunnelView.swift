import Shared
import SwiftUI
import UIKit

enum LoginFunnelStep: Int, Equatable {
    case studentId = 1
    case password
    case authenticating
    case library
    case appLock
    case notifications
    case agreements
    case complete

    var progress: Int {
        switch self {
        case .studentId: 1
        case .password, .authenticating: 2
        case .library: 3
        case .agreements: 3
        case .appLock: 4
        case .notifications: 5
        case .complete: 3
        }
    }
}

struct LoginFunnelView: View {
    @Binding var state: LoginUiState
    var onContinue: () -> Void
    var onBack: () -> Void
    var onSaveLibrary: () -> Void
    var onSkipLibrary: () -> Void
    var onOpenURL: (URL) -> Void
    var onFinish: () -> Void
    var onStudentIdChange: (String) -> Void
    var canReturnToOnboarding: Bool = false

    private struct NotificationAttempt: Identifiable { let id: Int64; let completed: Bool }
    @State private var notificationAttempt: NotificationAttempt?
    @EnvironmentObject private var appLock: AppLockController
    @State private var appLockEnabled = false
    @State private var deadlineNotificationsEnabled = false
    @State private var appLockBusy = false
    @State private var notificationBusy = false
    @ObservedObject private var notices = NoticeMessaging.shared
    @Environment(\.scenePhase) private var scenePhase
    @State private var showNoticeSettings = false
    @State private var showSiri = false
    @State private var siriEnabled = IosAcademicQueries.shared.enabled()
    @State private var notificationError = ""
    @State private var errorOffset: CGFloat = 0
    @State private var appLockReady = false
    @State private var hasAppLockPin = false

    private var canConfigureAppLock: Bool { appLockReady && !hasAppLockPin && !appLockEnabled }
    @State private var notificationReady = false
    @State private var showPassword = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @FocusState private var focusedField: Field?

    private enum Field { case studentId, password, libraryPassword, libraryPhone }

    private var displayedStep: LoginFunnelStep { state.step == .authenticating ? .password : state.step }

    private var isLoginInput: Bool { displayedStep == .studentId || displayedStep == .password }

    var body: some View {
        VStack(spacing: 0) {
            if state.step != .complete {
            HStack {
                if canNavigateBack {
                    backButton
                } else {
                    Color.clear.frame(width: 40, height: 40)
                }
                Spacer()
                HStack(spacing: 6) {
                    ForEach(1...3, id: \.self) { step in
                        Capsule().fill(step <= state.step.progress ? KlasTheme.onBackground : KlasTheme.outline.opacity(0.3))
                            .frame(width: 28, height: 3)
                    }
                }
                .accessibilityHidden(true)
                Spacer()
                Text("\(state.step.progress) / 3")
                    .font(.subheadline.monospacedDigit())
                    .foregroundStyle(KlasTheme.onSurfaceVariant)
            }

            }

            if state.step == .complete {
                Color.clear
            } else {
                GeometryReader { viewport in
                    ScrollView {
                        VStack(alignment: .leading, spacing: 0) {
                            if !isLoginInput { FunnelIllustration(symbol: artworkSymbol, plain: true) }
                            Group {
                                switch displayedStep {
                                case .studentId: studentIdContent
                                case .password: passwordContent
                                case .authenticating: passwordContent
                                case .library: libraryContent
                                case .agreements: agreementsContent
                                case .appLock: appLockContent
                                case .notifications: notificationsContent
                                case .complete: EmptyView()
                                }
                            }
                            .id(displayedStep)
                            .transition(.opacity.combined(with: .move(edge: .trailing)))
                            .padding(.horizontal, 4)
                            if isLoginInput {
                                Spacer(minLength: 12)
                                primaryAction.buttonStyle(.plain)
                                loginFooter.padding(.top, 12)
                            }
                        }
                        .padding(.top, isLoginInput && viewport.size.height < 420 ? 12 : 28)
                        .padding(.bottom, isLoginInput ? 0 : 40)
                        .frame(maxWidth: .infinity, minHeight: isLoginInput ? viewport.size.height : nil, alignment: .topLeading)
                    }
                    .scrollDismissesKeyboard(.interactively)
                }
            }

            if state.step != .complete && !isLoginInput {
                primaryAction.buttonStyle(.plain).padding(.top, 12)
                if state.step == .appLock || state.step == .notifications {
                    Button("지금은 건너뛰기", action: onContinue)
                        .disabled(notificationBusy || appLockBusy)
                        .font(.subheadline).padding(.top, 16).frame(maxWidth: .infinity)
                        .accessibilityIdentifier(state.step == .appLock ? "funnel_skip_app_lock" : "funnel_skip_notifications")
                }
                if state.step == .library {
                    Button("지금은 건너뛰기", action: onSkipLibrary)
                        .font(.subheadline)
                        .padding(.top, 16)
                        .frame(maxWidth: .infinity)
                        .accessibilityIdentifier("funnel_skip_library")
                }
            }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 16)
        .frame(maxWidth: 600)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background {
            if state.step != .complete {
                ZStack(alignment: .top) { KlasTheme.background.ignoresSafeArea(); FunnelGlow(login: true) }
            }
        }
        .overlay {
            if state.step == .complete { completeContent }
        }
        .foregroundStyle(KlasTheme.onBackground)
        .onChange(of: state.step) { step in
            if step == .authenticating {
                focusedField = nil
                showPassword = false
            }
        }
        .simultaneousGesture(
            DragGesture(minimumDistance: 24).onEnded { value in
                let horizontal = value.translation.width
                if canNavigateBack && value.startLocation.x <= 36 &&
                    horizontal > 80 && horizontal > abs(value.translation.height) * 1.5 {
                    onBack()
                }
            }
        )
        .task(id: state.step) {
            if state.step == .complete {
                do { try await Task.sleep(nanoseconds: 360_000_000) } catch { return }
                guard !Task.isCancelled, state.step == .complete else { return }
                onFinish()
                return
            }
            if state.step == .appLock || state.step == .agreements {
                appLockEnabled = appLock.store.isEnabled()
                hasAppLockPin = appLock.store.hasPassword()
                appLockReady = true
            }
            if state.step == .notifications || state.step == .agreements {
                refreshNotificationSettings()
            }
            try? await Task.sleep(nanoseconds: 180_000_000)
            guard !Task.isCancelled else { return }
            switch state.step {
            case .studentId: focusedField = .studentId
            case .password: focusedField = state.error == nil ? .password : nil
            default: focusedField = nil
            }
        }
        .onChange(of: scenePhase) { phase in
            if phase == .active && state.step == .agreements { refreshNotificationSettings() }
        }
        .sheet(isPresented: $showSiri) { SiriConnectionSheet() }
        .sheet(isPresented: $showNoticeSettings, onDismiss: refreshNotificationSettings) {
            NoticeSettingsView(enableOnEntry: true)
        }
        .sheet(item: $notificationAttempt, onDismiss: notificationSheetClosed) { attempt in
            DeadlineNotificationSettingsView(attempt: attempt.id, initiallyCompleted: attempt.completed) {
                guard state.step == .notifications || state.step == .agreements else { return }
                deadlineNotificationsEnabled = true
                if state.step == .notifications { onContinue() }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("login_form")
    }

    @ViewBuilder
    private var backButton: some View {
        if #available(iOS 26.0, *) {
            Button(action: onBack) {
                Image(systemName: "chevron.left")
                    .font(.subheadline.weight(.semibold))
                    .frame(width: 30, height: 30)
            }
            .buttonStyle(.glass)
            .buttonBorderShape(.circle)
            .controlSize(.small)
            .accessibilityLabel("이전 단계")
        } else {
            Button(action: onBack) {
                Image(systemName: "chevron.left")
                    .font(.subheadline.weight(.semibold))
                    .frame(width: 40, height: 40)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("이전 단계")
        }
    }

    private var primaryAction: some View {
        Button(action: primaryHandler) {
            HStack {
                if state.step == .authenticating { ProgressView() }
                Text(primaryTitle).font(.body.weight(.semibold))
            }
            .frame(maxWidth: .infinity, minHeight: 52)
            .foregroundStyle(canContinue ? KlasTheme.background : KlasTheme.onSurfaceVariant)
            .background(canContinue ? KlasTheme.onBackground : KlasTheme.surfaceVariant, in: Capsule())
            .contentShape(Capsule())
        }
        .tint(KlasTheme.primary)
        .disabled(!canContinue || notificationBusy || appLockBusy)
        .accessibilityIdentifier("login_submit")
    }

    private var loginFooter: some View {
        VStack(spacing: 0) {
            Text(loginTermsNoticeText)
                .tint(KlasTheme.primary)
                .environment(\.openURL, OpenURLAction { url in
                    focusedField = nil
                    onOpenURL(url)
                    return .handled
                })
                .accessibilityIdentifier(displayedStep == .password ? "password_terms_notice" : "student_id_terms_notice")
            Button {
                focusedField = nil
                onOpenURL(URL(string: "https://klasplus.yuntae.in/security")!)
            } label: {
                Label("로그인 정보는 학교 KLAS 서버로 직접 전달돼요.  ›", systemImage: "lock")
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        .font(.caption)
        .foregroundStyle(KlasTheme.onSurfaceVariant)
        .multilineTextAlignment(.center)
        .lineSpacing(2)
        .padding(.horizontal, 4)
        .fixedSize(horizontal: false, vertical: true)
    }

    private var loginTermsNoticeText: AttributedString {
        var text = AttributedString("로그인하면 이용약관 및 개인정보 처리방침에 동의하게 됩니다.")
        if let range = text.range(of: "이용약관") {
            text[range].link = KlasTheme.termsURL
            text[range].underlineStyle = .single
            text[range].font = .caption.weight(.medium)
        }
        if let range = text.range(of: "개인정보 처리방침") {
            text[range].link = KlasTheme.agreementURL
            text[range].underlineStyle = .single
            text[range].font = .caption.weight(.medium)
        }
        return text
    }

    private var studentIdContent: some View {
        VStack(alignment: .leading, spacing: 12) {
            heading("학번을\n입력해 주세요", "KLAS에 로그인하기 위한 학번 10자리를 입력해주세요.")
            KlasOutlinedTextField(
                label: "학번",
                text: Binding(get: { state.studentId }, set: onStudentIdChange),
                focusedField: $focusedField, field: .studentId,
                keyboardType: .numberPad, textContentType: .username,
                accessibilityId: "login_student_id",
                reserveLabelSpace: true
            ) {
                if !state.studentId.isEmpty {
                Button { onStudentIdChange(""); focusedField = .studentId } label: {
                    Image(systemName: "xmark").font(.caption.bold()).padding(6).background(KlasTheme.surfaceVariant, in: Circle()).padding(.horizontal, 6)
                }
                .accessibilityLabel("학번 지우기")
                }
            }
            recoveryLink("학번이 생각나지 않나요?", url: KlasTheme.findIdURL)
                .font(.subheadline)
                .frame(height: 40)
                .padding(.horizontal, 8)
                .buttonStyle(.plain).foregroundStyle(KlasTheme.onBackground.opacity(0.55))
        }
    }

    private var passwordContent: some View {
        VStack(alignment: .leading, spacing: 12) {
            Button(action: onBack) {
                HStack(spacing: 10) {
                    Image(systemName: "person").foregroundStyle(KlasTheme.onSurfaceVariant)
                    Text(state.studentId).font(.subheadline.weight(.semibold).monospacedDigit())
                    Text("변경").foregroundStyle(KlasTheme.primary)
                }
                .padding(.horizontal, 14).padding(.vertical, 9)
                .background(Color(light: 0xF6EFF1, dark: 0x23252B), in: Capsule())
                .overlay(Capsule().strokeBorder(KlasTheme.outline.opacity(0.25)))
            }.buttonStyle(.plain).disabled(state.step == .authenticating)
            Text("KLAS 비밀번호를\n입력해 주세요").font(.title2.bold())
            VStack(alignment: .leading, spacing: 8) {
                KlasOutlinedTextField(
                    label: "비밀번호",
                    text: Binding(
                        get: { state.password },
                        set: { value in
                            guard state.step == .password, value != state.password else { return }
                            // 필드 전환이 포커스 밖에서 보낸 빈 값은 편집으로 처리하지 않는다.
                            guard !value.isEmpty || focusedField == .password else { return }
                            state.password = value
                            state.error = nil
                        }
                    ),
                    focusedField: $focusedField, field: .password,
                    textContentType: .password, isSecure: state.step == .authenticating || !showPassword,
                    submitLabel: .done, accessibilityId: "login_password",
                    onSubmit: { if canContinue { onContinue() } },
                    errorColor: state.error == nil ? nil : Color(hex: 0xFF453A)
                ) {
                    Button { showPassword.toggle() } label: {
                        Image(systemName: showPassword ? "eye.slash" : "eye").frame(width: 44, height: 44)
                            .foregroundStyle(KlasTheme.onSurfaceVariant)
                    }
                    .accessibilityLabel(showPassword ? "비밀번호 숨기기" : "비밀번호 표시")
                }
                .disabled(state.step == .authenticating)
                .offset(x: errorOffset)
                .task(id: state.error) {
                    errorOffset = 0
                    guard state.error != nil else { return }
                    UINotificationFeedbackGenerator().notificationOccurred(.error)
                    guard !reduceMotion else { return }
                    for offset: CGFloat in [-7, 6, -4, 3, 0] {
                        withAnimation(.linear(duration: 0.064)) { errorOffset = offset }
                        do { try await Task.sleep(nanoseconds: 64_000_000) } catch { return }
                    }
                }
                if let error = state.error {
                    Text(error)
                        .font(.caption)
                        .foregroundStyle(Color(hex: 0xFF453A))
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 12)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            recoveryLink("비밀번호를 잊어버렸나요?", url: KlasTheme.findPasswordURL)
                .font(.subheadline)
                .frame(height: 40)
                .padding(.horizontal, 8)
                .buttonStyle(.plain).foregroundStyle(KlasTheme.onBackground.opacity(0.55))
        }
    }

    private func recoveryLink(_ title: String, url: URL) -> some View {
        Button { onOpenURL(url) } label: {
            HStack(spacing: 5) { Text(title); Image(systemName: "chevron.right").font(.caption.weight(.semibold)) }
                .contentShape(Rectangle())
        }
    }

    private var libraryContent: some View {
        VStack(alignment: .leading, spacing: 8) {
            heading("도서관 출입증도 설정해보세요.", "중앙도서관 출입증 정보를 설정해놓으면, 홈 화면 위젯에서 QR을 바로 열 수 있어요. 지금 건너뛰어도 다시 설정할 수 있어요.")
            KlasOutlinedTextField(label: "학번", text: .constant(state.studentId),
                focusedField: $focusedField, field: .studentId)
                .disabled(true)
            KlasOutlinedTextField(label: "중앙도서관 비밀번호", text: $state.libraryPassword,
                focusedField: $focusedField, field: .libraryPassword,
                textContentType: .password, isSecure: true, submitLabel: .next,
                accessibilityId: "library_password",
                onSubmit: { focusedField = .libraryPhone })
            KlasOutlinedTextField(label: "전화번호", text: Binding(
                get: { state.libraryPhone }, set: { state.libraryPhone = $0.filter { ("0"..."9").contains($0) } }
            ), focusedField: $focusedField, field: .libraryPhone,
                keyboardType: .phonePad, textContentType: .telephoneNumber,
                submitLabel: .done, accessibilityId: "library_phone",
                onSubmit: { focusedField = nil })
            if let error = state.error {
                Text(error).foregroundStyle(.red).font(.footnote)
            }
        }
    }

    private var agreementsContent: some View {
        VStack(alignment: .leading, spacing: 20) {
            heading("거의 완료됐어요!", "더 안전하고 편리한 기능 사용을 위해 추가 설정이 필요해요. 지금 건너뛰어도 나중에 다시 설정할 수 있어요.")
            setupToggle(
                "앱 잠금",
                detail: appLockReady && !canConfigureAppLock
                    ? "잠금 설정은 앱 설정에서 변경할 수 있어요."
                    : "비밀번호와 생체인증으로 앱을 보호해요.",
                icon: "lock.shield",
                enabled: appLockEnabled
            ) { enabled in
                if enabled { configureAppLock() }
            }
            .disabled(!canConfigureAppLock || appLockBusy)
            .accessibilityIdentifier("onboarding_app_lock_toggle")
            setupToggle("곧 마감되는 할 일 알림", detail: "마감이 얼마 남지 않은 할 일을 확인해 알림으로 알려드려요.", icon: "bell", enabled: deadlineNotificationsEnabled) { enabled in
                if enabled { configureNotifications() }
                else {
                    notificationBusy = true
                    IosReminderRuntime.shared.disableNativeConsent { success in
                        notificationBusy = false
                        if success.boolValue { deadlineNotificationsEnabled = false }
                        else { notificationError = "알림 설정을 변경하지 못했어요." }
                    }
                }
            }.disabled(notificationBusy || !notificationReady)
            if !notificationError.isEmpty { Text(notificationError).foregroundStyle(.red) }
            if !DemoSession.shared.active {
                setupToggle("공지사항 알림", detail: NoticeCopy.shared.onboarding, icon: "megaphone",
                            enabled: notices.controller.prefs.enabled && notices.permissionGranted) { enabled in
                    if enabled { showNoticeSettings = true }
                    else { notices.enable(false) }
                }
                .disabled(notificationBusy || appLockBusy || notices.awaitingEnable)
                .accessibilityIdentifier("onboarding_notice_settings")
                .onAppear { notices.markPromptSeen() }

                setupToggle("Siri 및 단축어", detail: "기기 잠금을 풀면 앱이 잠겨 있어도 Siri와 단축어가 시간표, 학사일정, 할 일을 보여주거나 읽어줄 수 있어요. 연결 기기와 자동화에도 적용돼요.", icon: "sparkles", enabled: siriEnabled) { enabled in
                    let previous = siriEnabled
                    siriEnabled = IosAcademicQueries.shared.setEnabled(value: enabled)
                    if siriEnabled {
                        AcademicSpotlightIndexer.shared.scheduleReindex()
                    } else {
                        AcademicSpotlightIndexer.shared.clear()
                    }
                    showSiri = !previous && siriEnabled
                }
                .accessibilityIdentifier("onboarding_siri_settings")
            }
            if let error = state.error { Text(error).font(.footnote).foregroundStyle(.red) }
        }
    }

    private func setupToggle(_ title: String, detail: String, icon: String, enabled: Bool, change: @escaping (Bool) -> Void) -> some View {
        Toggle(isOn: Binding(get: { enabled }, set: change)) {
            setupLabel(title, detail: detail, icon: icon)
        }
        .tint(Color(hex: 0xA22B3D))
        .padding(14)
        .background(Color(light: 0xF6EFF1, dark: 0x23252B), in: RoundedRectangle(cornerRadius: 16))
    }

    private func setupLabel(_ title: String, detail: String, icon: String) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon).frame(width: 40, height: 40)
                .background(KlasTheme.outline.opacity(0.14), in: RoundedRectangle(cornerRadius: 12))
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.subheadline.bold())
                Text(detail).font(.caption).foregroundStyle(KlasTheme.onSurfaceVariant)
            }
        }
    }

    private var appLockContent: some View {
        VStack(alignment: .leading, spacing: 12) {
            heading("보안을 강화해보세요.", "비밀번호와 생체인증으로 앱을 잠글 수 있어요. 앱 잠금을 설정하지 않으면 자동 로그인이 적용되어 별도 인증없이 앱을 실행하면 KLAS에 접근할 수 있어요. 건너뛰어도 나중에 설정에서 다시 잠글 수 있어요.")
            if appLockEnabled { Label("앱 잠금 설정 완료", systemImage: "checkmark.circle.fill").foregroundStyle(KlasTheme.primary) }
            if let error = state.error { Text(error).font(.footnote).foregroundStyle(.red) }
        }
    }

    private var notificationsContent: some View {
        VStack(alignment: .leading, spacing: 12) {
            heading("곧 마감되는 할 일을 알려드릴까요?", "앱을 사용하지 않고 있을 때, 주기적으로 24시간 안에 마감되는 할 일이 있는지 확인해서 알림을 보내줄게요.")
            DeadlineNotificationPreview()
            if deadlineNotificationsEnabled { Label("알림 설정 완료", systemImage: "checkmark.circle.fill").foregroundStyle(KlasTheme.primary) }
            if !notificationError.isEmpty { Text(notificationError).font(.footnote).foregroundStyle(.red) }
            if let error = state.error { Text(error).font(.footnote).foregroundStyle(.red) }
        }
    }

    private var artworkSymbol: String {
        switch state.step {
        case .studentId: "graduationcap"
        case .password, .authenticating: "key"
        case .library: "person.text.rectangle"
        case .appLock: "lock.shield"
        case .notifications: "bell.badge"
        case .agreements: "slider.horizontal.3"
        case .complete: "checkmark.circle"
        }
    }

    private var primaryHandler: () -> Void {
        switch state.step {
        case .library: onSaveLibrary
        case .complete: onFinish
        case .appLock: appLockEnabled ? onContinue : configureAppLock
        case .notifications: deadlineNotificationsEnabled ? onContinue : configureNotifications
        default: onContinue
        }
    }

    private func configureAppLock() {
        guard (state.step == .appLock || state.step == .agreements), !appLockBusy, !notificationBusy else { return }
        guard !appLock.store.hasPassword(), !appLock.store.isEnabled() else { return }
        appLockBusy = true
        appLock.presentOnboardingPasswordSetup { success in
            appLockBusy = false
            appLockEnabled = appLock.store.isEnabled()
            hasAppLockPin = appLock.store.hasPassword()
            if success {
                notificationError = ""
                if state.step == .appLock && appLockEnabled { onContinue() }
            }
        }
    }

    private func configureNotifications() {
        guard (state.step == .notifications || state.step == .agreements), !notificationBusy else { return }
        notificationBusy = true
        notificationError = ""
        AcademicReminderHost.shared.permission(kind: "deadline") { permission in
            guard state.step == .notifications || state.step == .agreements else {
                notificationBusy = false
                return
            }
            IosReminderRuntime.shared.beginNativeConsent { result, error in
                let attempt = result.int64Value
                guard state.step == .notifications || state.step == .agreements else {
                    notificationBusy = false
                    if attempt != 0 { IosReminderRuntime.shared.cancelConsent(attempt: attempt) }
                    return
                }
                guard attempt != 0 else {
                    notificationBusy = false
                    notificationError = error
                    return
                }
                if permission == "authorized" || permission == "provisional" {
                    IosReminderRuntime.shared.completeConsent(attempt: attempt) { status in
                        notificationBusy = false
                        guard state.step == .notifications || state.step == .agreements else { return }
                        if status == "COMPLETED" {
                            deadlineNotificationsEnabled = true
                            AcademicReminderHost.shared.scheduleRefresh()
                            notificationAttempt = NotificationAttempt(id: attempt, completed: true)
                        } else {
                            notificationError = "알림 설정을 완료하지 못했어요. 다시 시도해 주세요."
                        }
                    }
                } else {
                    notificationBusy = false
                    notificationAttempt = NotificationAttempt(id: attempt, completed: false)
                }
            }
        }
    }

    private func refreshNotificationSettings() {
        if !DemoSession.shared.active { notices.refreshPermission() }
        IosReminderRuntime.shared.readConsentState { consent in
            guard state.step == .notifications || state.step == .agreements else { return }
            deadlineNotificationsEnabled = consent?.enabled == true
            notificationReady = consent != nil
        }
    }

    private func notificationSheetClosed() {
        if !DemoSession.shared.active { notices.refreshPermission() }
        IosReminderRuntime.shared.readConsentState { consent in
            guard state.step == .notifications || state.step == .agreements else { return }
            deadlineNotificationsEnabled = consent?.enabled == true
            if state.step == .notifications && consent?.status == "COMPLETED" && deadlineNotificationsEnabled { onContinue() }
        }
    }

    private var completeContent: some View {
        HomeEntryLoadingView(fromOnboarding: true)
            .onAppear(perform: celebrateCompletion)
    }

    private func celebrateCompletion() {
        UINotificationFeedbackGenerator().notificationOccurred(.success)
    }

    private func heading(_ title: String, _ description: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.title3.bold()).foregroundStyle(KlasTheme.onBackground)
            Text(description).font(.footnote).foregroundStyle(KlasTheme.onSurfaceVariant)

        }
        .padding(.bottom, 12)
    }

    private var canContinue: Bool {
        switch state.step {
        case .studentId: state.studentId.count == LoginUiState.studentIdLength
        case .password: !state.password.isEmpty
        case .library: !state.libraryPassword.isEmpty && !state.libraryPhone.isEmpty
        case .agreements, .appLock, .notifications: true
        case .complete: true
        case .authenticating: false
        }
    }

    private var canNavigateBack: Bool {
        (state.step == .studentId && canReturnToOnboarding) ||
            state.step == .password || state.step == .appLock || state.step == .notifications
    }

    private var primaryTitle: String {
        switch state.step {
        case .studentId: "다음"
        case .password: "로그인하기"
        case .library: "출입증 저장하기"
        case .agreements: "시작하기"
        case .appLock: appLockEnabled ? "계속" : "앱 잠금 설정하기"
        case .notifications: deadlineNotificationsEnabled ? "계속" : "알림 설정하기"
        case .complete: "홈으로 가기"
        case .authenticating: "KLAS 인증 중…"
        }
    }
}
