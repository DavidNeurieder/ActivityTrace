package com.activitytrace.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedAppPolicyTest {

    @Test
    fun `fails closed before the policy is loaded`() {
        val policy = BlockedAppPolicy()

        assertTrue(policy.isBlocked("com.any.app"))
        assertFalse(policy.isLoaded())
    }

    @Test
    fun `live updates apply immediately`() {
        val policy = BlockedAppPolicy()

        policy.update(listOf("com.blocked"))
        assertTrue(policy.isBlocked("com.blocked"))
        assertFalse(policy.isBlocked("com.allowed"))

        policy.update(emptyList())
        assertFalse(policy.isBlocked("com.blocked"))
    }
}
