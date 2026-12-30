import SwiftUI
import WidgetKit

@main
enum KlasWidgetBundleLauncher {
    static func main() {
        if #available(iOS 17.0, *) {
            KlasWidgetBundle17.main()
        } else {
            KlasWidgetBundle16.main()
        }
    }
}

@available(iOS 17.0, *)
struct KlasWidgetBundle17: WidgetBundle {
    var body: some Widget {
        LibraryQRWidget()
        AcademicCalendarWidget()
        AcademicTimetableWidget()
        AcademicDeadlineWidget()
        AcademicDdayWidget()
    }
}

struct KlasWidgetBundle16: WidgetBundle {
    var body: some Widget {
        LibraryQRWidget()
        AcademicCalendarWidget()
        AcademicTimetableWidget()
        AcademicDeadlineWidget()
        AcademicDdayLegacyWidget()
    }
}
