package com.sevam.customer.notifications

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.sevam.customer.di.IoDispatcher
import com.sevam.customer.partner.data.PartnerApiClient
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

interface PartnerPushTokenRegistrar {
    suspend fun registerCurrentToken()
    suspend fun unregisterCurrentToken()
}

@Singleton
class FirebasePartnerPushTokenRegistrar @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apiClient: PartnerApiClient,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PartnerPushTokenRegistrar {
    override suspend fun registerCurrentToken() {
        updateToken(register = true)
    }

    override suspend fun unregisterCurrentToken() {
        NotificationManagerCompat.from(context).cancelAll()
        updateToken(register = false)
    }

    private suspend fun updateToken(register: Boolean) {
        withContext(ioDispatcher) {
            if (FirebaseApp.getApps(context).isEmpty()) return@withContext
            val token = runCatching {
                Tasks.await(FirebaseMessaging.getInstance().token, 20, TimeUnit.SECONDS)
            }.getOrNull()?.takeIf(String::isNotBlank) ?: return@withContext
            apiClient.updateDeviceToken(token, register)
        }
    }
}
