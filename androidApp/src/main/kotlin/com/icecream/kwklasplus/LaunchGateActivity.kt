package com.icecream.kwklasplus

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.icecream.kwklasplus.core.LaunchGate
import com.icecream.kwklasplus.core.GateState
import com.icecream.kwklasplus.core.LaunchNotice
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import kotlinx.coroutines.flow.MutableStateFlow

internal class LaunchAccess : Application.ActivityLifecycleCallbacks {
    var gate = LaunchGate()
        private set
    private var activities = 0
    val state = MutableStateFlow(GateState(null))
    private var resumed: Activity? = null

    override fun onActivityCreated(activity: Activity, state: Bundle?) {
        activities++
        if (!activity.javaClass.name.startsWith("com.icecream.kwklasplus.")) return
        val launch = gate
        launch.start {
            if (launch !== gate) return@start
            this.state.value = it
            if (it.notice != null) resumed?.let(::cover)
        }
    }

    private fun cover(activity: Activity) {
        if (activity is LaunchGateActivity || activity is com.icecream.kwklasplus.notification.PublicNoticeActivity ||
            activity.isFinishing || activity.isDestroyed) return
        activity.startActivity(Intent(activity, LaunchGateActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    override fun onActivityResumed(activity: Activity) {
        resumed = activity
        if (state.value.notice != null) cover(activity)
    }

    override fun onActivityPaused(activity: Activity) {
        if (resumed === activity) resumed = null
    }

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivityDestroyed(activity: Activity) {
        activities--
        if (activities == 0 && activity.isFinishing && !activity.isChangingConfigurations) {
            gate.close()
            gate = LaunchGate()
            state.value = GateState(null)
        }
    }
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
}

class LaunchGateActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val access = (application as MainApplication).access
        if (access.state.value.notice == null) return finish()
        setContent {
            val state by access.state.collectAsState()
            val notice = state.notice
            if (notice == null) {
                LaunchedEffect(Unit) { finish() }
                return@setContent
            }
            BackHandler { moveTaskToBack(true) }
            KlasPlusTheme {
                LaunchGateScreen(notice, state, access.gate::retry, access.gate::bypass)
            }
        }
    }
}

@Composable
internal fun LaunchGateScreen(
    notice: LaunchNotice,
    state: GateState,
    onRetry: () -> Unit,
    onBypass: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(24.dp)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.launch_pang),
                    contentDescription = null,
                    modifier = Modifier.size(width = 80.dp, height = 100.dp),
                )
                Text(notice.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(notice.message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                notice.endLabel?.let {
                    Text("종료 예정  $it", style = MaterialTheme.typography.bodySmall)
                }
            }
            Button(
                onClick = onRetry,
                enabled = state.canRetry,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(state.retryLabel, style = MaterialTheme.typography.titleMedium) }
            notice.buttonText?.let { label ->
                TextButton(
                    onClick = onBypass,
                    enabled = !state.retrying,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text(label) }
            }
        }
    }
}
