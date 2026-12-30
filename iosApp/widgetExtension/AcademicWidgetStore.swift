import Foundation

enum AcademicWidgetStore {
    static let appGroup: String? = {
        guard let configured = (Bundle.main.object(forInfoDictionaryKey: "KLASAppGroupIdentifier") as? String)?
            .trimmingCharacters(in: .whitespaces),
              configured.hasPrefix("group.")
        else { return nil }
        return configured
    }()
    static let fileName = "academic_widget_display_v1.json"
    static let ddayFileName = "dday_widget_config_v1.json"
    static let ownerKey = "academic_widget_owner"

    enum LoadResult {
        case missing
        case unreadable
        case ready(AcademicWidgetDisplay)
    }

    static func load() -> LoadResult {
        guard let appGroup,
              let defaults = UserDefaults(suiteName: appGroup),
              let marker = defaults.string(forKey: defaults.bool(forKey: "academic_widget_demo") ? "academic_widget_demo_owner" : ownerKey),
              !marker.isEmpty,
              let container = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: appGroup)
        else { return .missing }
        let file = container.appendingPathComponent(defaults.bool(forKey: "academic_widget_demo") ? "academic_widget_demo_v1.json" : fileName)
        guard FileManager.default.fileExists(atPath: file.path) else { return .missing }
        do {
            let json = try String(contentsOf: file, encoding: .utf8)
            guard let display = AcademicWidgetDisplayReader.decode(json, ownerMarker: marker) else {
                return .unreadable
            }
            return .ready(display)
        } catch {
            return .unreadable
        }
    }

    static func loadDdayState() -> WidgetDdayStoreState {
        guard let appGroup,
              let container = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: appGroup)
        else { return WidgetDdayStoreState() }
        let file = container.appendingPathComponent(ddayFileName)
        guard let data = try? Data(contentsOf: file),
              let state = try? JSONDecoder().decode(WidgetDdayStoreState.self, from: data),
              state.schemaVersion == 1
        else { return WidgetDdayStoreState() }
        return state
    }
}

enum AcademicWidgetKindID {
    static let calendar = "AcademicCalendarWidget"
    static let timetable = "AcademicTimetableWidget"
    static let dday = "AcademicDdayWidget"
    static let deadlines = "AcademicDeadlineWidget"
}

enum AcademicWidgetURL {
    static let timetable = URL(string: "kwklasplus://widget/timetable")!
    static let calendar = URL(string: "kwklasplus://widget/calendar")!
    static let deadlines = URL(string: "kwklasplus://widget/deadlines")!
    static let dday = URL(string: "kwklasplus://widget/dday")!
}
