package com.sevam.customer.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.sevam.customer.SevamActivity
import com.sevam.customer.partner.data.PartnerApiClient
import com.sevam.customer.partner.data.PartnerAuthTokenProvider
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@AndroidEntryPoint
class PartnerFcmMessagingService : FirebaseMessagingService() {
    @Inject
    lateinit var apiClient: PartnerApiClient

    @Inject
    lateinit var tokenProvider: PartnerAuthTokenProvider

    override fun onNewToken(token: String) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            apiClient.updateDeviceToken(token, register = true)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        // A server registration may outlive an offline logout. Never display it without a local session.
        if (!pushMatchesSession(tokenProvider.accessToken(), tokenProvider.refreshToken(), message.data["userId"])) return
        showNotification(
            title = message.data["title"] ?: message.notification?.title ?: "New Sevam job",
            body = message.data["body"] ?: message.notification?.body ?: "A service request is available near you.",
            jobId = message.data["jobId"],
            inboxId = message.data["inboxId"],
        )
    }

    private fun showNotification(title: String, body: String, jobId: String?, inboxId: String?) {
        ensureNotificationChannel()
        val intent = Intent(this, SevamActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            jobId?.let { putExtra(EXTRA_JOB_ID, it) }
            inboxId?.let { putExtra(EXTRA_INBOX_ID, it) }
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            (inboxId ?: jobId)?.hashCode() ?: 0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.sevam.partner.R.drawable.ic_partner_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        try {
            NotificationManagerCompat.from(this).notify((inboxId ?: jobId)?.hashCode() ?: System.currentTimeMillis().toInt(), notification)
        } catch (_: SecurityException) {
            // Android 13+ can deny notification permission after the app is installed.
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(com.sevam.partner.R.string.job_notifications_channel),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = getString(com.sevam.partner.R.string.job_notifications_channel_description)
        }
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "sevam_partner_jobs"
        const val EXTRA_JOB_ID = "sevam_job_id"
        const val EXTRA_INBOX_ID = "sevam_inbox_id"
    }
}
