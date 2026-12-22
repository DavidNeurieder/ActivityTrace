package com.activitytrace.capture

/**
 * In-memory blocked-app policy. Until the persisted policy has been loaded it
 * fails closed: capturing content from an app that might be blocked is worse
 * than briefly capturing nothing.
 */
internal class BlockedAppPolicy {
    private val blocked = mutableSetOf<String>()
    private var loaded = false

    fun update(appPackages: Collection<String>) {
        synchronized(this) {
            blocked.clear()
            blocked.addAll(appPackages)
            loaded = true
        }
    }

    fun isBlocked(appPackage: String): Boolean = synchronized(this) {
        !loaded || blocked.contains(appPackage)
    }

    fun isLoaded(): Boolean = synchronized(this) { loaded }
}
