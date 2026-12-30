package com.icecream.kwklasplus.manager

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.icecream.kwklasplus.LockActivity
import com.icecream.kwklasplus.appDependencies
import com.icecream.kwklasplus.core.lock.AppLockEvent
import com.icecream.kwklasplus.core.lock.AppLockPolicy
import com.icecream.kwklasplus.core.lock.AppLockState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppLockManager {
    private const val APP_LOCK_ENABLED_KEY = "a_l_e"
    private const val BIOMETRIC_ENABLED_KEY = "b_m_e"

    @Volatile
    var isUnlocked: Boolean = false

    internal fun requestUnlock(host: Activity) {
        host.startActivity(Intent(host, LockActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra("MODE", "UNLOCK")
        })
    }

    internal fun lockAfterBackground(context: Context) {
        val state = AppLockState(isAppLockEnabled(context), isUnlocked)
        isUnlocked = AppLockPolicy().reduce(state, AppLockEvent.EnteredBackground).unlocked
    }

    fun isAppLockEnabled(context: Context): Boolean {
        return context.appDependencies.appLockPreferences.getBoolean(APP_LOCK_ENABLED_KEY, false)
    }

    fun isBiometricEnabled(context: Context): Boolean {
        return context.appDependencies.appLockPreferences.getBoolean(BIOMETRIC_ENABLED_KEY, false)
    }

    suspend fun hasPassword(context: Context): Boolean = withContext(Dispatchers.IO) {
        context.appDependencies.appLockSecretStore.readHash() != null
    }

    suspend fun verifyPassword(context: Context, input: String): Boolean = withContext(Dispatchers.IO) {
        val secrets = context.appDependencies.appLockSecretStore
        val savedHash = secrets.readHash() ?: return@withContext false
        val savedSalt = secrets.readSalt() ?: return@withContext false
        context.appDependencies.appLockCredentialCodec.verify(input, savedHash, savedSalt)
    }

    suspend fun savePassword(context: Context, password: String) = withContext(Dispatchers.IO) {
        val codec = context.appDependencies.appLockCredentialCodec
        val salt = codec.generateSalt()
        val hash = codec.hash(password, salt)
        context.appDependencies.appLockSecretStore.write(hash, salt)
    }

    suspend fun setAppLockEnabled(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        context.appDependencies.appLockPreferences.edit().putBoolean(APP_LOCK_ENABLED_KEY, enabled).apply()
        if (!enabled) {
            context.appDependencies.appLockSecretStore.clear()
            context.appDependencies.appLockPreferences.edit().putBoolean(BIOMETRIC_ENABLED_KEY, false).apply()
            isUnlocked = false
        }
    }

    suspend fun setBiometricEnabled(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        context.appDependencies.appLockPreferences.edit().putBoolean(BIOMETRIC_ENABLED_KEY, enabled).apply()
    }
}
