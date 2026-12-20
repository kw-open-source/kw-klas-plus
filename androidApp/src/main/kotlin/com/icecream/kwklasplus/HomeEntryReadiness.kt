package com.icecream.kwklasplus

internal class HomeEntryReadiness {
    private var generation = 0L
    private var documentFinished = false
    private var bridgeReady = false
    private var visualStateRequested = false
    private var presented = false
    var failed = false
        private set

    val canRequestVisualState: Boolean
        get() = documentFinished && bridgeReady && !visualStateRequested && !failed

    fun beginNavigation(): Long {
        documentFinished = false
        bridgeReady = false
        visualStateRequested = false
        presented = false
        failed = false
        return ++generation
    }

    fun documentFinished() { documentFinished = true }

    fun bridgeReady() { bridgeReady = true }

    fun requestVisualState(): Long? {
        if (!canRequestVisualState) return null
        visualStateRequested = true
        return generation
    }

    fun visualStateReady(requestId: Long): Boolean {
        if (requestId != generation || !visualStateRequested || failed || presented) return false
        presented = true
        return true
    }

    fun fail(requestId: Long): Boolean {
        if (requestId != generation || failed || presented) return false
        failed = true
        return true
    }
}
