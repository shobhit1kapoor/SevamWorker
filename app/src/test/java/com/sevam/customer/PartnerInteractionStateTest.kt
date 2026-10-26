package com.sevam.customer

import com.google.common.truth.Truth.assertThat
import com.sevam.customer.partner.data.InMemoryPartnerAuthTokenProvider
import com.sevam.customer.partner.data.MockPartnerRepository
import com.sevam.customer.partner.data.PartnerAuthClient
import com.sevam.customer.partner.data.PartnerJobsResponse
import com.sevam.customer.partner.data.PartnerProfileResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher

@OptIn(ExperimentalCoroutinesApi::class)
class PartnerInteractionStateTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun debugLoginStartsOnboardingWithoutApprovalShortcut() {
        val viewModel = createViewModel()

        viewModel.completeDebugLogin()

        val state = viewModel.uiState.value
        assertThat(state.isLoggedIn).isTrue()
        assertThat(state.isDebugSession).isTrue()
        assertThat(state.onboardingStep).isEqualTo(OnboardingStep.BASIC_PROFILE)
        assertThat(state.approvalStatus).isEqualTo(ApprovalStatus.NOT_SUBMITTED)
        assertThat(state.isOnline).isFalse()
        assertThat(state.profile.name).isEqualTo("Ramesh Kumar")
        assertThat(state.profile.city).isEqualTo("Gurugram")
        assertThat(state.profile.area).isEqualTo("Sector 45")
        assertThat(state.uiMessage).isEqualTo("Debug mode: demo worker details are prefilled.")
    }

    @Test
    fun debugApprovedHomeLoadsCompleteWorkerState() {
        val viewModel = createViewModel()

        viewModel.openDebugApprovedHome()

        val state = viewModel.uiState.value
        assertThat(state.isLoggedIn).isTrue()
        assertThat(state.isDebugSession).isTrue()
        assertThat(state.onboardingStep).isEqualTo(OnboardingStep.APPROVED)
        assertThat(state.approvalStatus).isEqualTo(ApprovalStatus.APPROVED)
        assertThat(state.profile.name).isEqualTo("Ramesh Kumar")
        assertThat(state.profile.category).isEqualTo("Plumber")
        assertThat(state.kyc.status).isEqualTo(KycStatus.VERIFIED)
        assertThat(state.payout.added).isTrue()
    }

    @Test
    fun onlineToggleIsApprovalGatedThenShowsFeedbackAfterApproval() = runTest {
        val viewModel = createViewModel(mainDispatcherRule.dispatcher)

        viewModel.toggleOnline()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.isOnline).isFalse()
        assertThat(viewModel.uiState.value.authErrorMessage).isEqualTo("Admin approval is required before going online.")

        viewModel.approveForDemo()
        viewModel.clearUiMessage()
        viewModel.toggleOnline()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.isOnline).isTrue()
        assertThat(state.authErrorMessage).isNull()
        assertThat(state.uiMessage).isEqualTo("You are online and ready for nearby jobs.")
    }

    @Test
    fun acceptAndRejectJobsUpdateListsAndFeedback() = runTest {
        val viewModel = createViewModel(mainDispatcherRule.dispatcher)
        val firstRequest = viewModel.uiState.value.jobRequests.first()

        viewModel.acceptJob(firstRequest.id)
        advanceUntilIdle()

        var state = viewModel.uiState.value
        assertThat(state.selectedJobTab).isEqualTo("Active")
        assertThat(state.jobRequests.map { it.id }).doesNotContain(firstRequest.id)
        assertThat(state.jobs.first { it.id == firstRequest.id }.status).isEqualTo(JobStatus.ACCEPTED)
        assertThat(state.uiMessage).contains("accepted")

        val remainingRequest = state.jobRequests.first()
        viewModel.rejectJob(remainingRequest.id)
        advanceUntilIdle()

        state = viewModel.uiState.value
        assertThat(state.jobRequests.map { it.id }).doesNotContain(remainingRequest.id)
        assertThat(state.uiMessage).isEqualTo("Job request rejected.")
    }

    @Test
    fun activeJobRequiresCustomerOtpForStartAndCompletion() = runTest {
        val viewModel = createViewModel(mainDispatcherRule.dispatcher)
        val jobId = viewModel.uiState.value.jobRequests.first().id

        viewModel.acceptJob(jobId)
        advanceUntilIdle()
        viewModel.advanceJob(jobId)
        advanceUntilIdle()
        viewModel.advanceJob(jobId)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.jobs.first { it.id == jobId }.status).isEqualTo(JobStatus.ARRIVED)

        viewModel.advanceJob(jobId)

        var state = viewModel.uiState.value
        assertThat(state.activeJobErrorId).isEqualTo(jobId)
        assertThat(state.authErrorMessage).isEqualTo("Enter the 6-digit customer start OTP.")
        assertThat(state.jobs.first { it.id == jobId }.status).isEqualTo(JobStatus.ARRIVED)

        viewModel.updateJobOtp(jobId, "abc1234567")
        assertThat(viewModel.uiState.value.jobOtpInputs[jobId]).isEqualTo("123456")

        viewModel.advanceJob(jobId)
        advanceUntilIdle()

        state = viewModel.uiState.value
        assertThat(state.jobs.first { it.id == jobId }.status).isEqualTo(JobStatus.STARTED)
        assertThat(state.jobOtpInputs).doesNotContainKey(jobId)
        assertThat(state.authErrorMessage).isNull()

        viewModel.advanceJob(jobId)

        state = viewModel.uiState.value
        assertThat(state.activeJobErrorId).isEqualTo(jobId)
        assertThat(state.authErrorMessage).isEqualTo("Enter the 6-digit customer completion OTP.")

        viewModel.updateJobOtp(jobId, "654321")
        viewModel.advanceJob(jobId)
        advanceUntilIdle()

        state = viewModel.uiState.value
        assertThat(state.jobs.first { it.id == jobId }.status).isEqualTo(JobStatus.COMPLETED)
        assertThat(state.selectedJobTab).isEqualTo("Completed")
        assertThat(state.jobOtpInputs).doesNotContainKey(jobId)
    }

    @Test
    fun earningsFiltersReturnExpectedJobs() {
        val viewModel = createViewModel()
        val jobs = viewModel.uiState.value.jobs

        viewModel.selectEarningsFilter(EarningsFilter.ALL)
        assertThat(viewModel.earningJobs()).hasSize(jobs.size)

        viewModel.selectEarningsFilter(EarningsFilter.PAID)
        assertThat(viewModel.earningJobs().map { it.status }).containsExactly(
            JobStatus.COMPLETED,
            JobStatus.COMPLETED,
            JobStatus.COMPLETED,
            JobStatus.COMPLETED,
            JobStatus.COMPLETED,
        )

        viewModel.selectEarningsFilter(EarningsFilter.PENDING)
        assertThat(viewModel.earningJobs().map { it.status }).containsExactly(JobStatus.STARTED)
    }

    @Test
    fun remoteProfileResponseMapsApprovalAndKycState() {
        val response = PartnerProfileResponse(
            JSONObject()
                .put("user", JSONObject().put("name", "Ramesh Kumar").put("phone", "+919876543210"))
                .put(
                    "partner",
                    JSONObject()
                        .put("skills", JSONArray(listOf("PLUMBING")))
                        .put("city", "Gurugram")
                        .put("area", "Sector 45")
                        .put("primaryCategory", "Plumber")
                        .put("isOnline", true)
                        .put("isApproved", true)
                        .put("approvalStatus", "APPROVED")
                        .put("kycStatus", "VERIFIED"),
                ),
        )

        val state = response.mergeInto(SevamPartnerUiState())

        assertThat(state.profile.name).isEqualTo("Ramesh Kumar")
        assertThat(state.profile.phone).isEqualTo("+919876543210")
        assertThat(state.profile.city).isEqualTo("Gurugram")
        assertThat(state.profile.area).isEqualTo("Sector 45")
        assertThat(state.profile.category).isEqualTo("Plumber")
        assertThat(state.approvalStatus).isEqualTo(ApprovalStatus.APPROVED)
        assertThat(state.kyc.status).isEqualTo(KycStatus.VERIFIED)
        assertThat(state.isOnline).isTrue()
    }

    @Test
    fun remoteJobsResponseMapsWorkerProgressStates() {
        val response = PartnerJobsResponse(
            JSONObject()
                .put(
                    "active",
                    JSONArray(
                        listOf(
                            JSONObject()
                                .put("id", "JOB-1")
                                .put("serviceType", "PLUMBING")
                                .put("customerName", "Amit")
                                .put("customerArea", "Sector 45")
                                .put("fullAddress", "Sector 45")
                                .put("scheduledAt", "Today")
                                .put("estimatedEarning", 450)
                                .put("customerPaid", 599)
                                .put("sevamFee", 149)
                                .put("status", "ON_THE_WAY"),
                            JSONObject()
                                .put("id", "JOB-2")
                                .put("serviceType", "PLUMBING")
                                .put("customerName", "Neha")
                                .put("customerArea", "Sector 46")
                                .put("fullAddress", "Sector 46")
                                .put("scheduledAt", "Today")
                                .put("estimatedEarning", 500)
                                .put("customerPaid", 650)
                                .put("sevamFee", 150)
                                .put("status", "ARRIVED"),
                        ),
                    ),
                ),
        )

        val state = response.mergeInto(SevamPartnerUiState(jobs = emptyList()))

        assertThat(state.jobs.map { it.status }).containsExactly(JobStatus.ON_THE_WAY, JobStatus.ARRIVED)
    }

    private fun createViewModel(
        dispatcher: TestDispatcher = mainDispatcherRule.dispatcher,
    ): SevamAppViewModel {
        return SevamAppViewModel(
            repository = MockPartnerRepository(),
            authClient = PartnerAuthClient(InMemoryPartnerAuthTokenProvider(), dispatcher),
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: org.junit.runner.Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: org.junit.runner.Description) {
        Dispatchers.resetMain()
    }
}
