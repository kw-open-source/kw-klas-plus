import Foundation

enum AcademicWidgetRouter {
    static let timetableURL = URL(string: "kwklasplus://widget/timetable")!
    static let calendarURL = URL(string: "kwklasplus://widget/calendar")!
    static let deadlinesURL = URL(string: "kwklasplus://widget/deadlines")!
    static let ddayURL = URL(string: "kwklasplus://widget/dday")!

    static func tab(from url: URL) -> String? {
        guard url.scheme == "kwklasplus",
              url.host == "widget",
              url.user == nil,
              url.password == nil,
              url.query == nil,
              url.fragment == nil
        else { return nil }
        switch url.path {
        case "/timetable": return "timetable"
        case "/calendar": return "calendar"
        case "/deadlines": return "feed"
        case "/dday": return "calendar"
        default: return nil
        }
    }
}
