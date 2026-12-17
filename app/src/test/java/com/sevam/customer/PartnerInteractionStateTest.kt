package com.sevam.customer

import com.google.common.truth.Truth.assertThat
import com.sevam.customer.partner.data.InMemoryPartnerAuthTokenProvider
import com.sevam.customer.partner.data.MockPartnerRepository
import com.sevam.customer.partner.data.PartnerAuthClient
import com.sevam.customer.partner.data.PartnerEarningsResponse
import com.sevam.customer.partner.data.PartnerJobsResponse
import com.sevam.customer.partner.data.PartnerProfileResponse
import com.sevam.customer.partner.data.PartnerRepository
import com.sevam.customer.partner.data.jobActionErrorMessage
import com.sevam.customer.partner.data.jobActionOutcomeUncertain
import com.sevam.customer.partner.data.parsePartnerSession
import com.sevam.customer.notifications.PartnerPushTokenRegistrar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class PartnerInteractionStateTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun transportAndServerFailuresRequireJobReconciliation() {
        assertThat(jobActionOutcomeUncertain(0)).isTrue()
        assertThat(jobActionOutcomeUncertain(200)).isTrue()
        assertThat(jobActionOutcomeUncertain(302)).isTrue()
        assertThat(jobActionOutcomeUncertain(408)).isTrue()
        assertThat(jobActionOutcomeUncertain(502)).isTrue()
        assertThat(jobActionOutcomeUncertain(500)).isTrue()
        assertThat(jobActionOutcomeUncertain(409)).isFalse()
        assertThat(jobActionOutcomeUncertain(422)).isFalse()
    }

    @Test
    fun jobErrorsExplainOtpAndConflictWithoutDisplayingInternalErrors() {
        assertThat(jobActionErrorMessage(422, "Customer start OTP is missing or expired"))
            .isEqualTo("Customer start OTP is missing or expired")
        assertThat(jobActionErrorMessage(409, "Internal details"))
            .isEqualTo("This job is no longer available or has changed. Refresh and try again.")
        assertThat(jobActionErrorMessage(500, "Internal details"))
            .isEqualTo("Couldn't update this job. Check your connection and retry.")
    }

    @Test
    fun validSessionReusesAccessTokenWithoutNetwork() = runTest {
        val tokens = InMemoryPartnerAuthTokenProvider()
        tokens.saveSession("access", "refresh", 3600)
        val auth = PartnerAuthClient(tokens, mainDispatcherRule.dispatcher)
        assertThat(auth.validAccessToken()).isEqualTo("access")
        assertThat(auth.restoreSession()).isTrue()
        assertThat(tokens.refreshToken()).isEqualTo("refresh")
    }

    @Test
    fun missingSessionCannotRestore() = runTest {
        val tokens = InMemoryPartnerAuthTokenProvider()
        val auth = PartnerAuthClient(tokens, mainDispatcherRule.dispatcher)
        assertThat(auth.restoreSession()).isFalse()
        assertThat(tokens.accessToken()).isNull()
    }

    @Test
    fun malformedAuthResponsesCannotCreateSessions() {
        val response = JSONObject().put("access_token", "access")
        assertThat(parsePartnerSession(response)).isNull()
        response.put("refresh_token", " ")
        assertThat(parsePartnerSession(response)).isNull()
        response.put("refresh_token", 123)
        assertThat(parsePartnerSession(response)).isNull()
        response.put("refresh_token", "refresh").put("expires_in", 0)
        assertThat(parsePartnerSession(response)).isNull()
        response.put("expires_in", 3600)
        val session = parsePartnerSession(response)
        assertThat(session?.accessToken).isEqualTo("access")
        assertThat(session?.refreshToken).isEqualTo("refresh")
        assertThat(session?.expiresInSeconds).isEqualTo(3600L)
        val tokens = InMemoryPartnerAuthTokenProvider().apply { saveSession("access", "", 3600) }
        assertThat(tokens.hasValidAccessToken()).isFalse()
    }

    @Test
    fun localSignOutClearsTokensBeforeRemoteRevocation() = runTest {
        val tokens = InMemoryPartnerAuthTokenProvider().apply { saveSession("access", "refresh", 3600) }
        val auth = PartnerAuthClient(tokens, mainDispatcherRule.dispatcher)
        assertThat(auth.clearLocalSession()).isEqualTo("access")
        assertThat(tokens.accessToken()).isNull()
        assertThat(tokens.refreshToken()).isNull()
        assertThat(auth.restoreSession()).isFalse()
    }

    @Test
    fun additionalServicesStayWithinTheirCategory() = runTest {
        val viewModel = SevamAppViewModel(MockPartnerRepository(),
            PartnerAuthClient(InMemoryPartnerAuthTokenProvider(), mainDispatcherRule.dispatcher), NoOpPushTokenRegistrar)
        viewModel.completeDebugLogin()
        viewModel.selectCategory("Plumber")
        advanceUntilIdle()
        viewModel.toggleAdditionalSkill("Electrician", "Wiring")
        viewModel.toggleAdditionalSkill("Electrician", "Tap repair")
        assertThat(viewModel.uiState.value.workSetup.additionalServices)
            .containsExactly("Electrician", setOf("Wiring"))
        viewModel.toggleAdditionalSkill("Electrician", "Wiring")
        assertThat(viewModel.uiState.value.workSetup.additionalServices).isEmpty()
    }

    @Test
    fun storedSessionLoadsPartnerDataBeforeLeavingLoadingState() = runTest {
        val tokens = InMemoryPartnerAuthTokenProvider().apply { saveSession("access", "refresh", 3600) }
        var refreshes = 0
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState {
                refreshes++
                return current.copy(hasLoadedPartnerData = true)
            }
        }
        val viewModel = SevamAppViewModel(repository, PartnerAuthClient(tokens, mainDispatcherRule.dispatcher), NoOpPushTokenRegistrar)
        assertThat(viewModel.uiState.value.sessionRestorePending).isTrue()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isLoggedIn).isTrue()
        assertThat(viewModel.uiState.value.sessionRestorePending).isFalse()
        assertThat(viewModel.uiState.value.hasLoadedPartnerData).isTrue()
        assertThat(refreshes).isEqualTo(1)
    }

    @Test
    fun failedAvailabilityRenewalRefreshesWorkerState() = runTest {
        var renewals = 0
        var refreshes = 0
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(
                isLoggedIn = true, isOnline = true, hasLoadedPartnerData = true,
            )
            override suspend fun renewAvailability(): Boolean {
                renewals++
                return false
            }
            override suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState {
                refreshes++
                return if (refreshes == 1) current else current.copy(isOnline = false)
            }
        }
        val tokens = InMemoryPartnerAuthTokenProvider().apply { saveSession("access", "refresh", 3600) }
        val viewModel = SevamAppViewModel(repository, PartnerAuthClient(tokens, mainDispatcherRule.dispatcher), NoOpPushTokenRegistrar)
        advanceUntilIdle()
        viewModel.renewAvailability()
        advanceUntilIdle()
        assertThat(renewals).isEqualTo(1)
        assertThat(refreshes).isEqualTo(2)
        assertThat(viewModel.uiState.value.isOnline).isFalse()
        viewModel.renewAvailability()
        advanceUntilIdle()
        assertThat(renewals).isEqualTo(1)
    }

    @Test
    fun closureRequestTakesWorkerOfflineAndCanBeCancelled() = runTest {
        val viewModel = createViewModel()
        viewModel.openDebugApprovedHome()
        viewModel.updateClosureRequest(cancel = false)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.closureStatus).isEqualTo("REQUESTED")
        assertThat(viewModel.uiState.value.isOnline).isFalse()
        viewModel.updateClosureRequest(cancel = true)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.closureStatus).isEqualTo("CANCELLED")
    }

    @Test
    fun requestPollingDoesNotCallBackendForDemoOrOfflineWorkers() = runTest {
        val delegate = MockPartnerRepository()
        var calls = 0
        val repository = object : PartnerRepository by delegate {
            override suspend fun fetchRequestPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> {
                calls++
                return emptyList<PartnerJob>() to null
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.refreshAvailableRequests()
        viewModel.openDebugApprovedHome()
        viewModel.refreshAvailableRequests()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(0)
    }

    @Test
    fun notificationRequestSurvivesPollingUntilItIsUnavailable() = runTest {
        val older = datedJob("older", "2026-12-15").copy(status = JobStatus.REQUESTED)
        val newer = datedJob("newer", "2026-12-16").copy(status = JobStatus.REQUESTED)
        var available = true
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(
                isLoggedIn = true, isOnline = true, hasLoadedPartnerData = true,
            )
            override suspend fun fetchRequest(current: SevamPartnerUiState, jobId: String) =
                older.takeIf { available && it.id == jobId }
            override suspend fun fetchRequestPage(current: SevamPartnerUiState, offset: Int) = listOf(newer) to 50
        }
        val viewModel = createViewModel(repository = repository)
        advanceUntilIdle()
        viewModel.openJobNotification(older.id)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.jobRequests.first()).isEqualTo(older)
        viewModel.refreshAvailableRequests()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.jobRequests).containsExactly(older, newer).inOrder()
        available = false
        viewModel.refreshAvailableRequests()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.jobRequests).containsExactly(newer)
        assertThat(viewModel.uiState.value.notificationRequestId).isNull()
    }

    @Test
    fun uncertainAvailabilityMustRefreshBeforeAnotherToggle() = runTest {
        var toggles = 0
        var refreshFails = true
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(isLoggedIn = true, isOnline = true)
            override suspend fun setOnline(current: SevamPartnerUiState, online: Boolean): SevamPartnerUiState {
                toggles++
                return current.copy(authErrorMessage = "Connection lost")
            }
            override suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState =
                if (refreshFails) current.copy(authErrorMessage = "Offline") else current.copy(isOnline = false, authErrorMessage = null)
        }
        val tokens = InMemoryPartnerAuthTokenProvider()
        val viewModel = SevamAppViewModel(repository, PartnerAuthClient(tokens, mainDispatcherRule.dispatcher), NoOpPushTokenRegistrar)
        tokens.saveSession("access", "refresh", 3600)
        viewModel.toggleOnline()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.availabilityRefreshRequired).isTrue()
        viewModel.toggleOnline()
        advanceUntilIdle()
        assertThat(toggles).isEqualTo(1)
        refreshFails = false
        viewModel.refreshPartnerData()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.availabilityRefreshRequired).isFalse()
        assertThat(viewModel.uiState.value.isOnline).isFalse()
    }

    @Test
    fun availabilityFailuresReleaseControlsAndRefreshOnRenewal() = runTest {
        var refreshes = 0
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(isLoggedIn = true, isOnline = true, isDebugSession = false)
            override suspend fun setOnline(current: SevamPartnerUiState, online: Boolean): SevamPartnerUiState = error("network")
            override suspend fun renewAvailability(): Boolean = error("network")
            override suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState {
                refreshes++
                return current.copy(isOnline = false)
            }
        }
        val tokens = InMemoryPartnerAuthTokenProvider()
        val viewModel = SevamAppViewModel(repository, PartnerAuthClient(tokens, mainDispatcherRule.dispatcher), NoOpPushTokenRegistrar)
        tokens.saveSession("access", "refresh", 3600)
        viewModel.toggleOnline()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.availabilitySaving).isFalse()
        assertThat(viewModel.uiState.value.authErrorMessage).isNotNull()
        viewModel.renewAvailability()
        advanceUntilIdle()
        assertThat(refreshes).isEqualTo(1)
        assertThat(viewModel.uiState.value.isOnline).isFalse()
    }

    @Test
    fun dashboardRefreshFailurePreservesStateAndAllowsRetry() = runTest {
        var fail = true
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(isLoggedIn = true, isDebugSession = true)
            override suspend fun refreshState(current: SevamPartnerUiState): SevamPartnerUiState {
                if (fail) error("network")
                return current.copy(hasLoadedPartnerData = true, authErrorMessage = null)
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.refreshPartnerData()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isLoggedIn).isTrue()
        assertThat(viewModel.uiState.value.isRefreshingPartnerData).isFalse()
        assertThat(viewModel.uiState.value.authErrorMessage).isNotNull()
        fail = false
        viewModel.refreshPartnerData()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.hasLoadedPartnerData).isTrue()
        assertThat(viewModel.uiState.value.authErrorMessage).isNull()
    }

    @Test
    fun failedHistoryPagesRemainRetryable() = runTest {
        var fail = true
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(
                isLoggedIn = true, nextCompletedOffset = 50, nextRequestOffset = 50,
            )
            override suspend fun fetchCompletedPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> {
                if (fail) error("network")
                return emptyList<PartnerJob>() to null
            }
            override suspend fun fetchRequestPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> {
                if (fail) error("network")
                return emptyList<PartnerJob>() to null
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.loadMoreCompletedJobs()
        viewModel.loadMoreRequests()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.historyLoading).isFalse()
        assertThat(viewModel.uiState.value.requestsLoading).isFalse()
        assertThat(viewModel.uiState.value.nextCompletedOffset).isEqualTo(50)
        assertThat(viewModel.uiState.value.nextRequestOffset).isEqualTo(50)
        fail = false
        viewModel.loadMoreCompletedJobs()
        viewModel.loadMoreRequests()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.nextCompletedOffset).isNull()
        assertThat(viewModel.uiState.value.nextRequestOffset).isNull()
    }

    @Test
    fun lateHistoryResponsesDoNotPopulateLoggedOutState() = runTest {
        val delegate = MockPartnerRepository()
        val old = datedJob("old-account", "2026-12-16T10:00:00Z")
        val repository = object : PartnerRepository by delegate {
            override fun initialState() = SevamPartnerUiState(
                isLoggedIn = true, nextCompletedOffset = 50, nextRequestOffset = 50,
            )
            override suspend fun fetchCompletedPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> =
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { delay(1_000); listOf(old) to null }
            override suspend fun fetchRequestPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> =
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { delay(1_000); listOf(old) to null }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.loadMoreCompletedJobs()
        viewModel.loadMoreRequests()
        mainDispatcherRule.dispatcher.scheduler.runCurrent()
        viewModel.logout()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.jobs).isEmpty()
        assertThat(viewModel.uiState.value.jobRequests).isEmpty()
        assertThat(viewModel.uiState.value.isLoggedIn).isFalse()
    }

    @Test
    fun requestPollingRefreshesAllLoadedPages() = runTest {
        val first = datedJob("first", "2026-12-16T10:00:00Z").copy(status = JobStatus.REQUESTED)
        val second = datedJob("second", "2026-12-16T09:00:00Z").copy(status = JobStatus.REQUESTED)
        val replacement = datedJob("replacement", "2026-12-16T08:00:00Z").copy(status = JobStatus.REQUESTED)
        var refreshed = false
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(
                isLoggedIn = true, isOnline = true, approvalStatus = ApprovalStatus.APPROVED,
                onboardingStep = OnboardingStep.APPROVED, jobRequests = listOf(first), nextRequestOffset = 50,
            )
            override suspend fun fetchRequestPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> =
                if (offset == 0) listOf(first) to 50 else listOf(if (refreshed) replacement else second) to null
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.loadMoreRequests()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.jobRequests).containsExactly(first, second)
        refreshed = true
        viewModel.refreshAvailableRequests()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.jobRequests).containsExactly(first, replacement)
        assertThat(viewModel.uiState.value.nextRequestOffset).isNull()
    }

    @Test
    fun requestPollingUpdatesOnlineWorkersWithoutOverwritingNewerState() = runTest {
        val delegate = MockPartnerRepository()
        val request = datedJob("new", "2026-12-16T10:00:00Z").copy(status = JobStatus.REQUESTED)
        val repository = object : PartnerRepository by delegate {
            override fun initialState() = SevamPartnerUiState(
                isLoggedIn = true, isOnline = true, approvalStatus = ApprovalStatus.APPROVED,
                onboardingStep = OnboardingStep.APPROVED,
            )
            override suspend fun fetchRequestPage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> {
                delay(1_000)
                return listOf(request) to null
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.refreshAvailableRequests()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.jobRequests).containsExactly(request)

        viewModel.refreshAvailableRequests()
        mainDispatcherRule.dispatcher.scheduler.runCurrent()
        viewModel.toggleOnline()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isOnline).isFalse()
    }

    @Test
    fun changingIdTypeRequiresANewDocument() = runTest {
        val viewModel = createViewModel()
        viewModel.completeDebugLogin()
        viewModel.selectIdType("PAN")
        assertThat(viewModel.uiState.value.kyc.idType).isEqualTo("PAN")
        assertThat(viewModel.uiState.value.kyc.governmentIdUploaded).isFalse()
    }

    @Test
    fun onboardingWaitsForSaveAndIgnoresLateResponsesAfterLogout() = runTest {
        val delegate = MockPartnerRepository()
        val repository = object : PartnerRepository by delegate {
            override suspend fun updateProfile(current: SevamPartnerUiState): SevamPartnerUiState {
                delay(5_000)
                return current
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.completeDebugLogin()
        viewModel.submitBasicProfile()
        assertThat(viewModel.uiState.value.onboardingSaving).isTrue()
        mainDispatcherRule.dispatcher.scheduler.runCurrent()
        viewModel.logout()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isLoggedIn).isFalse()
        assertThat(viewModel.uiState.value.onboardingSaving).isFalse()
    }

    @Test
    fun logoutResetsPartnerState() = runTest {
        val viewModel = createViewModel()
        viewModel.openDebugApprovedHome()
        viewModel.logout()
        assertThat(viewModel.uiState.value.isLoggingOut).isTrue()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isLoggedIn).isFalse()
        assertThat(viewModel.uiState.value).isEqualTo(SevamPartnerUiState())
        assertThat(viewModel.uiState.value.isLoggingOut).isFalse()
    }

    @Test
    fun lateJobAndProfileResponsesCannotRestoreSignedOutWorker() = runTest {
        val delegate = MockPartnerRepository()
        val repository = object : PartnerRepository by delegate {
            override suspend fun acceptJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState =
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { delay(5_000); current }
            override suspend fun updateProfile(current: SevamPartnerUiState): SevamPartnerUiState =
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { delay(5_000); current }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.openDebugApprovedHome()
        viewModel.acceptJob("REQ-1042")
        viewModel.selectProfileAction("Edit profile")
        viewModel.saveProfileEditor()
        mainDispatcherRule.dispatcher.scheduler.runCurrent()
        assertThat(viewModel.uiState.value.jobActionInProgress).isTrue()
        assertThat(viewModel.uiState.value.isProfileSaving).isTrue()
        viewModel.logout()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value).isEqualTo(SevamPartnerUiState())
    }

    @Test
    fun logoutDoesNotWriteDebugAvailabilityToBackend() = runTest {
        val delegate = MockPartnerRepository()
        var calls = 0
        val repository = object : PartnerRepository by delegate {
            override suspend fun setOnline(current: SevamPartnerUiState, online: Boolean): SevamPartnerUiState {
                calls++
                return delegate.setOnline(current, online)
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.openDebugApprovedHome()
        viewModel.logout()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(0)
        assertThat(viewModel.uiState.value.isLoggedIn).isFalse()
    }

    @Test
    fun logoutCancelsPendingProfileSave() = runTest {
        val delegate = MockPartnerRepository()
        val repository = object : PartnerRepository by delegate {
            override suspend fun updateProfile(current: SevamPartnerUiState): SevamPartnerUiState {
                delay(5_000)
                return current.copy(uiMessage = "Late private response")
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.openDebugApprovedHome()
        viewModel.selectProfileAction("Edit profile")
        viewModel.saveProfileEditor()
        mainDispatcherRule.dispatcher.scheduler.runCurrent()
        viewModel.logout()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value).isEqualTo(SevamPartnerUiState())
    }

    @Test
    fun repeatedJobActionsAreIgnoredWhileRequestIsPending() = runTest {
        val delegate = MockPartnerRepository()
        var calls = 0
        val repository = object : PartnerRepository by delegate {
            override suspend fun acceptJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState {
                calls++
                delay(1_000)
                return delegate.acceptJob(current, jobId)
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.openDebugApprovedHome()
        val jobId = viewModel.uiState.value.jobRequests.first().id
        viewModel.acceptJob(jobId)
        viewModel.acceptJob(jobId)
        mainDispatcherRule.dispatcher.scheduler.runCurrent()
        assertThat(viewModel.uiState.value.jobActionInProgress).isTrue()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)
        assertThat(viewModel.uiState.value.jobActionInProgress).isFalse()
    }

    @Test
    fun repeatedAvailabilityChangesWaitForTheFirstSave() = runTest {
        val delegate = MockPartnerRepository()
        var calls = 0
        val repository = object : PartnerRepository by delegate {
            override suspend fun setOnline(current: SevamPartnerUiState, online: Boolean): SevamPartnerUiState {
                calls++
                delay(1_000)
                return delegate.setOnline(current, online)
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.openDebugApprovedHome()
        val initial = viewModel.uiState.value.isOnline
        viewModel.toggleOnline()
        viewModel.toggleOnline()
        mainDispatcherRule.dispatcher.scheduler.runCurrent()
        assertThat(viewModel.uiState.value.availabilitySaving).isTrue()
        advanceUntilIdle()
        assertThat(calls).isEqualTo(1)
        assertThat(viewModel.uiState.value.isOnline).isEqualTo(!initial)
        assertThat(viewModel.uiState.value.availabilitySaving).isFalse()
    }

    @Test
    fun cancellingProfileEditsRestoresOriginalValues() = runTest {
        val viewModel = createViewModel()
        viewModel.openDebugApprovedHome()
        val original = viewModel.uiState.value.profile
        viewModel.selectProfileAction("Edit profile")
        viewModel.updateProfileName("Unsaved name")
        viewModel.updateProfileCity("Delhi")
        viewModel.closeProfileEditor()
        assertThat(viewModel.uiState.value.profile).isEqualTo(original)
        assertThat(viewModel.uiState.value.profileEditor).isNull()
    }

    @Test
    fun savingProfileEditsKeepsNewValues() = runTest {
        val viewModel = createViewModel()
        viewModel.openDebugApprovedHome()
        viewModel.selectProfileAction("Edit profile")
        viewModel.updateProfileName("Updated name")
        viewModel.saveProfileEditor()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.profile.name).isEqualTo("Updated name")
        assertThat(viewModel.uiState.value.profileEditor).isNull()
        assertThat(viewModel.uiState.value.isProfileSaving).isFalse()
    }

    @Test
    fun savedJobWithStaleDataRequiresRefreshBeforeAnotherAction() = runTest {
        var actions = 0
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(
                isLoggedIn = true, isDebugSession = true, hasLoadedPartnerData = true,
            )
            override suspend fun acceptJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState {
                actions++
                return current.copy(jobRefreshRequired = true, authErrorMessage = "Refresh jobs")
            }
            override suspend fun refreshState(current: SevamPartnerUiState) = current.copy(jobRefreshRequired = false)
        }
        val viewModel = createViewModel(repository = repository)
        advanceUntilIdle()
        viewModel.acceptJob("one")
        advanceUntilIdle()
        viewModel.acceptJob("two")
        advanceUntilIdle()
        assertThat(actions).isEqualTo(1)
        viewModel.refreshPartnerData()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.jobRefreshRequired).isFalse()
    }

    @Test
    fun olderSupportMessagesPrependWithoutReplacingRecentReplies() = runTest {
        val recent = SupportMessage("recent", "SUPPORT", "Recent reply")
        val older = SupportMessage("older", "WORKER", "Earlier message")
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(isLoggedIn = true, hasLoadedPartnerData = true)
            override suspend fun fetchSupportThread(current: SevamPartnerUiState, id: String) =
                SupportThread("Description", "OPEN", listOf(recent), 200)
            override suspend fun fetchSupportHistory(id: String, offset: Int, admin: Boolean) =
                SupportThread("Description", "OPEN", listOf(older), null)
        }
        val viewModel = createViewModel(repository = repository)
        advanceUntilIdle()
        viewModel.openSupportThread("ticket")
        advanceUntilIdle()
        viewModel.loadOlderSupportMessages()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.supportThread?.messages).containsExactly(older, recent).inOrder()
        assertThat(viewModel.uiState.value.supportThread?.nextOffset).isNull()
    }

    @Test
    fun olderInboxItemsRemainWhenMarkedRead() = runTest {
        val first = PartnerNotification("first", "First", "Body", "2026-12-16")
        val older = PartnerNotification("older", "Older", "Body", "2026-12-15")
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(isLoggedIn = true, hasLoadedPartnerData = true)
            override suspend fun fetchInboxPage(current: SevamPartnerUiState, offset: Int) =
                if (offset == 0) listOf(first) to 100 else listOf(older) to null
            override suspend fun readNotification(current: SevamPartnerUiState, id: String) = listOf(first)
        }
        val viewModel = createViewModel(repository = repository)
        advanceUntilIdle()
        viewModel.refreshInbox()
        advanceUntilIdle()
        viewModel.loadMoreInbox()
        advanceUntilIdle()
        viewModel.readNotification(older.id)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.notifications.map { it.id }).containsExactly("first", "older").inOrder()
        assertThat(viewModel.uiState.value.notifications.last().readAt).isNotNull()
        assertThat(viewModel.uiState.value.nextInboxOffset).isNull()
    }

    @Test
    fun notificationInboxLoadsAndMarksItemsRead() = runTest {
        val viewModel = createViewModel()
        viewModel.openDebugApprovedHome()
        viewModel.selectProfileAction("Notifications")
        advanceUntilIdle()

        val item = viewModel.uiState.value.notifications.single()
        assertThat(viewModel.uiState.value.profileEditor).isEqualTo("inbox")
        assertThat(item.readAt).isNull()

        viewModel.readNotification(item.id)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.notifications.single().readAt).isNotNull()

        viewModel.selectProfileAction("Notification settings")
        assertThat(viewModel.uiState.value.profileEditor).isEqualTo("notifications")
    }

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
    fun realLoginRequiresPhoneInsteadOfUsingSampleNumber() {
        val viewModel = createViewModel()
        var otpRequested = false

        viewModel.requestOtp { otpRequested = true }

        assertThat(viewModel.uiState.value.phoneNumber).isEmpty()
        assertThat(viewModel.uiState.value.authErrorMessage).isEqualTo("Enter your phone number to receive an OTP.")
        assertThat(otpRequested).isFalse()
    }

    @Test
    fun phoneInputNormalizesIndiaAndInternationalE164Numbers() {
        assertThat(normalizePartnerPhoneNumber("98765 43210")).isEqualTo("+919876543210")
        assertThat(normalizePartnerPhoneNumber("+1 (212) 555-0100")).isEqualTo("+12125550100")
        assertThat(normalizePartnerPhoneNumber("12345")).isEmpty()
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
    fun bankAccountLastFourAloneCannotPassPayoutOnboarding() = runTest {
        val viewModel = createViewModel(mainDispatcherRule.dispatcher)
        viewModel.completeDebugLogin()
        viewModel.updatePayout(PayoutDetails(type = "BANK", bankName = "Example Bank", holder = "Ramesh Kumar",
            ifsc = "HDFC0001234", last4 = "1234"))
        viewModel.submitPayout()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.onboardingStep).isEqualTo(OnboardingStep.BASIC_PROFILE)
        assertThat(viewModel.uiState.value.authErrorMessage).contains("valid payout details")
    }

    @Test
    fun supportRequestCollectsDetailsBeforeSubmission() = runTest {
        val viewModel = createViewModel(mainDispatcherRule.dispatcher)
        viewModel.selectSupportCategory("Help & Support")

        assertThat(viewModel.uiState.value.profileEditor).isEqualTo("support")
        assertThat(viewModel.uiState.value.supportCategory).isEqualTo("GENERAL")
        assertThat(viewModel.uiState.value.supportDescription).isEmpty()

        viewModel.updateSupportSubject("Payment status")
        viewModel.updateSupportDescription("A completed job is missing from my earnings.")
        viewModel.updateSupportCategory("PAYMENT")
        viewModel.submitSupportTicket()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.profileEditor).isNull()
        assertThat(viewModel.uiState.value.uiMessage).isEqualTo("Support request sent. Sevam support will follow up.")
        assertThat(viewModel.uiState.value.supportCategory).isEqualTo("PAYMENT")
        assertThat(viewModel.uiState.value.supportTickets.single().subject).isEqualTo("Payment status")
    }

    @Test
    fun supportRequestRequiresDescription() = runTest {
        val viewModel = createViewModel(mainDispatcherRule.dispatcher)
        viewModel.selectSupportCategory("Need help")
        viewModel.updateSupportSubject("Need help")
        viewModel.submitSupportTicket()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.profileEditor).isEqualTo("support")
        assertThat(viewModel.uiState.value.authErrorMessage).isEqualTo("Tell us how we can help.")
    }

    @Test
    fun validUpiCanCompletePayoutOnboarding() = runTest {
        val viewModel = createViewModel(mainDispatcherRule.dispatcher)
        viewModel.completeDebugLogin()
        viewModel.updateUpi("worker@okaxis")
        viewModel.submitPayout()
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.payout.added).isTrue()
        assertThat(viewModel.uiState.value.onboardingStep).isEqualTo(OnboardingStep.ADMIN_REVIEW)
    }

    @Test
    fun notificationPreferencesPersistLatestValueAfterRapidChanges() = runTest {
        val repository = RecordingPartnerRepository(MockPartnerRepository())
        val viewModel = createViewModel(repository = repository)
        viewModel.completeDebugLogin()

        viewModel.selectProfileAction("Notification settings")
        viewModel.setNotificationPreference("jobRequests", false)
        viewModel.setNotificationPreference("promotions", true)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.profileEditor).isEqualTo("notifications")
        assertThat(state.notificationPreferences.jobRequests).isFalse()
        assertThat(state.notificationPreferences.jobUpdates).isTrue()
        assertThat(state.notificationPreferences.promotions).isTrue()
        assertThat(repository.preferenceUpdateCount).isEqualTo(1)
        assertThat(state.authErrorMessage).isNull()
    }

    @Test
    fun notificationSavesCannotOvertakeAnInFlightWrite() = runTest {
        val writes = mutableListOf<Boolean>()
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override suspend fun updateNotificationPreferences(current: SevamPartnerUiState): Boolean {
                val enabled = current.notificationPreferences.jobRequests
                if (enabled) delay(1_000)
                writes.add(enabled)
                return true
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.completeDebugLogin()
        viewModel.setNotificationPreference("jobRequests", true)
        advanceTimeBy(400)
        viewModel.setNotificationPreference("jobRequests", false)
        advanceUntilIdle()
        assertThat(writes).containsExactly(true, false).inOrder()
        assertThat(viewModel.uiState.value.notificationPreferences.jobRequests).isFalse()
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
    fun remoteJobFailureIsNotShownAsSuccessfulDemoAction() = runTest {
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override suspend fun acceptJob(current: SevamPartnerUiState, jobId: String): SevamPartnerUiState =
                current.copy(authErrorMessage = "Couldn't accept this job.")
        }
        val viewModel = SevamAppViewModel(
            repository = repository,
            authClient = PartnerAuthClient(InMemoryPartnerAuthTokenProvider(), mainDispatcherRule.dispatcher),
            pushTokenRegistrar = NoOpPushTokenRegistrar,
        )
        val requestedJob = viewModel.uiState.value.jobRequests.first()

        viewModel.acceptJob(requestedJob.id)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.jobRequests).contains(requestedJob)
        assertThat(state.jobs.none { it.id == requestedJob.id }).isTrue()
        assertThat(state.selectedJobTab).isEqualTo("Requests")
        assertThat(state.authErrorMessage).isEqualTo("Couldn't accept this job.")
        assertThat(state.uiMessage).isNull()
    }

    @Test
    fun emptyRemoteJobAndEarningsResponsesClearDemoValues() {
        val demo = MockPartnerRepository().initialState()
        val jobs = PartnerJobsResponse(JSONObject().put("requests", JSONArray()).put("active", JSONArray()))
            .mergeInto(demo)
        assertThat(jobs.jobRequests).isEmpty()
        assertThat(jobs.jobs).isEmpty()

        val earnings = PartnerEarningsResponse(
            JSONObject().put("summary", JSONObject().put("todayEarnings", 0).put("weeklyEarnings", 0).put("totalEarnings", 0).put("todayJobs", 0)),
        ).mergeInto(demo)
        assertThat(earnings.earnings.today).isEqualTo(0L)
        assertThat(earnings.earnings.weekly).isEqualTo(0L)
        assertThat(earnings.earnings.total).isEqualTo(0L)
        assertThat(earnings.earnings.todayJobs).isEqualTo(0)
    }

    @Test
    fun remoteEarningsSummaryMapsLifetimeAndWeeklyTotals() {
        val state = PartnerEarningsResponse(
            JSONObject().put(
                "summary",
                JSONObject().put("todayEarnings", 120).put("weeklyEarnings", 900).put("totalEarnings", 4800).put("todayJobs", 3),
            ),
        ).mergeInto(SevamPartnerUiState())

        assertThat(state.earnings.today).isEqualTo(120L)
        assertThat(state.earnings.weekly).isEqualTo(900L)
        assertThat(state.earnings.total).isEqualTo(4800L)
        assertThat(state.earnings.todayJobs).isEqualTo(3)
    }

    @Test
    fun lifetimeEarningsDoNotOverflow() {
        val state = PartnerEarningsResponse(
            JSONObject().put("summary", JSONObject().put("totalEarnings", 3_000_000_000L)),
        ).mergeInto(SevamPartnerUiState())
        assertThat(state.earnings.total).isEqualTo(3_000_000_000L)
    }

    @Test
    fun earningsUpdatesOnlyMatchingSettlementStatuses() {
        val jobs = PartnerJobsResponse(JSONObject().put("completed", JSONArray()
            .put(JSONObject().put("id", "one"))
            .put(JSONObject().put("id", "two")))).mergeInto(SevamPartnerUiState())
        val updated = PartnerEarningsResponse(JSONObject().put("summary", JSONObject())
            .put("jobs", JSONArray().put(JSONObject().put("id", "one").put("settlementStatus", "Recorded paid"))))
            .mergeInto(jobs)
        assertThat(updated.jobs.first { it.id == "one" }.settlementStatus).isEqualTo("Recorded paid")
        assertThat(updated.jobs.first { it.id == "two" }.settlementStatus).isNull()
    }

    @Test
    fun activeJobResponseMapsCustomerPhoneWithoutChangingRequestMapping() {
        val state = PartnerJobsResponse(
            JSONObject()
                .put("requests", JSONArray().put(JSONObject().put("id", "request-1").put("customerPhone", "")))
                .put("active", JSONArray().put(JSONObject().put("id", "active-1").put("customerPhone", "+919000000001"))),
        ).mergeInto(SevamPartnerUiState())

        assertThat(state.jobRequests.single().customerPhone).isEmpty()
        assertThat(state.jobs.single().customerPhone).isEqualTo("+919000000001")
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
        val completed = viewModel.uiState.value.jobs.first { it.status == JobStatus.COMPLETED }
        val active = viewModel.uiState.value.jobs.first { it.status == JobStatus.STARTED }
        val paid = completed.copy(id = "paid", settlementStatus = "Recorded paid")
        val unsettled = completed.copy(id = "unsettled", settlementStatus = "Not settled")
        val review = completed.copy(id = "review", settlementStatus = "Reconciliation required")
        val jobs = listOf(paid, unsettled, review, active)
        assertThat(filterEarningJobs(jobs, EarningsFilter.ALL)).containsExactly(paid, unsettled, review)
        assertThat(filterEarningJobs(jobs, EarningsFilter.PAID)).containsExactly(paid)
        assertThat(filterEarningJobs(jobs, EarningsFilter.PENDING)).containsExactly(unsettled)
    }

    @Test
    fun debugRefreshPreservesCurrentJobsInsteadOfResettingDemoData() = runTest {
        val mock = MockPartnerRepository()
        val current = mock.initialState().copy(
            isDebugSession = true,
            jobRequests = emptyList(),
            jobs = emptyList(),
            earnings = EarningsSummary(today = 0, weekly = 0, total = 0, todayJobs = 0),
        )

        val refreshed = mock.refreshState(current)

        assertThat(refreshed.jobRequests).isEmpty()
        assertThat(refreshed.jobs).isEmpty()
        assertThat(refreshed.earnings.total).isEqualTo(0L)
    }

    @Test
    fun liveTimestampsDisplayInIndianTime() {
        assertThat(formatPartnerTimestamp("2026-12-15T20:45:00.123456+00:00"))
            .isEqualTo("16 Dec 2026, 2:15 AM")
        assertThat(formatPartnerTimestamp("2026-12-15T09:00:00+05:30"))
            .isEqualTo("15 Dec 2026, 9:00 AM")
        assertThat(formatPartnerTimestamp("Today, 9:30 AM")).isEqualTo("Today, 9:30 AM")
        assertThat(formatPartnerTimestamp("invalid")).isEqualTo("invalid")
    }

    @Test
    fun completedJobDateFiltersUseCalendarBoundaries() {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .parse("2026-12-15 12:00:00")!!
        val jobs = listOf(
            datedJob("today", "2026-12-15 09:00:00"),
            datedJob("week", "2026-12-14 09:00:00"),
            datedJob("month", "2026-12-01 09:00:00"),
            datedJob("year", "2026-01-01 09:00:00"),
            datedJob("older", "2025-12-31 18:00:00"),
        )

        assertThat(filterCompletedJobsByRange(jobs, CompletedJobRange.TODAY, now).map { it.id })
            .containsExactly("today")
        assertThat(filterCompletedJobsByRange(jobs, CompletedJobRange.THIS_WEEK, now).map { it.id })
            .containsExactly("today", "week")
        assertThat(filterCompletedJobsByRange(jobs, CompletedJobRange.THIS_MONTH, now).map { it.id })
            .containsExactly("today", "week", "month")
        assertThat(filterCompletedJobsByRange(jobs, CompletedJobRange.THIS_YEAR, now).map { it.id })
            .containsExactly("today", "week", "month", "year")
        assertThat(filterCompletedJobsByRange(jobs, CompletedJobRange.TOTAL, now).map { it.id })
            .containsExactly("today", "week", "month", "year", "older")
    }

    @Test
    fun completedHistoryUsesCompletionTimeAndMapsPagination() {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse("2026-12-15 12:00:00")!!
        val job = datedJob("late", "2026-11-30 09:00:00").copy(completedAt = "2026-12-15 09:00:00")
        assertThat(filterCompletedJobsByRange(listOf(job), CompletedJobRange.TODAY, now)).containsExactly(job)
        val page = PartnerJobsResponse(
            JSONObject().put("completed", JSONArray().put(JSONObject()
                .put("id", "late").put("serviceName", "Tap repair")
                .put("scheduledAt", "2026-11-30 09:00:00").put("completedAt", "2026-12-15 09:00:00")))
                .put("nextCompletedOffset", 50)
                .put("nextRequestOffset", 100)
                .put("requests", JSONArray().put(JSONObject().put("id", "request-1").put("serviceName", "Tap repair"))),
        ).completedPage()
        assertThat(page.first.single().serviceName).isEqualTo("Tap repair")
        assertThat(page.first.single().completedAt).isEqualTo("2026-12-15 09:00:00")
        assertThat(page.second).isEqualTo(50)
        val response = PartnerJobsResponse(JSONObject().put("nextRequestOffset", 100)
            .put("requests", JSONArray().put(JSONObject().put("id", "request-1"))))
        assertThat(response.requestPage().first.single().id).isEqualTo("request-1")
        assertThat(response.requestPage().second).isEqualTo(100)
    }

    @Test
    fun completedTodayUsesIndiaMidnightForUtcTimestamps() {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse("2026-12-15 20:00:00")!!
        val jobs = listOf(
            datedJob("previous", "2026-12-15 18:29:59"),
            datedJob("current", "2026-12-15 18:30:00"),
            datedJob("offset", "2026-12-16T00:05:00+05:30"),
        )
        assertThat(filterCompletedJobsByRange(jobs, CompletedJobRange.TODAY, now).map { it.id })
            .containsExactly("current", "offset")
    }

    @Test
    fun completedHistoryAcceptsPostgresIsoTimestampsWithoutZone() {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse("2026-12-15 20:00:00")!!
        val jobs = listOf(
            datedJob("previous", "2026-12-15T18:29:59.999999"),
            datedJob("boundary", "2026-12-15T18:30:00"),
            datedJob("fraction", "2026-12-15T18:30:00.1"),
            datedJob("microseconds", "2026-12-15T18:30:00.123456"),
            datedJob("invalid", "2026-12-15T18:30:00junk"),
        )
        assertThat(filterCompletedJobsByRange(jobs, CompletedJobRange.TODAY, now).map { it.id })
            .containsExactly("boundary", "fraction", "microseconds")
    }

    @Test
    fun relativeJobDatesUseReferenceDayAndRejectMalformedLabels() {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse("2020-01-01 20:00:00")!!
        val jobs = listOf(
            datedJob("valid", "Today, 9:30 AM"),
            datedJob("invalid", "Today, not a time"),
            datedJob("trailing", "Today, 9:30 AM invalid"),
        )
        assertThat(filterCompletedJobsByRange(jobs, CompletedJobRange.TODAY, now).map { it.id })
            .containsExactly("valid")
    }

    @Test
    fun remoteRejectedProfileShowsReviewReason() {
        val payload = JSONObject().put("partner", JSONObject()
            .put("approvalStatus", "REJECTED")
            .put("rejectionReason", "Address proof is unreadable")
            .put("onboardingStep", "KYC"))
        val state = PartnerProfileResponse(payload).mergeInto(SevamPartnerUiState())
        assertThat(state.approvalStatus).isEqualTo(ApprovalStatus.REJECTED)
        assertThat(state.reviewRejectionReason).isEqualTo("Address proof is unreadable")
        assertThat(state.onboardingStep).isEqualTo(OnboardingStep.KYC)
    }

    @Test
    fun remoteProfileResponseMapsApprovalAndKycState() {
        val payload = JSONObject()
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
                    .put("kycStatus", "VERIFIED")
                    .put("notificationPreferences", JSONObject().put("jobRequests", false).put("promotions", true)),
            )
            .put(
                "kycDocuments",
                JSONObject()
                    .put("idType", "PAN")
                    .put("governmentIdUploaded", true)
                    .put("selfieUploaded", true)
                    .put("addressProofUploaded", false),
            )
        val response = PartnerProfileResponse(payload)

        val state = response.mergeInto(SevamPartnerUiState())

        assertThat(state.profile.name).isEqualTo("Ramesh Kumar")
        assertThat(state.profile.phone).isEqualTo("+919876543210")
        assertThat(state.profile.city).isEqualTo("Gurugram")
        assertThat(state.profile.area).isEqualTo("Sector 45")
        assertThat(state.profile.category).isEqualTo("Plumber")
        assertThat(state.approvalStatus).isEqualTo(ApprovalStatus.APPROVED)
        assertThat(state.kyc.status).isEqualTo(KycStatus.VERIFIED)
        assertThat(state.kyc.idType).isEqualTo("PAN")
        assertThat(state.kyc.governmentIdUploaded).isTrue()
        assertThat(state.kyc.selfieUploaded).isTrue()
        assertThat(state.kyc.addressProofUploaded).isFalse()
        assertThat(state.isOnline).isTrue()
        assertThat(state.notificationPreferences.jobRequests).isFalse()
        assertThat(state.notificationPreferences.jobUpdates).isTrue()
        assertThat(state.notificationPreferences.promotions).isTrue()
    }

    @Test
    fun remoteProfileRestoresExactWorkSetupAndStartsWithoutDemoValues() {
        val payload = JSONObject()
            .put("partner", JSONObject()
                .put("skills", JSONArray(listOf("PLUMBING")))
                .put("availability", "Mon-Sat, 9 AM - 7 PM")
                .put("workPreferences", JSONObject()
                    .put("selectedSkills", JSONArray(listOf("Pipe repair", "Tap repair")))
                    .put("experienceYears", 6)
                    .put("toolsAvailable", true)
                    .put("serviceArea", "Sector 45, Gurugram")
                    .put("preferredWorkTypes", JSONArray(listOf("Instant jobs", "Scheduled jobs")))))

        val state = PartnerProfileResponse(payload).mergeInto(SevamPartnerUiState())

        assertThat(state.workSetup.skills).containsExactly("Pipe repair", "Tap repair")
        assertThat(state.workSetup.experienceYears).isEqualTo("6")
        assertThat(state.workSetup.toolsAvailable).isTrue()
        assertThat(state.workSetup.serviceArea).isEqualTo("Sector 45, Gurugram")
        assertThat(state.workSetup.availability).isEqualTo("Mon-Sat, 9 AM - 7 PM")
        assertThat(state.workSetup.preferredWorkTypes).containsExactly("Instant jobs", "Scheduled jobs")
        assertThat(state.profile.city).isEmpty()
        assertThat(state.profile.rating).isNull()
        assertThat(state.earnings.total).isEqualTo(0L)
        assertThat(state.jobRequests).isEmpty()
    }

    @Test
    fun remoteRatingOnlyDisplaysValidValues() {
        val current = SevamPartnerUiState(profile = PartnerProfile(rating = 4.8))
        fun rating(value: Any) = PartnerProfileResponse(JSONObject().put("partner", JSONObject().put("rating", value)))
            .mergeInto(current).profile.rating
        assertThat(rating(JSONObject.NULL)).isNull()
        assertThat(rating(0)).isNull()
        assertThat(rating(6)).isNull()
        assertThat(rating(4.2)).isEqualTo(4.2)
    }

    @Test
    fun remoteProfilePreservesZeroYearsOfExperience() {
        val payload = JSONObject().put("partner", JSONObject()
            .put("workPreferences", JSONObject().put("experienceYears", 0)))
        assertThat(PartnerProfileResponse(payload).mergeInto(SevamPartnerUiState()).workSetup.experienceYears)
            .isEqualTo("0")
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

    @Test
    fun remoteRequestRetainsExactQuoteForAcceptance() {
        val response = PartnerJobsResponse(JSONObject().put("requests", JSONArray().put(
            JSONObject().put("id", "job").put("quotePrice", "500.50").put("quoteBasisPoints", 8000)
        )))
        val request = response.requestPage().first.single()
        assertThat(request.quotePrice).isEqualTo("500.50")
        assertThat(request.quoteBasisPoints).isEqualTo(8000)
    }

    @Test
    fun activeJobPaginationMergesWithoutDuplicatesAndRetainsHistory() = runTest {
        val first = datedJob("first", "2026-12-16").copy(status = JobStatus.ACCEPTED)
        val second = first.copy(id = "second", status = JobStatus.ARRIVED)
        val history = datedJob("history", "2026-12-16")
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(isLoggedIn = true, jobs = listOf(first, history), nextActiveOffset = 50)
            override suspend fun fetchActivePage(current: SevamPartnerUiState, offset: Int): Pair<List<PartnerJob>, Int?> {
                assertThat(offset).isEqualTo(50)
                return listOf(first, second) to null
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.loadMoreActiveJobs()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.jobs.map { it.id }).containsExactly("first", "second", "history")
        assertThat(viewModel.uiState.value.nextActiveOffset).isNull()
    }

    @Test
    fun bankVerificationUsesReferenceWithoutRequiringUpi() = runTest {
        var destination: String? = null
        val repository = object : PartnerRepository by MockPartnerRepository() {
            override fun initialState() = SevamPartnerUiState(isAdmin = true)
            override suspend fun verifyPayout(workerId: String, vpa: String): Boolean {
                destination = vpa
                return true
            }
        }
        val viewModel = createViewModel(repository = repository)
        viewModel.verifyPayout(AdminSettlement("job", "worker", 100.0, bankReference = "bank-ref")) {}
        advanceUntilIdle()
        assertThat(destination).isEqualTo("BANK:bank-ref")
    }

    private fun createViewModel(
        dispatcher: TestDispatcher = mainDispatcherRule.dispatcher,
        repository: PartnerRepository = MockPartnerRepository(),
    ): SevamAppViewModel {
        return SevamAppViewModel(
            repository = repository,
            authClient = PartnerAuthClient(InMemoryPartnerAuthTokenProvider(), dispatcher),
            pushTokenRegistrar = NoOpPushTokenRegistrar,
        )
    }

    private fun datedJob(id: String, scheduledTime: String) = PartnerJob(
        id = id,
        serviceName = "Pipe repair",
        customerName = "Customer",
        customerArea = "Gurugram",
        fullAddress = "Gurugram",
        distanceKm = 1.0,
        scheduledTime = scheduledTime,
        estimatedEarning = 100,
        customerPaid = 120,
        sevamFee = 20,
        status = JobStatus.COMPLETED,
    )
}

private class RecordingPartnerRepository(
    private val delegate: PartnerRepository,
) : PartnerRepository by delegate {
    var profileUpdateCount = 0
    var preferenceUpdateCount = 0

    override suspend fun updateNotificationPreferences(current: SevamPartnerUiState): Boolean {
        preferenceUpdateCount += 1
        return delegate.updateNotificationPreferences(current)
    }

    override suspend fun updateProfile(current: SevamPartnerUiState): SevamPartnerUiState {
        profileUpdateCount += 1
        return delegate.updateProfile(current)
    }
}

private object NoOpPushTokenRegistrar : PartnerPushTokenRegistrar {
    override suspend fun registerCurrentToken() = Unit
    override suspend fun unregisterCurrentToken() = Unit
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
