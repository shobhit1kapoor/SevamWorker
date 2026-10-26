package com.sevam.customer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sevam.partner.BuildConfig
import com.sevam.customer.partner.data.MockPartnerRepository
import com.sevam.customer.partner.data.PartnerAuthClient
import com.sevam.customer.partner.data.PartnerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

data class PartnerProfile(
    val name: String = "",
    val phone: String = "",
    val city: String = "Bangalore",
    val area: String = "Koramangala 5th Block",
    val photoLabel: String = "S",
    val category: String? = null,
    val rating: Double = 4.8,
    val completedJobs: Int = 128,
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
    val experienceYears: String = "",
    val toolsAvailable: Boolean = false,
    val serviceArea: String = "Koramangala, HSR Layout, Indiranagar",
    val availability: String = "Mon-Sat, 9 AM - 7 PM",
    val preferredWorkTypes: Set<String> = emptySet(),
)

data class PayoutDetails(
    val upiId: String = "",
    val bankAccountLast4: String = "",
    val added: Boolean = false,
)

data class PartnerJob(
    val id: String,
    val serviceName: String,
    val customerName: String,
    val customerArea: String,
    val fullAddress: String,
    val distanceKm: Double,
    val scheduledTime: String,
    val estimatedEarning: Int,
    val customerPaid: Int,
    val sevamFee: Int,
    val status: JobStatus,
)

data class EarningsSummary(
    val today: Int = 1250,
    val weekly: Int = 8200,
    val monthly: Int = 18750,
    val pendingPayout: Int = 180,
)

data class SevamPartnerUiState(
    val isLoggedIn: Boolean = false,
    val isDebugSession: Boolean = false,
    val phoneNumber: String = "",
    val otp: String = "",
    val authErrorMessage: String? = null,
    val onboardingStep: OnboardingStep = OnboardingStep.BASIC_PROFILE,
    val profile: PartnerProfile = PartnerProfile(),
    val kyc: KycDetails = KycDetails(),
    val workSetup: WorkSetup = WorkSetup(),
    val payout: PayoutDetails = PayoutDetails(),
    val approvalStatus: ApprovalStatus = ApprovalStatus.NOT_SUBMITTED,
    val isOnline: Boolean = false,
    val selectedJobTab: String = "Requests",
    val selectedEarningsFilter: EarningsFilter = EarningsFilter.ALL,
    val jobOtpInputs: Map<String, String> = emptyMap(),
    val activeJobErrorId: String? = null,
    val uiMessage: String? = null,
    val jobRequests: List<PartnerJob> = MockPartnerRepository.initialJobRequests,
    val jobs: List<PartnerJob> = MockPartnerRepository.initialJobs,
    val earnings: EarningsSummary = EarningsSummary(),
    val supportCategory: String? = null,
)

private const val OTP_MAX_LENGTH = 6

@HiltViewModel
class SevamAppViewModel @Inject constructor(
    private val repository: PartnerRepository,
    private val authClient: PartnerAuthClient,
) : ViewModel() {
    private val _uiState = MutableStateFlow(repository.initialState())
    val uiState: StateFlow<SevamPartnerUiState> = _uiState

    fun updatePhoneNumber(value: String) {
        _uiState.update { it.copy(phoneNumber = value, authErrorMessage = null, uiMessage = null) }
    }

    fun updateOtp(value: String) {
        _uiState.update { it.copy(otp = value.filter(Char::isDigit).take(OTP_MAX_LENGTH), authErrorMessage = null, uiMessage = null) }
    }

    fun requestOtp(onSuccess: () -> Unit) {
        val phone = normalizePhoneNumber(_uiState.value.phoneNumber.ifBlank { "+91 98765 43210" })
        _uiState.update { it.copy(phoneNumber = phone, authErrorMessage = null, uiMessage = null) }
        viewModelScope.launch {
            val result = authClient.requestOtp(phone)
            if (result.success) {
                onSuccess()
            } else {
                _uiState.update { it.copy(authErrorMessage = result.errorMessage ?: "Could not send OTP.") }
            }
        }
    }

    fun completeLogin() {
        if (_uiState.value.otp.length < OTP_MAX_LENGTH) {
            _uiState.update { it.copy(authErrorMessage = "Enter the 6-digit OTP to continue.") }
            return
        }
        viewModelScope.launch {
            val current = _uiState.value
            val result = authClient.verifyOtp(current.phoneNumber, current.otp)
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
                ),
                otp = "",
                authErrorMessage = null,
                uiMessage = "Debug mode: demo worker details are prefilled.",
            )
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
                    preferredWorkTypes = setOf("Instant jobs", "Daily work"),
                ),
                payout = it.payout.copy(
                    upiId = "ramesh@upi",
                    bankAccountLast4 = "1234",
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
        authClient.clearSession()
        _uiState.value = repository.initialState()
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
        val profile = _uiState.value.profile
        if (profile.name.isBlank() || profile.city.isBlank() || profile.area.isBlank()) {
            _uiState.update { it.copy(authErrorMessage = "Add your name, city, and area to continue.") }
            return
        }
        _uiState.update { it.copy(onboardingStep = OnboardingStep.KYC, authErrorMessage = null, uiMessage = "Basic profile saved.") }
        syncPartnerProfile()
    }

    fun selectIdType(value: String) {
        _uiState.update { it.copy(kyc = it.kyc.copy(idType = value), authErrorMessage = null, uiMessage = null) }
    }

    fun toggleKycUpload(type: String) {
        _uiState.update {
            it.copy(
                kyc = when (type) {
                    "id" -> it.kyc.copy(governmentIdUploaded = !it.kyc.governmentIdUploaded)
                    "selfie" -> it.kyc.copy(selfieUploaded = !it.kyc.selfieUploaded)
                    else -> it.kyc.copy(addressProofUploaded = !it.kyc.addressProofUploaded)
                },
                authErrorMessage = null,
                uiMessage = null,
            )
        }
    }

    fun submitKyc() {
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
    }

    fun selectCategory(category: String) {
        _uiState.update {
            it.copy(
                profile = it.profile.copy(category = category),
                workSetup = it.workSetup.copy(skills = emptySet(), preferredWorkTypes = emptySet()),
                onboardingStep = OnboardingStep.WORK_SETUP,
                authErrorMessage = null,
                uiMessage = "$category selected.",
            )
        }
    }

    fun toggleSkill(skill: String) {
        _uiState.update {
            val skills = if (skill in it.workSetup.skills) it.workSetup.skills - skill else it.workSetup.skills + skill
            it.copy(workSetup = it.workSetup.copy(skills = skills), authErrorMessage = null, uiMessage = null)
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
        val setup = _uiState.value.workSetup
        if (setup.skills.isEmpty() || setup.experienceYears.isBlank()) {
            _uiState.update { it.copy(authErrorMessage = "Choose at least one skill and add your experience.") }
            return
        }
        _uiState.update { it.copy(onboardingStep = OnboardingStep.PAYOUT, authErrorMessage = null, uiMessage = "Work preferences saved.") }
        syncPartnerProfile()
    }

    fun updateUpi(value: String) {
        _uiState.update { it.copy(payout = it.payout.copy(upiId = value), authErrorMessage = null, uiMessage = null) }
    }

    fun updateBankLast4(value: String) {
        _uiState.update { it.copy(payout = it.payout.copy(bankAccountLast4 = value.filter(Char::isDigit).take(4)), authErrorMessage = null, uiMessage = null) }
    }

    fun submitPayout() {
        val payout = _uiState.value.payout
        if (payout.upiId.isBlank() && payout.bankAccountLast4.length < 4) {
            _uiState.update { it.copy(authErrorMessage = "Add a UPI ID or bank account details for payouts.") }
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
        syncPartnerProfile()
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
        viewModelScope.launch {
            val current = _uiState.value
            val nextOnline = !current.isOnline
            val updated = repository.setOnline(current, nextOnline)
            _uiState.value = updated.copy(
                uiMessage = if (updated.authErrorMessage == null) {
                    if (updated.isOnline) "You are online and ready for nearby jobs." else "You are offline."
                } else {
                    null
                },
            )
        }
    }

    fun selectJobTab(tab: String) {
        _uiState.update { it.copy(selectedJobTab = tab, authErrorMessage = null, activeJobErrorId = null, uiMessage = null) }
    }

    fun selectEarningsFilter(filter: EarningsFilter) {
        _uiState.update { it.copy(selectedEarningsFilter = filter, authErrorMessage = null, activeJobErrorId = null, uiMessage = null) }
    }

    fun acceptJob(jobId: String) {
        viewModelScope.launch {
            val jobName = _uiState.value.jobRequests.firstOrNull { it.id == jobId }?.serviceName?.shortWorkerServiceName() ?: "Job"
            _uiState.value = repository.acceptJob(_uiState.value, jobId).copy(
                selectedJobTab = "Active",
                authErrorMessage = null,
                activeJobErrorId = null,
                uiMessage = "$jobName accepted. Check Active jobs.",
            )
        }
    }

    fun rejectJob(jobId: String) {
        viewModelScope.launch {
            _uiState.value = repository.rejectJob(_uiState.value, jobId).copy(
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
        viewModelScope.launch {
            val updated = repository.advanceJob(_uiState.value, jobId, otp.takeIf { requiresOtp })
            val updatedJob = updated.jobs.firstOrNull { it.id == jobId }
            _uiState.value = updated.copy(
                jobOtpInputs = updated.jobOtpInputs - jobId,
                authErrorMessage = null,
                activeJobErrorId = null,
                selectedJobTab = if (updatedJob?.status == JobStatus.COMPLETED) "Completed" else updated.selectedJobTab,
                uiMessage = updatedJob?.status?.workerProgressMessage(),
            )
        }
    }

    fun selectSupportCategory(category: String) {
        viewModelScope.launch {
            _uiState.value = repository.createSupportTicket(_uiState.value, category).copy(
                authErrorMessage = null,
                activeJobErrorId = null,
                uiMessage = "$category request noted. Sevam support will follow up.",
            )
        }
    }

    fun selectProfileAction(action: String) {
        _uiState.update {
            it.copy(
                authErrorMessage = null,
                activeJobErrorId = null,
                uiMessage = "$action is available in this demo as read-only mock data.",
            )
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

    private fun normalizePhoneNumber(value: String): String {
        val compact = value.replace(" ", "")
        return if (compact.startsWith("+")) compact else "+91$compact"
    }

    private fun refreshPartnerData() {
        viewModelScope.launch {
            _uiState.value = repository.refreshState(_uiState.value)
        }
    }

    private fun syncPartnerProfile() {
        viewModelScope.launch {
            _uiState.value = repository.updateProfile(_uiState.value)
        }
    }

    private companion object {
        val activeStatuses = setOf(JobStatus.ACCEPTED, JobStatus.ON_THE_WAY, JobStatus.ARRIVED, JobStatus.STARTED)
    }
}

fun filterEarningJobs(jobs: List<PartnerJob>, filter: EarningsFilter): List<PartnerJob> {
    return when (filter) {
        EarningsFilter.ALL -> jobs
        EarningsFilter.PAID -> jobs.filter { it.status == JobStatus.COMPLETED }
        EarningsFilter.PENDING -> jobs.filter { it.status != JobStatus.COMPLETED }
    }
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
