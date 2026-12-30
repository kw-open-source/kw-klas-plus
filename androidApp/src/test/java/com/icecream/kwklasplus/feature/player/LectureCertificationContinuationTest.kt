package com.icecream.kwklasplus.feature.player

import org.junit.Assert.*
import org.junit.Test

class LectureCertificationContinuationTest {
    @Test fun copyrightNoticesDoNotIncludeCertificationOrPlaybackErrors() {
        assertTrue(isLectureCopyrightNotice("강의 영상은 저작권법의 보호를 받습니다."))
        assertTrue(isLectureCopyrightNotice("강의 자료의 무단 복제 및 배포를 금합니다."))
        assertTrue(isLectureCopyrightNotice("본 저작물은 수업 목적으로만 사용할 수 있습니다."))
        assertFalse(isLectureCopyrightNotice("본인 인증이 완료되었습니다."))
        assertFalse(isLectureCopyrightNotice("인증에 실패하였습니다."))
        assertFalse(isLectureCopyrightNotice("강의 재생 시간이 만료되었습니다."))
    }

    @Test fun onlyExplicitSuccessConsumesThePendingLectureOnce() {
        val continuation = LectureCertificationContinuation<String>()
        continuation.begin("viewer-A")
        assertNull(continuation.onAlert("인증에 실패하였습니다."))
        assertNull(continuation.onAlert("인증이 취소되었습니다."))
        assertNull(continuation.onAlert("인증 완료 후 다시 시도해주세요."))
        assertEquals("viewer-A", continuation.onAlert("본인 인증이 완료 되었습니다."))
        assertNull(continuation.onAlert("인증이 완료되었습니다."))
    }

    @Test fun navigationOrCancellationClearsThePendingLecture() {
        val continuation = LectureCertificationContinuation<String>()
        continuation.begin("viewer-A")
        continuation.clear()
        assertNull(continuation.onAlert("인증이 완료되었습니다."))
        continuation.begin("viewer-B")
        assertEquals("viewer-B", continuation.onAlert("인증되었습니다."))
    }
}
