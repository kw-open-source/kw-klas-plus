import AppIntents
import Shared
import SwiftUI

struct AcademicShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: NextClassIntent(), phrases: [
            "\(.applicationName)에서 다음 수업 알려줘", "\(.applicationName) 다음 수업 뭐야"
        ], shortTitle: "다음 수업", systemImageName: "book")
        AppShortcut(intent: TodayClassesIntent(), phrases: [
            "\(.applicationName)에서 오늘 시간표 보여줘", "\(.applicationName) 오늘 수업 알려줘"
        ], shortTitle: "오늘 시간표", systemImageName: "calendar")
        AppShortcut(intent: TomorrowClassesIntent(), phrases: [
            "\(.applicationName)에서 내일 시간표 보여줘", "\(.applicationName) 내일 수업 있어"
        ], shortTitle: "내일 시간표", systemImageName: "calendar")
        AppShortcut(intent: TodayEventsIntent(), phrases: [
            "\(.applicationName)에서 오늘 학사일정 알려줘", "\(.applicationName) 오늘 학교 일정 보여줘"
        ], shortTitle: "오늘 학사일정", systemImageName: "calendar.badge.clock")
        AppShortcut(intent: WeekEventsIntent(), phrases: [
            "\(.applicationName)에서 이번 주 학사일정 알려줘", "\(.applicationName) 이번 주 학교 일정 보여줘"
        ], shortTitle: "이번 주 학사일정", systemImageName: "calendar.badge.clock")
        AppShortcut(intent: UpcomingWorkIntent(), phrases: [
            "\(.applicationName)에서 남은 할 일 알려줘", "\(.applicationName) 마감되는 과제 보여줘"
        ], shortTitle: "남은 할 일", systemImageName: "checklist")
    }
}

struct NextClassIntent: AppIntent {
    static let title: LocalizedStringResource = "다음 수업"
    static let description = IntentDescription("오늘 시간표에서 다음 수업의 과목명, 시작 시간과 강의실을 확인합니다.")
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog & ShowsSnippetView {
        try academicResult(.next, title: "다음 수업", icon: "book")
    }
}

struct TodayClassesIntent: AppIntent {
    static let title: LocalizedStringResource = "오늘 시간표"
    static let description = IntentDescription("오늘의 수업과 강의실을 시작 시간순으로 확인합니다.")
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog & ShowsSnippetView {
        try academicResult(.today, title: "오늘 시간표", icon: "calendar")
    }
}

struct TomorrowClassesIntent: AppIntent {
    static let title: LocalizedStringResource = "내일 시간표"
    static let description = IntentDescription("내일의 수업과 강의실을 시작 시간순으로 확인합니다.")
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog & ShowsSnippetView {
        try academicResult(.tomorrow, title: "내일 시간표", icon: "calendar")
    }
}

struct TodayEventsIntent: AppIntent {
    static let title: LocalizedStringResource = "오늘 학사일정"
    static let description = IntentDescription("오늘 진행되는 학교 학사일정을 확인합니다.")
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog & ShowsSnippetView {
        try academicResult(.events, title: "오늘 학사일정", icon: "calendar.badge.clock")
    }
}

struct WeekEventsIntent: AppIntent {
    static let title: LocalizedStringResource = "이번 주 학사일정"
    static let description = IntentDescription("월요일부터 일요일까지 학교 학사일정을 확인합니다.")
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog & ShowsSnippetView {
        try academicResult(.week, title: "이번 주 학사일정", icon: "calendar.badge.clock")
    }
}

struct UpcomingWorkIntent: AppIntent {
    static let title: LocalizedStringResource = "남은 할 일"
    static let description = IntentDescription("아직 마감 전인 과제, 팀 과제와 온라인 강의를 마감순으로 확인합니다.")
    static let authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog & ShowsSnippetView {
        try academicResult(.deadlines, title: "남은 할 일", icon: "checklist")
    }
}

@MainActor
private func academicResult(_ question: AcademicQuestion, title: String, icon: String) throws
    -> some IntentResult & ReturnsValue<String> & ProvidesDialog & ShowsSnippetView {
    try Task.checkCancellation()
    let service = IosAcademicQueries.shared
    let device = UIApplication.shared
    let now = Int64(Date().timeIntervalSince1970 * 1000)
    let answer = device.isProtectedDataAvailable ? service.answer(question: question, now: now) : nil
    let content = AcademicSnippetContent(question: question, title: title, answer: answer)
    try Task.checkCancellation()
    let safe = device.isProtectedDataAvailable && service.enabled() ? content : .unavailable
    return .result(value: safe.summary, dialog: IntentDialog("\(safe.dialog)")) {
        AcademicSnippet(content: safe, icon: icon)
    }
}

struct AcademicSnippetContent {
    struct Row {
        let title: String
        let detail: String
        let place: String

        init(_ item: AcademicRow) {
            func clean(_ value: String) -> String {
                String(value.components(separatedBy: .controlCharacters).joined(separator: " ").prefix(80))
            }
            title = clean(item.title)
            detail = clean(item.detail)
            place = clean(item.place)
        }
    }

    static let unavailable = AcademicSnippetContent()
    var dialog = "KLAS+ 앱에서 설정과 최근 정보를 확인해 주세요."
    var rows: [Row] = []
    var footer = ""

    var summary: String {
        guard !rows.isEmpty else { return dialog }
        let lines = rows.map { row in
            row.place.isEmpty ? "\(row.title) (\(row.detail))" : "\(row.title) (\(row.detail), \(row.place))"
        }
        return ([dialog] + lines + (footer.isEmpty ? [] : [footer])).joined(separator: "\n")
    }

    private init() {}

    init(question: AcademicQuestion, title: String, answer: AcademicAnswer?) {
        guard let answer else { return }
        rows = answer.rows.map(Row.init)
        let date = Date(timeIntervalSince1970: Double(answer.fetchedAt) / 1000)
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "ko_KR")
        formatter.timeZone = TimeZone(identifier: "Asia/Seoul")
        formatter.dateFormat = "M월 d일 HH:mm"
        let checked = formatter.string(from: date)
        let rest = Int(answer.total) - rows.count
        footer = (rest > 0 ? "외 \(rest)건 · " : "") + "\(checked) 확인 · 한국 시간"
        guard let first = rows.first else {
            dialog = question == .next ? "오늘 시간표에 남은 수업이 없어요." : "최근 확인한 \(title) 항목이 없어요."
            return
        }
        let start = first.detail.components(separatedBy: " – ").first ?? first.detail
        if question == .next {
            dialog = answer.total == 1
                ? "오늘 시간표상 다음 수업은 \(start)에 시작하는 \(first.title)예요."
                : "오늘 \(start)에 \(first.title) 등 수업 \(answer.total)개가 겹쳐요."
        } else if question == .today || question == .tomorrow {
            dialog = "\(title)에 수업이 \(answer.total)개 있어요. 첫 수업은 \(start) \(first.title)예요."
        } else if question == .deadlines {
            dialog = "\(checked) 기준, 남은 할 일은 \(answer.total)개예요. \(first.title), \(first.detail)이에요."
        } else {
            dialog = "\(title)은 \(answer.total)건이에요. \(first.title), \(first.detail)이에요."
        }
    }
}

private struct AcademicSnippet: View {
    let content: AcademicSnippetContent
    let icon: String

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if content.rows.isEmpty { Text(content.dialog) }
            ForEach(content.rows.indices, id: \.self) { index in
                let row = content.rows[index]
                HStack(spacing: 14) {
                    Image(systemName: icon).font(.title2)
                        .frame(width: 54, height: 54)
                        .background(.secondary.opacity(0.15), in: RoundedRectangle(cornerRadius: 14))
                    VStack(alignment: .leading, spacing: 3) {
                        Text(verbatim: row.title).font(.headline).lineLimit(2)
                        Text(verbatim: row.detail).font(.subheadline)
                        if !row.place.isEmpty { Text(verbatim: row.place).foregroundStyle(.secondary).lineLimit(2) }
                    }
                }
            }
            if !content.footer.isEmpty { Text(content.footer).font(.caption).foregroundStyle(.secondary) }
        }
        .frame(maxWidth: .infinity, alignment: .leading).padding()
    }
}
