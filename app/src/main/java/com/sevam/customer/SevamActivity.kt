/*
 * Copyright 2019 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.sevam.customer

import android.graphics.Color
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sevam.customer.notifications.PartnerFcmMessagingService
import dagger.hilt.android.AndroidEntryPoint

/**
 * Main activity for the Sevam Partner app.
 */
@AndroidEntryPoint
class SevamActivity : ComponentActivity() {
    private var pendingJobId by mutableStateOf<String?>(null)
    private var pendingInbox by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingJobId = if (savedInstanceState == null) notificationJobId(intent) else savedInstanceState.getString("pendingJobId")
        pendingInbox = savedInstanceState?.getBoolean("pendingInbox") ?: isInboxNotification(intent)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.WHITE
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        setContent {
            SevamTheme(darkTheme = false) {
                SevamNavGraph(pendingJobId = pendingJobId, onJobNotificationHandled = { pendingJobId = null },
                    pendingInbox = pendingInbox, onInboxNotificationHandled = { pendingInbox = false })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    internal fun handleNotificationIntent(intent: Intent) {
        notificationJobId(intent)?.let { pendingJobId = it }
        if (isInboxNotification(intent)) pendingInbox = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("pendingJobId", pendingJobId)
        outState.putBoolean("pendingInbox", pendingInbox)
    }

    private fun isInboxNotification(intent: Intent?): Boolean =
        intent?.getStringExtra(PartnerFcmMessagingService.EXTRA_INBOX_ID) != null ||
            intent?.getStringExtra("type") == "PARTNER_INBOX"

    private fun notificationJobId(intent: Intent?): String? {
        if (intent == null) return null
        return (intent.getStringExtra(PartnerFcmMessagingService.EXTRA_JOB_ID)
            ?: intent.getStringExtra("jobId").takeIf { intent.getStringExtra("type") == "NEW_JOB_REQUEST" })
            ?.takeIf { it.isNotBlank() && it.length <= 200 }
    }
}
