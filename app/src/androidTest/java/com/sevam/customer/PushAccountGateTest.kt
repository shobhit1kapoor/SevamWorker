package com.sevam.customer

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sevam.customer.notifications.pushMatchesSession
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PushAccountGateTest {
    @Test
    fun onlyMatchingSignedInAccountReceivesAlerts() {
        val subject = Base64.encodeToString("""{"sub":"worker-a"}""".toByteArray(),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val token = "header.$subject.signature"
        assertTrue(pushMatchesSession(token, "refresh", "worker-a"))
        assertFalse(pushMatchesSession(token, "refresh", "worker-b"))
        assertFalse(pushMatchesSession(token, null, "worker-a"))
        assertFalse(pushMatchesSession("invalid", "refresh", "worker-a"))
        assertFalse(pushMatchesSession(token, "refresh", null))
    }
}
