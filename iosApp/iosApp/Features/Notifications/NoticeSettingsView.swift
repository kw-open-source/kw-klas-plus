import Shared
import SwiftUI

struct NoticeSettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var phase
    @ObservedObject private var messaging = NoticeMessaging.shared
    @State private var enableOnEntry: Bool
    @State private var awaitingSettings = false

    @State private var pending: String
    init(enableOnEntry: Bool = false, initialKeyword: String = "") {
        _pending = State(initialValue: initialKeyword)
        _enableOnEntry = State(initialValue: enableOnEntry)
    }

    @State private var adding = false
    @State private var word = ""
    @State private var expanded = false
    private let switchTint = Color(light: 0x8F4953, dark: 0xCF586F)
    private var controller: NoticeController { messaging.controller }
    private var prefs: NoticePreferences { controller.prefs }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle("공지사항 알림 받기", isOn: Binding(get: { prefs.enabled }, set: { messaging.enable($0) }))
                        .tint(switchTint)
                        .disabled(controller.busy || messaging.awaitingEnable || (!prefs.enabled && (!messaging.available || controller.categories.isEmpty)))
                    if !messaging.available { Text(NoticeCopy.shared.unavailable) }
                    if messaging.denied {
                        Button("설정에서 알림 허용하기") {
                            awaitingSettings = true
                            if let url = URL(string: UIApplication.openNotificationSettingsURLString) { UIApplication.shared.open(url) }
                        }
                    }
                    failureMessage
                } header: {
                    introduction(NoticeCopy.shared.overview)
                }
                if prefs.enabled {
                    subscriptions.disabled(controller.busy)
                    keywords.disabled(controller.busy)
                }
            }
            .navigationTitle("공지사항 알림")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("완료") { dismiss() } } }
            .alert("관심 키워드 추가", isPresented: $adding) {
                TextField("공백 제외 2~20자", text: $word)
                Button("취소", role: .cancel) {}
                Button("추가") { controller.add(word: word) }.disabled(word.isEmpty)
            } message: { Text(NoticeCopy.shared.keywordHelp) }
        }
        .onAppear {
            messaging.foreground(settings: true)
            enableIfRequested()
        }
        .task(id: prefs.enabled && !controller.busy && prefs.keywords.count < 10) {
            guard prefs.enabled, !controller.busy, prefs.keywords.count < 10, !pending.isEmpty else { return }
            word = pending
            pending = ""
            adding = true
        }
        .onChange(of: controller.categories.isEmpty) { _ in enableIfRequested() }
        .onChange(of: phase) {
            guard $0 == .active else { return }
            messaging.foreground(settings: true)
            if awaitingSettings {
                awaitingSettings = false
                if !prefs.enabled { messaging.enable(true) }
            }
        }
    }

    private func enableIfRequested() {
        guard enableOnEntry, !controller.categories.isEmpty else { return }
        enableOnEntry = false
        if !prefs.enabled { messaging.enable(true) }
    }

    @ViewBuilder private var failureMessage: some View {
        if let error = messaging.registrationError ?? controller.error {
            Text(error).foregroundStyle(.secondary)
            if messaging.registrationError != nil || controller.canRetry {
                Button("다시 시도하기") {
                    if messaging.registrationError == nil { controller.retryFailure() }
                    else if prefs.enabled { messaging.foreground(settings: true) }
                    else { messaging.enable(true) }
                }
                .disabled(controller.busy)
            }
        }
    }

    private var subscriptions: some View {
        Section("구독 중인 공지") {
            NavigationLink {
                let categories = controller.categories
                let allSelected = categories.allSatisfy { prefs.selected.contains($0.topic) }
                selectionList(
                    description: NoticeCopy.shared.categories,
                    actionTitle: allSelected ? "전체 해제" : "전체 선택",
                    action: { controller.selectAllCategories(selected: !allSelected) }
                ) {
                    ForEach(categories, id: \.topic) { item in
                        option(item.name, selected: prefs.selected.contains(item.topic)) { controller.toggle(id: item.topic) }
                    }
                }
                .disabled(categories.isEmpty)
                .navigationTitle("학교 전체 공지")
            } label: {
                LabeledContent("학교 전체 공지", value: "\(controller.categories.filter { prefs.selected.contains($0.topic) }.count)개 유형")
            }
            Toggle("학교 전체 공지 수정 알림 받기", isOn: Binding(get: { prefs.updates }, set: { controller.updates(value: $0) }))
                .tint(switchTint)
            ForEach(controller.boards.filter { $0.boardId != "kw" && (expanded || prefs.mine.contains($0.boardId) || prefs.selected.contains($0.boardId)) }, id: \.boardId) { board in
                Toggle(isOn: Binding(get: { prefs.selected.contains(board.boardId) }, set: { _ in controller.toggle(id: board.boardId) })) {
                    Text(board.name)
                    if prefs.mine.contains(board.boardId) { Text(board.kind == "college" ? "내 단과대학" : "내 학과") }
                }
                .tint(switchTint)
            }
            Button(expanded ? "접기" : "모든 학과·단과대 보기") { expanded.toggle() }
        }
    }

    private var keywords: some View {
        Section {
            ForEach(prefs.keywords, id: \.keyword) { item in
                HStack {
                    Text(item.keyword)
                    Spacer()
                    Button(role: .destructive) { controller.remove(word: item.keyword) } label: {
                        Image(systemName: "minus.circle").accessibilityLabel("\(item.keyword) 삭제")
                    }.buttonStyle(.borderless)
                }
            }
            Button("키워드 추가") { word = ""; adding = true }.disabled(prefs.keywords.count >= 10)
            NavigationLink {
                selectionList(
                    description: NoticeCopy.shared.scope,
                    actionTitle: "기본 설정으로 되돌리기",
                    action: { controller.resetScope() }
                ) {
                    ForEach(scopeBoards, id: \.boardId) { board in
                        option(board.name, selected: prefs.scopeIds().contains(board.boardId)) { controller.scope(id: board.boardId) }
                    }
                }
                .navigationTitle("키워드 적용 범위")
            } label: {
                VStack(alignment: .leading) {
                    Text("키워드 적용 범위")
                    Text(scopeBoards.filter { prefs.scopeIds().contains($0.boardId) }.map(\.name).joined(separator: " · "))
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
        } header: { Text("관심 키워드  \(prefs.keywords.count)/10") }
        footer: { Text(NoticeCopy.shared.keywords) }
    }

    private func introduction(_ text: String) -> some View {
        Text(text)
            .font(.subheadline)
            .foregroundStyle(.secondary)
            .textCase(nil)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.bottom, 16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .listRowInsets(EdgeInsets())
    }

    private func selectionList<Rows: View>(
        description: String, actionTitle: String, action: @escaping () -> Void,
        @ViewBuilder rows: () -> Rows
    ) -> some View {
        List {
            Section {
                Button(actionTitle, action: action).disabled(controller.busy)
            } header: {
                introduction(description)
            }
            Section {
                rows()
                failureMessage
            } header: {
                if #unavailable(iOS 17) {
                    Color.clear.frame(height: 12).listRowInsets(EdgeInsets())
                }
            }
        }
        .listStyle(.insetGrouped)
        .modifier(SelectionSectionSpacing())
    }

    private var scopeBoards: [NoticeBoard] {
        let boards = controller.boards
        return boards.filter { $0.boardId == "kw" } + boards.filter { $0.boardId != "kw" }
    }

    private func option(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack {
                Text(title).foregroundStyle(.primary)
                Spacer()
                if selected { Image(systemName: "checkmark") }
            }
        }.disabled(controller.busy).accessibilityAddTraits(selected ? .isSelected : [])
    }
}

private struct SelectionSectionSpacing: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 17, *) {
            content.listSectionSpacing(14)
        } else {
            content
        }
    }
}
