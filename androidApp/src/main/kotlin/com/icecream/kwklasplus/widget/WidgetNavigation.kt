package com.icecream.kwklasplus.widget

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

    fun forward(source: Intent, target: Intent): Intent = target.apply {
        if (source.action == HomeActivity.ACTION_OPEN_LIBRARY_SETTINGS) {
            action = HomeActivity.ACTION_OPEN_LIBRARY_SETTINGS
        }
        WidgetDestination.fromUri(source.dataString)?.let { data = Uri.parse(it.uri) }
    }
}
