package com.sevam.customer

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.rules.RuleChain

class PartnerNavigationTest {
    private val permission: TestRule = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        TestRule { base, _ -> base }
    }

    private val compose = createAndroidComposeRule<SevamActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(permission).around(compose)

    private fun scrollToLoginAction(label: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performClick()
    }

    @Test
    fun debugOnboardingOpensBasicProfile() {
        scrollToLoginAction("Onboarding")
        compose.onNodeWithText("Set up your partner profile").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Basic profile"))
        compose.onNodeWithText("Basic profile").assertIsDisplayed()
    }

    @Test
    fun debugDashboardNavigatesBetweenSections() {
        scrollToLoginAction("Home")
        compose.onNodeWithText("Ramesh Kumar").assertIsDisplayed()
        compose.onNodeWithText("Jobs").performClick()
        compose.onNodeWithText("New Job Requests").assertIsDisplayed()
        compose.onNodeWithText("Earnings").performClick()
        compose.onNodeWithText("Recent Earnings").assertIsDisplayed()
        compose.onNodeWithText("Profile").performClick()
        compose.onNodeWithText("Ramesh Kumar").assertIsDisplayed()
    }

    @Test
    fun notificationSettingsShowsDeviceStatus() {
        scrollToLoginAction("Home")
        compose.onNodeWithText("Profile").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Notification Settings"))
        compose.onNodeWithText("Notification Settings").performClick()
        compose.onNodeWithText("Device notifications").assertExists()
    }

    @Test
    fun notificationOpensRequestsInExistingSession() {
        scrollToLoginAction("Home")
        compose.onNodeWithText("Earnings").performClick()
        compose.onNodeWithText("Recent Earnings").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { activity ->
            activity.handleNotificationIntent(Intent(activity, SevamActivity::class.java).apply {
                putExtra("type", "NEW_JOB_REQUEST")
                putExtra("jobId", "test-job")
            })
        }
        compose.onNodeWithText("New Job Requests").assertIsDisplayed()
    }

    @Test
    fun homeViewJobOpensActiveJobs() {
        scrollToLoginAction("Home")
        compose.onNodeWithTag("partnerHomeList").performScrollToNode(hasText("Plumbing"))
        compose.onNodeWithText("Plumbing").assertIsDisplayed()
        compose.onNodeWithTag("partnerHomeList").performScrollToNode(hasText("View Job"))
        compose.onNodeWithText("View Job").performClick()
        compose.onNodeWithText("Manage your service jobs").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Customer completion OTP"))
        compose.onNodeWithText("Customer completion OTP").assertIsDisplayed()
        compose.onNodeWithText("Share current location").assertDoesNotExist()
    }

    @Test
    fun homeViewAllOpensJobRequests() {
        scrollToLoginAction("Home")
        compose.onNodeWithTag("partnerHomeList").performScrollToNode(hasText("View all"))
        compose.onNodeWithText("View all").performClick()
        compose.onNodeWithText("Manage your service jobs").assertIsDisplayed()
        compose.onNodeWithText("New Job Requests").assertIsDisplayed()
    }

    @Test
    fun earningsFiltersAndJobHistoryAreReachable() {
        scrollToLoginAction("Home")
        compose.onNodeWithText("Earnings").performClick()
        compose.onNodeWithText("Paid").performClick()
        compose.onNodeWithText("Not settled").performClick()
        compose.onNodeWithText("All").performClick()
        compose.onNodeWithText("Jobs").performClick()
        compose.onNodeWithText("Completed").performClick()
        compose.onNodeWithText("Completed").assertIsDisplayed()
    }
}
