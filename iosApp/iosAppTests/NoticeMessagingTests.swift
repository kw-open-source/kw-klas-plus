import XCTest
@testable import kw_klas_plus

final class NoticeMessagingTests: XCTestCase {
    func testOnlyValidatedRemoteNoticesOpen() {
        var data = ["v": "1", "event": "updated", "category": "academic", "boardId": "kw",
                    "noticeId": "123", "title": "학사", "url": "https://www.kw.ac.kr/notice", "external": "false"]
        XCTAssertNil(NoticeMessaging.link(data))
        data["gcm.message_id"] = "fixture"
        XCTAssertEqual(NoticeMessaging.link(data)?.host, "www.kw.ac.kr")
        data["url"] = "https://www.kw.ac.kr.example.org/notice"
        XCTAssertNil(NoticeMessaging.link(data))
    }
}
