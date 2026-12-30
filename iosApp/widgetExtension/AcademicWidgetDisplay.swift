import Foundation

struct AcademicWidgetThemeColor: Codable, Equatable {
    var background: String
    var text: String
}

struct AcademicWidgetSubjectColor: Codable, Equatable {
    var palette: String
    var slot: Int
    var light: AcademicWidgetThemeColor
    var dark: AcademicWidgetThemeColor
}

struct AcademicWidgetEvent: Codable, Equatable {
    var id: String
    var title: String
    var start: String
    var end: String
    var color: String
    var kind: String

    init(id: String, title: String, start: String, end: String, color: String, kind: String = "") {
        self.id = id
        self.title = title
        self.start = start
        self.end = end
        self.color = color
        self.kind = kind
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        title = try container.decode(String.self, forKey: .title)
        start = try container.decode(String.self, forKey: .start)
        end = try container.decode(String.self, forKey: .end)
        color = try container.decode(String.self, forKey: .color)
        kind = try container.decodeIfPresent(String.self, forKey: .kind) ?? ""
    }
}

struct AcademicWidgetClass: Codable, Equatable {
    var title: String
    var day: Int
    var startTime: String
    var endTime: String
    var info: String
    var color: AcademicWidgetSubjectColor
}

struct AcademicWidgetDeadline: Codable, Equatable, Identifiable {
    var id: String
    var subjectId: String
    var subjectName: String
    var title: String
    var kind: String
    var startEpochMillis: Int64?
    var dueEpochMillis: Int64

    init(
        id: String,
        subjectId: String,
        subjectName: String,
        title: String,
        kind: String,
        startEpochMillis: Int64? = nil,
        dueEpochMillis: Int64
    ) {
        self.id = id
        self.subjectId = subjectId
        self.subjectName = subjectName
        self.title = title
        self.kind = kind
        self.startEpochMillis = startEpochMillis
        self.dueEpochMillis = dueEpochMillis
    }
}

enum AcademicWidgetSyncStatus: String, Codable {
    case READY
    case NEEDS_LOGIN
    case RETRY
}

struct AcademicWidgetDisplay: Codable, Equatable {
    var schemaVersion: Int
    var owner: String
    var term: String
    var month: String
    var classes: [AcademicWidgetClass]?
    var timetableFetchedAt: Int64
    var events: [AcademicWidgetEvent]?
    var calendarFetchedAt: Int64
    var calendarStatus: AcademicWidgetSyncStatus
    var deadlines: [AcademicWidgetDeadline]?
    var deadlinesFetchedAt: Int64
    var deadlinesStatus: AcademicWidgetSyncStatus

    init(
        schemaVersion: Int,
        owner: String,
        term: String,
        month: String,
        classes: [AcademicWidgetClass]?,
        timetableFetchedAt: Int64,
        events: [AcademicWidgetEvent]?,
        calendarFetchedAt: Int64,
        calendarStatus: AcademicWidgetSyncStatus,
        deadlines: [AcademicWidgetDeadline]? = nil,
        deadlinesFetchedAt: Int64 = 0,
        deadlinesStatus: AcademicWidgetSyncStatus = .READY
    ) {
        self.schemaVersion = schemaVersion
        self.owner = owner
        self.term = term
        self.month = month
        self.classes = classes
        self.timetableFetchedAt = timetableFetchedAt
        self.events = events
        self.calendarFetchedAt = calendarFetchedAt
        self.calendarStatus = calendarStatus
        self.deadlines = deadlines
        self.deadlinesFetchedAt = deadlinesFetchedAt
        self.deadlinesStatus = deadlinesStatus
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        schemaVersion = try container.decode(Int.self, forKey: .schemaVersion)
        owner = try container.decode(String.self, forKey: .owner)
        term = try container.decode(String.self, forKey: .term)
        month = try container.decodeIfPresent(String.self, forKey: .month) ?? ""
        classes = try container.decodeIfPresent([AcademicWidgetClass].self, forKey: .classes)
        timetableFetchedAt = try container.decodeIfPresent(Int64.self, forKey: .timetableFetchedAt) ?? 0
        events = try container.decodeIfPresent([AcademicWidgetEvent].self, forKey: .events)
        calendarFetchedAt = try container.decodeIfPresent(Int64.self, forKey: .calendarFetchedAt) ?? 0
        calendarStatus = try container.decodeIfPresent(AcademicWidgetSyncStatus.self, forKey: .calendarStatus) ?? .READY
        deadlines = try container.decodeIfPresent([AcademicWidgetDeadline].self, forKey: .deadlines)
        deadlinesFetchedAt = try container.decodeIfPresent(Int64.self, forKey: .deadlinesFetchedAt) ?? 0
        deadlinesStatus = try container.decodeIfPresent(AcademicWidgetSyncStatus.self, forKey: .deadlinesStatus) ?? .READY
    }
}

enum AcademicWidgetDisplayReader {
    static let schemaVersion = 1

    static func decode(_ json: String, ownerMarker: String) -> AcademicWidgetDisplay? {
        guard !ownerMarker.isEmpty,
              let data = json.data(using: .utf8),
              let display = try? JSONDecoder().decode(AcademicWidgetDisplay.self, from: data),
              display.schemaVersion == schemaVersion,
              !display.owner.isEmpty,
              display.owner == ownerMarker
        else { return nil }
        return display
    }
}
