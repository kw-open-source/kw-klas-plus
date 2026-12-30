package com.icecream.kwklasplus.feature.player

import android.content.Context
import android.webkit.JsResult
import android.widget.Toast
import com.icecream.kwklasplus.isTrustedAppWebUrl
import com.icecream.kwklasplus.isTrustedKlasContentUrl

internal const val LECTURE_COPYRIGHT_NOTICE_TOAST =
    "강의 영상은 저작권 보호 대상이에요. 무단 복제·배포할 수 없어요."

internal fun Context.handleLectureCopyrightNotice(
    url: String?,
    message: String?,
    result: JsResult?,
    showToast: (String) -> Unit = { Toast.makeText(this, it, Toast.LENGTH_LONG).show() },
): Boolean {
    if (url == null || message == null || result == null) return false
    if (!url.isTrustedKlasContentUrl() && !url.isTrustedAppWebUrl()) return false
    val toastMessage = lectureCopyrightNoticeToastMessage(message) ?: return false
    result.confirm()
    showToast(toastMessage)
    return true
}

internal fun lectureCopyrightNoticeToastMessage(message: String): String? =
    if (isLectureCopyrightNotice(message)) LECTURE_COPYRIGHT_NOTICE_TOAST else null

internal fun isLectureCopyrightNotice(message: String): Boolean {
    val text = message.filterNot(Char::isWhitespace)
    return "저작권" in text || "저작물" in text || "무단복제" in text || "무단배포" in text
}
