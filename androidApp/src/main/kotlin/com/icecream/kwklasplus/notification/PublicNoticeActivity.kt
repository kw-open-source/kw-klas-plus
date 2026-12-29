package com.icecream.kwklasplus.notification

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.icecream.kwklasplus.appNightMode
import com.icecream.kwklasplus.destroyOwnedWebView
import com.icecream.kwklasplus.core.demo.DemoSession
import com.icecream.kwklasplus.core.notification.NoticeLink
import com.icecream.kwklasplus.core.web.KlasWebAutomationScripts
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import com.icecream.kwklasplus.ui.web.ComposeWebViewHost

internal fun Activity.openPublicLink(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) }
        .onFailure { Toast.makeText(this, "공지를 열 수 없어요.", Toast.LENGTH_SHORT).show() }
}

class PublicNoticeActivity : AppCompatActivity() {
    companion object {
        fun intent(host: Activity, url: String) =
            Intent(host, PublicNoticeActivity::class.java).setData(Uri.parse(url))
    }

    private var loading by mutableStateOf(true)
    private var reader: WebView? = null

    override fun attachBaseContext(newBase: Context) {
        delegate.localNightMode = newBase.appNightMode
        super.attachBaseContext(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.dataString ?: return finish()
        if (DemoSession.active || !NoticeLink.inApp(url, false)) return finish()
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            openPublicLink(url)
            return finish()
        }
        enableEdgeToEdge()
        val view = WebView(this)
        reader = view
        if (runCatching { WebViewCompat.setProfile(view, "public_notices") }.isFailure) {
            openPublicLink(url)
            return finish()
        }
        view.setDownloadListener { target, _, _, _, _ ->
            loading = false
            openPublicLink(if (NoticeLink.inApp(target, false)) target else url)
        }
        view.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            javaScriptEnabled = true
            domStorageEnabled = true
        }
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                loading = true
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                if (request.isForMainFrame) loading = false
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) {
                    val sub = request.url.toString()
                    return !(sub == "about:blank" || NoticeLink.inApp(sub, false))
                }
                val target = request.url
                if (NoticeLink.inApp(target.toString(), false)) return false
                loading = false
                if (request.hasGesture() && target.scheme.equals("https", ignoreCase = true) && !target.host.isNullOrBlank() &&
                    target.userInfo == null && target.port == -1
                ) openPublicLink(target.toString())
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                loading = false
                if (NoticeLink.inApp(url, false) && Uri.parse(url).lastPathSegment == "notice.jsp") {
                    view.evaluateJavascript(KlasWebAutomationScripts.makeNoticeScrollable().reveal(), null)
                }
            }
        }
        fun back() {
            if (view.canGoBack()) view.goBack() else finish()
        }
        setContent {
            KlasPlusTheme {
                PublicNoticeViewer(view, isLoading = loading) {
                    openPublicLink(view.url?.takeIf { NoticeLink.inApp(it, false) } ?: url)
                }
            }
            BackHandler { back() }
        }
        if (savedInstanceState == null || view.restoreState(savedInstanceState) == null) view.loadUrl(url)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        reader?.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        reader?.destroyOwnedWebView()
        reader = null
        super.onDestroy()
    }
}

@Composable
internal fun PublicNoticeViewer(
    webView: WebView,
    isLoading: Boolean,
    onOpenBrowser: () -> Unit,
) {
    val overlayInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    Box(Modifier.fillMaxSize()) {
        ComposeWebViewHost(webView, isLoading = isLoading)
        Surface(
            onClick = onOpenBrowser,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(overlayInsets)
                .imePadding()
                .padding(16.dp)
                .size(48.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.primary,
            shadowElevation = 4.dp,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = "다른 브라우저로 열기",
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}
