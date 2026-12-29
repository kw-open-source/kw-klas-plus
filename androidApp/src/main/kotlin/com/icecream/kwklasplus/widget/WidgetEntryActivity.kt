package com.icecream.kwklasplus.widget

import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.icecream.kwklasplus.HomeActivity
import com.icecream.kwklasplus.LockActivity
import com.icecream.kwklasplus.LoginActivity
import com.icecream.kwklasplus.MainActivity
import com.icecream.kwklasplus.VideoPlayerActivity
import com.icecream.kwklasplus.manager.AppLockManager

class WidgetEntryActivity : AppCompatActivity() {
    private val unlock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && AppLockManager.isUnlocked) openApp() else finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        if (AppLockManager.isAppLockEnabled(this) && !AppLockManager.isUnlocked) {
            unlock.launch(Intent(this, LockActivity::class.java).putExtra("MODE", "UNLOCK"))
        } else openApp()
    }

    private fun openApp() {
        val main = WidgetNavigation.forward(intent, Intent(this, MainActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pip = VideoPlayerActivity.pipTask()
        if (pip == null) {
            startActivity(main.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            // PiP로 분리된 태스크도 앱과 affinity가 같아 NEW_TASK만으로는 구분할 수 없다.
            val started = runCatching {
                val tasks = getSystemService(ActivityManager::class.java).appTasks
                    .mapNotNull { task -> task.taskInfo?.let { task to it } }
                    .filter { (_, info) -> info.taskId != pip.current && info.baseActivity != null }
                val target = tasks.firstOrNull { (_, info) -> info.taskId == pip.original }
                    ?: tasks.firstOrNull { (_, info) ->
                        info.baseActivity?.className in setOf(
                            HomeActivity::class.java.name, MainActivity::class.java.name, LoginActivity::class.java.name,
                        )
                    }
                target?.first?.startActivity(this, main, null)
            }.getOrNull()
            if (started == null) {
                startActivity(main.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
            }
        }
        finish()
    }
}
