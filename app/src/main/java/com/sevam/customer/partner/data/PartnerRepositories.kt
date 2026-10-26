package com.sevam.customer.partner.data

import com.sevam.customer.ApprovalStatus
import com.sevam.customer.EarningsSummary
import com.sevam.customer.JobStatus
import com.sevam.customer.KycStatus
import com.sevam.customer.PartnerJob
import com.sevam.customer.PartnerProfile
import com.sevam.customer.SevamPartnerUiState
import com.sevam.partner.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

interface PartnerRepository {
    fun initialState(): SevamPartnerUiState
    suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState
    suspend fun updateProfile(current: SevamPartnerUiState): SevamPartnerUiState
    suspend fun setOnline(current: SevamPartnerUiState, online: Boolean): SevamPartnerUiState
    suspend fun acceptJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState
    suspend fun rejectJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState
    suspend fun advanceJob(current: SevamPartnerUiState, jobId: String, otp: String? = null): SevamPartnerUiState
    suspend fun createSupportTicket(current: SevamPartnerUiState, category: String): SevamPartnerUiState
}

interface PartnerAuthTokenProvider {
    fun accessToken(): String?
}

data class PartnerAuthResult(
    val success: Boolean,
    val errorMessage: String? = null,
)

@Singleton
class InMemoryPartnerAuthTokenProvider @Inject constructor() : PartnerAuthTokenProvider {
    @Volatile
    private var token: String? = null

    override fun accessToken(): String? = token

    fun setAccessToken(value: String?) {
        token = value
    }
}

@Singleton
class PartnerAuthClient @Inject constructor(
    private val tokenProvider: InMemoryPartnerAuthTokenProvider,
    @com.sevam.customer.di.IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val supabaseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anonKey = BuildConfig.SUPABASE_ANON_KEY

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

        val response = requestSupabaseAuth("verify", body)
        val accessToken = response.json?.optString("access_token").orEmpty()
        if (response.ok && accessToken.isNotBlank()) {
            tokenProvider.setAccessToken(accessToken)
            PartnerAuthResult(true)
        } else {
            PartnerAuthResult(false, response.errorMessage ?: "OTP verification failed.")
        }
    }

    fun clearSession() {
        tokenProvider.setAccessToken(null)
    }

    private fun requestSupabaseAuth(path: String, body: JSONObject): SupabaseAuthResponse {
        val connection = (URL("$supabaseUrl/auth/v1/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("apikey", anonKey)
            setRequestProperty("Authorization", "Bearer $anonKey")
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
            val json = text.takeIf { it.isNotBlank() }?.let(::JSONObject)
            SupabaseAuthResponse(
                ok = status in 200..299,
                json = json,
                errorMessage = json?.optString("msg").orEmpty()
                    .ifBlank { json?.optString("message").orEmpty() }
                    .ifBlank { json?.optString("error_description").orEmpty() },
            )
        } catch (error: IOException) {
            SupabaseAuthResponse(false, null, error.message ?: "Network error.")
        } finally {
            connection.disconnect()
        }
    }

    private data class SupabaseAuthResponse(
        val ok: Boolean,
        val json: JSONObject?,
        val errorMessage: String?,
    )
}

class MockPartnerRepository @Inject constructor() : PartnerRepository {
    override fun initialState(): SevamPartnerUiState = SevamPartnerUiState()

    override suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState = current.copy(
        jobRequests = initialJobRequests,
        jobs = initialJobs,
        earnings = EarningsSummary(),
    )

    override suspend fun updateProfile(current: SevamPartnerUiState): SevamPartnerUiState = current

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

    override suspend fun createSupportTicket(current: SevamPartnerUiState, category: String): SevamPartnerUiState {
        return current.copy(supportCategory = category)
    }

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
    override fun initialState(): SevamPartnerUiState = mockRepository.initialState()

    override suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState {
        val afterProfile = apiClient.getProfile()?.mergeInto(current) ?: current
        val afterJobs = apiClient.getJobs()?.mergeInto(afterProfile) ?: afterProfile
        val afterEarnings = apiClient.getEarnings()?.mergeInto(afterJobs) ?: afterJobs
        return if (afterProfile === current && afterJobs === afterProfile && afterEarnings === afterJobs) {
            mockRepository.refreshState(current)
        } else {
            afterEarnings.copy(authErrorMessage = null)
        }
    }

    override suspend fun updateProfile(current: SevamPartnerUiState): SevamPartnerUiState {
        return apiClient.updateProfile(current)?.mergeInto(current) ?: mockRepository.updateProfile(current)
    }

    override suspend fun setOnline(current: SevamPartnerUiState, online: Boolean): SevamPartnerUiState {
        if (current.approvalStatus != ApprovalStatus.APPROVED) {
            return mockRepository.setOnline(current, online)
        }
        return apiClient.updateProfile(current.copy(isOnline = online))?.mergeInto(current)?.copy(isOnline = online)
            ?: mockRepository.setOnline(current, online)
    }

    override suspend fun acceptJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState {
        return if (apiClient.updateJob(jobId, "ACCEPT")) {
            refreshState(mockRepository.acceptJob(current, jobId))
        } else {
            mockRepository.acceptJob(current, jobId)
        }
    }

    override suspend fun rejectJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState {
        return if (apiClient.updateJob(jobId, "REJECT")) {
            refreshState(mockRepository.rejectJob(current, jobId))
        } else {
            mockRepository.rejectJob(current, jobId)
        }
    }

    override suspend fun advanceJob(current: SevamPartnerUiState, jobId: String, otp: String?): SevamPartnerUiState {
        val job = current.jobs.firstOrNull { it.id == jobId }
        val action = when (job?.status) {
            JobStatus.ACCEPTED -> "ON_THE_WAY"
            JobStatus.ON_THE_WAY -> "ARRIVED"
            JobStatus.ARRIVED -> "START"
            JobStatus.STARTED -> "COMPLETE"
            else -> null
        }
        val remoteUpdated = action?.let { apiClient.updateJob(jobId, it, otp = otp) } ?: false
        return if (remoteUpdated) {
            refreshState(mockRepository.advanceJob(current, jobId, otp))
        } else {
            mockRepository.advanceJob(current, jobId, otp)
        }
    }

    override suspend fun createSupportTicket(current: SevamPartnerUiState, category: String): SevamPartnerUiState {
        apiClient.createSupportTicket(category)
        return mockRepository.createSupportTicket(current, category)
    }
}

@Singleton
class PartnerApiClient @Inject constructor(
    private val tokenProvider: PartnerAuthTokenProvider,
    @com.sevam.customer.di.IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val explicitBaseUrl = BuildConfig.SEVAM_API_BASE_URL.trimEnd('/')
    private val supabaseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anonKey = BuildConfig.SUPABASE_ANON_KEY
    private val baseUrl: String
        get() = explicitBaseUrl.ifBlank {
            supabaseUrl.takeIf { it.isNotBlank() }?.let { "$it/functions/v1" }.orEmpty()
        }

    suspend fun getProfile(): PartnerProfileResponse? = getJson("partner-profile")?.let(::PartnerProfileResponse)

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
            .put("experienceYears", state.workSetup.experienceYears)
            .put("toolsAvailable", state.workSetup.toolsAvailable)
            .put("serviceArea", state.workSetup.serviceArea)
            .put("availability", state.workSetup.availability)
            .put("preferredWorkTypes", JSONArray(state.workSetup.preferredWorkTypes.toList()))
        val payout = JSONObject()
            .put("upiId", state.payout.upiId)
            .put("bankAccountLast4", state.payout.bankAccountLast4)
            .put("added", state.payout.added)
        val body = JSONObject()
            .put("name", state.profile.name)
            .put("phone", state.profile.phone)
            .put("bio", "${state.profile.city} | ${state.profile.area}")
            .put("skills", JSONArray(state.workSetup.skills.map(::mapSkillToJobType)))
            .put("isOnline", state.isOnline)
            .put("approvalStatus", state.approvalStatus.name)
            .put("profile", profile)
            .put("kyc", kyc)
            .put("workSetup", workSetup)
            .put("payout", payout)
        return requestJson("PUT", "partner-profile", body)?.let(::PartnerProfileResponse)
    }

    suspend fun getJobs(): PartnerJobsResponse? = getJson("partner-jobs")?.let(::PartnerJobsResponse)

    suspend fun updateJob(jobId: String, action: String, otp: String? = null): Boolean {
        val body = JSONObject()
            .put("jobId", jobId)
            .put("action", action)
        if (otp != null) body.put("otp", otp)
        return requestJson("POST", "partner-job-action", body) != null
    }

    suspend fun getEarnings(): PartnerEarningsResponse? = getJson("partner-earnings")?.let(::PartnerEarningsResponse)

    suspend fun createSupportTicket(category: String): Boolean {
        val body = JSONObject()
            .put("category", category.uppercase().replace(" ", "_"))
            .put("subject", "$category issue")
            .put("description", "Partner requested help for $category from the Android app.")
        return requestJson("POST", "partner-support", body) != null
    }

    private suspend fun getJson(path: String): JSONObject? = requestJson("GET", path, null)

    private suspend fun requestJson(method: String, path: String, body: JSONObject?): JSONObject? = withContext(ioDispatcher) {
        val token = tokenProvider.accessToken()
        if (baseUrl.isBlank() || token.isNullOrBlank()) return@withContext null

        val connection = (URL("$baseUrl/$path").openConnection() as HttpURLConnection).apply {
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
            if (code !in 200..299) return@withContext null

            val text = connection.inputStream.bufferedReader().use { it.readText() }
            if (text.isBlank()) null else JSONObject(text)
        } catch (_: IOException) {
            null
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

class PartnerProfileResponse(private val json: JSONObject) {
    fun mergeInto(state: SevamPartnerUiState): SevamPartnerUiState {
        val user = json.optJSONObject("user")
        val partner = json.optJSONObject("partner")
        val skills = partner?.optJSONArray("skills").toStringSet()
        val bio = partner?.optString("bio").orEmpty()
        val cityArea = bio.split("|", "•").map { it.trim() }
        val primaryCategory = partner?.optString("primaryCategory").orEmpty()
        val city = partner?.optString("city").orEmpty()
        val area = partner?.optString("area").orEmpty()

        return state.copy(
            profile = state.profile.copy(
                name = user?.optString("name").orEmpty().ifBlank { state.profile.name },
                phone = user?.optString("phone").orEmpty().ifBlank { state.profile.phone },
                city = city.ifBlank { cityArea.getOrNull(0).orEmpty() }.ifBlank { state.profile.city },
                area = area.ifBlank { cityArea.getOrNull(1).orEmpty() }.ifBlank { state.profile.area },
                category = primaryCategory
                    .ifBlank { skills.firstOrNull()?.toWorkerCategory().orEmpty() }
                    .ifBlank { state.profile.category.orEmpty() }
                    .takeIf { it.isNotBlank() },
                rating = partner?.optDouble("rating", state.profile.rating) ?: state.profile.rating,
                completedJobs = partner?.optInt("totalJobs", state.profile.completedJobs) ?: state.profile.completedJobs,
            ),
            workSetup = state.workSetup.copy(skills = skills.map { it.toWorkerSkill() }.toSet()),
            isOnline = partner?.optBoolean("isOnline", state.isOnline) ?: state.isOnline,
            approvalStatus = partner?.optString("approvalStatus").toApprovalStatus(
                if (partner?.optBoolean("isApproved", false) == true) ApprovalStatus.APPROVED else state.approvalStatus,
            ),
            kyc = state.kyc.copy(status = partner?.optString("kycStatus").toKycStatus(state.kyc.status)),
        )
    }
}

class PartnerJobsResponse(private val json: JSONObject) {
    fun mergeInto(state: SevamPartnerUiState): SevamPartnerUiState {
        val requests = json.optJSONArray("requests").toJobList(JobStatus.REQUESTED)
        val active = json.optJSONArray("active").toJobList(JobStatus.ACCEPTED)
        val upcoming = json.optJSONArray("upcoming").toJobList(JobStatus.ACCEPTED)
        val completed = json.optJSONArray("completed").toJobList(JobStatus.COMPLETED)
        return state.copy(
            jobRequests = requests.ifEmpty { state.jobRequests },
            jobs = (active + upcoming + completed).ifEmpty { state.jobs },
        )
    }
}

class PartnerEarningsResponse(private val json: JSONObject) {
    fun mergeInto(state: SevamPartnerUiState): SevamPartnerUiState {
        val summary = json.optJSONObject("summary") ?: return state
        return state.copy(
            earnings = EarningsSummary(
                today = summary.optInt("todayEarnings", state.earnings.today),
                weekly = summary.optInt("weeklyEarnings", state.earnings.weekly),
                monthly = summary.optInt("monthlyEarnings", state.earnings.monthly),
                pendingPayout = summary.optInt("pendingPayout", state.earnings.pendingPayout),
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

private fun JSONArray?.toJobList(defaultStatus: JobStatus): List<PartnerJob> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) {
            val item = optJSONObject(index) ?: continue
            add(
                PartnerJob(
                    id = item.optString("id"),
                    serviceName = item.optString("serviceType").toServiceName(),
                    customerName = item.optString("customerName").ifBlank { "Customer" },
                    customerArea = item.optString("customerArea").ifBlank { "Nearby area" },
                    fullAddress = item.optString("fullAddress").ifBlank { "Address visible after accepting" },
                    distanceKm = item.optDouble("distanceKm", 0.0),
                    scheduledTime = item.optString("scheduledAt").ifBlank { "Scheduled" },
                    estimatedEarning = item.optInt("estimatedEarning"),
                    customerPaid = item.optInt("customerPaid"),
                    sevamFee = item.optInt("sevamFee"),
                    status = item.optString("status").toPartnerStatus(defaultStatus),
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
    else -> "One-time work"
}
