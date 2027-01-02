import Shared
import WidgetKit

final class IosAcademicWidgetReloader: AcademicWidgetTimelineReloader {
    func reload() {
        WidgetCenter.shared.reloadTimelines(ofKind: AcademicWidgetKind.calendar)
        WidgetCenter.shared.reloadTimelines(ofKind: AcademicWidgetKind.timetable)
        WidgetCenter.shared.reloadTimelines(ofKind: AcademicWidgetKind.dday)
        WidgetCenter.shared.reloadTimelines(ofKind: AcademicWidgetKind.deadlines)
        AcademicSpotlightIndexer.shared.scheduleReindex()
    }
}

enum AcademicWidgetKind {
    static let calendar = "AcademicCalendarWidget"
    static let timetable = "AcademicTimetableWidget"
    static let dday = "AcademicDdayWidget"
    static let deadlines = "AcademicDeadlineWidget"
}
