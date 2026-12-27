package com.icecream.kwklasplus.ui.web

import android.view.ViewGroup
import com.icecream.kwklasplus.appDependencies
import com.icecream.kwklasplus.configureAppWebView
import com.icecream.kwklasplus.platform.web.AndroidBridgeMessageAdapter
import com.icecream.kwklasplus.platform.web.AndroidWebSurface
import com.icecream.kwklasplus.platform.web.AndroidWebSurfaceClient
import com.icecream.kwklasplus.core.bridge.BridgeSurface
import com.icecream.kwklasplus.core.bridge.BridgeHandlerResult
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.icecream.kwklasplus.notification.PublicNoticeViewer
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ComposeWebViewHostTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun nativeRequestsUseDeviceWebViewAgentAndKeepSchoolToken() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val expected = android.webkit.WebSettings.getDefaultUserAgent(context)
        assertEquals("$expected NuriwareApp", context.appDependencies.klasUserAgent.legacyHeaderValue())
    }

    @Test
    fun navigationInvalidatesBridgeAndBlocksLocalFiles() {
        composeRule.runOnUiThread {
            val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
            val web = WebView(context)
            val scope = MainScope()
            val adapter = AndroidBridgeMessageAdapter(web, BridgeSurface.HOME, scope, { BridgeHandlerResult.Success() })
            try {
                web.configureAppWebView()
                assertTrue(!web.settings.allowFileAccess && !web.settings.allowContentAccess)
                adapter.install()
                val previous = requireNotNull(AndroidBridgeMessageAdapter.navigationGeneration(web))
                AndroidWebSurfaceClient(AndroidWebSurface(web)).onPageStarted(web, "https://klasplus.yuntae.in/", null)
                assertEquals(previous + 1, AndroidBridgeMessageAdapter.navigationGeneration(web))
            } finally {
                adapter.dispose()
                scope.cancel()
                web.destroy()
            }
        }
    }

    @Test
    fun noticeBrowserButtonOverlaysBottomEndWhileLoadingInDarkMode() {
        var opened = 0
        composeRule.setContent {
            val context = LocalContext.current
            val webView = remember { WebView(context) }
            KlasPlusTheme(darkTheme = true) {
                PublicNoticeViewer(webView, isLoading = true) { opened++ }
            }
        }
        composeRule.onNodeWithContentDescription("뒤로").assertDoesNotExist()
        val webBounds = composeRule.onNodeWithTag("compose_web_view").getUnclippedBoundsInRoot()
        val browserButton = composeRule.onNodeWithContentDescription("다른 브라우저로 열기").assertIsDisplayed()
        val buttonBounds = browserButton.getUnclippedBoundsInRoot()
        assertTrue(buttonBounds.left >= (webBounds.left + webBounds.right) / 2)
        assertTrue(buttonBounds.top >= (webBounds.top + webBounds.bottom) / 2)
        assertTrue(buttonBounds.bottom <= webBounds.bottom)
        browserButton.performClick()
        assertEquals(1, opened)
    }

    @Test
    fun hostsExistingWebViewAndCoversItWhileLoading() {
        lateinit var hostedWebView: WebView
        composeRule.setContent {
            val context = LocalContext.current
            val webView = remember { WebView(context) }.also {
                hostedWebView = it
            }
            KlasPlusTheme {
                ComposeWebViewHost(
                    webView = webView,
                    isLoading = true,
                )
            }
        }

        composeRule.onNodeWithTag("compose_web_view").assertIsDisplayed()
        composeRule.onNodeWithTag("compose_web_loading").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, hostedWebView.layoutParams.width)
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, hostedWebView.layoutParams.height)
        }
    }

    @Test
    fun hostsRefreshContainerWithoutReplacingItsWebViewChild() {
        composeRule.setContent {
            val context = LocalContext.current
            val refreshLayout = remember {
                SwipeRefreshLayout(context).apply {
                    addView(WebView(context))
                }
            }
            KlasPlusTheme {
                ComposeRefreshableWebViewHost(
                    refreshLayout = refreshLayout,
                    isLoading = false,
                )
            }
        }

        composeRule.onNodeWithTag("compose_refreshable_web_view").assertIsDisplayed()
    }

    @Test
    fun hostsMultiWebViewPlatformContainer() {
        composeRule.setContent {
            val context = LocalContext.current
            val container = remember {
                FrameLayout(context).apply {
                    addView(WebView(context))
                    addView(WebView(context))
                }
            }
            KlasPlusTheme {
                ComposePlatformViewHost(
                    contentView = container,
                    isLoading = false,
                    contentTag = "lecture_web_container",
                )
            }
        }

        composeRule.onNodeWithTag("lecture_web_container").assertIsDisplayed()
    }
}
