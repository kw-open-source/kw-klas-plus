package com.icecream.kwklasplus.core.auth

import com.icecream.kwklasplus.core.web.JavaScriptArgument
import com.icecream.kwklasplus.core.web.LegacyWebCallback
import com.icecream.kwklasplus.core.web.LegacyWebScripts

object IosWebAuthScripts {
    const val TIMEOUT_MILLIS: Long = 15_000

    fun loginSetInitial(accountId: String, encryptedPassword: String): String =
        LegacyWebScripts.call(
            LegacyWebCallback.LOGIN_SET_INITIAL,
            JavaScriptArgument.Text("on"),
            JavaScriptArgument.Text(accountId),
            JavaScriptArgument.Text(encryptedPassword),
        ).reveal()
}
