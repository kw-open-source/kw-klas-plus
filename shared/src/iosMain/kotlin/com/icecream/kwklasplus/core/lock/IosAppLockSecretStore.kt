package com.icecream.kwklasplus.core.lock

import com.icecream.kwklasplus.core.platform.SecureKey
import com.icecream.kwklasplus.core.security.IosKeychainSecureStore
import com.icecream.kwklasplus.core.security.SecretValue

enum class IosPinState { PRESENT, ABSENT, UNAVAILABLE }

class IosAppLockSecretStore private constructor(
    private val secureStore: IosKeychainSecureStore?,
    private val memory: MutableMap<SecureKey, SecretValue>?,
) {
    constructor(secureStore: IosKeychainSecureStore) : this(secureStore, null)

    fun readHash(): String? = readRaw(SecureKey.APP_LOCK_HASH)?.reveal()

    fun readSalt(): String? = readRaw(SecureKey.APP_LOCK_SALT)?.reveal()

    internal fun passwordState(): IosPinState {
        val previous = readPreviousStrict() ?: return IosPinState.UNAVAILABLE
        return when {
            previous.first == null && previous.second == null -> IosPinState.ABSENT
            previous.first != null && previous.second != null -> IosPinState.PRESENT
            else -> IosPinState.UNAVAILABLE
        }
    }

    fun write(hash: String, salt: String): Boolean = write(hash, salt, onlyIfAbsent = false)

    internal fun write(hash: String, salt: String, onlyIfAbsent: Boolean): Boolean {
        val previous = readPreviousStrict() ?: return false
        if (onlyIfAbsent && (previous.first != null || previous.second != null)) return false
        return runCatching {
            writeRaw(SecureKey.APP_LOCK_HASH, SecretValue.of(hash))
            writeRaw(SecureKey.APP_LOCK_SALT, SecretValue.of(salt))
            check(readHash() == hash && readSalt() == salt)
            true
        }.getOrElse {
            restore(SecureKey.APP_LOCK_HASH, previous.first)
            restore(SecureKey.APP_LOCK_SALT, previous.second)
            false
        }
    }

    fun clear(): Boolean {
        val previous = readPreviousStrict() ?: return false
        val hashCleared = runCatching { removeRaw(SecureKey.APP_LOCK_HASH) }.isSuccess
        val saltCleared = runCatching { removeRaw(SecureKey.APP_LOCK_SALT) }.isSuccess
        if (hashCleared && saltCleared) return true
        restore(SecureKey.APP_LOCK_HASH, previous.first)
        restore(SecureKey.APP_LOCK_SALT, previous.second)
        return false
    }

    private fun readPreviousStrict(): Pair<SecretValue?, SecretValue?>? = runCatching {
        if (secureStore != null) {
            secureStore.readStrictNow(SecureKey.APP_LOCK_HASH) to secureStore.readStrictNow(SecureKey.APP_LOCK_SALT)
        } else {
            memory?.get(SecureKey.APP_LOCK_HASH) to memory?.get(SecureKey.APP_LOCK_SALT)
        }
    }.getOrNull()

    private fun readRaw(key: SecureKey): SecretValue? =
        if (secureStore != null) secureStore.readNow(key) else memory?.get(key)

    private fun writeRaw(key: SecureKey, value: SecretValue) {
        if (secureStore != null) secureStore.writeNow(key, value) else memory?.set(key, value)
    }

    private fun removeRaw(key: SecureKey) {
        if (secureStore != null) secureStore.removeNow(key) else memory?.remove(key)
    }

    private fun restore(key: SecureKey, value: SecretValue?) {
        runCatching {
            if (value == null) removeRaw(key) else writeRaw(key, value)
        }
    }

    companion object {
        internal fun inMemory(): IosAppLockSecretStore = IosAppLockSecretStore(null, mutableMapOf())
    }
}
