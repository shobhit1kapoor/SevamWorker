package com.sevam.customer.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sevam.customer.partner.data.PartnerApiClient
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AvailabilityWorkerEntryPoint {
    fun partnerApiClient(): PartnerApiClient
}

class AvailabilityRenewalWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val api = EntryPointAccessors.fromApplication(applicationContext, AvailabilityWorkerEntryPoint::class.java)
            .partnerApiClient()
        // The server only renews an existing, unexpired, approved availability lease.
        return if (api.renewAvailability() || runAttemptCount >= 2) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "partner-availability-renewal"

        fun schedule(context: Context) {
            val work = PeriodicWorkRequestBuilder<AvailabilityRenewalWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, work)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
