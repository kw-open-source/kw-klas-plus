package com.icecream.kwklasplus.core.auth

data class LoginFailureNotice(
    val title: String,
    val message: String,
    val credentialMismatch: Boolean = false,
    val webAction: Boolean = true,
    val diagnosticSummary: String? = null,
)

object LoginFailureNotices {
    const val SUPPORT_EMAIL = "hey@yuntae.in"
    const val SUPPORT_TITLE = "로그인 진단 정보를 공유할까요?"
    const val SUPPORT_MESSAGE = "학번, 비밀번호와 세션 정보는 보내지 않아요. 단계별 응답 요약을 이메일에서 확인하고 직접 보낼 수 있어요."
    const val OPEN_KLAS = "KLAS 웹 열기"
    const val CONTACT = "문의하기"
    const val OPEN_EMAIL = "이메일 열기"

    fun notice(failure: AuthFailure, returning: Boolean, responseSummary: String?): LoginFailureNotice = when (failure) {
        AuthFailure.InvalidCredentials, is AuthFailure.CredentialMismatch -> {
            val count = (failure as? AuthFailure.CredentialMismatch)?.failureCount
            val message = buildString {
                if (returning) append("비밀번호가 변경되었을 수 있어요. ")
                append("학번과 비밀번호를 다시 확인해 주세요.")
                if (count != null) append("\n로그인 실패 횟수: ${count}회")
            }
            LoginFailureNotice("학번 또는 비밀번호가 일치하지 않아요", message, credentialMismatch = true, webAction = false)
        }
        AuthFailure.TwoFactorRequired -> LoginFailureNotice(
            "2차 인증이 필요해요",
            "KLAS 보안 정책에 따라 해외 또는 VPN에서 접속하면 KLAS+에서 로그인할 수 없어요. 공식 앱이나 KLAS 웹에서 2차 인증을 진행해 주세요.",
        )
        AuthFailure.CaptchaRequired -> LoginFailureNotice(
            "자동 입력 방지 문자를 입력해 주세요",
            "비밀번호를 3회 이상 틀리면 KLAS+에서 로그인할 수 없어요. PC나 KLAS 웹에서 자동 입력 방지 문자를 입력해 로그인한 뒤 다시 시도해 주세요.",
        )
        AuthFailure.TemporaryPasswordChangeRequired -> LoginFailureNotice(
            "임시 비밀번호를 바꿔 주세요",
            "임시 비밀번호로는 KLAS+에서 로그인할 수 없어요. 공식 앱이나 KLAS 웹에서 비밀번호를 바꾼 뒤 다시 시도해 주세요.",
        )
        else -> {
            val reason = when (failure) {
                AuthFailure.Timeout -> "KLAS가 제시간에 응답하지 않았어요."
                AuthFailure.Network -> "KLAS에 연결할 수 없어요."
                AuthFailure.Storage -> "로그인 정보를 안전하게 저장하지 못했어요."
                AuthFailure.MalformedResponse -> "KLAS 응답을 읽을 수 없어요."
                AuthFailure.UnrecognizedConfirmation -> "KLAS가 로그인 요청을 거절했어요."
                else -> "KLAS에 로그인하지 못했어요."
            }
            LoginFailureNotice(
                "로그인하지 못했어요",
                "$reason 공식 앱이나 KLAS 웹에서 로그인해 보세요.",
                diagnosticSummary = responseSummary ?: reason,
            )
        }
    }
}
