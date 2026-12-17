package com.sevam.customer.partner.data

import android.content.Context
import android.net.Uri
import com.sevam.customer.ApprovalStatus
import com.sevam.customer.AdminWorkerReview
import com.sevam.customer.EarningsSummary
import com.sevam.customer.JobStatus
import com.sevam.customer.KycDetails
import com.sevam.customer.KycStatus
import com.sevam.customer.OnboardingStep
import com.sevam.customer.NotificationPreferences
import com.sevam.customer.PartnerJob
import com.sevam.customer.PartnerProfile
import com.sevam.customer.PartnerSupportTicket
import com.sevam.customer.PartnerNotification
import com.sevam.customer.SupportMessage
import com.sevam.customer.SupportThread
import com.sevam.customer.AdminSupportTicket
import com.sevam.customer.AdminClosureRequest
import com.sevam.customer.AdminSettlement
import com.sevam.customer.AdminServiceRate
import com.sevam.customer.AdminCommission
import com.sevam.customer.SevamPartnerUiState
import com.sevam.partner.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.ByteArrayOutputStream
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

interface PartnerRepository {
    fun initialState(): SevamPartnerUiState
    suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState
    suspend fun updateProfile(current: SevamPartnerUiState): SevamPartnerUiState
    suspend fun updateNotificationPreferences(current: SevamPartnerUiState): Boolean
    suspend fun uploadKycDocument(current: SevamPartnerUiState, type: String, uri: Uri): SevamPartnerUiState
    suspend fun setOnline(current: SevamPartnerUiState, online: Boolean): SevamPartnerUiState
    suspend fun renewAvailability(): Boolean = true
    suspend fun shareJobLocation(jobId: String, lat: Double, lng: Double): Boolean = false
    suspend fun updateClosure(cancel: Boolean): String? = if (cancel) "CANCELLED" else "REQUESTED"
    suspend fun acceptJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState
    suspend fun rejectJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState
    suspend fun releaseJob(current: SevamPartnerUiState, jobId: String, reason: String): SevamPartnerUiState = current.copy(authErrorMessage = "Release unavailable.")
    suspend fun advanceJob(current: SevamPartnerUiState, jobId: String, otp: String? = null): SevamPartnerUiState
    suspend fun createSupportTicket(current: SevamPartnerUiState, category: String, subject: String, description: String): SevamPartnerUiState
    suspend fun fetchSupportTickets(current: SevamPartnerUiState): List<PartnerSupportTicket>?
    suspend fun fetchSupportThread(current: SevamPartnerUiState, id: String): SupportThread?
    suspend fun fetchSupportHistory(id: String, offset: Int, admin: Boolean): SupportThread? = null
    suspend fun sendSupportReply(current: SevamPartnerUiState, id: String, reply: String): SupportThread?
    suspend fun fetchAdminTickets(): List<AdminSupportTicket>?
    suspend fun fetchAdminTicketPage(offset: Int): Pair<List<AdminSupportTicket>, Int?>? =
        if (offset == 0) fetchAdminTickets()?.let { it to null } else null
    suspend fun fetchAdminClosures(): List<AdminClosureRequest>? = emptyList()
    suspend fun fetchAdminClosurePage(offset: Int): Pair<List<AdminClosureRequest>, Int?>? =
        if (offset == 0) fetchAdminClosures()?.let { it to null } else null
    suspend fun purgeClosure(workerId: String): Boolean = true
    suspend fun fetchAdminSettlements(): List<AdminSettlement>? = emptyList()
    suspend fun fetchAdminSettlementPage(offset: Int): Pair<List<AdminSettlement>, Int?>? =
        if (offset == 0) fetchAdminSettlements()?.let { it to null } else null
    suspend fun publishAnnouncement(title: String, body: String): Boolean = false
    suspend fun fetchAdminRates(): List<AdminServiceRate>? = null
    suspend fun saveAdminRate(rate: AdminServiceRate, amount: Int, reason: String): Boolean = false
    suspend fun fetchAdminCommission(): AdminCommission? = null
    suspend fun saveAdminCommission(basisPoints: Int, reason: String): Boolean = false
    suspend fun cashfreePayout(jobId: String, operation: String): String? = null
    suspend fun verifyPayout(workerId: String, vpa: String): Boolean = false
    suspend fun bankDetails(workerId: String, reference: String): String? = null
    suspend fun recordSettlement(job: AdminSettlement, provider: String, reference: String): Boolean = true
    suspend fun reviewClosure(workerId: String, reason: String): Boolean = true
    suspend fun fetchAdminThread(id: String): SupportThread?
    suspend fun sendAdminReply(id: String, reply: String, status: String): SupportThread?
    suspend fun fetchInbox(current: SevamPartnerUiState): List<PartnerNotification>?
    suspend fun fetchInboxPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerNotification>, Int?>? =
        if (offset == 0) fetchInbox(current)?.let { it to null } else null
    suspend fun fetchCompletedPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?>?
    suspend fun fetchActivePage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?>?
    suspend fun fetchRequestPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?>?
    suspend fun fetchRequest(current: SevamPartnerUiState, jobId: String): PartnerJob? =
        current.jobRequests.firstOrNull { it.id == jobId }
    suspend fun readNotification(current: SevamPartnerUiState, id: String): List<PartnerNotification>?
    suspend fun fetchAdminReviews(): List<AdminWorkerReview>?
    suspend fun fetchAdminReviewPage(offset: Int): Pair<List<AdminWorkerReview>, Int?>? =
        if (offset == 0) fetchAdminReviews()?.let { it to null } else null
    suspend fun decideAdminReview(workerId: String, approved: Boolean, reason: String): Boolean
}

interface PartnerAuthTokenProvider {
    fun accessToken(): String?
    fun refreshToken(): String?
    fun hasValidAccessToken(): Boolean
    fun saveSession(accessToken: String, refreshToken: String, expiresInSeconds: Long)
    fun clear()
}

data class PartnerAuthResult(
    val success: Boolean,
    val errorMessage: String? = null,
    val outcomeUncertain: Boolean = false,
)

internal fun jobActionOutcomeUncertain(status: Int): Boolean = status !in 400..499 || status == 408

internal data class PartnerSession(val accessToken: String, val refreshToken: String, val expiresInSeconds: Long)

internal fun parsePartnerSession(json: JSONObject): PartnerSession? {
    val access = (json.opt("access_token") as? String)?.takeIf { it.isNotBlank() && it != "null" } ?: return null
    val refresh = (json.opt("refresh_token") as? String)?.takeIf { it.isNotBlank() && it != "null" } ?: return null
    val expires = json.optLong("expires_in", 3600)
    if (expires !in 1..604800) return null
    return PartnerSession(access, refresh, expires)
}

@Singleton
class InMemoryPartnerAuthTokenProvider @Inject constructor() : PartnerAuthTokenProvider {
    @Volatile
    private var token: String? = null
    @Volatile
    private var refresh: String? = null
    @Volatile
    private var expiresAtMillis: Long = 0

    override fun accessToken(): String? = token
    override fun refreshToken(): String? = refresh
    override fun hasValidAccessToken(): Boolean =
        !token.isNullOrBlank() && !refresh.isNullOrBlank() && expiresAtMillis > System.currentTimeMillis() + 60_000

    override fun saveSession(accessToken: String, refreshToken: String, expiresInSeconds: Long) {
        token = accessToken
        refresh = refreshToken
        expiresAtMillis = System.currentTimeMillis() + expiresInSeconds.coerceAtLeast(1) * 1000
    }

    fun setAccessToken(value: String?) {
        token = value
    }

    override fun clear() {
        token = null
        refresh = null
        expiresAtMillis = 0
    }
}

@Singleton
class SecurePartnerAuthTokenProvider @Inject constructor(
    @ApplicationContext context: Context,
) : PartnerAuthTokenProvider {
    private val preferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "sevam_partner_auth",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    override fun accessToken(): String? = preferences.getString(KEY_ACCESS_TOKEN, null)

    override fun refreshToken(): String? = preferences.getString(KEY_REFRESH_TOKEN, null)

    override fun hasValidAccessToken(): Boolean =
        !accessToken().isNullOrBlank() && !refreshToken().isNullOrBlank() &&
            preferences.getLong(KEY_EXPIRES_AT, 0) > System.currentTimeMillis() + 60_000

    override fun saveSession(accessToken: String, refreshToken: String, expiresInSeconds: Long) {
        preferences.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
            .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + expiresInSeconds.coerceAtLeast(1) * 1000)
            .apply()
    }

    override fun clear() {
        preferences.edit().clear().apply()
    }

    private companion object {
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
    }
}

@Singleton
class PartnerAuthClient @Inject constructor(
    private val tokenProvider: PartnerAuthTokenProvider,
    @com.sevam.customer.di.IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val supabaseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anonKey = BuildConfig.SUPABASE_ANON_KEY
    private val refreshMutex = Mutex()

    suspend fun requestOtp(phone: String): PartnerAuthResult = withContext(ioDispatcher) {
        if (supabaseUrl.isBlank() || anonKey.isBlank()) {
            return@withContext PartnerAuthResult(false, "Supabase config is missing.")
        }

        val body = JSONObject()
            .put("phone", phone)
            .put("channel", "sms")
            .put("should_create_user", true)

        val response = requestSupabaseAuth("otp", body)
        if (response.ok) {
            PartnerAuthResult(true)
        } else {
            PartnerAuthResult(false, response.errorMessage ?: "Could not send OTP.")
        }
    }

    suspend fun verifyOtp(phone: String, otp: String): PartnerAuthResult = withContext(ioDispatcher) {
        if (supabaseUrl.isBlank() || anonKey.isBlank()) {
            return@withContext PartnerAuthResult(false, "Supabase config is missing.")
        }

        val body = JSONObject()
            .put("phone", phone)
            .put("token", otp)
            .put("type", "sms")

        refreshMutex.withLock {
            val response = requestSupabaseAuth("verify", body)
            currentCoroutineContext().ensureActive()
            val session = response.json?.let(::parsePartnerSession)
            if (response.ok && session != null) {
                tokenProvider.saveSession(session.accessToken, session.refreshToken, session.expiresInSeconds)
                PartnerAuthResult(true)
            } else {
                PartnerAuthResult(false, response.errorMessage ?: "OTP verification failed.")
            }
        }
    }

    suspend fun restoreSession(): Boolean = validAccessToken() != null

    fun hasStoredSession(): Boolean = !tokenProvider.refreshToken().isNullOrBlank()

    suspend fun validAccessToken(): String? = withContext(ioDispatcher) {
        refreshMutex.withLock {
            if (tokenProvider.hasValidAccessToken()) return@withLock tokenProvider.accessToken()
            refreshSession()
        }
    }

    private suspend fun refreshSession(): String? {
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return null
        val refreshToken = tokenProvider.refreshToken().orEmpty()
        if (refreshToken.isBlank()) {
            tokenProvider.clear()
            return null
        }
        val response = requestSupabaseAuth(
            "token?grant_type=refresh_token",
            JSONObject().put("refresh_token", refreshToken),
        )
        currentCoroutineContext().ensureActive()
        val session = response.json?.let(::parsePartnerSession)
        if (!response.ok || session == null) {
            // Keep the refresh token on transient network or server failures.
            if (response.status in listOf(400, 401, 403)) tokenProvider.clear()
            return null
        }
        tokenProvider.saveSession(session.accessToken, session.refreshToken, session.expiresInSeconds)
        return session.accessToken
    }

    suspend fun clearLocalSession(): String? = withContext(ioDispatcher) {
        refreshMutex.withLock {
            val token = tokenProvider.accessToken()
            tokenProvider.clear()
            token
        }
    }

    suspend fun revokeSession(token: String?) = withContext(ioDispatcher) {
        if (!token.isNullOrBlank() && supabaseUrl.isNotBlank() && anonKey.isNotBlank()) {
            requestSupabaseAuth("logout?scope=local", JSONObject(), bearerToken = token)
        }
    }

    private fun requestSupabaseAuth(path: String, body: JSONObject, bearerToken: String? = null): SupabaseAuthResponse {
        val connection = (URL("$supabaseUrl/auth/v1/$path").openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("apikey", anonKey)
            if (bearerToken != null) setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }

        return try {
            connection.outputStream.use { stream ->
                stream.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = text.takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }
            SupabaseAuthResponse(
                ok = status in 200..299,
                json = json,
                status = status,
                errorMessage = json?.optString("msg").orEmpty()
                    .ifBlank { json?.optString("message").orEmpty() }
                    .ifBlank { json?.optString("error_description").orEmpty() },
            )
        } catch (error: IOException) {
            SupabaseAuthResponse(false, null, errorMessage = error.message ?: "Network error.")
        } finally {
            connection.disconnect()
        }
    }

    private data class SupabaseAuthResponse(
        val ok: Boolean,
        val json: JSONObject?,
        val status: Int = 0,
        val errorMessage: String?,
    )
}

class MockPartnerRepository @Inject constructor() : PartnerRepository {
    override suspend fun updateNotificationPreferences(current: SevamPartnerUiState): Boolean = true
    override suspend fun fetchAdminTickets(): List<AdminSupportTicket> = emptyList()
    override suspend fun fetchAdminThread(id: String): SupportThread? = null
    override suspend fun sendAdminReply(id: String, reply: String, status: String): SupportThread? = null
    private val demoReplies = mutableMapOf<String, List<SupportMessage>>()
    override suspend fun fetchSupportThread(current: SevamPartnerUiState, id: String): SupportThread? =
        current.supportTickets.find { it.id == id }?.let { SupportThread(it.subject, it.status, demoReplies[id].orEmpty()) }
    override suspend fun sendSupportReply(current: SevamPartnerUiState, id: String, reply: String): SupportThread? {
        if (current.supportTickets.none { it.id == id }) return null
        demoReplies[id] = demoReplies[id].orEmpty() + SupportMessage("demo-${demoReplies[id].orEmpty().size}", "WORKER", reply)
        return fetchSupportThread(current, id)
    }
    override suspend fun fetchRequestPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> =
        emptyList<PartnerJob>() to null
    override suspend fun fetchCompletedPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> =
        emptyList<PartnerJob>() to null
    override suspend fun fetchActivePage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> =
        emptyList<PartnerJob>() to null
    private var demoInbox = listOf(PartnerNotification("demo", "Profile approved", "You can now go online to receive jobs.", ""))
    override suspend fun fetchInbox(current: SevamPartnerUiState): List<PartnerNotification> = demoInbox
    override suspend fun readNotification(current: SevamPartnerUiState, id: String): List<PartnerNotification> {
        demoInbox = demoInbox.map { if (it.id == id) it.copy(readAt = "read") else it }
        return demoInbox
    }
    override fun initialState(): SevamPartnerUiState = SevamPartnerUiState(
        profile = PartnerProfile(city = "Gurugram", area = "Sector 45", rating = 4.8, completedJobs = 128),
        jobRequests = initialJobRequests,
        jobs = initialJobs,
        earnings = EarningsSummary(today = 1250, weekly = 8200, total = 18750, todayJobs = 4),
    )

    override suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState = current.copy(authErrorMessage = null)

    override suspend fun updateProfile(current: SevamPartnerUiState): SevamPartnerUiState = current

    override suspend fun uploadKycDocument(current: SevamPartnerUiState, type: String, uri: Uri): SevamPartnerUiState =
        current.copy(kyc = current.kyc.withUploadedDocument(type), authErrorMessage = null)

    override suspend fun setOnline(current: SevamPartnerUiState, online: Boolean): SevamPartnerUiState {
        return if (current.approvalStatus == ApprovalStatus.APPROVED) {
            current.copy(isOnline = online, authErrorMessage = null)
        } else {
            current.copy(authErrorMessage = "Admin approval is required before going online.")
        }
    }

    override suspend fun acceptJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState {
        val request = current.jobRequests.firstOrNull { job -> job.id == jobId } ?: return current
        return current.copy(
            jobRequests = current.jobRequests.filterNot { job -> job.id == jobId },
            jobs = listOf(request.copy(status = JobStatus.ACCEPTED)) + current.jobs,
        )
    }

    override suspend fun rejectJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState {
        return current.copy(jobRequests = current.jobRequests.filterNot { job -> job.id == jobId })
    }

    override suspend fun releaseJob(current: SevamPartnerUiState, jobId: String, reason: String): SevamPartnerUiState =
        current.copy(jobs = current.jobs.filterNot { it.id == jobId })

    override suspend fun advanceJob(current: SevamPartnerUiState, jobId: String, otp: String?): SevamPartnerUiState {
        return current.copy(
            jobs = current.jobs.map { job ->
                if (job.id != jobId) {
                    job
                } else {
                    job.copy(
                        status = when (job.status) {
                            JobStatus.ACCEPTED -> JobStatus.ON_THE_WAY
                            JobStatus.ON_THE_WAY -> JobStatus.ARRIVED
                            JobStatus.ARRIVED -> JobStatus.STARTED
                            JobStatus.STARTED -> JobStatus.COMPLETED
                            else -> job.status
                        },
                    )
                }
            },
        )
    }

    override suspend fun createSupportTicket(current: SevamPartnerUiState, category: String, subject: String, description: String): SevamPartnerUiState {
        val ticket = PartnerSupportTicket(
            id = "demo-${current.supportTickets.size + 1}",
            category = category,
            subject = subject,
            status = "OPEN",
            createdAt = "",
        )
        return current.copy(supportCategory = category, supportTickets = listOf(ticket) + current.supportTickets)
    }

    override suspend fun fetchSupportTickets(current: SevamPartnerUiState): List<PartnerSupportTicket> = current.supportTickets

    override suspend fun fetchAdminReviews(): List<AdminWorkerReview>? = emptyList()

    override suspend fun decideAdminReview(workerId: String, approved: Boolean, reason: String): Boolean = true

    companion object {
        val serviceCategories = listOf(
            "Electrician",
            "Plumber",
            "House Help",
            "House Cooking",
            "Haircut/Grooming",
            "Labour",
            "Carpentry",
            "Miscellaneous",
            "Appliance Repair",
            "Pest Control",
        )

        val skillsByCategory = mapOf(
            "Electrician" to listOf("Wiring", "Fan install", "Light fitting", "Geyser repair", "MCB repair"),
            "Plumber" to listOf("Pipe repair", "Tap repair", "Leak repair", "Drain cleaning", "Bathroom fitting", "Water tank cleaning", "Toilet repair"),
            "House Help" to listOf("Daily cleaning", "Deep cleaning", "Dish washing", "Laundry", "Senior help"),
            "House Cooking" to listOf("Daily cooking", "One-time cooking", "Vegetarian", "Non-vegetarian", "North Indian", "South Indian"),
            "Haircut/Grooming" to listOf("Men's haircut", "Women's haircut", "Facial", "Massage", "Mehendi", "Waxing"),
            "Labour" to listOf("Loading", "Unloading", "House shifting", "Gardening", "Construction help"),
            "Carpentry" to listOf("Furniture repair", "Door repair", "Cabinet repair", "Shelf installation", "Furniture assembly"),
            "Miscellaneous" to listOf("Small repairs", "Appliance shifting", "Errand help", "General home assistance", "Other custom service"),
            "Appliance Repair" to listOf("AC service", "Washing machine repair", "Refrigerator repair", "Microwave repair", "RO repair"),
            "Pest Control" to listOf("General pest control", "Cockroach control", "Ant control", "Bed bug treatment", "Kitchen pest treatment"),
        )

        val workTypes = listOf("Instant jobs", "Scheduled jobs", "Daily work", "One-time work")

        val initialJobRequests = listOf(
            PartnerJob(
                id = "REQ-1042",
                serviceName = "Bathroom Tap Repair",
                customerName = "Amit Sharma",
                customerArea = "Sector 45, Gurugram",
                fullAddress = "House 42, Sector 45, Gurugram 122003",
                distanceKm = 2.1,
                scheduledTime = "Today, 2:30 PM",
                estimatedEarning = 450,
                customerPaid = 599,
                sevamFee = 149,
                status = JobStatus.REQUESTED,
            ),
            PartnerJob(
                id = "REQ-1043",
                serviceName = "Drain Cleaning",
                customerName = "Kavya Gupta",
                customerArea = "DLF Phase 3",
                fullAddress = "B-18, DLF Phase 3, Gurugram 122002",
                distanceKm = 3.5,
                scheduledTime = "Today, 4:00 PM",
                estimatedEarning = 700,
                customerPaid = 899,
                sevamFee = 199,
                status = JobStatus.REQUESTED,
            ),
        )

        val initialJobs = listOf(
            PartnerJob(
                id = "JOB-8841",
                serviceName = "Pipe Leakage Fix",
                customerName = "Amit Sharma",
                customerArea = "Sector 43, Gurugram",
                fullAddress = "House 21, Sector 43, Gurugram 122002",
                distanceKm = 2.8,
                scheduledTime = "Today, 11:15 AM",
                estimatedEarning = 500,
                customerPaid = 650,
                sevamFee = 150,
                status = JobStatus.STARTED,
            ),
            PartnerJob(
                id = "JOB-7719",
                settlementStatus = "Recorded paid",
                serviceName = "Bathroom Tap Repair",
                customerName = "Amit Sharma",
                customerArea = "Sector 45, Gurugram",
                fullAddress = "House 42, Sector 45, Gurugram 122003",
                distanceKm = 2.1,
                scheduledTime = "20 May 2025, 02:30 PM",
                estimatedEarning = 450,
                customerPaid = 599,
                sevamFee = 149,
                status = JobStatus.COMPLETED,
            ),
            PartnerJob(
                id = "JOB-7720",
                settlementStatus = "Not settled",
                serviceName = "Drain Cleaning",
                customerName = "Neha Batra",
                customerArea = "Sector 14, Gurugram",
                fullAddress = "H-18, Sector 14, Gurugram 122001",
                distanceKm = 4.0,
                scheduledTime = "20 May 2025, 11:15 AM",
                estimatedEarning = 650,
                customerPaid = 799,
                sevamFee = 149,
                status = JobStatus.COMPLETED,
            ),
            PartnerJob(
                id = "JOB-7721",
                settlementStatus = "Recorded paid",
                serviceName = "Bathroom Fitting",
                customerName = "Pooja Malik",
                customerArea = "Sector 56, Gurugram",
                fullAddress = "C-204, Sector 56, Gurugram 122011",
                distanceKm = 5.0,
                scheduledTime = "19 May 2025, 10:00 AM",
                estimatedEarning = 400,
                customerPaid = 549,
                sevamFee = 149,
                status = JobStatus.COMPLETED,
            ),
            PartnerJob(
                id = "JOB-7722",
                settlementStatus = "Not settled",
                serviceName = "Pipe Leakage Fix",
                customerName = "Rohan Mehta",
                customerArea = "Sector 31, Gurugram",
                fullAddress = "A-72, Sector 31, Gurugram 122001",
                distanceKm = 3.4,
                scheduledTime = "19 May 2025, 04:45 PM",
                estimatedEarning = 550,
                customerPaid = 699,
                sevamFee = 149,
                status = JobStatus.COMPLETED,
            ),
            PartnerJob(
                id = "JOB-7723",
                settlementStatus = "Recorded paid",
                serviceName = "Tap Mixer Replacement",
                customerName = "Karan Grover",
                customerArea = "Sector 21, Gurugram",
                fullAddress = "F-11, Sector 21, Gurugram 122016",
                distanceKm = 6.1,
                scheduledTime = "18 May 2025, 03:10 PM",
                estimatedEarning = 500,
                customerPaid = 650,
                sevamFee = 150,
                status = JobStatus.COMPLETED,
            ),
        )
    }
}

@Singleton
class RemoteFirstPartnerRepository @Inject constructor(
    private val apiClient: PartnerApiClient,
    private val mockRepository: MockPartnerRepository,
) : PartnerRepository {
    override suspend fun fetchAdminClosures() = apiClient.getAdminClosures()
    override suspend fun fetchAdminClosurePage(offset: Int) = apiClient.getAdminClosurePage(offset)
    override suspend fun purgeClosure(workerId: String) = apiClient.purgeClosure(workerId)
    override suspend fun fetchAdminSettlements() = apiClient.getAdminSettlements()
    override suspend fun fetchAdminSettlementPage(offset: Int) = apiClient.getAdminSettlementPage(offset)
    override suspend fun publishAnnouncement(title: String, body: String) = apiClient.publishAnnouncement(title, body)
    override suspend fun fetchAdminRates() = apiClient.getAdminRates()
    override suspend fun saveAdminRate(rate: AdminServiceRate, amount: Int, reason: String) = apiClient.saveAdminRate(rate, amount, reason)
    override suspend fun fetchAdminCommission() = apiClient.getAdminCommission()
    override suspend fun saveAdminCommission(basisPoints: Int, reason: String) = apiClient.saveAdminCommission(basisPoints, reason)
    override suspend fun cashfreePayout(jobId: String, operation: String) = apiClient.cashfreePayout(jobId, operation)
    override suspend fun verifyPayout(workerId: String, vpa: String) = apiClient.verifyPayout(workerId, vpa)
    override suspend fun bankDetails(workerId: String, reference: String) = apiClient.bankDetails(workerId, reference)
    override suspend fun recordSettlement(job: AdminSettlement, provider: String, reference: String) =
        apiClient.recordSettlement(job, provider, reference)
    override suspend fun reviewClosure(workerId: String, reason: String) = apiClient.reviewClosure(workerId, reason)
    override suspend fun updateClosure(cancel: Boolean): String? = apiClient.updateClosure(cancel)
    override suspend fun renewAvailability(): Boolean = apiClient.renewAvailability()
    override suspend fun shareJobLocation(jobId: String, lat: Double, lng: Double) = apiClient.shareJobLocation(jobId, lat, lng)
    override suspend fun fetchAdminTickets() = apiClient.getAdminTickets()
    override suspend fun fetchAdminTicketPage(offset: Int) = apiClient.getAdminTicketPage(offset)
    override suspend fun fetchAdminThread(id: String) = apiClient.getAdminThread(id)
    override suspend fun sendAdminReply(id: String, reply: String, status: String) = apiClient.sendAdminReply(id, reply, status)
    override suspend fun fetchSupportThread(current: SevamPartnerUiState, id: String): SupportThread? =
        if (current.isDebugSession) mockRepository.fetchSupportThread(current, id) else apiClient.getSupportThread(id)
    override suspend fun fetchSupportHistory(id: String, offset: Int, admin: Boolean): SupportThread? =
        if (admin) apiClient.getAdminThread(id, offset) else apiClient.getSupportThread(id, offset)

    override suspend fun sendSupportReply(current: SevamPartnerUiState, id: String, reply: String): SupportThread? =
        if (current.isDebugSession) mockRepository.sendSupportReply(current, id, reply) else apiClient.sendSupportReply(id, reply)
    override suspend fun fetchRequestPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?>? =
        if (current.isDebugSession) mockRepository.fetchRequestPage(current, offset)
        else apiClient.getJobs(requestOffset = offset)?.requestPage()
    override suspend fun fetchRequest(current: SevamPartnerUiState, jobId: String): PartnerJob? =
        if (current.isDebugSession) current.jobRequests.firstOrNull { it.id == jobId }
        else apiClient.getRequest(jobId)
    override suspend fun fetchCompletedPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?>? =
        if (current.isDebugSession) mockRepository.fetchCompletedPage(current, offset)
        else apiClient.getJobs(offset)?.completedPage()
    override suspend fun fetchActivePage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?>? =
        if (current.isDebugSession) mockRepository.fetchActivePage(current, offset)
        else apiClient.getJobs(activeOffset = offset)?.activePage()
    override suspend fun fetchInbox(current: SevamPartnerUiState): List<PartnerNotification>? =
        if (current.isDebugSession) mockRepository.fetchInbox(current) else apiClient.getInbox()
    override suspend fun fetchInboxPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerNotification>, Int?>? =
        if (current.isDebugSession) mockRepository.fetchInboxPage(current, offset) else apiClient.getInboxPage(offset)

    override suspend fun readNotification(current: SevamPartnerUiState, id: String): List<PartnerNotification>? =
        if (current.isDebugSession) mockRepository.readNotification(current, id) else apiClient.readNotification(id)
    override fun initialState(): SevamPartnerUiState = SevamPartnerUiState()

    override suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState {
        if (current.isDebugSession) return mockRepository.refreshState(current)

        val adminReviews = apiClient.getAdminReviews()
        if (adminReviews != null) {
            return current.copy(
                isAdmin = true,
                hasLoadedPartnerData = true,
                adminReviews = adminReviews,
                isOnline = false,
                jobRequests = emptyList(),
                jobs = emptyList(),
                earnings = EarningsSummary(today = 0, weekly = 0, total = 0, todayJobs = 0),
                authErrorMessage = null,
            )
        }

        val remoteBase = if (current.hasLoadedPartnerData) current else current.copy(
            isAdmin = false,
            adminReviews = emptyList(),
            jobRequests = emptyList(),
            jobs = emptyList(),
            earnings = EarningsSummary(today = 0, weekly = 0, total = 0, todayJobs = 0),
        )
        val profile = try {
            apiClient.getProfile()
        } catch (_: AccountLinkRequiredException) {
            return remoteBase.copy(authErrorMessage = "This phone is linked to another account. Contact support to link your accounts.")
        } catch (_: AccountSuspendedException) {
            return remoteBase.copy(authErrorMessage = "This account is suspended. Contact support.")
        }
        val afterProfile = profile?.mergeInto(remoteBase)
            ?: return remoteBase.copy(authErrorMessage = "Couldn't load your partner profile. Check your connection and retry.")
        val afterJobs = apiClient.getJobs()?.mergeInto(afterProfile)
            ?: return afterProfile.copy(authErrorMessage = "Couldn't load jobs. Check your connection and retry.")
        val afterEarnings = apiClient.getEarnings()?.mergeInto(afterJobs)
            ?: return afterJobs.copy(authErrorMessage = "Couldn't load earnings. Check your connection and retry.")
        return afterEarnings.copy(authErrorMessage = null, hasLoadedPartnerData = true, jobRefreshRequired = false)
    }

    override suspend fun updateProfile(current: SevamPartnerUiState): SevamPartnerUiState {
        if (current.isDebugSession) return mockRepository.updateProfile(current)
        return apiClient.updateProfile(current)?.mergeInto(current)
            ?: current.copy(authErrorMessage = "Couldn't save your changes. Check your connection and retry.")
    }

    override suspend fun updateNotificationPreferences(current: SevamPartnerUiState): Boolean =
        if (current.isDebugSession) true else apiClient.saveNotificationPreferences(current.notificationPreferences)

    override suspend fun uploadKycDocument(current: SevamPartnerUiState, type: String, uri: Uri): SevamPartnerUiState {
        if (current.isDebugSession) return mockRepository.uploadKycDocument(current, type, uri)
        val uploaded = apiClient.uploadKycDocument(type, current.kyc.idType, uri)
        return if (uploaded) {
            current.copy(kyc = current.kyc.withUploadedDocument(type), authErrorMessage = null)
        } else {
            current.copy(authErrorMessage = "Upload failed. Choose a JPG, PNG, or PDF under 10 MB and retry.")
        }
    }

    override suspend fun setOnline(current: SevamPartnerUiState, online: Boolean): SevamPartnerUiState {
        if (current.isDebugSession) return mockRepository.setOnline(current, online)
        if (online && current.approvalStatus != ApprovalStatus.APPROVED) {
            return current.copy(authErrorMessage = "Admin approval is required before going online.")
        }
        return if (apiClient.setOnline(online)) current.copy(isOnline = online, authErrorMessage = null)
        else
            current.copy(authErrorMessage = "Couldn't update your availability. Check your connection and retry.")
    }

    override suspend fun acceptJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState {
        if (current.isDebugSession) return mockRepository.acceptJob(current, jobId)
        val quote = current.jobRequests.firstOrNull { it.id == jobId }
        val result = apiClient.updateJob(jobId, "ACCEPT", quote = quote)
        if (!result.success) {
            return current.jobActionFailure(result)
        }
        return refreshAfterJobAction(current)
    }

    override suspend fun rejectJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState {
        if (current.isDebugSession) return mockRepository.rejectJob(current, jobId)
        val result = apiClient.updateJob(jobId, "REJECT")
        if (!result.success) {
            return current.jobActionFailure(result)
        }
        return refreshAfterJobAction(current)
    }

    override suspend fun releaseJob(current: SevamPartnerUiState, jobId: String, reason: String): SevamPartnerUiState {
        if (current.isDebugSession) return mockRepository.releaseJob(current, jobId, reason)
        val result = apiClient.updateJob(jobId, "RELEASE", reason = reason)
        return if (result.success) refreshAfterJobAction(current) else current.jobActionFailure(result)
    }

    override suspend fun advanceJob(current: SevamPartnerUiState, jobId: String, otp: String?): SevamPartnerUiState {
        if (current.isDebugSession) return mockRepository.advanceJob(current, jobId, otp)
        val job = current.jobs.firstOrNull { it.id == jobId }
        val action = when (job?.status) {
            JobStatus.ACCEPTED -> "ON_THE_WAY"
            JobStatus.ON_THE_WAY -> "ARRIVED"
            JobStatus.ARRIVED -> "START"
            JobStatus.STARTED -> "COMPLETE"
            else -> null
        }
        val result = action?.let { apiClient.updateJob(jobId, it, otp = otp) }
        if (result?.success != true) {
            return if (result != null) current.jobActionFailure(result)
            else current.copy(authErrorMessage = "This job cannot be updated in its current state. Refresh and try again.")
        }
        return refreshAfterJobAction(current)
    }

    private suspend fun refreshAfterJobAction(current: SevamPartnerUiState): SevamPartnerUiState {
        val updated = refreshState(current)
        return if (updated.authErrorMessage != null) updated.copy(
            jobRefreshRequired = true,
            authErrorMessage = "Job update was saved, but the latest jobs could not be loaded. Refresh before taking another action.",
        ) else updated
    }

    private fun SevamPartnerUiState.jobActionFailure(result: PartnerAuthResult): SevamPartnerUiState =
        if (result.outcomeUncertain) copy(
            jobRefreshRequired = true,
            authErrorMessage = "The job update may have been saved. Refresh jobs before trying again.",
        ) else copy(authErrorMessage = result.errorMessage)

    override suspend fun createSupportTicket(current: SevamPartnerUiState, category: String, subject: String, description: String): SevamPartnerUiState {
        if (current.isDebugSession) return mockRepository.createSupportTicket(current, category, subject, description)
        val ticket = apiClient.createSupportTicket(category, subject, description)
        return if (ticket != null) {
            current.copy(supportCategory = category, supportTickets = listOf(ticket) + current.supportTickets)
        } else {
            current.copy(authErrorMessage = "Couldn't contact support. Check your connection and retry.")
        }
    }

    override suspend fun fetchSupportTickets(current: SevamPartnerUiState): List<PartnerSupportTicket>? =
        if (current.isDebugSession) mockRepository.fetchSupportTickets(current) else apiClient.getSupportTickets()

    override suspend fun fetchAdminReviews(): List<AdminWorkerReview>? = apiClient.getAdminReviews()
    override suspend fun fetchAdminReviewPage(offset: Int) = apiClient.getAdminReviewPage(offset)

    override suspend fun decideAdminReview(workerId: String, approved: Boolean, reason: String): Boolean =
        apiClient.decideAdminReview(workerId, if (approved) "APPROVED" else "REJECTED", reason)
}

@Singleton
class PartnerApiClient @Inject constructor(
    private val authClient: PartnerAuthClient,
    @ApplicationContext private val context: Context,
    @com.sevam.customer.di.IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val explicitBaseUrl = BuildConfig.SEVAM_API_BASE_URL.trimEnd('/')
    private val supabaseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anonKey = BuildConfig.SUPABASE_ANON_KEY
    private val baseUrl: String
        get() = explicitBaseUrl.ifBlank {
            supabaseUrl.takeIf { it.isNotBlank() }?.let { "$it/functions/v1" }.orEmpty()
        }

    suspend fun updateDeviceToken(token: String, register: Boolean): Boolean {
        if (token.isBlank() || token.length > 4096) return false
        val body = JSONObject()
            .put("action", if (register) "REGISTER" else "UNREGISTER")
            .put("token", token)
            .put("platform", "ANDROID")
        return requestJson("POST", "partner-device-token", body) != null
    }

    suspend fun getProfile(): PartnerProfileResponse? {
        val result = requestJsonResult("GET", "partner-profile", null)
        if (result.status == 409) throw AccountLinkRequiredException()
        if (result.status == 403) throw AccountSuspendedException()
        return result.body?.let(::PartnerProfileResponse)
    }

    suspend fun setOnline(online: Boolean): Boolean =
        requestJson("POST", "partner-profile", JSONObject().put("isOnline", online))?.has("isOnline") == true

    suspend fun renewAvailability(): Boolean =
        requestJson("POST", "partner-profile", JSONObject().put("renewAvailability", true))?.optBoolean("renewed") == true

    suspend fun updateClosure(cancel: Boolean): String? =
        requestJson("POST", "partner-profile?action=closure", JSONObject().put("confirm", true).put("cancel", cancel))
            ?.optString("closure")?.takeIf { it in setOf("REQUESTED", "CANCELLED") }

    suspend fun saveNotificationPreferences(preferences: NotificationPreferences): Boolean {
        val values = JSONObject()
            .put("jobRequests", preferences.jobRequests)
            .put("jobUpdates", preferences.jobUpdates)
            .put("earnings", preferences.earnings)
            .put("accountUpdates", preferences.accountUpdates)
            .put("promotions", preferences.promotions)
        return requestJson("POST", "partner-profile", JSONObject().put("notificationPreferences", values))
            ?.optJSONObject("notificationPreferences") != null
    }

    suspend fun uploadKycDocument(type: String, idType: String, uri: Uri): Boolean = withContext(ioDispatcher) {
        val token = authClient.validAccessToken() ?: return@withContext false
        val contentType = context.contentResolver.getType(uri) ?: return@withContext false
        val allowedTypes = if (type == "selfie") setOf("image/jpeg", "image/png") else setOf("image/jpeg", "image/png", "application/pdf")
        if (type !in setOf("id", "selfie", "address") || contentType !in allowedTypes) return@withContext false
        val bytes = context.contentResolver.openInputStream(uri)?.use { readLimited(it, MAX_KYC_FILE_BYTES) }
            ?: return@withContext false
        if (bytes.isEmpty() || bytes.size > MAX_KYC_FILE_BYTES) return@withContext false

        val connection = (URL("$baseUrl/partner-kyc-upload").openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty("X-Kyc-Document-Type", type)
            setRequestProperty("X-Kyc-Id-Type", idType)
            setRequestProperty("X-Kyc-Notice-Version", "2026-12-v1")
            setRequestProperty("X-File-Content-Type", contentType)
            if (anonKey.isNotBlank()) setRequestProperty("apikey", anonKey)
        }
        try {
            connection.outputStream.use { it.write(bytes) }
            connection.responseCode in 200..299
        } catch (_: IOException) {
            false
        } finally {
            connection.disconnect()
        }
    }

    suspend fun updateProfile(state: SevamPartnerUiState): PartnerProfileResponse? {
        val profile = JSONObject()
            .put("name", state.profile.name)
            .put("phone", state.profile.phone)
            .put("city", state.profile.city)
            .put("area", state.profile.area)
            .put("category", state.profile.category)
        val kyc = JSONObject()
            .put("idType", state.kyc.idType)
            .put("governmentIdUploaded", state.kyc.governmentIdUploaded)
            .put("selfieUploaded", state.kyc.selfieUploaded)
            .put("addressProofUploaded", state.kyc.addressProofUploaded)
            .put("status", state.kyc.status.name)
        val workSetup = JSONObject()
            .put("skills", JSONArray(state.workSetup.skills.toList()))
            .put("selectedSkills", JSONArray(state.workSetup.skills.toList()))
            .put("experienceYears", state.workSetup.experienceYears)
            .put("toolsAvailable", state.workSetup.toolsAvailable)
            .put("serviceArea", state.workSetup.serviceArea)
            .put("availability", state.workSetup.availability)
            .put("preferredWorkTypes", JSONArray(state.workSetup.preferredWorkTypes.toList()))
            .put("additionalServices", JSONObject().apply {
                state.workSetup.additionalServices.forEach { (category, skills) -> put(category, JSONArray(skills.toList())) }
            })
        val payout = JSONObject()
            .put("upiId", state.payout.upiId)
            .put("added", state.payout.added)
        if (state.payout.type == "BANK") {
            payout.put("upiId", "")
            if (state.payout.accountNumber.isNotEmpty()) payout.put("bank", JSONObject()
                .put("accountNumber", state.payout.accountNumber).put("ifsc", state.payout.ifsc)
                .put("bankName", state.payout.bankName).put("holder", state.payout.holder))
        }
        val notificationPreferences = JSONObject()
            .put("jobRequests", state.notificationPreferences.jobRequests)
            .put("jobUpdates", state.notificationPreferences.jobUpdates)
            .put("earnings", state.notificationPreferences.earnings)
            .put("accountUpdates", state.notificationPreferences.accountUpdates)
            .put("promotions", state.notificationPreferences.promotions)
        val body = JSONObject()
            .put("name", state.profile.name)
            .put("phone", state.profile.phone)
            .put("bio", "${state.profile.city} | ${state.profile.area}")
            .put("skills", JSONArray(state.workSetup.skills.map(::mapSkillToJobType)))
            .put("isOnline", state.isOnline)
            .put("approvalStatus", state.approvalStatus.name)
            .put("onboardingStep", state.onboardingStep.name)
            .put("profile", profile)
            .put("kyc", kyc)
            .put("workSetup", workSetup)
            .put("payout", payout)
            .put("notificationPreferences", notificationPreferences)
        return requestJson("PUT", "partner-profile", body)?.let(::PartnerProfileResponse)
    }

    suspend fun shareJobLocation(jobId: String, lat: Double, lng: Double): Boolean =
        requestJsonResult("POST", "partner-job-location", JSONObject().put("jobId", jobId).put("lat", lat).put("lng", lng))
            .body?.optBoolean("shared") == true

    suspend fun getJobs(offset: Int = 0, requestOffset: Int = 0, activeOffset: Int = 0): PartnerJobsResponse? =
        getJson("partner-jobs?completedOffset=$offset&requestOffset=$requestOffset&activeOffset=$activeOffset")?.let(::PartnerJobsResponse)

    suspend fun getRequest(jobId: String): PartnerJob? {
        val encoded = java.net.URLEncoder.encode(jobId, "UTF-8")
        return getJson("partner-jobs?jobId=$encoded")?.let(::PartnerJobsResponse)?.requestPage()?.first?.firstOrNull()
    }

    suspend fun updateJob(jobId: String, action: String, otp: String? = null, quote: PartnerJob? = null, reason: String? = null): PartnerAuthResult {
        val body = JSONObject()
            .put("jobId", jobId)
            .put("action", action)
        if (otp != null) body.put("otp", otp)
        if (reason != null) body.put("reason", reason)
        if (action == "ACCEPT" && quote?.quotePrice != null && quote.quoteBasisPoints != null) {
            body.put("quotePrice", quote.quotePrice).put("quoteBasisPoints", quote.quoteBasisPoints)
        }
        val response = requestJsonResult("POST", "partner-job-action", body)
        return if (response.body != null) PartnerAuthResult(true)
        else PartnerAuthResult(false, jobActionErrorMessage(response.status, response.error),
            outcomeUncertain = jobActionOutcomeUncertain(response.status))
    }

    suspend fun getInbox(): List<PartnerNotification>? =
        getJson("partner-inbox")?.optJSONArray("notifications").toPartnerNotifications()

    suspend fun getInboxPage(offset: Int): Pair<List<PartnerNotification>, Int?>? {
        val json = getJson("partner-inbox?offset=$offset") ?: return null
        val items = json.optJSONArray("notifications").toPartnerNotifications() ?: return null
        return items to if (json.isNull("nextOffset")) null else json.optInt("nextOffset").takeIf { it > offset }
    }

    suspend fun readNotification(id: String): List<PartnerNotification>? =
        requestJson("POST", "partner-inbox?offset=0", JSONObject().put("id", id))
            ?.optJSONArray("notifications").toPartnerNotifications()

    suspend fun getEarnings(): PartnerEarningsResponse? = getJson("partner-earnings")?.let(::PartnerEarningsResponse)

    suspend fun getAdminReviews(): List<AdminWorkerReview>? = getAdminReviewPage(0)?.first

    suspend fun getAdminReviewPage(offset: Int): Pair<List<AdminWorkerReview>, Int?>? {
        val response = getJson("partner-admin-review?offset=$offset") ?: return null
        val workers = response.optJSONArray("workers").toAdminReviewList() ?: return null
        return workers to if (response.isNull("nextOffset")) null else response.optInt("nextOffset").takeIf { it > offset }
    }

    suspend fun decideAdminReview(workerId: String, decision: String, reason: String): Boolean {
        val body = JSONObject().put("workerId", workerId).put("decision", decision)
        if (reason.isNotBlank()) body.put("reason", reason)
        return requestJson("POST", "partner-admin-review", body) != null
    }

    suspend fun createSupportTicket(category: String, subject: String, description: String): PartnerSupportTicket? {
        val body = JSONObject()
            .put("category", category.uppercase().replace(" ", "_"))
            .put("subject", subject)
            .put("description", description)
        return requestJson("POST", "partner-support", body)?.optJSONObject("ticket").toPartnerSupportTicket()
    }

    suspend fun getSupportTickets(): List<PartnerSupportTicket>? =
        getJson("partner-support")?.optJSONArray("tickets").toPartnerSupportTicketList()

    suspend fun getSupportThread(id: String, offset: Int = 0): SupportThread? {
        if (!id.matches(Regex("^[0-9a-fA-F-]{36}$"))) return null
        val json = getJson("partner-support?ticketId=$id&offset=$offset") ?: return null
        val ticket = json.optJSONObject("ticket") ?: return null
        val messages = json.optJSONArray("messages") ?: return null
        return SupportThread(ticket.optString("description"), ticket.optString("status"), buildList {
            for (index in 0 until messages.length()) {
                val item = messages.optJSONObject(index) ?: continue
                add(SupportMessage(item.optString("id"), item.optString("sender"), item.optString("body")))
            }
        }, if (json.isNull("nextOffset")) null else json.optInt("nextOffset").takeIf { it > offset })
    }

    suspend fun sendSupportReply(id: String, reply: String): SupportThread? {
        if (requestJson("POST", "partner-support", JSONObject().put("ticketId", id).put("reply", reply)) == null) return null
        return getSupportThread(id)
    }

    suspend fun getAdminSettlements(): List<AdminSettlement>? = getAdminSettlementPage(0)?.first

    suspend fun getAdminSettlementPage(offset: Int): Pair<List<AdminSettlement>, Int?>? {
        val response = getJson("partner-admin-review?action=settlements&offset=$offset") ?: return null
        val rows = response.optJSONArray("earnings") ?: return null
        val items = buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                val payout = row.optJSONObject("payout")
                add(AdminSettlement(row.optString("jobId"), row.optString("workerId"), row.optDouble("workerAmount"),
                    payout?.optString("upiId").orEmpty().takeUnless { it == "null" }.orEmpty(), payout?.optBoolean("isVerified") == true,
                    payout?.optString("bankReference").orEmpty().takeUnless { it == "null" }.orEmpty(),
                    if (payout?.optString("type") == "BANK") "${payout.optString("bankName")} • ${payout.optString("accountLast4")} • ${payout.optString("ifsc")}" else ""))
            }
        }
        return items to if (response.isNull("nextOffset")) null else response.optInt("nextOffset").takeIf { it > offset }
    }

    suspend fun getAdminCommission(): AdminCommission? {
        val result = getJson("partner-admin-review?action=commission") ?: return null
        if (!result.has("basisPoints")) return null
        return AdminCommission(if (result.isNull("basisPoints")) null else result.optInt("basisPoints"))
    }

    suspend fun saveAdminCommission(basisPoints: Int, reason: String): Boolean =
        requestJson("POST", "partner-admin-review?action=commission", JSONObject().put("basisPoints", basisPoints)
            .put("reason", reason).put("confirm", true)) != null

    suspend fun getAdminRates(): List<AdminServiceRate>? {
        val rows = getJson("partner-admin-review?action=rates")?.optJSONArray("rates") ?: return null
        return (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            AdminServiceRate(row.optString("job_type"), row.optString("service_name"),
                if (row.isNull("amount_inr")) null else row.optInt("amount_inr"))
        }
    }

    suspend fun saveAdminRate(rate: AdminServiceRate, amount: Int, reason: String): Boolean =
        requestJson("POST", "partner-admin-review?action=rates", JSONObject().put("type", rate.type)
            .put("service", rate.service).put("amount", amount).put("reason", reason).put("confirm", true)) != null

    suspend fun publishAnnouncement(title: String, body: String): Boolean =
        requestJson("POST", "partner-admin-review?action=announcements", JSONObject()
            .put("title", title).put("body", body).put("confirm", true))?.has("id") == true

    suspend fun cashfreePayout(jobId: String, operation: String): String? =
        requestJson("POST", "partner-admin-review?action=cashfree", JSONObject()
            .put("jobId", jobId).put("operation", operation).put("confirm", true))?.optString("status")

    suspend fun verifyPayout(workerId: String, vpa: String): Boolean {
        val bank = vpa.startsWith("BANK:")
        return requestJson("POST", "partner-admin-review?action=${if (bank) "verify-bank" else "verify-payout"}", JSONObject()
            .put("workerId", workerId).put(if (bank) "reference" else "vpa", if (bank) vpa.removePrefix("BANK:") else vpa)
            .put("confirm", true))?.optBoolean("ok") == true
    }

    suspend fun bankDetails(workerId: String, reference: String): String? {
        val result = requestJson("POST", "partner-admin-review?action=bank-details", JSONObject()
            .put("workerId", workerId).put("reference", reference).put("confirm", true)) ?: return null
        return "${result.optString("holder")} | ${result.optString("bankName")} | ${result.optString("accountNumber")} | ${result.optString("ifsc")}"
    }

    suspend fun recordSettlement(job: AdminSettlement, provider: String, reference: String): Boolean =
        requestJson("POST", "partner-admin-review?action=settlements", JSONObject().put("jobId", job.jobId)
            .put("amount", job.amount).put("provider", provider).put("reference", reference).put("verified", true))
            ?.optBoolean("ok") == true

    suspend fun getAdminClosures(): List<AdminClosureRequest>? = getAdminClosurePage(0)?.first

    suspend fun getAdminClosurePage(offset: Int): Pair<List<AdminClosureRequest>, Int?>? {
        val response = getJson("partner-admin-review?action=closures&offset=$offset") ?: return null
        val rows = response.optJSONArray("closures") ?: return null
        val closures = buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                add(AdminClosureRequest(row.optString("workerId"), row.optString("name"), row.optString("requestedAt"), row.optString("status")))
            }
        }
        return closures to if (response.isNull("nextOffset")) null else response.optInt("nextOffset").takeIf { it > offset }
    }

    suspend fun purgeClosure(workerId: String): Boolean =
        requestJson("POST", "partner-admin-review?action=purge", JSONObject().put("workerId", workerId).put("confirm", true))
            ?.optBoolean("ok") == true

    suspend fun reviewClosure(workerId: String, reason: String): Boolean =
        requestJson("POST", "partner-admin-review?action=closures", JSONObject().put("workerId", workerId).put("reason", reason))
            ?.optBoolean("ok") == true

    suspend fun getAdminTickets(): List<AdminSupportTicket>? = getAdminTicketPage(0)?.first

    suspend fun getAdminTicketPage(offset: Int): Pair<List<AdminSupportTicket>, Int?>? {
        val response = getJson("partner-support-admin?offset=$offset") ?: return null
        val rows = response.optJSONArray("tickets") ?: return null
        val tickets = buildList {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                add(AdminSupportTicket(row.optString("id"), row.optString("subject"), row.optString("status")))
            }
        }
        return tickets to if (response.isNull("nextOffset")) null else response.optInt("nextOffset").takeIf { it > offset }
    }

    suspend fun getAdminThread(id: String, offset: Int = 0): SupportThread? {
        if (!id.matches(Regex("^[0-9a-fA-F-]{36}$"))) return null
        val json = getJson("partner-support-admin?ticketId=$id&offset=$offset") ?: return null
        val ticket = json.optJSONObject("ticket") ?: return null
        val messages = json.optJSONArray("messages") ?: return null
        return SupportThread(ticket.optString("description"), ticket.optString("status"), buildList {
            for (index in 0 until messages.length()) {
                val row = messages.optJSONObject(index) ?: continue
                add(SupportMessage(row.optString("id"), row.optString("sender"), row.optString("body")))
            }
        }, if (json.isNull("nextOffset")) null else json.optInt("nextOffset").takeIf { it > offset })
    }

    suspend fun sendAdminReply(id: String, reply: String, status: String): SupportThread? {
        val body = JSONObject().put("ticketId", id).put("reply", reply).put("status", status)
        if (requestJson("POST", "partner-support-admin", body) == null) return null
        return getAdminThread(id)
    }

    private suspend fun getJson(path: String): JSONObject? = requestJson("GET", path, null)

    private suspend fun requestJson(method: String, path: String, body: JSONObject?): JSONObject? =
        requestJsonResult(method, path, body).body

    private data class JsonResult(val body: JSONObject? = null, val status: Int = 0, val error: String? = null)

    private suspend fun requestJsonResult(method: String, path: String, body: JSONObject?): JsonResult = withContext(ioDispatcher) {
        val token = authClient.validAccessToken()
        if (baseUrl.isBlank() || token.isNullOrBlank()) return@withContext JsonResult(status = 401)

        val connection = (URL("$baseUrl/$path").openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            if (anonKey.isNotBlank()) {
                setRequestProperty("apikey", anonKey)
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }

        try {
            if (body != null) {
                connection.outputStream.use { stream ->
                    stream.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                val message = connection.errorStream?.bufferedReader()?.use { it.readText() }
                    ?.let { runCatching { JSONObject(it).optString("error") }.getOrNull() }
                return@withContext JsonResult(status = code, error = message)
            }

            val text = connection.inputStream.bufferedReader().use { it.readText() }
            JsonResult(body = if (text.isBlank()) null else JSONObject(text), status = code)
        } catch (_: IOException) {
            JsonResult()
        } catch (_: org.json.JSONException) {
            JsonResult()
        } finally {
            connection.disconnect()
        }
    }

    private fun mapSkillToJobType(skill: String): String = when {
        skill.contains("pipe", ignoreCase = true) || skill.contains("tap", ignoreCase = true) || skill.contains("leak", ignoreCase = true) -> "PLUMBING"
        skill.contains("wiring", ignoreCase = true) || skill.contains("fan", ignoreCase = true) || skill.contains("light", ignoreCase = true) -> "ELECTRICAL"
        skill.contains("clean", ignoreCase = true) || skill.contains("dish", ignoreCase = true) -> "CLEANING"
        else -> "OTHER"
    }
}

internal fun jobActionErrorMessage(status: Int, serverMessage: String?): String = when (status) {
    401 -> "Your session has expired. Sign in again."
    403 -> "You are not authorized to update this job."
    404, 409 -> serverMessage?.takeIf { it.contains("quote", ignoreCase = true) && it.length <= 120 }
        ?: "This job is no longer available or has changed. Refresh and try again."
    422, 429 -> serverMessage?.takeIf {
        it.contains("OTP", ignoreCase = true) && it.length <= 120
    } ?: "This job could not be updated. Refresh and try again."
    else -> "Couldn't update this job. Check your connection and retry."
}

private const val MAX_KYC_FILE_BYTES = 10 * 1024 * 1024

private class AccountLinkRequiredException : Exception()
private class AccountSuspendedException : Exception()

private fun readLimited(input: java.io.InputStream, limit: Int): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer, 0, minOf(buffer.size, limit + 1 - output.size()))
        if (count < 0) return output.toByteArray()
        output.write(buffer, 0, count)
        if (output.size() > limit) return null
    }
}

private fun KycDetails.withUploadedDocument(type: String): KycDetails = when (type) {
    "id" -> copy(governmentIdUploaded = true)
    "selfie" -> copy(selfieUploaded = true)
    else -> copy(addressProofUploaded = true)
}

class PartnerProfileResponse(private val json: JSONObject) {
    fun mergeInto(state: SevamPartnerUiState): SevamPartnerUiState {
        val user = json.optJSONObject("user")
        val partner = json.optJSONObject("partner")
        val workPreferences = partner?.optJSONObject("workPreferences")
        val savedSkills = workPreferences?.optJSONArray("selectedSkills").toStringSet()
        val skills = savedSkills.ifEmpty { partner?.optJSONArray("skills").toStringSet().map { it.toWorkerSkill() }.toSet() }
        val bio = partner?.optString("bio").orEmpty()
        val cityArea = bio.split("|", "•").map { it.trim() }
        val primaryCategory = partner?.optString("primaryCategory").orEmpty()
        val approvalStatus = partner?.optString("approvalStatus").toApprovalStatus(
            if (partner?.optBoolean("isApproved", false) == true) ApprovalStatus.APPROVED else state.approvalStatus,
        )
        val remoteOnboardingStep = partner?.optString("onboardingStep").toOnboardingStep(state.onboardingStep)
        val city = partner?.optString("city").orEmpty()
        val area = partner?.optString("area").orEmpty()
        val documents = json.optJSONObject("kycDocuments")
        val payout = json.optJSONObject("payout")
        val notifications = partner?.optJSONObject("notificationPreferences")

        return state.copy(
            closureStatus = json.optString("closureStatus").takeIf { it in setOf("REQUESTED", "REVIEWED", "CANCELLED") },
            profile = state.profile.copy(
                name = user?.optString("name").orEmpty().ifBlank { state.profile.name },
                phone = user?.optString("phone").orEmpty().ifBlank { state.profile.phone },
                city = city.ifBlank { cityArea.getOrNull(0).orEmpty() }.ifBlank { state.profile.city },
                area = area.ifBlank { cityArea.getOrNull(1).orEmpty() }.ifBlank { state.profile.area },
                category = primaryCategory
                    .ifBlank { skills.firstOrNull()?.toWorkerCategory().orEmpty() }
                    .ifBlank { state.profile.category.orEmpty() }
                    .takeIf { it.isNotBlank() },
                rating = if (partner == null) state.profile.rating else partner.optDouble("rating")
                    .takeIf { it.isFinite() && it in 1.0..5.0 },
                completedJobs = partner?.optInt("totalJobs", state.profile.completedJobs) ?: state.profile.completedJobs,
            ),
            workSetup = state.workSetup.copy(
                skills = skills,
                additionalServices = workPreferences?.optJSONObject("additionalServices")?.let { extra ->
                    extra.keys().asSequence().associateWith { extra.optJSONArray(it).toStringSet() }
                }.orEmpty(),
                experienceYears = if (workPreferences?.has("experienceYears") == true && !workPreferences.isNull("experienceYears")) {
                    workPreferences.optInt("experienceYears", -1).takeIf { it in 0..80 }?.toString()
                        ?: state.workSetup.experienceYears
                } else state.workSetup.experienceYears,
                toolsAvailable = workPreferences?.optBoolean("toolsAvailable", state.workSetup.toolsAvailable) ?: state.workSetup.toolsAvailable,
                serviceArea = workPreferences?.optString("serviceArea").orEmpty().ifBlank { state.workSetup.serviceArea },
                availability = partner?.optString("availability").orEmpty().ifBlank { state.workSetup.availability },
                preferredWorkTypes = workPreferences?.optJSONArray("preferredWorkTypes").toStringSet()
                    .ifEmpty { state.workSetup.preferredWorkTypes },
            ),
            onboardingStep = if (approvalStatus == ApprovalStatus.APPROVED) OnboardingStep.APPROVED else remoteOnboardingStep,
            isOnline = partner?.optBoolean("isOnline", state.isOnline) ?: state.isOnline,
            approvalStatus = approvalStatus,
            reviewRejectionReason = partner?.optString("rejectionReason")
                ?.takeIf { approvalStatus == ApprovalStatus.REJECTED && it.isNotBlank() && it != "null" },
            kyc = state.kyc.copy(
                idType = documents?.optString("idType").orEmpty().ifBlank { state.kyc.idType },
                governmentIdUploaded = documents?.optBoolean("governmentIdUploaded", state.kyc.governmentIdUploaded) ?: state.kyc.governmentIdUploaded,
                selfieUploaded = documents?.optBoolean("selfieUploaded", state.kyc.selfieUploaded) ?: state.kyc.selfieUploaded,
                addressProofUploaded = documents?.optBoolean("addressProofUploaded", state.kyc.addressProofUploaded) ?: state.kyc.addressProofUploaded,
                status = partner?.optString("kycStatus").toKycStatus(state.kyc.status),
            ),
            payout = state.payout.copy(
                type = payout?.optString("type").orEmpty().ifBlank { state.payout.type },
                upiId = payout?.optString("upiId").orEmpty().takeUnless { it == "null" }.orEmpty(),
                bankName = payout?.optString("bankName").orEmpty().takeUnless { it == "null" }.orEmpty(),
                holder = payout?.optString("holder").orEmpty().takeUnless { it == "null" }.orEmpty(),
                last4 = payout?.optString("last4").orEmpty().takeUnless { it == "null" }.orEmpty(),
                ifsc = payout?.optString("ifsc").orEmpty().takeUnless { it == "null" }.orEmpty(),
                accountNumber = "",
                added = payout?.optBoolean("added", state.payout.added) ?: state.payout.added,
            ),
            notificationPreferences = NotificationPreferences(
                jobRequests = notifications?.optBoolean("jobRequests", state.notificationPreferences.jobRequests) ?: state.notificationPreferences.jobRequests,
                jobUpdates = notifications?.optBoolean("jobUpdates", state.notificationPreferences.jobUpdates) ?: state.notificationPreferences.jobUpdates,
                earnings = notifications?.optBoolean("earnings", state.notificationPreferences.earnings) ?: state.notificationPreferences.earnings,
                accountUpdates = notifications?.optBoolean("accountUpdates", state.notificationPreferences.accountUpdates) ?: state.notificationPreferences.accountUpdates,
                promotions = notifications?.optBoolean("promotions", state.notificationPreferences.promotions) ?: state.notificationPreferences.promotions,
            ),
        )
    }
}

class PartnerJobsResponse(private val json: JSONObject) {
    fun activePage(): Pair<List<PartnerJob>, Int?> =
        json.optJSONArray("active").toJobList(JobStatus.ACCEPTED) to
            (if (json.isNull("nextActiveOffset")) null else json.optInt("nextActiveOffset"))
    fun requestPage(): Pair<List<PartnerJob>, Int?> =
        json.optJSONArray("requests").toJobList(JobStatus.REQUESTED) to
            (if (json.isNull("nextRequestOffset")) null else json.optInt("nextRequestOffset"))
    fun completedPage(): Pair<List<PartnerJob>, Int?> =
        json.optJSONArray("completed").toJobList(JobStatus.COMPLETED) to
            (if (json.isNull("nextCompletedOffset")) null else json.optInt("nextCompletedOffset"))

    fun mergeInto(state: SevamPartnerUiState): SevamPartnerUiState {
        val requests = json.optJSONArray("requests").toJobList(JobStatus.REQUESTED)
        val active = json.optJSONArray("active").toJobList(JobStatus.ACCEPTED)
        val upcoming = json.optJSONArray("upcoming").toJobList(JobStatus.ACCEPTED)
        val completed = json.optJSONArray("completed").toJobList(JobStatus.COMPLETED)
        return state.copy(
            jobRequests = requests,
            jobs = active + upcoming + completed,
            nextCompletedOffset = completedPage().second,
            nextActiveOffset = activePage().second,
            nextRequestOffset = requestPage().second,
            requestPagesLoaded = 1,
        )
    }
}

class PartnerEarningsResponse(private val json: JSONObject) {
    fun mergeInto(state: SevamPartnerUiState): SevamPartnerUiState {
        val summary = json.optJSONObject("summary") ?: return state
        val rows = json.optJSONArray("jobs")
        val statuses = buildMap {
            if (rows != null) for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                val status = row.optString("settlementStatus").takeIf { it in settlementStatuses } ?: continue
                put(row.optString("id"), status)
            }
        }
        return state.copy(
            jobs = state.jobs.map { job -> job.copy(settlementStatus = statuses[job.id] ?: job.settlementStatus) },
            earnings = EarningsSummary(
                today = summary.optLong("todayEarnings"),
                weekly = summary.optLong("weeklyEarnings"),
                total = summary.optLong("totalEarnings"),
                todayJobs = summary.optInt("todayJobs"),
            ),
        )
    }
}

private fun JSONArray?.toStringSet(): Set<String> {
    if (this == null) return emptySet()
    return buildSet {
        for (index in 0 until length()) add(optString(index))
    }
}

private fun JSONArray?.toAdminReviewList(): List<AdminWorkerReview>? {
    if (this == null) return null
    return buildList {
        for (index in 0 until length()) {
            val item = optJSONObject(index) ?: continue
            val user = item.optJSONObject("user")
            val kyc = item.optJSONObject("kyc")
            val payout = item.optJSONObject("payout")
            add(
                AdminWorkerReview(
                    workerId = item.optString("id"),
                    name = user?.optString("name").orEmpty().ifBlank { "Partner" },
                    phone = user?.optString("phone").orEmpty(),
                    category = item.optString("primaryCategory").ifBlank { "Service provider" },
                    city = item.optString("city"),
                    area = item.optString("area"),
                    skills = item.optJSONArray("skills").toStringSet().toList(),
                    upiId = payout?.optString("upiId").orEmpty(),
                    idType = kyc?.optString("idType").orEmpty(),
                    kycStatus = kyc?.optString("status").orEmpty(),
                    governmentIdUrl = kyc?.optString("governmentIdUrl")?.takeIf(String::isNotBlank),
                    selfieUrl = kyc?.optString("selfieUrl")?.takeIf(String::isNotBlank),
                    addressProofUrl = kyc?.optString("addressProofUrl")?.takeIf(String::isNotBlank),
                    bankLabel = if (payout?.optString("type") == "BANK") "${payout.optString("bankName")} ending ${payout.optString("accountLast4")}" else "",
                ),
            )
        }
    }
}

private fun JSONArray?.toPartnerNotifications(): List<PartnerNotification>? {
    if (this == null) return null
    return buildList {
        for (index in 0 until length()) {
            val item = optJSONObject(index) ?: continue
            add(PartnerNotification(
                id = item.optString("id"),
                title = item.optString("title"),
                body = item.optString("body"),
                createdAt = item.optString("createdAt"),
                readAt = if (item.isNull("readAt")) null else item.optString("readAt"),
            ))
        }
    }
}

private fun JSONObject?.toPartnerSupportTicket(): PartnerSupportTicket? {
    if (this == null) return null
    return PartnerSupportTicket(
        id = optString("id"),
        category = optString("category"),
        subject = optString("subject"),
        status = optString("status", "OPEN"),
        createdAt = optString("createdAt"),
    )
}

private fun JSONArray?.toPartnerSupportTicketList(): List<PartnerSupportTicket>? {
    if (this == null) return null
    return buildList {
        for (index in 0 until length()) {
            optJSONObject(index).toPartnerSupportTicket()?.let(::add)
        }
    }
}

private val settlementStatuses = setOf("Recorded paid", "Not settled", "Reconciliation required")

private fun JSONArray?.toJobList(defaultStatus: JobStatus): List<PartnerJob> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) {
            val item = optJSONObject(index) ?: continue
            add(
                PartnerJob(
                    id = item.optString("id"),
                    serviceName = item.optString("serviceName").ifBlank { item.optString("serviceType").toServiceName() },
                    customerName = item.optString("customerName").ifBlank { "Customer" },
                    customerPhone = item.optString("customerPhone"),
                    customerArea = item.optString("customerArea").ifBlank { "Nearby area" },
                    fullAddress = item.optString("fullAddress").ifBlank { "Address visible after accepting" },
                    distanceKm = item.optDouble("distanceKm", 0.0),
                    scheduledTime = item.optString("scheduledAt").ifBlank { "Scheduled" },
                    estimatedEarning = item.optInt("estimatedEarning"),
                    customerPaid = item.optInt("customerPaid"),
                    sevamFee = item.optInt("sevamFee"),
                    status = item.optString("status").toPartnerStatus(defaultStatus),
                    completedAt = item.optString("completedAt"),
                    settlementStatus = item.optString("settlementStatus").takeIf { it in settlementStatuses },
                    quotePrice = if (item.isNull("quotePrice")) null else item.optString("quotePrice").takeIf { it.isNotBlank() },
                    quoteBasisPoints = if (item.isNull("quoteBasisPoints")) null else item.optInt("quoteBasisPoints"),
                ),
            )
        }
    }
}

private fun String.toPartnerStatus(default: JobStatus): JobStatus = when (this) {
    "PENDING" -> JobStatus.REQUESTED
    "REQUESTED" -> JobStatus.REQUESTED
    "ACCEPTED" -> JobStatus.ACCEPTED
    "ON_THE_WAY" -> JobStatus.ON_THE_WAY
    "ARRIVED" -> JobStatus.ARRIVED
    "IN_PROGRESS" -> JobStatus.STARTED
    "STARTED" -> JobStatus.STARTED
    "COMPLETED" -> JobStatus.COMPLETED
    "CANCELLED" -> JobStatus.REJECTED
    "REJECTED" -> JobStatus.REJECTED
    else -> default
}

private fun String?.toApprovalStatus(default: ApprovalStatus): ApprovalStatus = when (this) {
    "NOT_SUBMITTED" -> ApprovalStatus.NOT_SUBMITTED
    "UNDER_REVIEW" -> ApprovalStatus.UNDER_REVIEW
    "APPROVED" -> ApprovalStatus.APPROVED
    "REJECTED" -> ApprovalStatus.REJECTED
    else -> default
}

private fun String?.toKycStatus(default: KycStatus): KycStatus = when (this) {
    "NOT_STARTED" -> KycStatus.NOT_STARTED
    "SUBMITTED" -> KycStatus.SUBMITTED
    "UNDER_REVIEW" -> KycStatus.UNDER_REVIEW
    "VERIFIED" -> KycStatus.VERIFIED
    "REJECTED" -> KycStatus.REJECTED
    else -> default
}

private fun String?.toOnboardingStep(default: OnboardingStep): OnboardingStep = when (this) {
    "BASIC_PROFILE" -> OnboardingStep.BASIC_PROFILE
    "KYC" -> OnboardingStep.KYC
    "SERVICE_CATEGORY" -> OnboardingStep.SERVICE_CATEGORY
    "WORK_SETUP" -> OnboardingStep.WORK_SETUP
    "PAYOUT" -> OnboardingStep.PAYOUT
    "ADMIN_REVIEW" -> OnboardingStep.ADMIN_REVIEW
    "APPROVED" -> OnboardingStep.APPROVED
    else -> default
}

private fun String.toServiceName(): String = lowercase()
    .split("_")
    .joinToString(" ") { word -> word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() } }

private fun String.toWorkerCategory(): String = when (this) {
    "PLUMBING" -> "Plumber"
    "ELECTRICAL" -> "Electrician"
    "CLEANING" -> "House Help"
    else -> "Labour"
}

private fun String.toWorkerSkill(): String = when (this) {
    "PLUMBING" -> "Pipe repair"
    "ELECTRICAL" -> "Wiring"
    "CLEANING" -> "Daily cleaning"
    else -> this
}
