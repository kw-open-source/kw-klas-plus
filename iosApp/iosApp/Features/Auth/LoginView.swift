import Shared
import SwiftUI

struct LoginUiState: Equatable {
    static let studentIdLength = 10

    var onboardingVisible: Bool
    var studentId: String
    var password: String
    var agreementAccepted: Bool
    var step: LoginFunnelStep = .studentId
    var libraryPassword: String = ""
    var libraryPhone: String = ""
    var error: String? = nil

    var passwordFieldVisible: Bool { studentId.count == Self.studentIdLength }

    var loginEnabled: Bool {
        passwordFieldVisible && !password.isEmpty && agreementAccepted
    }
}

struct LoginView: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Binding var state: LoginUiState
    var toastMessage: String?
    var onStartClick: () -> Void
    var onOpenURL: (URL) -> Void
    var onFunnelContinue: () -> Void = {}
    var onFunnelBack: () -> Void = {}
    var onLibrarySave: () -> Void = {}
    var onLibrarySkip: () -> Void = {}
    var onFunnelFinish: () -> Void = {}
    var onStudentIdChange: (String) -> Void = { _ in }
    var canReturnToOnboarding: Bool = false

    var body: some View {
        ZStack {
            KlasTheme.background.ignoresSafeArea()
            if state.onboardingVisible {
                OnboardingContent(onStartClick: onStartClick)
                    .accessibilityElement(children: .contain)
                    .accessibilityIdentifier("login_onboarding")
                    .transition(.opacity)
            } else {
                LoginFunnelView(
                    state: $state,
                    onContinue: onFunnelContinue,
                    onBack: onFunnelBack,
                    onSaveLibrary: onLibrarySave,
                    onSkipLibrary: onLibrarySkip,
                    onOpenURL: onOpenURL,
                    onFinish: onFunnelFinish,
                    onStudentIdChange: onStudentIdChange,
                    canReturnToOnboarding: canReturnToOnboarding
                )
                .transition(.opacity.combined(with: .offset(x: 18)))
            }
            if let toastMessage {
                VStack {
                    Spacer()
                    Text(toastMessage)
                        .font(.subheadline)
                        .foregroundStyle(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(Color.black.opacity(0.8), in: Capsule())
                        .padding(.bottom, 40)
                }
                .transition(.opacity)
                .allowsHitTesting(false)
            }
        }
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.24), value: state.onboardingVisible)
    }
}

// MARK: - Onboarding

private struct OnboardingSlide: Identifiable {
    let id: Int
    let badge: String
    let title: String
    let description: String
    let glowOffset: UnitPoint
    let glowColor: Color
}

private struct OnboardingContent: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    var onStartClick: () -> Void
    @State private var page = 0
    @State private var copyHeights: [Int: CGFloat] = [:]

    private let slides: [OnboardingSlide] = [
        OnboardingSlide(
            id: 0,
            badge: "피드",
            title: "지금 필요한 정보와 남은 할 일을 한눈에",
            description: "내 시간표에 맞춰 필요한 정보를 띄워주고, 남은 할 일까지 한 눈에 확인해보세요.",
            glowOffset: UnitPoint(x: 0.50, y: 0.24),
            glowColor: Color(light: 0xFF9FB3, dark: 0xC43B5E)
        ),
        OnboardingSlide(
            id: 1,
            badge: "시간표",
            title: "한눈에 들어오는 나만의 시간표",
            description: "시간표를 명확한 건물명과 함께 보여줄게요. 홈 화면에 위젯으로 추가할 수도 있어요.",
            glowOffset: UnitPoint(x: 0.28, y: 0.28),
            glowColor: Color(light: 0x5CC49A, dark: 0x2F8F6E)
        ),
        OnboardingSlide(
            id: 2,
            badge: "캘린더",
            title: "캘린더로 한 번에 관리하는 일정",
            description: "학사 일정부터 과제 마감일, 개인 일정까지 캘린더로 놓치지 않고 관리하세요.",
            glowOffset: UnitPoint(x: 0.72, y: 0.26),
            glowColor: Color(light: 0x56A8E8, dark: 0x2F6EB5)
        ),
        OnboardingSlide(
            id: 3,
            badge: "전체 메뉴",
            title: "복잡한 메뉴를 검색과 즐겨찾기로",
            description: "새롭게 디자인된 성적 조회, 강의계획서 등 모든 KLAS 메뉴를 쉽게 찾아보세요.",
            glowOffset: UnitPoint(x: 0.74, y: 0.30),
            glowColor: Color(light: 0xFFA8AF, dark: 0x99284E)
        ),
        OnboardingSlide(
            id: 4,
            badge: "KLAS AI",
            title: "광운대를 가장 잘 아는 AI",
            description: "궁금한 점이 있다면 KLAS AI에게 물어보세요. 학교 공지와 내 강의 정보를 찾아 답변해줘요.",
            glowOffset: UnitPoint(x: 0.50, y: 0.22),
            glowColor: Color(light: 0xB86BC9, dark: 0x7A2F87)
        ),
    ]

    var body: some View {
        GeometryReader { geometry in
            let horizontalPadding: CGFloat = geometry.size.width >= 840 ? 32 : 16
            let copyInset: CGFloat = geometry.size.width >= 840 ? 16 : 8

            VStack(spacing: 14) {
                TabView(selection: $page) {
                    ForEach(slides) { slide in
                        GeometryReader { pageGeometry in
                            let available = pageGeometry.size
                            let copyHeight = copyHeights[slide.id] ?? 154
                            let stageHeight = max(96, available.height - copyHeight - 16)
                            let scale = min(1, stageHeight / 360, max(0, available.width - 2 * (horizontalPadding + 8)) / 350)
                            ScrollView(showsIndicators: false) {
                                VStack(spacing: 16) {
                                    OnboardingVisualStage(
                                        index: slide.id,
                                        isActive: page == slide.id,
                                        reduceMotion: reduceMotion
                                    )
                                    .frame(width: 350, height: 360)
                                    .scaleEffect(scale)
                                    .frame(width: 350 * scale, height: stageHeight)
                                    .frame(maxWidth: .infinity)
                                    .padding(.horizontal, horizontalPadding + 8)

                                    VStack(alignment: .leading, spacing: 10) {
                                        Text(slide.badge)
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(Color(light: 0x9B2140, dark: 0xF7A6B9))
                                            .padding(.horizontal, 10)
                                            .padding(.vertical, 4)
                                            .background(
                                                Color(light: 0x9B2140, dark: 0xF7A6B9)
                                                    .opacity(colorScheme == .dark ? 0.16 : 0.12),
                                                in: Capsule()
                                            )

                                        Text(slide.title)
                                            .font(.title2.bold())
                                            .foregroundStyle(KlasTheme.onBackground)
                                            .fixedSize(horizontal: false, vertical: true)

                                        Text(slide.description)
                                            .font(.subheadline)
                                            .foregroundStyle(KlasTheme.onBackground.opacity(0.78))
                                            .lineSpacing(2)
                                            .fixedSize(horizontal: false, vertical: true)
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(.horizontal, horizontalPadding + copyInset)
                                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height in
                                        copyHeights[slide.id] = height.rounded(.up)
                                    }
                                }
                                .frame(minHeight: pageGeometry.size.height, alignment: .bottom)
                            }
                        }
                        .tag(slide.id)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
                .task(id: page) {
                    guard page < slides.count - 1 else { return }
                    try? await Task.sleep(nanoseconds: 5_000_000_000)
                    guard !Task.isCancelled else { return }
                    withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.35)) {
                        page += 1
                    }
                }

                VStack(spacing: 14) {
                    HStack(spacing: 8) {
                        ForEach(slides) { slide in
                            Button {
                                withAnimation(reduceMotion ? nil : .spring(response: 0.36, dampingFraction: 0.85)) {
                                    page = slide.id
                                }
                            } label: {
                                Capsule()
                                    .fill(slide.id == page ? KlasTheme.onBackground : KlasTheme.outline.opacity(0.45))
                                    .frame(width: slide.id == page ? 24 : 8, height: 8)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("\(slide.id + 1)번 기능 소개")
                        }
                    }
                    .animation(reduceMotion ? nil : .spring(response: 0.32, dampingFraction: 0.82), value: page)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("\(page + 1)/\(slides.count) 페이지")

                    Button(action: onStartClick) {
                        HStack(spacing: 8) {
                            Text("KLAS 계정으로 시작하기")
                            Image(systemName: "arrow.right")
                                .font(.subheadline.weight(.semibold))
                        }
                    }
                    .font(.body.weight(.semibold))
                    .foregroundStyle(KlasTheme.background)
                    .padding(.horizontal, 24)
                    .frame(maxWidth: .infinity)
                    .frame(height: 54)
                    .background(KlasTheme.onBackground, in: Capsule())
                    .shadow(color: .black.opacity(colorScheme == .dark ? 0.28 : 0.12), radius: 14, y: 6)
                    .accessibilityIdentifier("login_start")

                    HStack(spacing: 5) {
                        Image(systemName: "info.circle")
                            .font(.caption2)
                        Text("공식 앱이 아닌 개인이 개발한 비공식 앱입니다.")
                            .font(.caption2)
                    }
                    .foregroundStyle(KlasTheme.onBackground.opacity(0.62))
                }
                .padding(.horizontal, horizontalPadding + copyInset)
            }
            .padding(.vertical, 24)
            .frame(maxWidth: 680)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .background {
            ZStack {
                LinearGradient(
                    colors: [
                        Color(light: 0xFFF8F9, dark: 0x070406),
                        Color(light: 0xF7DCE2, dark: 0x200A11),
                        Color(light: 0xE2A9B8, dark: 0x521728),
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )

                RadialGradient(
                    colors: [
                        slides[page].glowColor.opacity(colorScheme == .dark ? 0.34 : 0.20),
                        .clear,
                    ],
                    center: slides[page].glowOffset,
                    startRadius: 16,
                    endRadius: colorScheme == .dark ? 270 : 235
                )
                .animation(reduceMotion ? nil : .easeInOut(duration: 0.55), value: page)
            }
            .ignoresSafeArea()
        }
    }
}

// MARK: - Slide Visual Stages

private struct OnboardingVisualStage: View {
    let index: Int
    let isActive: Bool
    let reduceMotion: Bool

    var body: some View {
        Group {
            switch index {
            case 0:
                FeedShowcaseStage(isActive: isActive, reduceMotion: reduceMotion)
            case 1:
                TimetableShowcaseStage(isActive: isActive, reduceMotion: reduceMotion)
            case 2:
                CalendarShowcaseStage(isActive: isActive, reduceMotion: reduceMotion)
            case 3:
                AllMenuShowcaseStage(isActive: isActive, reduceMotion: reduceMotion)
            default:
                AIShowcaseStage(isActive: isActive, reduceMotion: reduceMotion)
            }
        }
        .foregroundStyle(KlasTheme.onBackground)
    }
}

/// 1번 슬라이드: 피드 (진행 중 수업 + 과목별 D-Day 마감 + 강의 알림)
private struct FeedShowcaseStage: View {
    let isActive: Bool
    let reduceMotion: Bool

    private var dDayRed: Color { Color(light: 0xC92A47, dark: 0xFF6B85) }
    private var dDayAmber: Color { Color(light: 0xB86A0E, dark: 0xFFB84D) }
    private var dDayGreen: Color { Color(light: 0x1F803A, dark: 0x5AD67A) }

    var body: some View {
        VStack(spacing: 11) {
            // 1. 진행 중 수업 카드 (live dot 및 우측 K+ 아이콘 제거, 동일 폰트 크기 적용)
            VStack(alignment: .leading, spacing: 10) {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 4) {
                        Text("지금은")
                            .foregroundStyle(KlasTheme.onBackground.opacity(0.76))
                        Text("대학글쓰기")
                            .fontWeight(.bold)
                        Text("수업 중")
                            .foregroundStyle(KlasTheme.onBackground.opacity(0.76))
                    }
                    .font(.headline)

                    Text("11:45에 종료 · 한울관 204호")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(KlasTheme.onBackground.opacity(0.64))
                }

                HStack(spacing: 8) {
                    KlasSoftActionPill(title: "강의 홈", icon: nil, prominent: true)
                    KlasSoftActionPill(title: "QR 출석", icon: "qrcode", prominent: false)
                    Spacer()
                }
            }
            .padding(16)
            .introGlass(radius: 20, elevated: true)
            .offset(y: isActive ? 0 : -10)
            .opacity(isActive ? 1 : 0.45)

            // 2. 과목별 D-Day 마감 카드
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("광운인되기")
                        .font(.subheadline.bold())
                    Spacer()
                    Text("강의 홈")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(KlasTheme.onBackground.opacity(0.76))
                        .padding(.horizontal, 9)
                        .padding(.vertical, 4)
                        .background(KlasTheme.onBackground.opacity(0.08), in: Capsule())
                }

                VStack(alignment: .leading, spacing: 7) {
                    FeedDeadlineRow(dday: "D-6", color: dDayGreen, text: "온라인 강의 총 1개")
                    FeedDeadlineRow(dday: "D-2", color: dDayAmber, text: "과제 총 1개")
                    FeedDeadlineRow(dday: "D-DAY", color: dDayRed, text: "팀 프로젝트 총 1개")
                }
            }
            .padding(16)
            .introGlass(radius: 20, elevated: true)
            .scaleEffect(isActive ? 1.0 : 0.96)

            // 3. 강의 알림 카드
            HStack(spacing: 10) {
                Image(systemName: "bell.badge.fill")
                    .font(.caption)
                    .foregroundStyle(dDayRed)
                    .frame(width: 28, height: 28)
                    .background(dDayRed.opacity(0.14), in: RoundedRectangle(cornerRadius: 8, style: .continuous))

                VStack(alignment: .leading, spacing: 2) {
                    Text("대학영어 · 과제 제출 마감이 연장되었습니다")
                        .font(.caption.weight(.semibold))
                        .lineLimit(1)
                    Text("강의 알림 · 오늘 14:20")
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(KlasTheme.onBackground.opacity(0.62))
                }

                Spacer(minLength: 0)
            }
            .padding(.horizontal, 13)
            .padding(.vertical, 10)
            .introGlass(radius: 15, elevated: false)
            .offset(y: isActive ? 0 : 12)
            .opacity(isActive ? 1 : 0.35)
        }
        .padding(.horizontal, 6)
        .animation(reduceMotion ? nil : .spring(response: 0.56, dampingFraction: 0.84), value: isActive)
    }
}

/// 2번 슬라이드: 알록달록 시간표 (보편적 교양 과목 + 온라인 수업 1개)
private struct TimetableShowcaseStage: View {
    @Environment(\.colorScheme) private var colorScheme
    let isActive: Bool
    let reduceMotion: Bool

    private let days = ["월", "화", "수", "목", "금"]

    private struct Block: Identifiable {
        let id: Int
        let day: Int
        let row: CGFloat
        let span: CGFloat
        let title: String
        let room: String
        let color: Color
    }

    private let blocks: [Block] = [
        Block(id: 0, day: 0, row: 0.2, span: 1.5, title: "대학글쓰기", room: "한울204", color: Color(light: 0xE7D58A, dark: 0x9C8430)),
        Block(id: 1, day: 0, row: 2.3, span: 1.5, title: "융합적사고", room: "동해102", color: Color(light: 0xE29285, dark: 0xA84C42)),
        Block(id: 2, day: 0, row: 4.0, span: 1.4, title: "대학영어", room: "기념201", color: Color(light: 0x8FDCE0, dark: 0x2F8590)),

        Block(id: 3, day: 1, row: 1.1, span: 1.6, title: "현대사회와윤리", room: "한울305", color: Color(light: 0x8FE3A8, dark: 0x2E8C53)),
        Block(id: 4, day: 1, row: 2.9, span: 2.2, title: "심리학의이해", room: "기념304", color: Color(light: 0xBEE37D, dark: 0x678C2E)),

        Block(id: 5, day: 2, row: 1.1, span: 1.5, title: "대학글쓰기", room: "한울204", color: Color(light: 0xE7D58A, dark: 0x9C8430)),
        Block(id: 6, day: 2, row: 2.8, span: 1.3, title: "대학영어", room: "기념201", color: Color(light: 0x8FDCE0, dark: 0x2F8590)),
        Block(id: 7, day: 2, row: 4.2, span: 1.2, title: "융합적사고", room: "동해102", color: Color(light: 0xE29285, dark: 0xA84C42)),

        Block(id: 8, day: 3, row: 0.0, span: 1.5, title: "현대사회와윤리", room: "한울305", color: Color(light: 0x8FE3A8, dark: 0x2E8C53)),
        Block(id: 9, day: 3, row: 1.6, span: 1.5, title: "세계문화의이해", room: "동해204", color: Color(light: 0xC491EA, dark: 0x7A47A6)),
        Block(id: 10, day: 3, row: 3.7, span: 1.7, title: "심리학의이해", room: "기념304", color: Color(light: 0xBEE37D, dark: 0x678C2E)),

        Block(id: 11, day: 4, row: 0.9, span: 1.7, title: "경제학입문", room: "누리201", color: Color(light: 0x8DB8F2, dark: 0x3B69AD)),
    ]

    var body: some View {
        VStack(spacing: 10) {
            VStack(spacing: 8) {
                HStack {
                    HStack(spacing: 4) {
                        Text("2026년도 2학기")
                            .font(.caption.weight(.bold))
                        Image(systemName: "chevron.down")
                            .font(.system(size: 9, weight: .bold))
                            .foregroundStyle(KlasTheme.onBackground.opacity(0.64))
                    }
                    Spacer()
                    HStack(spacing: 10) {
                        Image(systemName: "eye")
                            .font(.caption2)
                            .foregroundStyle(KlasTheme.onBackground.opacity(0.62))
                        Image(systemName: "ellipsis")
                            .font(.caption2)
                            .foregroundStyle(KlasTheme.onBackground.opacity(0.62))
                    }
                }
                .padding(.horizontal, 4)

                HStack(spacing: 4) {
                    ForEach(days, id: \.self) { day in
                        Text(day)
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(KlasTheme.onBackground.opacity(0.66))
                            .frame(maxWidth: .infinity)
                    }
                }

                GeometryReader { geo in
                    let colGap: CGFloat = 4
                    let colWidth = (geo.size.width - colGap * 4) / 5
                    let slotHeight = geo.size.height / 5.5

                    ZStack(alignment: .topLeading) {
                        VStack(spacing: 0) {
                            ForEach(0..<5, id: \.self) { _ in
                                Divider()
                                    .overlay(KlasTheme.onBackground.opacity(0.08))
                                Spacer()
                            }
                        }

                        ForEach(blocks) { block in
                            VStack(alignment: .leading, spacing: 1.5) {
                                Text(block.title)
                                    .font(.system(size: 9.5, weight: .bold))
                                    .lineLimit(2)
                                    .minimumScaleFactor(0.8)
                                Text(block.room)
                                    .font(.system(size: 8.5, weight: .medium))
                                    .opacity(0.78)
                                    .lineLimit(1)
                            }
                            .foregroundStyle(colorScheme == .dark ? .white : Color(red: 0.12, green: 0.12, blue: 0.14))
                            .padding(.horizontal, 5)
                            .padding(.vertical, 4)
                            .frame(
                                width: colWidth,
                                height: max(28, block.span * slotHeight - 3),
                                alignment: .topLeading
                            )
                            .background(
                                block.color.opacity(colorScheme == .dark ? 0.76 : 0.94),
                                in: RoundedRectangle(cornerRadius: 7, style: .continuous)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 7, style: .continuous)
                                    .strokeBorder(.white.opacity(colorScheme == .dark ? 0.16 : 0.45), lineWidth: 0.6)
                            )
                            .offset(
                                x: CGFloat(block.day) * (colWidth + colGap),
                                y: block.row * slotHeight + (isActive ? 0 : 8)
                            )
                            .opacity(isActive ? 1 : 0.35)
                        }
                    }
                }
                .frame(height: 204)
            }
            .padding(14)
            .introGlass(radius: 20, elevated: true)
            .scaleEffect(isActive ? 1.0 : 0.96)

            // 별도 분리되는 온라인 수업 (1개 한정)
            TimetableOnlineRow(title: "광운인되기", tag: "온라인")
                .offset(y: isActive ? 0 : 10)
                .opacity(isActive ? 1 : 0.4)
        }
        .padding(.horizontal, 6)
        .animation(reduceMotion ? nil : .spring(response: 0.56, dampingFraction: 0.84), value: isActive)
    }
}

/// 3번 슬라이드: KLAS 연동 캘린더 (보편적 학사·교양 일정 데이터)
private struct CalendarShowcaseStage: View {
    @Environment(\.colorScheme) private var colorScheme
    let isActive: Bool
    let reduceMotion: Bool

    private let weekdays = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"]
    private let assignmentCyan = Color(light: 0x0990AB, dark: 0x2EC9E6)
    private let assignmentBlue = Color(light: 0x2467CC, dark: 0x62A0FF)
    private let urgentCoral = Color(light: 0xC92A47, dark: 0xFF6B85)
    private var academicBarBg: Color { Color(light: 0x222228, dark: 0x3A3A44) }

    var body: some View {
        VStack(spacing: 11) {
            VStack(spacing: 8) {
                HStack {
                    Text("10월")
                        .font(.subheadline.bold())
                    Spacer()
                    Text("오늘")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(KlasTheme.onBackground.opacity(0.78))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(KlasTheme.onBackground.opacity(0.08), in: Capsule())
                    HStack(spacing: 8) {
                        Image(systemName: "arrow.left")
                        Image(systemName: "arrow.right")
                    }
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(KlasTheme.onBackground.opacity(0.64))
                }

                HStack(spacing: 0) {
                    ForEach(weekdays, id: \.self) { day in
                        Text(day)
                            .font(.system(size: 9.5, weight: .medium))
                            .foregroundStyle(KlasTheme.onBackground.opacity(0.58))
                            .frame(maxWidth: .infinity)
                    }
                }

                VStack(spacing: 7) {
                    // 13~19주
                    VStack(spacing: 3) {
                        CalendarDayNumberRow(days: [13, 14, 15, 16, 17, 18, 19], selectedDay: nil)
                        HStack(spacing: 3) {
                            Color.clear.frame(maxWidth: .infinity, maxHeight: 13)
                            CalendarMiniPill(text: "과제", color: assignmentBlue)
                            CalendarMiniPill(text: "퀴즈", color: assignmentCyan)
                            Color.clear.frame(maxWidth: .infinity, maxHeight: 13)
                            Color.clear.frame(maxWidth: .infinity, maxHeight: 13)
                            CalendarMiniPill(text: "강의", color: assignmentCyan)
                            Color.clear.frame(maxWidth: .infinity, maxHeight: 13)
                        }
                    }

                    // 20~26주
                    VStack(spacing: 3) {
                        CalendarDayNumberRow(days: [20, 21, 22, 23, 24, 25, 26], selectedDay: 24)
                        CalendarSpanBar(
                            startCol: 1,
                            spanCols: 5,
                            text: "2학기 중간고사 기간",
                            color: academicBarBg
                        )
                        HStack(spacing: 3) {
                            Color.clear.frame(maxWidth: .infinity, maxHeight: 13)
                            CalendarMiniPill(text: "발표", color: urgentCoral)
                            CalendarOverflowTag(text: "+2")
                            CalendarOverflowTag(text: "+3")
                            CalendarOverflowTag(text: "+3")
                            CalendarOverflowTag(text: "+2")
                            Color.clear.frame(maxWidth: .infinity, maxHeight: 13)
                        }
                    }

                    // 27~31주
                    VStack(spacing: 3) {
                        CalendarDayNumberRow(days: [27, 28, 29, 30, 31, nil, nil], selectedDay: nil)
                        CalendarSpanBar(
                            startCol: 0,
                            spanCols: 5,
                            text: "2학기 강의 중간 평가",
                            color: academicBarBg
                        )
                    }
                }
            }
            .padding(14)
            .introGlass(radius: 20, elevated: true)
            .offset(y: isActive ? 0 : -10)
            .opacity(isActive ? 1 : 0.45)

            VStack(alignment: .leading, spacing: 9) {
                HStack {
                    Text("10월 24일, 목요일")
                        .font(.caption.weight(.bold))
                    Spacer()
                    Text("일정 3건")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(assignmentBlue)
                }

                VStack(spacing: 8) {
                    CalendarEventRow(
                        dotColor: assignmentBlue,
                        title: "[과제] 대학글쓰기 :: 에세이 초안 제출",
                        time: "00:00 - 23:59"
                    )
                    CalendarEventRow(
                        dotColor: colorScheme == .dark ? .white.opacity(0.75) : Color(red: 0.14, green: 0.14, blue: 0.16),
                        title: "2학기 중간고사 기간",
                        time: "00:00 - 23:59"
                    )
                    CalendarEventRow(
                        dotColor: urgentCoral,
                        title: "교내 장학금 신청 마감",
                        time: "00:00 - 23:59"
                    )
                }
            }
            .padding(14)
            .introGlass(radius: 20, elevated: true)
            .scaleEffect(isActive ? 1.0 : 0.96)
            .offset(y: isActive ? 0 : 10)
        }
        .padding(.horizontal, 6)
        .animation(reduceMotion ? nil : .spring(response: 0.56, dampingFraction: 0.84), value: isActive)
    }
}

/// 4번 슬라이드: 전체 탭 (프로필·평점·모바일 학생증 + 메뉴 검색 + KLAS+ 배지 & 즐겨찾기)
private struct AllMenuShowcaseStage: View {
    let isActive: Bool
    let reduceMotion: Bool

    private var starCoral: Color { Color(light: 0xC92A47, dark: 0xFF7A91) }

    var body: some View {
        VStack(spacing: 11) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text("김광운")
                            .font(.subheadline.bold())
                        Text("모바일 학생증")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(KlasTheme.onBackground.opacity(0.80))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(KlasTheme.onBackground.opacity(0.08), in: Capsule())
                    }
                    Text("광운대학교 · 2학년 재학")
                        .font(.caption2)
                        .foregroundStyle(KlasTheme.onBackground.opacity(0.64))
                }

                Spacer()

                HStack(spacing: 14) {
                    VStack(spacing: 1) {
                        Text("취득학점")
                            .font(.system(size: 10))
                            .foregroundStyle(KlasTheme.onBackground.opacity(0.62))
                        Text("64")
                            .font(.subheadline.bold().monospacedDigit())
                    }
                    VStack(spacing: 1) {
                        Text("평균평점")
                            .font(.system(size: 10))
                            .foregroundStyle(KlasTheme.onBackground.opacity(0.62))
                        Text("4.25")
                            .font(.subheadline.bold().monospacedDigit())
                    }
                }
            }
            .padding(.horizontal, 15)
            .padding(.vertical, 12)
            .introGlass(radius: 18, elevated: false)
            .offset(y: isActive ? 0 : -10)
            .opacity(isActive ? 1 : 0.45)

            HStack(spacing: 9) {
                Image(systemName: "magnifyingglass")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(starCoral)
                Text("메뉴 검색")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(KlasTheme.onBackground.opacity(0.64))
                Spacer()
                Text("성적 · 강의계획서 · 학식")
                    .font(.caption2)
                    .foregroundStyle(KlasTheme.onBackground.opacity(0.48))
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 11)
            .introGlass(radius: 15, elevated: true)

            VStack(alignment: .leading, spacing: 2) {
                Text("즐겨찾기")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(KlasTheme.onBackground.opacity(0.64))
                    .padding(.horizontal, 8)
                    .padding(.top, 4)
                    .padding(.bottom, 4)

                AllMenuRow(
                    icon: "magnifyingglass.circle.fill",
                    iconTint: Color(light: 0x525866, dark: 0x9CA3AF),
                    title: "수강/성적 조회",
                    isKlasPlus: true,
                    starred: true,
                    highlighted: true
                )
                AllMenuRow(
                    icon: "book.closed.fill",
                    iconTint: Color(light: 0x2467CC, dark: 0x6CA6FF),
                    title: "강의계획서 조회",
                    isKlasPlus: true,
                    starred: true,
                    highlighted: false
                )
                Text("수강관리")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(KlasTheme.onBackground.opacity(0.64))
                    .padding(.horizontal, 8)
                    .padding(.top, 8)
                AllMenuRow(
                    icon: "calendar",
                    iconTint: Color(light: 0xC92A47, dark: 0xFF7A91),
                    title: "수업시간표",
                    isKlasPlus: false,
                    starred: false,
                    highlighted: false
                )
                AllMenuRow(
                    icon: "checkmark.square.fill",
                    iconTint: Color(light: 0x1F803A, dark: 0x5AD67A),
                    title: "출석관리",
                    isKlasPlus: false,
                    starred: false,
                    highlighted: false
                )
            }
            .padding(10)
            .introGlass(radius: 20, elevated: true)
            .scaleEffect(isActive ? 1.0 : 0.96)
            .offset(y: isActive ? 0 : 10)
        }
        .padding(.horizontal, 6)
        .animation(reduceMotion ? nil : .spring(response: 0.56, dampingFraction: 0.84), value: isActive)
    }
}

/// 5번 슬라이드: KLAS AI (질문·답변 전용 구성, 답변 카드 이모지 제거)
private struct AIShowcaseStage: View {
    let isActive: Bool
    let reduceMotion: Bool

    private var roseAccent: Color { Color(light: 0xB02042, dark: 0xFF6B8B) }
    private var violetAccent: Color { Color(light: 0x6D35AB, dark: 0xC28CFF) }

    var body: some View {
        VStack(spacing: 14) {
            // 1. 사용자 질문 말풍선
            HStack {
                Spacer(minLength: 44)
                Text("최근 학교 공지사항 핵심만 요약해줘")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 15)
                    .padding(.vertical, 11)
                    .background(
                        LinearGradient(
                            colors: [roseAccent, Color(light: 0x8C1D48, dark: 0xA8325E)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        ),
                        in: Capsule()
                    )
                    .shadow(color: roseAccent.opacity(0.24), radius: 8, y: 4)
            }
            .offset(y: isActive ? 0 : -10)
            .opacity(isActive ? 1 : 0.45)

            // 2. KLAS AI 답변 카드 (이모지/심볼 없이 깔끔한 텍스트 위계)
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 8) {
                    Text("KLAS AI")
                        .font(.subheadline.bold())

                    Text("공지 3건 요약")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(violetAccent)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(violetAccent.opacity(0.14), in: Capsule())

                    Spacer()

                    Text("방금 전")
                        .font(.caption2)
                        .foregroundStyle(KlasTheme.onBackground.opacity(0.56))
                }

                Text("최근 게시된 학사 공지 중 마감일이 가까운 주요 안내 3건을 정리했어요.")
                    .font(.caption)
                    .foregroundStyle(KlasTheme.onBackground.opacity(0.76))
                    .lineSpacing(2)

                VStack(spacing: 7) {
                    NoticeSummaryRow(title: "2학기 학생증 발급 및 수령 안내", meta: "교육지원팀", tag: "신규", urgent: true)
                    NoticeSummaryRow(title: "중간고사 강의평가 참여 기간 안내", meta: "학사공지", tag: "D-3", urgent: true)
                    NoticeSummaryRow(title: "교내 장학금 신청 일정 및 서류 안내", meta: "학생복지팀", tag: "접수중", urgent: false)
                }

                HStack(spacing: 8) {
                    Text("학사일정 보기")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(KlasTheme.onBackground.opacity(0.82))
                        .padding(.horizontal, 11)
                        .padding(.vertical, 6)
                        .background(KlasTheme.onBackground.opacity(0.08), in: Capsule())

                    Text("공지 원문 보기")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(KlasTheme.onBackground.opacity(0.82))
                        .padding(.horizontal, 11)
                        .padding(.vertical, 6)
                        .background(KlasTheme.onBackground.opacity(0.08), in: Capsule())

                    Spacer()
                }
            }
            .padding(16)
            .introGlass(radius: 22, elevated: true)
            .scaleEffect(isActive ? 1.0 : 0.96)
            .offset(y: isActive ? 0 : 10)
        }
        .padding(.horizontal, 6)
        .animation(reduceMotion ? nil : .spring(response: 0.56, dampingFraction: 0.84), value: isActive)
    }
}

// MARK: - Onboarding Micro Components

private struct KlasSoftActionPill: View {
    @Environment(\.colorScheme) private var colorScheme
    let title: String
    let icon: String?
    let prominent: Bool
    var fullWidth: Bool = false

    private var roseText: Color { Color(light: 0x8F1D3A, dark: 0xFFA3B8) }

    var body: some View {
        HStack(spacing: 5) {
            if let icon {
                Image(systemName: icon)
                    .font(.caption2.weight(.semibold))
            }
            Text(title)
                .font(.caption.weight(.semibold))
        }
        .foregroundStyle(prominent ? roseText : KlasTheme.onBackground.opacity(0.86))
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .frame(maxWidth: fullWidth ? .infinity : nil)
        .background(
            prominent
                ? Color(light: 0xF5B8C6, dark: 0xFF6B8B).opacity(colorScheme == .dark ? 0.22 : 0.42)
                : KlasTheme.onBackground.opacity(colorScheme == .dark ? 0.10 : 0.07),
            in: Capsule()
        )
    }
}

private struct FeedDeadlineRow: View {
    let dday: String
    let color: Color
    let text: String

    var body: some View {
        HStack(spacing: 8) {
            Text(dday)
                .font(.caption.weight(.heavy).monospacedDigit())
                .foregroundStyle(color)
                .frame(width: 50, alignment: .leading)

            Text(text)
                .font(.caption.weight(.medium))
                .foregroundStyle(KlasTheme.onBackground.opacity(0.90))

            Image(systemName: "chevron.right")
                .font(.system(size: 9, weight: .semibold))
                .foregroundStyle(KlasTheme.onBackground.opacity(0.48))

            Spacer(minLength: 0)
        }
    }
}

private struct TimetableOnlineRow: View {
    let title: String
    let tag: String

    var body: some View {
        HStack {
            Text(title)
                .font(.caption.weight(.semibold))
                .lineLimit(1)
            Spacer()
            Text(tag)
                .font(.system(size: 10, weight: .medium))
                .foregroundStyle(KlasTheme.onBackground.opacity(0.66))
                .padding(.horizontal, 7)
                .padding(.vertical, 2.5)
                .background(KlasTheme.onBackground.opacity(0.08), in: Capsule())
        }
        .padding(.horizontal, 13)
        .padding(.vertical, 9)
        .introGlass(radius: 13, elevated: false)
    }
}

private struct CalendarDayNumberRow: View {
    let days: [Int?]
    let selectedDay: Int?

    var body: some View {
        HStack(spacing: 0) {
            ForEach(days.indices, id: \.self) { idx in
                if let day = days[idx] {
                    let isSelected = day == selectedDay
                    Text("\(day)")
                        .font(.system(size: 10, weight: isSelected ? .bold : .medium).monospacedDigit())
                        .foregroundStyle(isSelected ? .white : KlasTheme.onBackground.opacity(0.84))
                        .frame(width: 20, height: 18)
                        .background {
                            if isSelected {
                                Circle().fill(Color(light: 0xB8294B, dark: 0xFF6B85))
                            }
                        }
                        .frame(maxWidth: .infinity)
                } else {
                    Text("")
                        .frame(maxWidth: .infinity)
                }
            }
        }
    }
}

private struct CalendarSpanBar: View {
    let startCol: Int
    let spanCols: Int
    let text: String
    let color: Color

    var body: some View {
        GeometryReader { geo in
            let colWidth = geo.size.width / 7
            Text(text)
                .font(.system(size: 8.5, weight: .semibold))
                .foregroundStyle(.white)
                .lineLimit(1)
                .padding(.horizontal, 6)
                .frame(width: colWidth * CGFloat(spanCols) - 2, height: 14, alignment: .leading)
                .background(color, in: RoundedRectangle(cornerRadius: 4, style: .continuous))
                .offset(x: colWidth * CGFloat(startCol) + 1)
        }
        .frame(height: 14)
    }
}

private struct CalendarMiniPill: View {
    let text: String
    let color: Color

    var body: some View {
        Text(text)
            .font(.system(size: 8, weight: .bold))
            .foregroundStyle(.white)
            .lineLimit(1)
            .frame(maxWidth: .infinity)
            .frame(height: 13)
            .background(color, in: RoundedRectangle(cornerRadius: 3.5, style: .continuous))
    }
}

private struct CalendarOverflowTag: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.system(size: 8, weight: .semibold).monospacedDigit())
            .foregroundStyle(KlasTheme.onBackground.opacity(0.62))
            .frame(maxWidth: .infinity)
    }
}

private struct CalendarEventRow: View {
    let dotColor: Color
    let title: String
    let time: String

    var body: some View {
        HStack(alignment: .center, spacing: 9) {
            Circle()
                .fill(dotColor)
                .frame(width: 8, height: 8)

            VStack(alignment: .leading, spacing: 1) {
                Text(title)
                    .font(.caption.weight(.semibold))
                    .lineLimit(1)
                Text(time)
                    .font(.system(size: 10).monospacedDigit())
                    .foregroundStyle(KlasTheme.onBackground.opacity(0.62))
            }
            Spacer(minLength: 0)
        }
    }
}

private struct AllMenuRow: View {
    let icon: String
    let iconTint: Color
    let title: String
    let isKlasPlus: Bool
    let starred: Bool
    let highlighted: Bool

    private var roseBadge: Color { Color(light: 0xB02042, dark: 0xFF7A94) }

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: icon)
                .font(.subheadline)
                .foregroundStyle(iconTint)
                .frame(width: 22)

            Text(title)
                .font(.subheadline.weight(highlighted ? .semibold : .medium))
                .lineLimit(1)

            if isKlasPlus {
                Text("KLAS+")
                    .font(.system(size: 10, weight: .heavy, design: .rounded))
                    .foregroundStyle(roseBadge)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 2.5)
                    .background(roseBadge.opacity(0.14), in: Capsule())
            }

            Spacer()

            Image(systemName: starred ? "star.fill" : "star")
                .font(.caption)
                .foregroundStyle(starred ? roseBadge : KlasTheme.onBackground.opacity(0.36))
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background {
            if highlighted {
                RoundedRectangle(cornerRadius: 11, style: .continuous)
                    .fill(roseBadge.opacity(0.09))
            }
        }
    }
}

private struct NoticeSummaryRow: View {
    let title: String
    let meta: String
    let tag: String
    let urgent: Bool

    private var roseAccent: Color { Color(light: 0xB02042, dark: 0xFF6B8B) }

    var body: some View {
        HStack(spacing: 8) {
            VStack(alignment: .leading, spacing: 1) {
                Text(title)
                    .font(.caption.weight(.semibold))
                    .lineLimit(1)
                Text(meta)
                    .font(.system(size: 10))
                    .foregroundStyle(KlasTheme.onBackground.opacity(0.62))
            }
            Spacer(minLength: 4)
            Text(tag)
                .font(.system(size: 10, weight: .bold))
                .foregroundStyle(urgent ? roseAccent : KlasTheme.onBackground.opacity(0.72))
                .padding(.horizontal, 7)
                .padding(.vertical, 2.5)
                .background(
                    (urgent ? roseAccent : KlasTheme.onBackground).opacity(0.11),
                    in: Capsule()
                )
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(
            KlasTheme.onBackground.opacity(0.055),
            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
        )
    }
}

// MARK: - Glass Styling (Fixed: Fill in .background, Border only in .overlay)

private struct IntroGlassModifier: ViewModifier {
    @Environment(\.colorScheme) private var colorScheme
    var radius: CGFloat
    var elevated: Bool

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        let isDark = colorScheme == .dark

        content
            .background {
                ZStack {
                    shape.fill(elevated ? .ultraThinMaterial : .thinMaterial)
                    shape.fill(
                        LinearGradient(
                            colors: isDark
                                ? [.white.opacity(elevated ? 0.11 : 0.06), .white.opacity(0.02)]
                                : [.white.opacity(elevated ? 0.88 : 0.78), .white.opacity(elevated ? 0.74 : 0.64)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                }
            }
            .overlay(
                shape
                    .strokeBorder(
                        LinearGradient(
                            colors: isDark
                                ? [.white.opacity(elevated ? 0.24 : 0.14), .white.opacity(0.05)]
                                : [.white.opacity(0.95), Color.black.opacity(0.10)],
                            startPoint: .top,
                            endPoint: .bottom
                        ),
                        lineWidth: 1
                    )
                    .allowsHitTesting(false)
            )
            .shadow(
                color: .black.opacity(isDark ? (elevated ? 0.28 : 0.14) : (elevated ? 0.08 : 0.04)),
                radius: elevated ? 16 : 8,
                y: elevated ? 6 : 3
            )
    }
}

private extension View {
    func introGlass(radius: CGFloat = 16, elevated: Bool = true) -> some View {
        modifier(IntroGlassModifier(radius: radius, elevated: elevated))
    }
}
