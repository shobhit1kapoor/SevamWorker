package com.sevam.customer

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sevam.partner.BuildConfig
import com.sevam.customer.partner.data.MockPartnerRepository
import com.sevam.customer.partner.data.PartnerAuthClient
import com.sevam.customer.partner.data.PartnerRepository
import com.sevam.customer.notifications.PartnerPushTokenRegistrar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class OnboardingStep {
    BASIC_PROFILE,
    KYC,
    SERVICE_CATEGORY,
    WORK_SETUP,
    PAYOUT,
    ADMIN_REVIEW,
    APPROVED,
}

enum class KycStatus {
    NOT_STARTED,
    SUBMITTED,
    UNDER_REVIEW,
    VERIFIED,
    REJECTED,
}

enum class ApprovalStatus {
    NOT_SUBMITTED,
    UNDER_REVIEW,
    APPROVED,
    REJECTED,
}

enum class JobStatus {
    REQUESTED,
    ACCEPTED,
    ON_THE_WAY,
    ARRIVED,
    STARTED,
    COMPLETED,
    REJECTED,
}

enum class EarningsFilter {
    ALL,
    PAID,
    PENDING,
}

enum class CompletedJobRange(val label: String) {
    TODAY("Today"),
    THIS_WEEK("This Week"),
    THIS_MONTH("This Month"),
    THIS_YEAR("This Year"),
    TOTAL("Total"),
}

data class PartnerProfile(
    val name: String = "",
    val phone: String = "",
    val city: String = "",
    val area: String = "",
    val photoLabel: String = "S",
    val category: String? = null,
    val rating: Double? = null,
    val completedJobs: Int = 0,
)

data class KycDetails(
    val idType: String = "Aadhaar",
    val governmentIdUploaded: Boolean = false,
    val selfieUploaded: Boolean = false,
    val addressProofUploaded: Boolean = false,
    val status: KycStatus = KycStatus.NOT_STARTED,
)

data class WorkSetup(
    val skills: Set<String> = emptySet(),
    val additionalServices: Map<String, Set<String>> = emptyMap(),
    val experienceYears: String = "",
    val toolsAvailable: Boolean = false,
    val serviceArea: String = "",
    val availability: String = "",
    val preferredWorkTypes: Set<String> = emptySet(),
)

data class PayoutDetails(
    val upiId: String = "",
    val added: Boolean = false,
    val type: String = "UPI",
    val bankName: String = "",
    val holder: String = "",
    val accountNumber: String = "",
    val last4: String = "",
    val ifsc: String = "",
)

internal fun PayoutDetails.isValid(): Boolean = if (type == "BANK") {
    (accountNumber.matches(Regex("[0-9]{9,18}")) || (added && accountNumber.isEmpty() && last4.matches(Regex("[0-9]{4}")))) &&
        ifsc.matches(Regex("[A-Z]{4}0[A-Z0-9]{6}")) && bankName.trim().length in 2..120 && holder.trim().length in 2..120
} else upiId.matches(Regex("[A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9]{1,}"))

data class NotificationPreferences(
    val jobRequests: Boolean = true,
    val jobUpdates: Boolean = true,
    val earnings: Boolean = true,
    val accountUpdates: Boolean = true,
    val promotions: Boolean = false,
)

data class PartnerSupportTicket(
    val id: String,
    val category: String,
    val subject: String,
    val status: String,
    val createdAt: String,
)

data class PartnerNotification(
    val id: String,
    val title: String,
    val body: String,
    val createdAt: String,
    val readAt: String? = null,
)

data class SupportMessage(val id: String, val sender: String, val body: String)
data class SupportThread(val description: String, val status: String, val messages: List<SupportMessage>, val nextOffset: Int? = null)
data class AdminSupportTicket(val id: String, val subject: String, val status: String)
data class AdminServiceRate(val type: String, val service: String, val amount: Int?)
data class AdminCommission(val basisPoints: Int?)
data class AdminClosureRequest(val workerId: String, val name: String, val requestedAt: String, val status: String = "REQUESTED")
data class AdminSettlement(val jobId: String, val workerId: String, val amount: Double, val vpa: String = "", val payoutVerified: Boolean = false,
    val bankReference: String = "", val bankLabel: String = "")

data class PartnerJob(
    val id: String,
    val serviceName: String,
    val customerName: String,
    val customerPhone: String = "",
    val customerArea: String,
    val fullAddress: String,
    val distanceKm: Double,
    val scheduledTime: String,
    val estimatedEarning: Int,
    val customerPaid: Int,
    val sevamFee: Int,
    val status: JobStatus,
    val completedAt: String = "",
    val settlementStatus: String? = null,
    val quotePrice: String? = null,
    val quoteBasisPoints: Int? = null,
)

data class EarningsSummary(
    val today: Long = 0,
    val weekly: Long = 0,
    val total: Long = 0,
    val todayJobs: Int = 0,
)

data class AdminWorkerReview(
    val workerId: String,
    val name: String,
    val phone: String,
    val category: String,
    val city: String,
    val area: String,
    val skills: List<String>,
    val upiId: String,
    val idType: String,
    val kycStatus: String,
    val governmentIdUrl: String?,
    val selfieUrl: String?,
    val addressProofUrl: String?,
    val bankLabel: String = "",
)

data class SevamPartnerUiState(
    val isLoggedIn: Boolean = false,
    val isDebugSession: Boolean = false,
    val isAdmin: Boolean = false,
    val hasLoadedPartnerData: Boolean = false,
    val adminReviews: List<AdminWorkerReview> = emptyList(),
    val nextAdminReviewOffset: Int? = null,
    val adminRejectionReason: String = "",
    val isAdminReviewLoading: Boolean = false,
    val isRefreshingPartnerData: Boolean = false,
    val sessionRestorePending: Boolean = false,
    val closureStatus: String? = null,
    val isLoggingOut: Boolean = false,
    val phoneNumber: String = "",
    val otp: String = "",
    val authRequestInProgress: Boolean = false,
    val otpResendAvailableAt: Long = 0,
    val authErrorMessage: String? = null,
    val onboardingStep: OnboardingStep = OnboardingStep.BASIC_PROFILE,
    val profile: PartnerProfile = PartnerProfile(),
    val kyc: KycDetails = KycDetails(),
    val workSetup: WorkSetup = WorkSetup(),
    val payout: PayoutDetails = PayoutDetails(),
    val notificationPreferences: NotificationPreferences = NotificationPreferences(),
    val notifications: List<PartnerNotification> = emptyList(),
    val inboxLoading: Boolean = false,
    val nextInboxOffset: Int? = null,
    val inboxLoadingMore: Boolean = false,
    val inboxError: String? = null,
    val approvalStatus: ApprovalStatus = ApprovalStatus.NOT_SUBMITTED,
    val reviewRejectionReason: String? = null,
    val isOnline: Boolean = false,
    val selectedJobTab: String = "Requests",
    val selectedEarningsFilter: EarningsFilter = EarningsFilter.ALL,
    val jobOtpInputs: Map<String, String> = emptyMap(),
    val jobActionInProgress: Boolean = false,
    val jobRefreshRequired: Boolean = false,
    val availabilitySaving: Boolean = false,
    val availabilityRefreshRequired: Boolean = false,
    val activeJobErrorId: String? = null,
    val uiMessage: String? = null,
    val jobRequests: List<PartnerJob> = emptyList(),
    val notificationRequestId: String? = null,
    val jobs: List<PartnerJob> = emptyList(),
    val nextCompletedOffset: Int? = null,
    val nextActiveOffset: Int? = null,
    val activeJobsLoading: Boolean = false,
    val nextRequestOffset: Int? = null,
    val requestPagesLoaded: Int = 1,
    val requestsLoading: Boolean = false,
    val historyLoading: Boolean = false,
    val earnings: EarningsSummary = EarningsSummary(),
    val supportCategory: String? = null,
    val supportTickets: List<PartnerSupportTicket> = emptyList(),
    val supportSubject: String = "",
    val supportDescription: String = "",
    val isSupportSubmitting: Boolean = false,
    val supportThreadId: String? = null,
    val supportThread: SupportThread? = null,
    val supportReply: String = "",
    val supportThreadLoading: Boolean = false,
    val supportHistoryLoading: Boolean = false,
    val adminTickets: List<AdminSupportTicket> = emptyList(),
    val nextAdminTicketOffset: Int? = null,
    val adminTicketsLoading: Boolean = false,
    val adminClosures: List<AdminClosureRequest> = emptyList(),
    val nextClosureOffset: Int? = null,
    val closuresLoading: Boolean = false,
    val adminSettlements: List<AdminSettlement> = emptyList(),
    val adminRates: List<AdminServiceRate> = emptyList(),
    val adminCommission: Int? = null,
    val nextSettlementOffset: Int? = null,
    val settlementsLoading: Boolean = false,
    val adminTicketId: String? = null,
    val profileEditor: String? = null,
    val isProfileSaving: Boolean = false,
    val kycUploadInProgress: Boolean = false,
    val onboardingSaving: Boolean = false,
)

private const val OTP_MAX_LENGTH = 6

@HiltViewModel
class SevamAppViewModel @Inject constructor(
    private val repository: PartnerRepository,
    private val authClient: PartnerAuthClient,
    private val pushTokenRegistrar: PartnerPushTokenRegistrar,
) : ViewModel() {
    private val _uiState = MutableStateFlow(repository.initialState())
    val uiState: StateFlow<SevamPartnerUiState> = _uiState
    private val notificationSaveMutex = Mutex()
    private var notificationRevision = 0L
    private var refreshJob: Job? = null
    private var requestPollJob: Job? = null
    private var sessionGeneration = 0L
    private var editorSnapshot: ProfileEditorSnapshot? = null

    private data class ProfileEditorSnapshot(
        val profile: PartnerProfile,
        val workSetup: WorkSetup,
        val payout: PayoutDetails,
    )

    init {
        if (authClient.hasStoredSession()) {
            _uiState.update { it.copy(isLoggedIn = true, isDebugSession = false, sessionRestorePending = true) }
            restoreStoredSession()
        }
    }

    fun retryAccountLoading() {
        if (_uiState.value.sessionRestorePending) restoreStoredSession() else refreshPartnerData()
    }

    private fun restoreStoredSession() {
        if (_uiState.value.isRefreshingPartnerData || _uiState.value.isLoggingOut) return
        _uiState.update { it.copy(isRefreshingPartnerData = true, authErrorMessage = null) }
        val generation = sessionGeneration
        viewModelScope.launch {
            val restored = authClient.restoreSession()
            if (generation != sessionGeneration) return@launch
            if (restored) {
                _uiState.update { it.copy(isRefreshingPartnerData = false, sessionRestorePending = false) }
                viewModelScope.launch { pushTokenRegistrar.registerCurrentToken() }
                refreshPartnerData()
            } else if (authClient.hasStoredSession()) {
                _uiState.update { it.copy(isRefreshingPartnerData = false, authErrorMessage = "Couldn't restore your session. Check your connection and retry.") }
            } else {
                _uiState.value = repository.initialState().copy(authErrorMessage = "Your session expired. Sign in again.")
            }
        }
    }

    fun updatePhoneNumber(value: String) {
        _uiState.update { it.copy(phoneNumber = value, authErrorMessage = null, uiMessage = null) }
    }

    fun updateOtp(value: String) {
        _uiState.update { it.copy(otp = value.filter(Char::isDigit).take(OTP_MAX_LENGTH), authErrorMessage = null, uiMessage = null) }
    }

    fun requestOtp(onSuccess: () -> Unit) {
        if (_uiState.value.authRequestInProgress) return
        val enteredPhone = _uiState.value.phoneNumber.trim()
        if (enteredPhone.isBlank()) {
            _uiState.update { it.copy(authErrorMessage = "Enter your phone number to receive an OTP.", uiMessage = null) }
            return
        }
        val phone = normalizePhoneNumber(enteredPhone)
        if (phone.isBlank()) {
            _uiState.update { it.copy(authErrorMessage = "Enter a valid phone number with country code, or a 10-digit Indian number.", uiMessage = null) }
            return
        }
        _uiState.update { it.copy(phoneNumber = phone, authRequestInProgress = true, authErrorMessage = null, uiMessage = null) }
        viewModelScope.launch {
            val result = authClient.requestOtp(phone)
            _uiState.update { it.copy(authRequestInProgress = false) }
            if (result.success) {
                _uiState.update { it.copy(otpResendAvailableAt = System.currentTimeMillis() + 60_000, otp = "") }
                onSuccess()
            } else {
                _uiState.update { it.copy(authErrorMessage = result.errorMessage ?: "Could not send OTP.") }
            }
        }
    }

    fun resendOtp() {
        val current = _uiState.value
        if (current.authRequestInProgress || System.currentTimeMillis() < current.otpResendAvailableAt) return
        requestOtp { _uiState.update { it.copy(uiMessage = "A new code was sent.") } }
    }

    fun completeLogin() {
        if (_uiState.value.authRequestInProgress) return
        if (_uiState.value.otp.length < OTP_MAX_LENGTH) {
            _uiState.update { it.copy(authErrorMessage = "Enter the 6-digit OTP to continue.") }
            return
        }
        _uiState.update { it.copy(authRequestInProgress = true, authErrorMessage = null) }
        viewModelScope.launch {
            val current = _uiState.value
            val result = authClient.verifyOtp(current.phoneNumber, current.otp)
            _uiState.update { it.copy(authRequestInProgress = false) }
            if (result.success) {
                _uiState.update {
                    it.copy(
                        isLoggedIn = true,
                        isDebugSession = false,
                        profile = it.profile.copy(phone = current.phoneNumber),
                        otp = "",
                        authErrorMessage = null,
                        uiMessage = null,
                    )
                }
                viewModelScope.launch { pushTokenRegistrar.registerCurrentToken() }
                refreshPartnerData()
            } else {
                _uiState.update { it.copy(authErrorMessage = result.errorMessage ?: "OTP verification failed.") }
            }
        }
    }

    fun completeDebugLogin() {
        if (!BuildConfig.DEBUG) return
        val phone = normalizePhoneNumber(_uiState.value.phoneNumber.ifBlank { "+91 98765 43210" })
        _uiState.update {
            it.copy(
                isLoggedIn = true,
                isDebugSession = true,
                phoneNumber = phone,
                profile = it.profile.copy(
                    name = "Ramesh Kumar",
                    phone = phone,
                    city = "Gurugram",
                    area = "Sector 45",
                    photoLabel = "R",
                    rating = 4.8,
                    completedJobs = 128,
                ),
                jobRequests = MockPartnerRepository.initialJobRequests,
                jobs = MockPartnerRepository.initialJobs,
                earnings = EarningsSummary(today = 1250, weekly = 8200, total = 18750, todayJobs = 4),
                otp = "",
                authErrorMessage = null,
                uiMessage = "Debug mode: demo worker details are prefilled.",
            )
        }
        refreshSupportTickets()
    }

    fun refreshSupportTickets() {
        viewModelScope.launch {
            val tickets = repository.fetchSupportTickets(_uiState.value) ?: return@launch
            _uiState.update {
                it.copy(supportTickets = (tickets + it.supportTickets).distinctBy(PartnerSupportTicket::id).take(50))
            }
        }
    }

    fun openDebugApprovedHome() {
        if (!BuildConfig.DEBUG || _uiState.value.onboardingStep == OnboardingStep.APPROVED) return
        val phone = normalizePhoneNumber(_uiState.value.phoneNumber.ifBlank { "+91 98765 43210" })
        _uiState.update {
            it.copy(
                isLoggedIn = true,
                isDebugSession = true,
                phoneNumber = phone,
                onboardingStep = OnboardingStep.APPROVED,
                profile = it.profile.copy(
                    name = "Ramesh Kumar",
                    phone = phone,
                    photoLabel = "R",
                    category = "Plumber",
                    city = "Gurugram",
                    area = "Sector 45",
                    rating = 4.8,
                    completedJobs = 128,
                ),
                kyc = it.kyc.copy(
                    governmentIdUploaded = true,
                    selfieUploaded = true,
                    addressProofUploaded = true,
                    status = KycStatus.VERIFIED,
                ),
                workSetup = it.workSetup.copy(
                    skills = setOf("Pipe repair", "Tap repair", "Leak repair"),
                    experienceYears = "4",
                    toolsAvailable = true,
                    serviceArea = "Sector 45, Gurugram",
                    availability = "Mon-Sat, 9 AM - 7 PM",
                    preferredWorkTypes = setOf("Instant jobs", "Daily work"),
                ),
                jobRequests = MockPartnerRepository.initialJobRequests,
                jobs = MockPartnerRepository.initialJobs,
                earnings = EarningsSummary(today = 1250, weekly = 8200, total = 18750, todayJobs = 4),
                payout = it.payout.copy(
                    upiId = "ramesh@upi",
                    added = true,
                ),
                approvalStatus = ApprovalStatus.APPROVED,
                isOnline = true,
                authErrorMessage = null,
                uiMessage = null,
            )
        }
    }

    fun logout() {
        if (_uiState.value.isLoggingOut) return
        val current = _uiState.value
        sessionGeneration++
        viewModelScope.coroutineContext.cancelChildren()
        editorSnapshot = null
        _uiState.update { it.copy(isLoggingOut = true) }
        viewModelScope.launch {
            if (current.isOnline && !current.isDebugSession && !current.isAdmin) {
                withTimeoutOrNull(2_500) { repository.setOnline(current, false) }
            }
            withTimeoutOrNull(2_500) { pushTokenRegistrar.unregisterCurrentToken() }
            val token = authClient.clearLocalSession()
            _uiState.value = SevamPartnerUiState()
            authClient.revokeSession(token)
        }
    }

    fun updateAdminRejectionReason(value: String) {
        _uiState.update { it.copy(adminRejectionReason = value, authErrorMessage = null) }
    }

    fun refreshAdminReviews() {
        loadAdminReviewPage(0)
    }

    fun loadMoreAdminReviews() {
        val offset = _uiState.value.nextAdminReviewOffset ?: return
        loadAdminReviewPage(offset)
    }

    private fun loadAdminReviewPage(offset: Int) {
        if (_uiState.value.isAdminReviewLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAdminReviewLoading = true, authErrorMessage = null) }
            val page = repository.fetchAdminReviewPage(offset)
            _uiState.update {
                it.copy(
                    adminReviews = if (page == null) it.adminReviews else
                        (if (offset == 0) page.first else it.adminReviews + page.first).distinctBy { row -> row.workerId },
                    nextAdminReviewOffset = if (page == null) it.nextAdminReviewOffset else page.second,
                    isAdminReviewLoading = false,
                    authErrorMessage = if (page == null) "Couldn't load the review queue. Check your connection and retry." else null,
                )
            }
        }
    }

    fun reviewWorker(workerId: String, approved: Boolean) {
        val reason = _uiState.value.adminRejectionReason.trim()
        if (!approved && reason.isBlank()) {
            _uiState.update { it.copy(authErrorMessage = "Add a reason before rejecting this application.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAdminReviewLoading = true, authErrorMessage = null) }
            val result = repository.decideAdminReview(workerId, approved, reason)
            if (result) {
                _uiState.update { it.copy(isAdminReviewLoading = false, adminRejectionReason = "", uiMessage = if (approved) "Partner approved." else "Application returned for updates.") }
                refreshAdminReviews()
            } else {
                _uiState.update { it.copy(isAdminReviewLoading = false, authErrorMessage = "Review failed. Refresh the queue and try again.") }
            }
        }
    }

    fun updateProfileName(value: String) {
        _uiState.update {
            it.copy(
                profile = it.profile.copy(name = value, photoLabel = value.firstOrNull()?.uppercase() ?: "S"),
                authErrorMessage = null,
                uiMessage = null,
            )
        }
    }

    fun updateProfileCity(value: String) {
        _uiState.update { it.copy(profile = it.profile.copy(city = value), authErrorMessage = null, uiMessage = null) }
    }

    fun updateProfileArea(value: String) {
        _uiState.update { it.copy(profile = it.profile.copy(area = value), authErrorMessage = null, uiMessage = null) }
    }

    fun submitBasicProfile() {
        if (_uiState.value.onboardingSaving) return
        val profile = _uiState.value.profile
        if (profile.name.isBlank() || profile.city.isBlank() || profile.area.isBlank()) {
            _uiState.update { it.copy(authErrorMessage = "Add your name, city, and area to continue.") }
            return
        }
        _uiState.update { it.copy(onboardingStep = OnboardingStep.KYC, authErrorMessage = null, uiMessage = "Basic profile saved.") }
        syncPartnerProfile(OnboardingStep.BASIC_PROFILE)
    }

    fun selectIdType(value: String) {
        _uiState.update {
            if (it.kycUploadInProgress || it.kyc.idType == value) it
            else it.copy(kyc = it.kyc.copy(idType = value, governmentIdUploaded = false), authErrorMessage = null, uiMessage = null)
        }
    }

    fun reportKycSelectionChanged() {
        _uiState.update { it.copy(authErrorMessage = "Identity type changed. Select the document again.", uiMessage = null) }
    }

    fun uploadKycDocument(type: String, uri: Uri) {
        if (_uiState.value.kycUploadInProgress) return
        val generation = sessionGeneration
        val before = _uiState.value
        _uiState.update { it.copy(kycUploadInProgress = true, authErrorMessage = null, uiMessage = "Uploading document...") }
        viewModelScope.launch {
            val result = try {
                repository.uploadKycDocument(before, type, uri)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                before.copy(authErrorMessage = "Upload failed. Check your connection and retry.")
            }
            if (generation != sessionGeneration) return@launch
            _uiState.update { current ->
                val kyc = when (type) {
                    "id" -> current.kyc.copy(governmentIdUploaded = result.kyc.governmentIdUploaded)
                    "selfie" -> current.kyc.copy(selfieUploaded = result.kyc.selfieUploaded)
                    "address" -> current.kyc.copy(addressProofUploaded = result.kyc.addressProofUploaded)
                    else -> current.kyc
                }
                current.copy(kyc = kyc, kycUploadInProgress = false, authErrorMessage = result.authErrorMessage,
                    uiMessage = if (result.authErrorMessage == null) "Document uploaded securely." else null)
            }
        }
    }

    fun submitKyc() {
        if (_uiState.value.kycUploadInProgress || _uiState.value.onboardingSaving) return
        val kyc = _uiState.value.kyc
        if (!kyc.governmentIdUploaded || !kyc.selfieUploaded || !kyc.addressProofUploaded) {
            _uiState.update { it.copy(authErrorMessage = "Upload ID, selfie, and address proof before submitting KYC.") }
            return
        }
        _uiState.update {
            it.copy(
                kyc = it.kyc.copy(status = KycStatus.SUBMITTED),
                onboardingStep = OnboardingStep.SERVICE_CATEGORY,
                authErrorMessage = null,
                uiMessage = "KYC documents submitted.",
            )
        }
        syncPartnerProfile(OnboardingStep.KYC)
    }

    fun selectCategory(category: String) {
        if (_uiState.value.onboardingSaving) return
        _uiState.update {
            it.copy(
                profile = it.profile.copy(category = category),
                workSetup = it.workSetup.copy(skills = emptySet(), preferredWorkTypes = emptySet()),
                onboardingStep = OnboardingStep.WORK_SETUP,
                authErrorMessage = null,
                uiMessage = "$category selected.",
            )
        }
        syncPartnerProfile(OnboardingStep.SERVICE_CATEGORY)
    }

    fun toggleSkill(skill: String) {
        _uiState.update {
            val skills = if (skill in it.workSetup.skills) it.workSetup.skills - skill else it.workSetup.skills + skill
            it.copy(workSetup = it.workSetup.copy(skills = skills), authErrorMessage = null, uiMessage = null)
        }
    }

    fun toggleAdditionalSkill(category: String, skill: String) {
        if (category == _uiState.value.profile.category || skill !in MockPartnerRepository.skillsByCategory[category].orEmpty()) return
        _uiState.update { state ->
            val services = state.workSetup.additionalServices
            val selected = services[category].orEmpty()
            val next = if (skill in selected) selected - skill else selected + skill
            state.copy(workSetup = state.workSetup.copy(additionalServices =
                if (next.isEmpty()) services - category else services + (category to next)),
                authErrorMessage = null, uiMessage = null)
        }
    }

    fun togglePreferredWorkType(type: String) {
        _uiState.update {
            val workTypes = if (type in it.workSetup.preferredWorkTypes) {
                it.workSetup.preferredWorkTypes - type
            } else {
                it.workSetup.preferredWorkTypes + type
            }
            it.copy(workSetup = it.workSetup.copy(preferredWorkTypes = workTypes), authErrorMessage = null, uiMessage = null)
        }
    }

    fun updateExperience(value: String) {
        _uiState.update { it.copy(workSetup = it.workSetup.copy(experienceYears = value.filter(Char::isDigit).take(2)), authErrorMessage = null, uiMessage = null) }
    }

    fun updateServiceArea(value: String) {
        _uiState.update { it.copy(workSetup = it.workSetup.copy(serviceArea = value), authErrorMessage = null, uiMessage = null) }
    }

    fun updateAvailability(value: String) {
        _uiState.update { it.copy(workSetup = it.workSetup.copy(availability = value), authErrorMessage = null, uiMessage = null) }
    }

    fun toggleToolsAvailable() {
        _uiState.update { it.copy(workSetup = it.workSetup.copy(toolsAvailable = !it.workSetup.toolsAvailable), authErrorMessage = null, uiMessage = null) }
    }

    fun submitWorkSetup() {
        if (_uiState.value.onboardingSaving) return
        val setup = _uiState.value.workSetup
        if (setup.skills.isEmpty() || setup.experienceYears.isBlank() || setup.serviceArea.isBlank() || setup.availability.isBlank() || setup.preferredWorkTypes.isEmpty()) {
            _uiState.update { it.copy(authErrorMessage = "Add your skills, experience, service area, availability, and at least one work type.") }
            return
        }
        _uiState.update { it.copy(onboardingStep = OnboardingStep.PAYOUT, authErrorMessage = null, uiMessage = "Work preferences saved.") }
        syncPartnerProfile(OnboardingStep.WORK_SETUP)
    }

    fun updateUpi(value: String) {
        _uiState.update { it.copy(payout = it.payout.copy(upiId = value), authErrorMessage = null, uiMessage = null) }
    }

    fun updatePayout(value: PayoutDetails) {
        _uiState.update { it.copy(payout = value, authErrorMessage = null, uiMessage = null) }
    }

    fun submitPayout() {
        if (_uiState.value.onboardingSaving) return
        val payout = _uiState.value.payout
        if (!payout.isValid()) {
            _uiState.update { it.copy(authErrorMessage = "Enter valid payout details to continue.") }
            return
        }
        _uiState.update {
            it.copy(
                payout = it.payout.copy(added = true),
                approvalStatus = ApprovalStatus.UNDER_REVIEW,
                kyc = it.kyc.copy(status = KycStatus.UNDER_REVIEW),
                onboardingStep = OnboardingStep.ADMIN_REVIEW,
                authErrorMessage = null,
                uiMessage = "Profile submitted for admin review.",
            )
        }
        syncPartnerProfile(OnboardingStep.PAYOUT)
    }

    fun approveForDemo() {
        if (!BuildConfig.DEBUG) return
        _uiState.update {
            it.copy(
                approvalStatus = ApprovalStatus.APPROVED,
                kyc = it.kyc.copy(status = KycStatus.VERIFIED),
                onboardingStep = OnboardingStep.APPROVED,
                authErrorMessage = null,
                uiMessage = "Admin approval granted for demo.",
            )
        }
    }

    fun toggleOnline() {
        if (_uiState.value.availabilitySaving || _uiState.value.availabilityRefreshRequired || _uiState.value.isRefreshingPartnerData) return
        val generation = sessionGeneration
        _uiState.update { it.copy(availabilitySaving = true) }
        viewModelScope.launch {
            val current = _uiState.value
            val nextOnline = !current.isOnline
            val updated = try {
                repository.setOnline(current, nextOnline)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.copy(authErrorMessage = "Couldn't update your availability. Refresh and retry.")
            }
            if (generation != sessionGeneration) return@launch
            val uncertain = updated.authErrorMessage != null && current.isLoggedIn && !current.isDebugSession
            _uiState.value = updated.copy(availabilitySaving = false, availabilityRefreshRequired = uncertain,
                uiMessage = if (updated.authErrorMessage == null) {
                    if (updated.isOnline) "You are online and ready for nearby jobs." else "You are offline."
                } else {
                    null
                },
            )
            if (uncertain) refreshPartnerData()
        }
    }

    fun renewAvailability() {
        val current = _uiState.value
        if (!current.isLoggedIn || current.isDebugSession || current.isAdmin || !current.isOnline || current.availabilitySaving) return
        val generation = sessionGeneration
        viewModelScope.launch {
            val renewed = try {
                repository.renewAvailability()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) { false }
            if (!renewed && generation == sessionGeneration && _uiState.value.isOnline) {
                refreshPartnerData()
            }
        }
    }

    fun shareJobLocation(jobId: String, lat: Double, lng: Double) {
        val current = _uiState.value
        if (current.isDebugSession) {
            _uiState.update { it.copy(uiMessage = "Location sharing is unavailable in demo mode.") }
            return
        }
        if (!current.isLoggedIn || current.jobActionInProgress ||
            current.jobs.none { it.id == jobId && it.status in setOf(JobStatus.ON_THE_WAY, JobStatus.ARRIVED, JobStatus.STARTED) }) return
        val generation = sessionGeneration
        _uiState.update { it.copy(jobActionInProgress = true) }
        viewModelScope.launch {
            val shared = try { repository.shareJobLocation(jobId, lat, lng) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { false }
            if (generation == sessionGeneration) _uiState.update {
                it.copy(jobActionInProgress = false, uiMessage = if (shared) "Location shared with the customer."
                    else "Location was not shared. Check your connection or retry after 10 seconds.")
            }
        }
    }

    fun selectJobTab(tab: String) {
        _uiState.update { it.copy(selectedJobTab = tab, notificationRequestId = null, authErrorMessage = null, activeJobErrorId = null, uiMessage = null) }
    }

    fun openJobNotification(jobId: String) {
        val current = _uiState.value
        val generation = sessionGeneration
        selectJobTab("Requests")
        _uiState.update { it.copy(notificationRequestId = jobId) }
        viewModelScope.launch {
            val job = try {
                repository.fetchRequest(current, jobId)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (generation != sessionGeneration) return@launch
            _uiState.update { state ->
                if (!state.isLoggedIn || state.notificationRequestId != jobId) state
                else if (job == null) state.copy(notificationRequestId = null, uiMessage = "This request is no longer available or couldn't be loaded.")
                else if (state.selectedJobTab != "Requests") state
                else state.copy(notificationRequestId = job.id, jobRequests = listOf(job) + state.jobRequests.filterNot { it.id == job.id })
            }
        }
    }

    fun selectEarningsFilter(filter: EarningsFilter) {
        _uiState.update { it.copy(selectedEarningsFilter = filter, authErrorMessage = null, activeJobErrorId = null, uiMessage = null) }
    }

    fun acceptJob(jobId: String, displayedJob: PartnerJob? = null) {
        if (!beginJobAction()) return
        val generation = sessionGeneration
        viewModelScope.launch {
            val jobName = _uiState.value.jobRequests.firstOrNull { it.id == jobId }?.serviceName?.shortWorkerServiceName() ?: "Job"
            val current = _uiState.value
            val quote = displayedJob?.takeIf { it.id == jobId }
            val submitted = if (quote == null) current else current.copy(
                jobRequests = listOf(quote) + current.jobRequests.filterNot { it.id == jobId },
            )
            val updated = repository.acceptJob(submitted, jobId)
            if (generation != sessionGeneration) return@launch
            if (updated.authErrorMessage != null) {
                _uiState.value = updated.copy(jobActionInProgress = false)
                return@launch
            }
            _uiState.value = updated.copy(
                jobActionInProgress = false,
                notificationRequestId = null,
                selectedJobTab = "Active",
                authErrorMessage = null,
                activeJobErrorId = null,
                uiMessage = "$jobName accepted. Check Active jobs.",
            )
        }
    }

    fun releaseJob(jobId: String, reason: String) {
        if (reason !in setOf("UNAVAILABLE", "TRAVEL_ISSUE", "SERVICE_MISMATCH", "OTHER")) return
        if (!beginJobAction()) return
        val generation = sessionGeneration
        viewModelScope.launch {
            val updated = repository.releaseJob(_uiState.value, jobId, reason)
            if (generation != sessionGeneration) return@launch
            _uiState.value = updated.copy(jobActionInProgress = false,
                activeJobErrorId = if (updated.authErrorMessage != null) jobId else null,
                jobOtpInputs = updated.jobOtpInputs - jobId,
                uiMessage = if (updated.authErrorMessage == null) "Job released." else null)
        }
    }

    fun rejectJob(jobId: String) {
        if (!beginJobAction()) return
        val generation = sessionGeneration
        viewModelScope.launch {
            val updated = repository.rejectJob(_uiState.value, jobId)
            if (generation != sessionGeneration) return@launch
            if (updated.authErrorMessage != null) {
                _uiState.value = updated.copy(jobActionInProgress = false)
                return@launch
            }
            _uiState.value = updated.copy(
                jobActionInProgress = false,
                notificationRequestId = null,
                authErrorMessage = null,
                activeJobErrorId = null,
                uiMessage = "Job request rejected.",
            )
        }
    }

    fun updateJobOtp(jobId: String, value: String) {
        _uiState.update {
            it.copy(
                jobOtpInputs = it.jobOtpInputs + (jobId to value.filter(Char::isDigit).take(OTP_MAX_LENGTH)),
                authErrorMessage = if (it.activeJobErrorId == jobId) null else it.authErrorMessage,
                activeJobErrorId = if (it.activeJobErrorId == jobId) null else it.activeJobErrorId,
                uiMessage = null,
            )
        }
    }

    fun advanceJob(jobId: String) {
        val current = _uiState.value
        val job = current.jobs.firstOrNull { it.id == jobId } ?: return
        val otp = current.jobOtpInputs[jobId].orEmpty()
        val requiresOtp = job.status == JobStatus.ARRIVED || job.status == JobStatus.STARTED
        if (requiresOtp && otp.length < OTP_MAX_LENGTH) {
            val action = if (job.status == JobStatus.ARRIVED) "start" else "completion"
            _uiState.update {
                it.copy(
                    authErrorMessage = "Enter the 6-digit customer $action OTP.",
                    activeJobErrorId = jobId,
                    uiMessage = null,
                )
            }
            return
        }
        if (!beginJobAction()) return
        val generation = sessionGeneration
        viewModelScope.launch {
            val updated = repository.advanceJob(_uiState.value, jobId, otp.takeIf { requiresOtp })
            if (generation != sessionGeneration) return@launch
            if (updated.authErrorMessage != null) {
                _uiState.value = updated.copy(activeJobErrorId = jobId, jobActionInProgress = false)
                return@launch
            }
            val updatedJob = updated.jobs.firstOrNull { it.id == jobId }
            _uiState.value = updated.copy(
                jobActionInProgress = false,
                jobOtpInputs = updated.jobOtpInputs - jobId,
                authErrorMessage = null,
                activeJobErrorId = null,
                selectedJobTab = if (updatedJob?.status == JobStatus.COMPLETED) "Completed" else updated.selectedJobTab,
                uiMessage = updatedJob?.status?.workerProgressMessage(),
            )
        }
    }

    private fun beginJobAction(): Boolean {
        if (_uiState.value.jobRefreshRequired) {
            _uiState.update { it.copy(authErrorMessage = "Refresh jobs before taking another action.") }
            return false
        }
        if (_uiState.value.jobActionInProgress) return false
        _uiState.update { it.copy(jobActionInProgress = true) }
        return true
    }

    fun selectSupportCategory(category: String) {
        val selectedCategory = when (category.trim().uppercase()) {
            "JOB", "JOB ISSUE", "JOBS" -> "JOB"
            "PAYMENT", "PAYOUT", "PAYOUTS" -> "PAYMENT"
            "ACCOUNT", "ACCOUNT HELP" -> "ACCOUNT"
            "TECHNICAL", "APP ISSUE" -> "TECHNICAL"
            else -> "GENERAL"
        }
        _uiState.update {
            it.copy(
                supportCategory = selectedCategory,
                supportSubject = "",
                supportDescription = "",
                profileEditor = "support",
                authErrorMessage = null,
                uiMessage = null,
            )
        }
        refreshSupportTickets()
    }

    fun updateSupportCategory(category: String) {
        val normalized = when (category.trim().uppercase()) {
            "GENERAL" -> "GENERAL"
            "JOB", "JOBS" -> "JOB"
            "PAYMENT", "PAYMENTS", "PAYOUTS" -> "PAYMENT"
            "ACCOUNT" -> "ACCOUNT"
            "APP ISSUE", "TECHNICAL" -> "TECHNICAL"
            else -> return
        }
        _uiState.update { it.copy(supportCategory = normalized, authErrorMessage = null) }
    }

    fun updateSupportSubject(subject: String) {
        _uiState.update { it.copy(supportSubject = subject.take(160), authErrorMessage = null) }
    }

    fun updateSupportDescription(description: String) {
        _uiState.update { it.copy(supportDescription = description.take(4000), authErrorMessage = null) }
    }

    fun openSupportThread(id: String) {
        _uiState.update { it.copy(profileEditor = "thread", supportThreadId = id, supportThread = null,
            supportReply = "", supportThreadLoading = true, authErrorMessage = null) }
        viewModelScope.launch {
            val thread = repository.fetchSupportThread(_uiState.value, id)
            _uiState.update {
                if (it.supportThreadId != id || !it.isLoggedIn) it
                else it.copy(supportThread = thread, supportThreadLoading = false,
                    authErrorMessage = if (thread == null) "Couldn't load this conversation." else null)
            }
        }
    }

    fun updateSupportReply(value: String) {
        _uiState.update { it.copy(supportReply = value.take(4000), authErrorMessage = null) }
    }

    fun loadOlderSupportMessages() {
        val current = _uiState.value
        val offset = current.supportThread?.nextOffset ?: return
        val id = if (current.profileEditor == "adminThread") current.adminTicketId else current.supportThreadId
        if (id == null || current.supportHistoryLoading || current.supportThreadLoading) return
        val admin = current.profileEditor == "adminThread"
        val generation = sessionGeneration
        _uiState.update { it.copy(supportHistoryLoading = true, authErrorMessage = null) }
        viewModelScope.launch {
            val page = repository.fetchSupportHistory(id, offset, admin)
            if (generation != sessionGeneration) return@launch
            _uiState.update { state ->
                val thread = state.supportThread
                val currentId = if (admin) state.adminTicketId else state.supportThreadId
                if (currentId != id || thread == null || thread.nextOffset != offset) state.copy(supportHistoryLoading = false)
                else if (page == null) state.copy(supportHistoryLoading = false, authErrorMessage = "Couldn't load earlier messages. Please retry.")
                else state.copy(supportHistoryLoading = false, supportThread = thread.copy(
                    messages = (page.messages + thread.messages).distinctBy { it.id }, nextOffset = page.nextOffset))
            }
        }
    }

    fun sendSupportReply() {
        val current = _uiState.value
        val id = current.supportThreadId ?: return
        if (current.supportThreadLoading || current.supportReply.isBlank()) return
        _uiState.update { it.copy(supportThreadLoading = true) }
        viewModelScope.launch {
            val thread = repository.sendSupportReply(current, id, current.supportReply.trim())
            _uiState.update {
                if (it.supportThreadId != id || !it.isLoggedIn) it
                else if (thread == null) it.copy(supportThreadLoading = false, authErrorMessage = "Couldn't send reply. Refresh before retrying.")
                else it.copy(supportThread = thread, supportReply = "", supportThreadLoading = false, authErrorMessage = null)
            }
        }
    }

    fun loadAdminSupport() {
        loadAdminTicketPage(0)
    }

    fun loadMoreAdminTickets() {
        val offset = _uiState.value.nextAdminTicketOffset ?: return
        loadAdminTicketPage(offset)
    }

    private fun loadAdminTicketPage(offset: Int) {
        if (!_uiState.value.isAdmin || _uiState.value.adminTicketsLoading) return
        _uiState.update { it.copy(adminTicketsLoading = true) }
        viewModelScope.launch {
            val page = repository.fetchAdminTicketPage(offset)
            _uiState.update { if (!it.isAdmin) it else it.copy(
                adminTickets = if (page == null) it.adminTickets else
                    (if (offset == 0) page.first else it.adminTickets + page.first).distinctBy { ticket -> ticket.id },
                nextAdminTicketOffset = if (page == null) it.nextAdminTicketOffset else page.second,
                adminTicketsLoading = false,
                authErrorMessage = if (page == null) "Couldn't load support tickets." else null) }
        }
    }

    fun loadAdminClosures() {
        loadClosurePage(0)
    }

    fun loadMoreAdminClosures() {
        val offset = _uiState.value.nextClosureOffset ?: return
        loadClosurePage(offset)
    }

    private fun loadClosurePage(offset: Int) {
        if (!_uiState.value.isAdmin || _uiState.value.closuresLoading) return
        _uiState.update { it.copy(closuresLoading = true) }
        viewModelScope.launch {
            val page = repository.fetchAdminClosurePage(offset)
            _uiState.update { if (!it.isAdmin) it else it.copy(
                adminClosures = if (page == null) it.adminClosures else
                    (if (offset == 0) page.first else it.adminClosures + page.first).distinctBy { row -> row.workerId },
                nextClosureOffset = if (page == null) it.nextClosureOffset else page.second,
                closuresLoading = false,
                authErrorMessage = if (page == null) "Couldn't load closure requests. Super admin access is required." else null,
            ) }
        }
    }

    fun loadAdminSettlements() {
        loadSettlementPage(0)
    }

    fun loadMoreAdminSettlements() {
        val offset = _uiState.value.nextSettlementOffset ?: return
        loadSettlementPage(offset)
    }

    private fun loadSettlementPage(offset: Int) {
        if (!_uiState.value.isAdmin || _uiState.value.settlementsLoading) return
        _uiState.update { it.copy(settlementsLoading = true) }
        viewModelScope.launch {
            val page = repository.fetchAdminSettlementPage(offset)
            _uiState.update { if (!it.isAdmin) it else it.copy(
                adminSettlements = if (page == null) it.adminSettlements else
                    (if (offset == 0) page.first else it.adminSettlements + page.first).distinctBy { row -> row.jobId },
                nextSettlementOffset = if (page == null) it.nextSettlementOffset else page.second,
                settlementsLoading = false,
                authErrorMessage = if (page == null) "Couldn't load settlements. Super admin access is required." else null) }
        }
    }

    fun loadAdminCommission() {
        if (!_uiState.value.isAdmin) return
        viewModelScope.launch {
            val result = repository.fetchAdminCommission()
            _uiState.update { if (!it.isAdmin) it else it.copy(adminCommission = result?.basisPoints,
                authErrorMessage = if (result == null) "Could not load commission." else null) }
        }
    }

    fun saveAdminCommission(basisPoints: Int, reason: String, onSaved: () -> Unit) {
        if (!_uiState.value.isAdmin || _uiState.value.isProfileSaving || basisPoints !in 0..10000 || reason.trim().length !in 3..500) return
        _uiState.update { it.copy(isProfileSaving = true, authErrorMessage = null) }
        viewModelScope.launch {
            val saved = repository.saveAdminCommission(basisPoints, reason.trim())
            _uiState.update { if (!it.isAdmin) it else it.copy(isProfileSaving = false,
                authErrorMessage = if (saved) null else "Could not save commission.", uiMessage = if (saved) "Commission saved." else null) }
            if (saved && _uiState.value.isAdmin) { loadAdminCommission(); onSaved() }
        }
    }

    fun loadAdminRates() {
        if (!_uiState.value.isAdmin) return
        viewModelScope.launch {
            val rates = repository.fetchAdminRates()
            _uiState.update { if (!it.isAdmin) it else it.copy(adminRates = rates ?: it.adminRates,
                authErrorMessage = if (rates == null) "Could not load rates. Super admin access is required." else null) }
        }
    }

    fun saveAdminRate(rate: AdminServiceRate, amount: Int, reason: String, onSaved: () -> Unit) {
        if (!_uiState.value.isAdmin || _uiState.value.isProfileSaving || amount !in 1..1000000 || reason.trim().length !in 3..500) return
        _uiState.update { it.copy(isProfileSaving = true, authErrorMessage = null) }
        viewModelScope.launch {
            val saved = repository.saveAdminRate(rate, amount, reason.trim())
            _uiState.update { if (!it.isAdmin) it else it.copy(isProfileSaving = false,
                authErrorMessage = if (saved) null else "Could not save rate.", uiMessage = if (saved) "Rate saved." else null) }
            if (saved && _uiState.value.isAdmin) { loadAdminRates(); onSaved() }
        }
    }

    fun publishAnnouncement(title: String, body: String, onPublished: () -> Unit) {
        if (!_uiState.value.isAdmin || _uiState.value.isProfileSaving || title.trim().length !in 3..100 ||
            body.trim().length !in 1..1000) return
        _uiState.update { it.copy(isProfileSaving = true, authErrorMessage = null) }
        viewModelScope.launch {
            val saved = repository.publishAnnouncement(title.trim(), body.trim())
            _uiState.update { if (!it.isAdmin) it else it.copy(isProfileSaving = false,
                authErrorMessage = if (saved) null else "Couldn't publish. Super admin access is required.",
                uiMessage = if (saved) "Announcement published to opted-in partners." else null) }
            if (saved && _uiState.value.isAdmin) onPublished()
        }
    }

    fun cashfreePayout(jobId: String, operation: String, onResult: (Boolean) -> Unit) {
        if (!_uiState.value.isAdmin || _uiState.value.isProfileSaving) return
        _uiState.update { it.copy(isProfileSaving = true, authErrorMessage = null) }
        viewModelScope.launch {
            val status = repository.cashfreePayout(jobId, operation)
            _uiState.update { if (!it.isAdmin) it else it.copy(isProfileSaving = false,
                authErrorMessage = if (status == null) "Payout unconfirmed or unavailable. Reconcile before retrying." else null,
                uiMessage = status?.let { value -> "Cashfree transfer: $value" }) }
            if (_uiState.value.isAdmin && status != null) loadAdminSettlements()
            if (_uiState.value.isAdmin) onResult(status != null)
        }
    }

    fun verifyPayout(row: AdminSettlement, onResult: (Boolean) -> Unit) {
        if (!_uiState.value.isAdmin || _uiState.value.isProfileSaving ||
            (row.vpa.isBlank() && row.bankReference.isBlank())) return
        _uiState.update { it.copy(isProfileSaving = true, authErrorMessage = null) }
        viewModelScope.launch {
            val saved = repository.verifyPayout(row.workerId, if (row.bankReference.isNotBlank()) "BANK:${row.bankReference}" else row.vpa)
            _uiState.update { if (!it.isAdmin) it else it.copy(isProfileSaving = false,
                authErrorMessage = if (saved) null else "Payout verification failed. Refresh the queue.",
                uiMessage = if (saved) "Payout destination verified." else null) }
            if (saved && _uiState.value.isAdmin) { loadAdminSettlements(); onResult(true) }
        }
    }

    fun revealBank(row: AdminSettlement, onResult: (String?) -> Unit) {
        viewModelScope.launch { onResult(repository.bankDetails(row.workerId, row.bankReference)) }
    }

    fun recordSettlement(job: AdminSettlement, provider: String, reference: String) {
        if (!_uiState.value.isAdmin || _uiState.value.isProfileSaving || provider.trim().length !in 1..80 ||
            reference.trim().length !in 1..200) return
        _uiState.update { it.copy(isProfileSaving = true, authErrorMessage = null) }
        viewModelScope.launch {
            val saved = repository.recordSettlement(job, provider.trim(), reference.trim())
            _uiState.update { if (!it.isAdmin) it else it.copy(isProfileSaving = false,
                adminSettlements = if (saved) it.adminSettlements.filterNot { row -> row.jobId == job.jobId } else it.adminSettlements,
                authErrorMessage = if (saved) null else "Couldn't record settlement. Check the amount and reference.",
                uiMessage = if (saved) "Verified settlement recorded." else null) }
        }
    }

    fun reviewClosure(workerId: String, reason: String) {
        if (!_uiState.value.isAdmin || _uiState.value.isProfileSaving || reason.trim().length !in 10..1000) return
        _uiState.update { it.copy(isProfileSaving = true, authErrorMessage = null) }
        viewModelScope.launch {
            val saved = repository.reviewClosure(workerId, reason.trim())
            _uiState.update { if (!it.isAdmin) it else it.copy(isProfileSaving = false,
                adminClosures = if (saved) it.adminClosures.filterNot { row -> row.workerId == workerId } else it.adminClosures,
                authErrorMessage = if (saved) null else "Couldn't review closure request.",
                uiMessage = if (saved) "Closure review recorded." else null,
            ) }
        }
    }

    fun purgeClosure(workerId: String) {
        if (!_uiState.value.isAdmin || _uiState.value.isProfileSaving) return
        _uiState.update { it.copy(isProfileSaving = true, authErrorMessage = null) }
        viewModelScope.launch {
            val saved = repository.purgeClosure(workerId)
            _uiState.update { if (!it.isAdmin) it else it.copy(isProfileSaving = false,
                adminClosures = if (saved) it.adminClosures.filterNot { row -> row.workerId == workerId } else it.adminClosures,
                authErrorMessage = if (saved) null else "Purge blocked. Check review and unsettled jobs.",
                uiMessage = if (saved) "Partner data purge recorded." else null) }
        }
    }

    fun openAdminTicket(id: String) {
        _uiState.update { it.copy(adminTicketId = id, supportThread = null, supportReply = "",
            supportThreadLoading = true, profileEditor = "adminThread", authErrorMessage = null) }
        viewModelScope.launch {
            val thread = repository.fetchAdminThread(id)
            _uiState.update { if (it.adminTicketId != id || !it.isAdmin) it else it.copy(
                supportThread = thread, supportThreadLoading = false,
                authErrorMessage = if (thread == null) "Couldn't load conversation." else null) }
        }
    }

    fun sendAdminReply(status: String) {
        val current = _uiState.value
        val id = current.adminTicketId ?: return
        if (current.supportThreadLoading || current.supportReply.isBlank()) return
        _uiState.update { it.copy(supportThreadLoading = true) }
        viewModelScope.launch {
            val thread = repository.sendAdminReply(id, current.supportReply.trim(), status)
            _uiState.update { if (it.adminTicketId != id || !it.isAdmin) it else it.copy(
                supportThread = thread, supportThreadLoading = false,
                supportReply = if (thread == null) it.supportReply else "",
                authErrorMessage = if (thread == null) "Couldn't send reply. Refresh before retrying." else null) }
            loadAdminSupport()
        }
    }

    fun submitSupportTicket() {
        val current = _uiState.value
        if (current.isSupportSubmitting) return
        val category = current.supportCategory
        val subject = current.supportSubject.trim()
        val description = current.supportDescription.trim()
        if (category == null || subject.length < 3) {
            _uiState.update { it.copy(authErrorMessage = "Enter a subject with at least 3 characters.") }
            return
        }
        if (description.isBlank()) {
            _uiState.update { it.copy(authErrorMessage = "Tell us how we can help.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSupportSubmitting = true, authErrorMessage = null) }
            val updated = repository.createSupportTicket(current, category, subject, description)
            if (updated.authErrorMessage != null) {
                _uiState.value = updated.copy(isSupportSubmitting = false)
                return@launch
            }
            _uiState.value = updated.copy(
                authErrorMessage = null,
                activeJobErrorId = null,
                profileEditor = null,
                supportSubject = "",
                supportDescription = "",
                isSupportSubmitting = false,
                uiMessage = "Support request sent. Sevam support will follow up.",
            )
        }
    }

    fun selectProfileAction(action: String) {
        val editor = when (action) {
            "Edit profile", "Personal information" -> "profile"
            "Your services", "Add service" -> "services"
            "Bank account details", "Bank information" -> "payout"
            "Notification settings" -> "notifications"
            "Notifications" -> "inbox"
            "KYC information", "Documents" -> "kyc"
            "Account closure" -> "closure"
            else -> null
        }
        val current = _uiState.value
        editorSnapshot = if (editor in setOf("profile", "services", "payout")) {
            ProfileEditorSnapshot(current.profile, current.workSetup, current.payout)
        } else null
        _uiState.update {
            it.copy(
                authErrorMessage = null,
                activeJobErrorId = null,
                profileEditor = editor,
                uiMessage = null,
            )
        }
        if (editor == "inbox") refreshInbox()
    }

    fun updateClosureRequest(cancel: Boolean) {
        if (_uiState.value.isProfileSaving) return
        val current = _uiState.value
        _uiState.update { it.copy(isProfileSaving = true, authErrorMessage = null) }
        viewModelScope.launch {
            val status = if (current.isDebugSession) {
                if (cancel) "CANCELLED" else "REQUESTED"
            } else repository.updateClosure(cancel)
            if (!_uiState.value.isLoggedIn) return@launch
            _uiState.update { it.copy(isProfileSaving = false,
                closureStatus = status ?: current.closureStatus,
                profileEditor = if (status != null) null else it.profileEditor,
                isOnline = if (status == "REQUESTED") false else it.isOnline,
                authErrorMessage = if (status == null) "Couldn't update closure request. Complete active jobs and retry." else null,
                uiMessage = if (status == "REQUESTED") "Closure requested for review." else if (status == "CANCELLED") "Closure request cancelled." else null,
            ) }
        }
    }

    fun refreshInbox() {
        if (_uiState.value.inboxLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(inboxLoading = true, inboxError = null) }
            val page = repository.fetchInboxPage(_uiState.value, 0)
            _uiState.update {
                if (!it.isLoggedIn) it
                else if (page == null) it.copy(inboxLoading = false, inboxError = "Couldn't load notifications. Please retry.")
                else it.copy(notifications = page.first, nextInboxOffset = page.second, inboxLoading = false)
            }
        }
    }

    fun loadMoreInbox() {
        val current = _uiState.value
        val offset = current.nextInboxOffset ?: return
        if (current.inboxLoadingMore || current.inboxLoading) return
        val generation = sessionGeneration
        _uiState.update { it.copy(inboxLoadingMore = true, inboxError = null) }
        viewModelScope.launch {
            val page = repository.fetchInboxPage(current, offset)
            if (generation != sessionGeneration) return@launch
            _uiState.update { state ->
                if (page == null) state.copy(inboxLoadingMore = false, inboxError = "Couldn't load older notifications. Please retry.")
                else state.copy(notifications = (state.notifications + page.first).distinctBy { it.id },
                    nextInboxOffset = page.second, inboxLoadingMore = false)
            }
        }
    }

    fun readNotification(id: String) {
        viewModelScope.launch {
            val items = repository.readNotification(_uiState.value, id)
            _uiState.update {
                if (!it.isLoggedIn) it
                else if (items == null) it.copy(inboxError = "Couldn't mark this notification as read. Please retry.")
                else it.copy(notifications = it.notifications.map { notification ->
                    if (notification.id == id) notification.copy(readAt = items.find { item -> item.id == id }?.readAt ?: "read")
                    else notification
                }, inboxError = null)
            }
        }
    }

    fun setNotificationPreference(key: String, enabled: Boolean) {
        _uiState.update { state ->
            val preferences = when (key) {
                "jobRequests" -> state.notificationPreferences.copy(jobRequests = enabled)
                "jobUpdates" -> state.notificationPreferences.copy(jobUpdates = enabled)
                "earnings" -> state.notificationPreferences.copy(earnings = enabled)
                "accountUpdates" -> state.notificationPreferences.copy(accountUpdates = enabled)
                "promotions" -> state.notificationPreferences.copy(promotions = enabled)
                else -> state.notificationPreferences
            }
            state.copy(notificationPreferences = preferences, authErrorMessage = null)
        }
        if (!_uiState.value.isLoggedIn) return
        val revision = ++notificationRevision
        val generation = sessionGeneration
        viewModelScope.launch {
            delay(350)
            val result = notificationSaveMutex.withLock {
                if (revision != notificationRevision || generation != sessionGeneration) return@launch
                try {
                    repository.updateNotificationPreferences(_uiState.value)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            }
            if (revision != notificationRevision || generation != sessionGeneration) return@launch
            _uiState.update { current ->
                if (!result) {
                    current.copy(authErrorMessage = "Couldn't save notification settings. Check your connection and retry.")
                } else {
                    current.copy(authErrorMessage = null, uiMessage = "Notification settings saved.")
                }
            }
        }
    }

    fun closeProfileEditor() {
        if (_uiState.value.isProfileSaving) return
        val snapshot = editorSnapshot
        editorSnapshot = null
        _uiState.update {
            if (snapshot == null) it.copy(profileEditor = null, authErrorMessage = null)
            else it.copy(profile = snapshot.profile, workSetup = snapshot.workSetup, payout = snapshot.payout,
                profileEditor = null, authErrorMessage = null)
        }
    }

    fun saveProfileEditor() {
        val current = _uiState.value
        if (current.isProfileSaving) return
        if (current.profileEditor == "support") {
            submitSupportTicket()
            return
        }
        if (current.profileEditor == "profile" && (current.profile.name.isBlank() || current.profile.city.isBlank() || current.profile.area.isBlank())) {
            _uiState.update { it.copy(authErrorMessage = "Name, city, and area are required.") }
            return
        }
        if (current.profileEditor == "services" && current.workSetup.skills.isEmpty()) {
            _uiState.update { it.copy(authErrorMessage = "Select at least one service.") }
            return
        }
        if (current.profileEditor == "payout" && !current.payout.isValid()) {
            _uiState.update { it.copy(authErrorMessage = "Enter valid payout details.") }
            return
        }
        _uiState.update { it.copy(isProfileSaving = true) }
        val generation = sessionGeneration
        viewModelScope.launch {
            val updated = repository.updateProfile(_uiState.value)
            if (generation != sessionGeneration) return@launch
            if (updated.authErrorMessage == null) editorSnapshot = null
            _uiState.value = if (updated.authErrorMessage != null) {
                updated.copy(isProfileSaving = false)
            } else {
                updated.copy(profileEditor = null, isProfileSaving = false, authErrorMessage = null,
                    uiMessage = if (current.approvalStatus == ApprovalStatus.APPROVED && updated.approvalStatus == ApprovalStatus.UNDER_REVIEW)
                        "Changes saved. Your service coverage needs admin review before you can go online." else "Changes saved.")
            }
        }
    }

    fun clearUiMessage() {
        _uiState.update { it.copy(uiMessage = null) }
    }

    fun skillsForSelectedCategory(): List<String> {
        return MockPartnerRepository.skillsByCategory[_uiState.value.profile.category] ?: emptyList()
    }

    fun activeJobs(): List<PartnerJob> = _uiState.value.jobs.filter { it.status in activeStatuses }

    fun completedJobs(): List<PartnerJob> = _uiState.value.jobs.filter { it.status == JobStatus.COMPLETED }

    fun earningJobs(): List<PartnerJob> = filterEarningJobs(_uiState.value.jobs, _uiState.value.selectedEarningsFilter)

    private fun normalizePhoneNumber(value: String): String = normalizePartnerPhoneNumber(value)

    fun refreshPartnerData() {
        if (_uiState.value.isRefreshingPartnerData || _uiState.value.isLoggingOut) return
        val generation = sessionGeneration
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingPartnerData = true) }
            val current = _uiState.value
            val updated = try {
                repository.refreshState(current)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.copy(authErrorMessage = "Couldn't refresh your dashboard. Check your connection and retry.")
            }
            if (generation != sessionGeneration) return@launch
            if (!updated.isDebugSession && updated.isLoggedIn && !authClient.hasStoredSession()) {
                _uiState.value = repository.initialState().copy(authErrorMessage = "Your session expired. Sign in again.")
                return@launch
            }
            _uiState.value = updated.copy(isRefreshingPartnerData = false,
                availabilityRefreshRequired = updated.authErrorMessage != null && current.availabilityRefreshRequired)
            if (updated.isLoggedIn && !updated.isAdmin) refreshInbox()
        }
    }

    fun loadMoreCompletedJobs() {
        val current = _uiState.value
        val offset = current.nextCompletedOffset ?: return
        if (current.historyLoading) return
        val generation = sessionGeneration
        _uiState.update { it.copy(historyLoading = true) }
        viewModelScope.launch {
            val page = try {
                repository.fetchCompletedPage(current, offset)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
            if (generation != sessionGeneration) return@launch
            _uiState.update { state ->
                if (!state.isLoggedIn) state
                else if (page == null) state.copy(historyLoading = false, authErrorMessage = "Couldn't load more completed jobs. Please retry.")
                else state.copy(
                    jobs = (state.jobs + page.first).distinctBy { it.id },
                    nextCompletedOffset = page.second,
                    historyLoading = false,
                    authErrorMessage = null,
                )
            }
        }
    }

    fun loadMoreActiveJobs() {
        val current = _uiState.value
        val offset = current.nextActiveOffset ?: return
        if (current.activeJobsLoading) return
        val generation = sessionGeneration
        _uiState.update { it.copy(activeJobsLoading = true) }
        viewModelScope.launch {
            val page = try {
                repository.fetchActivePage(current, offset)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
            if (generation != sessionGeneration) return@launch
            _uiState.update { state ->
                if (page == null) state.copy(activeJobsLoading = false, authErrorMessage = "Couldn't load more active jobs. Please retry.")
                else state.copy(jobs = (state.jobs + page.first).distinctBy { it.id }, nextActiveOffset = page.second,
                    activeJobsLoading = false, authErrorMessage = null)
            }
        }
    }

    fun loadMoreRequests() {
        val current = _uiState.value
        val offset = current.nextRequestOffset ?: return
        if (current.requestsLoading) return
        val generation = sessionGeneration
        _uiState.update { it.copy(requestsLoading = true) }
        viewModelScope.launch {
            val page = try {
                repository.fetchRequestPage(current, offset)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
            if (generation != sessionGeneration) return@launch
            _uiState.update { state ->
                if (!state.isLoggedIn) state
                else if (page == null) state.copy(requestsLoading = false, authErrorMessage = "Couldn't load more requests. Please retry.")
                else state.copy(
                    jobRequests = (state.jobRequests + page.first).distinctBy { it.id },
                    nextRequestOffset = page.second,
                    requestPagesLoaded = state.requestPagesLoaded + 1,
                    requestsLoading = false,
                    authErrorMessage = null,
                )
            }
        }
    }

    fun refreshAvailableRequests() {
        val current = _uiState.value
        if (!current.isLoggedIn || current.isDebugSession || !current.isOnline ||
            current.jobActionInProgress || current.requestsLoading || current.isRefreshingPartnerData ||
            requestPollJob?.isActive == true
        ) return
        val generation = sessionGeneration
        requestPollJob = viewModelScope.launch {
            val page = try {
                var offset: Int? = 0
                var pagesLoaded = 0
                val requests = mutableListOf<PartnerJob>()
                while (offset != null && pagesLoaded < current.requestPagesLoaded) {
                    val result = repository.fetchRequestPage(current, offset) ?: return@launch
                    requests.addAll(result.first)
                    offset = result.second
                    pagesLoaded++
                }
                Triple(requests.distinctBy { it.id }, offset, pagesLoaded)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (generation != sessionGeneration || page == null) return@launch
            val pinned = current.notificationRequestId?.let { id ->
                page.first.firstOrNull { it.id == id } ?: try {
                    repository.fetchRequest(current, id)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return@launch
                }
            }
            _uiState.update { state ->
                if (!state.isOnline || state.jobActionInProgress || state.requestsLoading ||
                    state.jobRequests != current.jobRequests || state.nextRequestOffset != current.nextRequestOffset ||
                    state.notificationRequestId != current.notificationRequestId
                ) state else state.copy(
                    jobRequests = listOfNotNull(pinned) + page.first.filterNot { it.id == pinned?.id },
                    notificationRequestId = pinned?.id,
                    nextRequestOffset = page.second,
                    requestPagesLoaded = page.third,
                )
            }
        }
    }

    private fun syncPartnerProfile(previousStep: OnboardingStep? = null) {
        val generation = sessionGeneration
        _uiState.update { it.copy(onboardingSaving = true) }
        val submitted = _uiState.value
        viewModelScope.launch {
            val updated = try {
                repository.updateProfile(submitted)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                submitted.copy(authErrorMessage = "Couldn't save your progress. Please retry.")
            }
            if (generation != sessionGeneration) return@launch
            _uiState.value = if (updated.authErrorMessage != null && previousStep != null) {
                updated.copy(onboardingStep = previousStep, onboardingSaving = false, uiMessage = null)
            } else {
                updated.copy(onboardingSaving = false)
            }
        }
    }

    private companion object {
        val activeStatuses = setOf(JobStatus.ACCEPTED, JobStatus.ON_THE_WAY, JobStatus.ARRIVED, JobStatus.STARTED)
    }
}

internal fun normalizePartnerPhoneNumber(value: String): String {
    val trimmed = value.trim()
    if (!trimmed.matches(Regex("[+0-9()\\s-]+"))) return ""
    val digits = trimmed.filter(Char::isDigit)
    val candidate = when {
        trimmed.startsWith("+") -> "+$digits"
        digits.length == 10 && digits.firstOrNull() in '6'..'9' -> "+91$digits"
        digits.length == 12 && digits.startsWith("91") -> "+$digits"
        else -> return ""
    }
    return candidate.takeIf { it.matches(Regex("^\\+[1-9]\\d{7,14}$")) }.orEmpty()
}

fun filterEarningJobs(jobs: List<PartnerJob>, filter: EarningsFilter): List<PartnerJob> {
    val completed = jobs.filter { it.status == JobStatus.COMPLETED }
    return when (filter) {
        EarningsFilter.ALL -> completed
        EarningsFilter.PAID -> completed.filter { it.settlementStatus == "Recorded paid" }
        EarningsFilter.PENDING -> completed.filter { it.settlementStatus == "Not settled" }
    }
}

fun filterCompletedJobsByRange(jobs: List<PartnerJob>, range: CompletedJobRange, now: Date = Date()): List<PartnerJob> {
    if (range == CompletedJobRange.TOTAL) return jobs

    val current = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
        time = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val start = (current.clone() as Calendar)
    val end = (current.clone() as Calendar)

    when (range) {
        CompletedJobRange.TODAY -> end.add(Calendar.DAY_OF_YEAR, 1)
        CompletedJobRange.THIS_WEEK -> {
            val daysSinceMonday = (current.get(Calendar.DAY_OF_WEEK) + 5) % 7
            start.add(Calendar.DAY_OF_YEAR, -daysSinceMonday)
            end.timeInMillis = start.timeInMillis
            end.add(Calendar.DAY_OF_YEAR, 7)
        }
        CompletedJobRange.THIS_MONTH -> {
            start.set(Calendar.DAY_OF_MONTH, 1)
            end.timeInMillis = start.timeInMillis
            end.add(Calendar.MONTH, 1)
        }
        CompletedJobRange.THIS_YEAR -> {
            start.set(Calendar.DAY_OF_YEAR, 1)
            end.timeInMillis = start.timeInMillis
            end.add(Calendar.YEAR, 1)
        }
        CompletedJobRange.TOTAL -> Unit
    }

    return jobs.filter { job ->
        val date = parsePartnerJobDate(job.completedAt.ifBlank { job.scheduledTime }, now) ?: return@filter false
        date.time >= start.timeInMillis && date.time < end.timeInMillis
    }
}

fun formatPartnerTimestamp(value: String): String {
    if (!Regex("^\\d{4}-\\d{2}-\\d{2}[T ]").containsMatchIn(value)) return value
    val date = parsePartnerJobDate(value, Date()) ?: return value
    return SimpleDateFormat("d MMM yyyy, h:mm a", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("Asia/Kolkata")
    }.format(date)
}

private fun parsePartnerJobDate(value: String, now: Date): Date? {
    val raw = value.trim()
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSZ",
        "yyyy-MM-dd'T'HH:mm:ssZ",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSS",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss",
        "d MMM yyyy, hh:mm a",
        "d MMM yyyy, h:mm a",
        "d MMM yyyy hh:mm a",
    )

    val normalized = raw
        .replace(Regex("(\\.\\d{3})\\d+(?=Z|[+-]\\d{2}:?\\d{2}$|$)"), "$1")
        .replace(Regex("(\\.\\d{1,2})(?=Z|[+-]\\d{2}:?\\d{2}$|$)")) { it.value.padEnd(4, '0') }
        .replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
    for (pattern in patterns) {
        val format = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
        if (pattern.endsWith("'Z'") || pattern == "yyyy-MM-dd HH:mm:ss" ||
            pattern == "yyyy-MM-dd'T'HH:mm:ss.SSS" || pattern == "yyyy-MM-dd'T'HH:mm:ss" ||
            pattern == "yyyy-MM-dd'T'HH:mm:ss.SSSZ" || pattern == "yyyy-MM-dd'T'HH:mm:ssZ"
        ) format.timeZone = TimeZone.getTimeZone("UTC")
        else format.timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        val position = ParsePosition(0)
        val parsed = format.parse(normalized, position)
        if (parsed != null && position.index == normalized.length) return parsed
    }

    if (raw.startsWith("Today", ignoreCase = true)) {
        val timeText = raw.substringAfter(',', "").trim()
        val time = listOf("h:mm a", "hh:mm a").firstNotNullOfOrNull { pattern ->
            val format = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("Asia/Kolkata")
            }
            val position = ParsePosition(0)
            format.parse(timeText, position)?.takeIf { position.index == timeText.length }
        } ?: return null
        val today = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply { this.time = now }
        val parsedTime = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply { this.time = time }
        today.set(Calendar.HOUR_OF_DAY, parsedTime.get(Calendar.HOUR_OF_DAY))
        today.set(Calendar.MINUTE, parsedTime.get(Calendar.MINUTE))
        today.set(Calendar.SECOND, 0)
        today.set(Calendar.MILLISECOND, 0)
        return today.time
    }

    return null
}

private fun JobStatus.workerProgressMessage(): String {
    return when (this) {
        JobStatus.ON_THE_WAY -> "Marked on the way."
        JobStatus.ARRIVED -> "Marked arrived. Ask for the start OTP."
        JobStatus.STARTED -> "Job started. Ask for completion OTP when done."
        JobStatus.COMPLETED -> "Job completed and moved to earnings."
        else -> "Job updated."
    }
}

private fun String.shortWorkerServiceName(): String {
    return replace("Leak ", "")
        .replace("Bathroom Tap", "Tap")
        .replace("Assistance", "")
        .trim()
}
