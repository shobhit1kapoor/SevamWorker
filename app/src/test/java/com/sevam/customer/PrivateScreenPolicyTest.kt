package com.sevam.customer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PrivateScreenPolicyTest {
    @Test
    fun sensitiveRoutesAndEditorsAreProtected() {
        listOf("admin-review", "onboarding", "otp").forEach {
            assertThat(requiresPrivateScreen(it, null)).isTrue()
        }
        listOf("payout", "profile", "kyc", "closure", "adminThread", "thread").forEach {
            assertThat(requiresPrivateScreen("profile", it)).isTrue()
        }
    }

    @Test
    fun ordinaryDashboardScreensRemainShareable() {
        listOf("login", "home", "jobs", "earnings", "profile").forEach {
            assertThat(requiresPrivateScreen(it, null)).isFalse()
        }
    }
}
