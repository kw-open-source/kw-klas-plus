package com.icecream.kwklasplus.core.lock

import platform.Foundation.NSUserDefaults

class IosAppLockStore(
    private val defaults: NSUserDefaults,
    private val secretStore: IosAppLockSecretStore,
    private val codec: AppLockCredentialCodec,
) {
    var isUnlocked: Boolean = false

    fun isEnabled(): Boolean = defaults.boolForKey(ENABLED_KEY)

    fun isBiometricEnabled(): Boolean = defaults.boolForKey(BIOMETRIC_KEY)

    fun passwordState(): IosPinState = secretStore.passwordState()

    fun hasPassword(): Boolean = passwordState() == IosPinState.PRESENT

    fun verifyPassword(input: String): Boolean {
        val savedHash = secretStore.readHash() ?: return false
        val savedSalt = secretStore.readSalt() ?: return false
        return codec.verify(input, savedHash, savedSalt)
    }

    fun savePassword(password: String) {
        trySavePassword(password)
    }

    fun tryCreatePassword(password: String): Boolean = !isEnabled() && save(password, onlyIfAbsent = true)

    fun trySavePassword(password: String): Boolean = save(password, onlyIfAbsent = false)

    private fun save(password: String, onlyIfAbsent: Boolean): Boolean {
        val generated = runCatching {
            val salt = codec.generateSalt()
            codec.hash(password, salt) to salt
        }.getOrNull() ?: return false
        return secretStore.write(generated.first, generated.second, onlyIfAbsent)
    }

    fun setEnabled(enabled: Boolean) {
        trySetEnabled(enabled)
    }

    fun trySetEnabled(enabled: Boolean): Boolean {
        if (!enabled) {
            if (!secretStore.clear()) return false
            defaults.setBool(false, ENABLED_KEY)
            defaults.setBool(false, BIOMETRIC_KEY)
            isUnlocked = false
            return !isEnabled() && !isBiometricEnabled()
        }
        if (!hasPassword()) return false
        defaults.setBool(true, ENABLED_KEY)
        return isEnabled()
    }

    fun setBiometricEnabled(enabled: Boolean) {
        defaults.setBool(enabled, BIOMETRIC_KEY)
        defaults.synchronize()
    }

    fun currentSettings(): AppLockSettings = AppLockSettings(
        enabled = isEnabled(),
        biometricEnabled = isBiometricEnabled(),
        hasPassword = hasPassword(),
    )

    fun currentState(): AppLockState = AppLockState(
        enabled = isEnabled(),
        unlocked = isUnlocked,
    )

    private companion object {
        const val ENABLED_KEY = "a_l_e"
        const val BIOMETRIC_KEY = "b_m_e"
    }
}
