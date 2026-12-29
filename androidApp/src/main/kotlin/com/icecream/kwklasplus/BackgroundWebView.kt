package com.icecream.kwklasplus

import android.content.Context
import android.util.AttributeSet
import android.view.View

class BackgroundWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppWebView(context, attrs, defStyleAttr) {
    var keepVisibleInBackground: Boolean = false

    override fun onWindowVisibilityChanged(visibility: Int) {
        if (visibility != View.GONE) super.onWindowVisibilityChanged(View.VISIBLE)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(
            changedView,
            if (keepVisibleInBackground && visibility != View.VISIBLE) View.VISIBLE else visibility,
        )
    }
}
