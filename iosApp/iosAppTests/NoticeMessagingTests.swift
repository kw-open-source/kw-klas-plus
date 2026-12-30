import UIKit
import WebKit
import XCTest
@testable import kw_klas_plus

final class NoticeMessagingTests: XCTestCase {
    @MainActor
    func testWidgetDismissesPendingOrVisiblePushWithoutReplayingIt() throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            .first { $0.activationState == .foregroundActive })
        let original = try XCTUnwrap(scene.keyWindow)
        let presentation = NoticePresentation()
        defer { presentation.close() }
        for url in [LibraryQrRouter.qrURL, AcademicWidgetRouter.calendarURL, AcademicWidgetRouter.timetableURL] {
            let info = ["v": "1", "event": "new", "category": "", "boardId": "kw", "noticeId": "123",
                        "title": "공지", "url": "https://www.kw.ac.kr/ko/life/notice.jsp", "external": "false",
                        "gcm.message_id": url.absoluteString]
            presentation.receive(info)
            if url != AcademicWidgetRouter.timetableURL {
                presentation.presentIfNeeded(in: scene)
                XCTAssertFalse(scene.keyWindow === original)
            }
            presentation.closeForWidget(URL(string: "kwklasplus://widget/unknown")!)
            XCTAssertTrue(presentation.isReading)
            presentation.closeForWidget(url)
            XCTAssertFalse(presentation.isReading)
            XCTAssertTrue(scene.keyWindow === original)
            presentation.receive(info)
            XCTAssertFalse(presentation.isReading)
        }
    }

    @MainActor
    func testReaderSurvivesReactivationAndDoesNotReplayAfterClose() throws {
        let info = ["v": "1", "event": "new", "category": "", "boardId": "kw", "noticeId": "123",
                    "title": "공지", "url": "https://www.kw.ac.kr/ko/life/notice.jsp", "external": "false",
                    "gcm.message_id": "fixture"]
        let presentation = NoticePresentation()
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            .first { $0.activationState == .foregroundActive })
        let previous = scene.keyWindow
        presentation.receive(info)
        XCTAssertTrue(presentation.isReading)
        presentation.presentIfNeeded()
        defer { presentation.close() }
        let window = try XCTUnwrap(scene.keyWindow)
        XCTAssertFalse(window === previous)
        let host = try XCTUnwrap(window.rootViewController)
        host.view.layoutIfNeeded()
        func findReader(_ view: UIView) -> WKWebView? {
            if let reader = view as? WKWebView { return reader }
            return view.subviews.compactMap(findReader).first
        }
        let reader = try XCTUnwrap(findReader(host.view))
        let readerFrame = reader.convert(reader.bounds, to: host.view)
        var expectedTop = host.view.safeAreaInsets.top
        #if compiler(>=6.4.1)
        if #available(iOS 27.1, *), host.traitCollection.verticalBarEdge != .unspecified {
            // 측면 툴바의 추가 안전 영역은 NavigationStack 안쪽의 화면에 적용된다.
            var parent = reader.next
            while parent != nil && !(parent is UIViewController) { parent = parent?.next }
            let content = try XCTUnwrap((parent as? UIViewController)?.view)
            expectedTop = content.convert(content.safeAreaLayoutGuide.layoutFrame, to: host.view).minY
        }
        #endif
        XCTAssertEqual(readerFrame.minY, expectedTop, accuracy: 2)
        XCTAssertFalse(reader.configuration.websiteDataStore.isPersistent)
        XCTAssertTrue(reader.configuration.userContentController.userScripts.isEmpty)
        presentation.handlePhase(.inactive)
        presentation.handlePhase(.background)
        presentation.handlePhase(.active)
        XCTAssertTrue(presentation.isReading)
        presentation.presentIfNeeded(in: scene)
        XCTAssertTrue(window.rootViewController === host)
        presentation.close()
        XCTAssertTrue(scene.keyWindow === previous)
        presentation.receive(info)
        XCTAssertFalse(presentation.isReading)
    }

    @MainActor
    func testExternalPushHidesExistingReaderBeforeOpeningBrowser() throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            .first { $0.activationState == .foregroundActive })
        let previous = try XCTUnwrap(scene.keyWindow)
        var reader: UIWindow?
        var opened = false
        let presentation = NoticePresentation { _, complete in
            XCTAssertTrue(reader?.isHidden == true)
            XCTAssertTrue(scene.keyWindow === previous)
            opened = true
            complete(true)
        }
        defer { presentation.close() }
        var info = ["v": "1", "event": "new", "category": "", "boardId": "kw", "noticeId": "123",
                    "title": "공지", "url": "https://www.kw.ac.kr/ko/life/notice.jsp", "external": "false",
                    "gcm.message_id": "first"]
        presentation.receive(info)
        presentation.presentIfNeeded(in: scene)
        reader = try XCTUnwrap(scene.keyWindow)
        XCTAssertFalse(reader === previous)
        info["gcm.message_id"] = "second"
        info["external"] = "true"
        presentation.receive(info)
        presentation.presentIfNeeded(in: scene)
        XCTAssertTrue(opened)
        XCTAssertTrue(presentation.isReading)
        presentation.handlePhase(.background)
        presentation.handlePhase(.active)
        XCTAssertFalse(presentation.isReading)
    }

    @MainActor
    func testOpeningBrowserWaitsForReturnAndFailedLaunchReleasesStartup() throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        var info = ["v": "1", "event": "new", "category": "", "boardId": "kw", "noticeId": "123",
                    "title": "공지", "url": "https://kwmedia.info/article", "external": "true",
                    "gcm.message_id": "fixture"]
        var success = true
        let presentation = NoticePresentation { _, complete in complete(success) }
        presentation.receive(info)
        presentation.presentIfNeeded(in: scene)
        XCTAssertTrue(presentation.isReading)
        presentation.handlePhase(.background)
        XCTAssertTrue(presentation.isReading)
        presentation.handlePhase(.active)
        XCTAssertFalse(presentation.isReading)
        success = false
        info["gcm.message_id"] = "second"
        presentation.receive(info)
        presentation.presentIfNeeded(in: scene)
        XCTAssertFalse(presentation.isReading)
    }

    func testOnlyValidatedRemoteNoticesOpen() {
        var data = ["v": "1", "event": "updated", "category": "academic", "boardId": "kw",
                    "noticeId": "123", "title": "학사", "url": "https://www.kw.ac.kr/notice", "external": "false"]
        XCTAssertNil(NoticeMessaging.link(data))
        data["gcm.message_id"] = "fixture"
        XCTAssertEqual(NoticeMessaging.link(data)?.host, "www.kw.ac.kr")
        XCTAssertEqual(PublicNotice(data)?.inApp, true)
        data["external"] = "true"
        XCTAssertEqual(PublicNotice(data)?.inApp, false)
        data["external"] = "false"
        data["url"] = "https://kwmedia.info/article"
        XCTAssertEqual(PublicNotice(data)?.inApp, false)
        data["url"] = "https://www.kw.ac.kr.example.org/notice"
        XCTAssertNil(NoticeMessaging.link(data))
    }
}
