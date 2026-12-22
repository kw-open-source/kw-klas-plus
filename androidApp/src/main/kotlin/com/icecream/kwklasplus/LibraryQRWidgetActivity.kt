package com.icecream.kwklasplus

import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import android.os.Bundle
import androidx.fragment.app.DialogFragment
import com.icecream.kwklasplus.modal.LibraryQRModal
import com.icecream.kwklasplus.feature.auth.LoginFunnelStatus

class LibraryQRWidgetActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: Context) {
        delegate.localNightMode = when (newBase.appPreferences.getString(AppPrefs.APP_THEME, "system")) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        super.attachBaseContext(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (LoginFunnelStatus.blocksHome(appPreferences.getString(LoginFunnelStatus.KEY, null))) {
            startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            finish()
            return
        }
        
        val sharedPreferences = appPreferences
        val stdNumber = sharedPreferences.getString(AppPrefs.LIBRARY_STD_NUMBER, null)
        val phone = sharedPreferences.getString(AppPrefs.LIBRARY_PHONE, null)
        val password = getLibraryPassword()

        if (stdNumber.isNullOrBlank() || phone.isNullOrBlank() || password.isNullOrBlank()) {
            startActivity(Intent(this, HomeActivity::class.java).apply {
                action = HomeActivity.ACTION_OPEN_LIBRARY_SETTINGS
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
            finish()
            return
        }

        if (savedInstanceState != null) return
        val modal = LibraryQRModal.newInstance(true)
        modal.setStyle(DialogFragment.STYLE_NORMAL, R.style.RoundCornerBottomSheetDialogTheme)
        modal.show(supportFragmentManager, LibraryQRModal.TAG)
    }
}
