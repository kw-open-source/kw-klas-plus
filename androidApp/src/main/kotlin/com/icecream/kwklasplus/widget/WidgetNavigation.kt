package com.icecream.kwklasplus.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.icecream.kwklasplus.HomeActivity
import com.icecream.kwklasplus.core.academic.WidgetDestination

object WidgetNavigation {
    private const val PENDING_URI = "pending_widget_uri"

    private const val PENDING_LIBRARY = "pending_library_settings"

    fun savePending(intent: Intent, state: Bundle) {
        state.putBoolean(PENDING_LIBRARY, intent.action == HomeActivity.ACTION_OPEN_LIBRARY_SETTINGS)
        state.putString(PENDING_URI, WidgetDestination.fromUri(intent.dataString)?.uri)
    }

    fun restorePending(intent: Intent, state: Bundle?) {
        if (state != null) {
            if (state.getBoolean(PENDING_LIBRARY)) intent.action = HomeActivity.ACTION_OPEN_LIBRARY_SETTINGS
            else if (intent.action == HomeActivity.ACTION_OPEN_LIBRARY_SETTINGS) intent.action = null
            intent.data = WidgetDestination.fromUri(state.getString(PENDING_URI))?.let { Uri.parse(it.uri) }
        }
    }

    fun homeIntent(context: Context, source: Intent, reuseHome: Boolean): Intent {
        val home = forward(source, Intent(context, HomeActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        // 재로그인 후에는 이전 세션의 WebView를 재사용하지 않는다.
        if (reuseHome) home.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return home
    }

    fun forward(source: Intent, target: Intent): Intent = target.apply {
        if (source.action == HomeActivity.ACTION_OPEN_LIBRARY_SETTINGS) {
            action = HomeActivity.ACTION_OPEN_LIBRARY_SETTINGS
        }
        WidgetDestination.fromUri(source.dataString)?.let { data = Uri.parse(it.uri) }
    }
}
