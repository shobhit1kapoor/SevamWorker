package com.sevam.customer

import android.Manifest
import android.content.Intent
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Chair
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.PestControl
import androidx.compose.material.icons.outlined.ShoppingBasket
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.CurrencyRupee
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ElectricalServices
import androidx.compose.material.icons.outlined.Engineering
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Plumbing
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.ToggleOff
import androidx.compose.material.icons.outlined.ToggleOn
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.sevam.core.ui.SevamColors
import com.sevam.customer.partner.data.MockPartnerRepository
import com.sevam.partner.BuildConfig
import com.sevam.partner.R

private const val LOGIN_ROUTE = "login"
private const val OTP_ROUTE = "otp"
private const val ONBOARDING_ROUTE = "onboarding"
private const val HOME_ROUTE = "home"
private const val JOBS_ROUTE = "jobs"
private const val EARNINGS_ROUTE = "earnings"
private const val PROFILE_ROUTE = "profile"
private const val ADMIN_ROUTE = "admin-review"
private const val LOADING_ROUTE = "partner-loading"

internal fun requiresPrivateScreen(route: String?, editor: String?): Boolean =
    route in setOf(ADMIN_ROUTE, ONBOARDING_ROUTE, OTP_ROUTE) ||
        editor in setOf("payout", "profile", "kyc", "closure", "adminThread", "thread")

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun DeviceNotificationSettings() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun notificationState(): Pair<Boolean, Boolean> {
        val appEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val channelEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.getNotificationChannel(com.sevam.customer.notifications.PartnerFcmMessagingService.CHANNEL_ID)
                ?.importance != NotificationManager.IMPORTANCE_NONE
        } else true
        return appEnabled to channelEnabled
    }
    var status by remember(context) { mutableStateOf(notificationState()) }
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = notificationState()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    CompactInfoRow("Device notifications", if (status.first && status.second) "Enabled" else "Disabled")
    if (!status.first || !status.second) {
        TextButton(onClick = {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && status.first && !status.second) {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, com.sevam.customer.notifications.PartnerFcmMessagingService.CHANNEL_ID)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
            }
            runCatching { context.startActivity(intent) }
        }) { Text("Open device notification settings") }
    }
}

private data class PartnerBottomItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

@Composable
fun SevamNavGraph(
    viewModel: SevamAppViewModel = hiltViewModel(),
    pendingJobId: String? = null,
    onJobNotificationHandled: () -> Unit = {},
    pendingInbox: Boolean = false,
    onInboxNotificationHandled: () -> Unit = {},
) {
    val navController = rememberNavController()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionHistory = remember(context) {
        context.getSharedPreferences("notification_permission", android.content.Context.MODE_PRIVATE)
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val shellRoutes = setOf(HOME_ROUTE, JOBS_ROUTE, EARNINGS_ROUTE, PROFILE_ROUTE)
    val shouldShowShell = currentRoute in shellRoutes

    val protectScreen = requiresPrivateScreen(currentRoute, state.profileEditor)
    DisposableEffect(context, protectScreen) {
        val window = context.findActivity()?.window
        val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
        if (protectScreen) window?.addFlags(flag)
        onDispose { if (protectScreen) window?.clearFlags(flag) }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(context, state.isOnline, state.isDebugSession) {
        if (state.isOnline && !state.isDebugSession) {
            com.sevam.customer.notifications.AvailabilityRenewalWorker.schedule(context.applicationContext)
        } else {
            com.sevam.customer.notifications.AvailabilityRenewalWorker.cancel(context.applicationContext)
        }
    }
    LaunchedEffect(lifecycleOwner, state.isOnline, state.isDebugSession) {
        if (state.isOnline && !state.isDebugSession) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    viewModel.renewAvailability()
                    kotlinx.coroutines.delay(10 * 60_000L)
                }
            }
        }
    }

    LaunchedEffect(pendingJobId, currentRoute, state.isLoggedIn, state.onboardingStep) {
        if (pendingJobId != null && state.isLoggedIn && state.onboardingStep == OnboardingStep.APPROVED && shouldShowShell) {
            viewModel.openJobNotification(pendingJobId)
            if (currentRoute != JOBS_ROUTE) {
                navController.navigate(JOBS_ROUTE) { launchSingleTop = true }
            }
            onJobNotificationHandled()
        }
    }

    LaunchedEffect(pendingInbox, currentRoute, state.isLoggedIn, state.onboardingStep) {
        if (pendingInbox && state.isLoggedIn && state.onboardingStep == OnboardingStep.APPROVED && shouldShowShell) {
            if (currentRoute != HOME_ROUTE) navController.navigate(HOME_ROUTE) { launchSingleTop = true }
            viewModel.selectProfileAction("Notifications")
            onInboxNotificationHandled()
        }
    }

    LaunchedEffect(state.isOnline) {
        if (state.isOnline && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !permissionHistory.getBoolean("requested", false)
        ) {
            permissionHistory.edit().putBoolean("requested", true).apply()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(currentRoute, state.isLoggedIn, state.isAdmin, state.onboardingStep, state.isDebugSession, state.hasLoadedPartnerData) {
        if (currentRoute == null) return@LaunchedEffect
        if (!state.isLoggedIn && currentRoute != LOGIN_ROUTE && currentRoute != OTP_ROUTE) {
            navController.navigate(LOGIN_ROUTE) {
                popUpTo(0)
            }
        } else if (state.isLoggedIn && !state.isDebugSession && !state.hasLoadedPartnerData && currentRoute != LOADING_ROUTE) {
            navController.navigate(LOADING_ROUTE) {
                popUpTo(0)
            }
        } else if (state.isLoggedIn && !state.isDebugSession && !state.hasLoadedPartnerData) {
            Unit
        } else if (state.isLoggedIn && state.isAdmin && currentRoute != ADMIN_ROUTE) {
            navController.navigate(ADMIN_ROUTE) {
                popUpTo(LOGIN_ROUTE) { inclusive = true }
            }
        } else if (state.isLoggedIn && !state.isAdmin && currentRoute == ADMIN_ROUTE) {
            navController.navigate(LOGIN_ROUTE) { popUpTo(0) }
        } else if (state.isLoggedIn && state.onboardingStep != OnboardingStep.APPROVED && currentRoute != ONBOARDING_ROUTE) {
            navController.navigate(ONBOARDING_ROUTE) {
                popUpTo(LOGIN_ROUTE) { inclusive = true }
            }
        } else if (state.isLoggedIn && state.onboardingStep == OnboardingStep.APPROVED && currentRoute !in shellRoutes && currentRoute != ADMIN_ROUTE) {
            navController.navigate(HOME_ROUTE) {
                popUpTo(LOGIN_ROUTE) { inclusive = true }
            }
        }
    }

    Scaffold(
        containerColor = Color(0xFFF7F7F8),
        bottomBar = {
            if (shouldShowShell) {
                PartnerBottomBar(currentRoute = currentRoute) { route ->
                    navController.navigate(route) {
                        launchSingleTop = true
                        restoreState = false
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = false
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = LOGIN_ROUTE,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(LOGIN_ROUTE) {
                PartnerLoginScreen(
                    phoneNumber = state.phoneNumber,
                    errorMessage = state.authErrorMessage,
                    busy = state.authRequestInProgress,
                    onPhoneNumberChange = viewModel::updatePhoneNumber,
                    onContinue = {
                        viewModel.requestOtp {
                            navController.navigate(OTP_ROUTE)
                        }
                    },
                    onDebugContinue = viewModel::completeDebugLogin,
                    onDebugApproved = viewModel::openDebugApprovedHome,
                )
            }
            composable(OTP_ROUTE) {
                PartnerOtpScreen(
                    phoneNumber = state.phoneNumber,
                    otp = state.otp,
                    errorMessage = state.authErrorMessage,
                    busy = state.authRequestInProgress,
                    resendAvailableAt = state.otpResendAvailableAt,
                    message = state.uiMessage,
                    onResend = viewModel::resendOtp,
                    onOtpChange = viewModel::updateOtp,
                    onBack = { navController.popBackStack() },
                    onVerify = viewModel::completeLogin,
                    onDebugContinue = viewModel::completeDebugLogin,
                    onDebugApproved = viewModel::openDebugApprovedHome,
                )
            }
            composable(ONBOARDING_ROUTE) {
                PartnerOnboardingScreen(state = state, viewModel = viewModel)
            }
            composable(HOME_ROUTE) {
                PartnerHomeScreen(state = state, viewModel = viewModel, onOpenJobs = { tab ->
                    viewModel.selectJobTab(tab)
                    navController.navigate(JOBS_ROUTE) { launchSingleTop = true }
                })
            }
            composable(JOBS_ROUTE) {
                PartnerJobsScreen(state = state, viewModel = viewModel)
            }
            composable(EARNINGS_ROUTE) {
                PartnerEarningsScreen(state = state, viewModel = viewModel)
            }
            composable(PROFILE_ROUTE) {
                PartnerProfileScreen(state = state, viewModel = viewModel)
            }
            composable(ADMIN_ROUTE) {
                PartnerAdminReviewScreen(
                    state = state,
                    viewModel = viewModel,
                    onRefresh = viewModel::refreshAdminReviews,
                    onApprove = { viewModel.reviewWorker(it, true) },
                    onReject = { workerId, reason ->
                        viewModel.updateAdminRejectionReason(reason)
                        viewModel.reviewWorker(workerId, false)
                    },
                    onLogout = viewModel::logout,
                    onDismissMessage = viewModel::clearUiMessage,
                )
            }
            composable(LOADING_ROUTE) {
                PartnerSessionLoadingScreen(
                    state = state,
                    onRetry = viewModel::retryAccountLoading,
                    onSignOut = viewModel::logout,
                )
            }
        }
    }
    state.profileEditor?.let {
        ProfileEditorDialog(state = state, viewModel = viewModel)
    }
}

@Composable
private fun PartnerSessionLoadingScreen(
    state: SevamPartnerUiState,
    onRetry: () -> Unit,
    onSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (state.isRefreshingPartnerData) {
            CircularProgressIndicator(color = Colors.blue)
            Spacer(Modifier.height(18.dp))
            Text("Loading your account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Colors.text)
        } else {
            Text("Couldn't load your account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Colors.text)
            Spacer(Modifier.height(8.dp))
            Text(state.authErrorMessage ?: "Check your connection and try again.", color = Colors.muted)
            Spacer(Modifier.height(18.dp))
            PrimaryAction("Retry", onClick = onRetry)
            TextButton(onClick = onSignOut) { Text("Sign out") }
        }
    }
}

@Composable
private fun PartnerAdminReviewScreen(
    state: SevamPartnerUiState,
    viewModel: SevamAppViewModel,
    onRefresh: () -> Unit,
    onApprove: (String) -> Unit,
    onReject: (String, String) -> Unit,
    onLogout: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    var rejectWorker by remember { mutableStateOf<com.sevam.customer.AdminWorkerReview?>(null) }
    var rejectionReason by remember { mutableStateOf("") }
    var closure by remember { mutableStateOf<AdminClosureRequest?>(null) }
    var closureReason by remember { mutableStateOf("") }
    var settlement by remember { mutableStateOf<AdminSettlement?>(null) }
    var provider by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var verified by remember { mutableStateOf(false) }
    var payoutOperation by remember { mutableStateOf("initiate") }
    var revealedBank by remember(settlement?.bankReference) { mutableStateOf<String?>(null) }
    var announcementOpen by remember { mutableStateOf(false) }
    var announcementTitle by remember { mutableStateOf("") }
    var announcementBody by remember { mutableStateOf("") }
    var ratesOpen by remember { mutableStateOf(false) }
    var selectedRate by remember { mutableStateOf<AdminServiceRate?>(null) }
    var rateAmount by remember { mutableStateOf("") }
    var rateReason by remember { mutableStateOf("") }
    var commissionOpen by remember { mutableStateOf(false) }
    var commissionPercent by remember { mutableStateOf("") }
    var commissionReason by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { onRefresh(); viewModel.loadAdminSupport() }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Partner review", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("${state.adminReviews.size} applications awaiting review", color = Colors.muted)
            }
            TextButton(onClick = onRefresh, enabled = !state.isAdminReviewLoading) { Text("Refresh") }
            TextButton(onClick = onLogout) { Text("Sign out") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Support", fontWeight = FontWeight.SemiBold)
            TextButton(onClick = viewModel::loadAdminSupport) { Text("Refresh") }
            TextButton(onClick = viewModel::loadAdminClosures) { Text("Closure queue") }
            TextButton(onClick = viewModel::loadAdminSettlements) { Text("Settlements") }
        }
        TextButton(onClick = { announcementOpen = true }) { Text("Publish announcement") }
        TextButton(onClick = { ratesOpen = true; viewModel.loadAdminRates() }) { Text("Service pricing") }
        TextButton(onClick = { commissionOpen = true; commissionPercent = ""; commissionReason = ""; viewModel.loadAdminCommission() }) {
            Text("Worker commission")
        }
        if (commissionOpen) {
            val basisPoints = commissionPercent.toBigDecimalOrNull()?.multiply(java.math.BigDecimal(100))
                ?.let { runCatching { it.intValueExact() }.getOrNull() }
            AlertDialog(
                onDismissRequest = { if (!state.isProfileSaving) commissionOpen = false },
                title = { Text("Worker share") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(state.adminCommission?.let { "Current share: ${java.math.BigDecimal(it).movePointLeft(2).stripTrailingZeros().toPlainString()}%" } ?: "No share configured")
                    OutlinedTextField(commissionPercent, { commissionPercent = it.take(6) }, label = { Text("Worker share (%)") })
                    OutlinedTextField(commissionReason, { commissionReason = it.take(500) }, label = { Text("Approval reference / reason") })
                    Text("Applies to new acceptances only. Existing agreements retain their share.")
                } },
                confirmButton = { TextButton(onClick = {
                    if (basisPoints != null) viewModel.saveAdminCommission(basisPoints, commissionReason) { commissionOpen = false }
                }, enabled = !state.isProfileSaving && basisPoints != null && basisPoints in 0..10000 && commissionReason.trim().length >= 3) { Text("Save share") } },
                dismissButton = { TextButton(onClick = { commissionOpen = false }) { Text("Close") } },
            )
        }
        if (ratesOpen) {
            val rate = selectedRate
            AlertDialog(
                onDismissRequest = { if (!state.isProfileSaving) { selectedRate = null; ratesOpen = false } },
                title = { Text(if (rate == null) "Service pricing" else rate.service) },
                text = {
                    if (rate == null) {
                        LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                            items(state.adminRates, key = { "${it.type}:${it.service}" }) { row ->
                                TextButton(onClick = { selectedRate = row; rateAmount = row.amount?.toString() ?: ""; rateReason = "" }) {
                                    Text("${row.type} · ${row.service}: ${row.amount?.let { "₹$it" } ?: "Not set"}")
                                }
                            }
                        }
                    } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(rateAmount, { rateAmount = it.filter(Char::isDigit).take(7) }, label = { Text("Price in INR") })
                        OutlinedTextField(rateReason, { rateReason = it.take(500) }, label = { Text("Approval reference / reason") })
                    }
                },
                confirmButton = {
                    if (rate != null) TextButton(onClick = {
                        rateAmount.toIntOrNull()?.let { viewModel.saveAdminRate(rate, it, rateReason) { selectedRate = null } }
                    }, enabled = !state.isProfileSaving && (rateAmount.toIntOrNull() ?: 0) in 1..1000000 && rateReason.trim().length >= 3) { Text("Save price") }
                    else TextButton(onClick = { viewModel.loadAdminRates() }) { Text("Refresh") }
                },
                dismissButton = { TextButton(onClick = { if (rate != null) selectedRate = null else ratesOpen = false }) { Text(if (rate != null) "Back" else "Close") } },
            )
        }
        if (announcementOpen) {
            AlertDialog(
                onDismissRequest = { announcementOpen = false },
                title = { Text("Partner announcement") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(announcementTitle, { announcementTitle = it.take(100) }, label = { Text("Title") })
                        OutlinedTextField(announcementBody, { announcementBody = it.take(1000) }, label = { Text("Message") }, minLines = 3)
                        Text("Send to approved partners who opted into offers.")
                    }
                },
                confirmButton = {
                    TextButton(enabled = announcementTitle.trim().length >= 3 && announcementBody.isNotBlank() && !state.isProfileSaving,
                        onClick = {
                            viewModel.publishAnnouncement(announcementTitle, announcementBody) {
                                announcementOpen = false
                                announcementTitle = ""; announcementBody = ""
                            }
                        }) { Text("Publish") }
                },
                dismissButton = { TextButton(onClick = { announcementOpen = false }) { Text("Cancel") } },
            )
        }
        if (state.adminSettlements.isNotEmpty() || state.nextSettlementOffset != null) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.adminSettlements, key = { it.jobId }) { row ->
                    OutlinedButton(onClick = {
                        settlement = row; provider = ""; reference = ""; verified = false; payoutOperation = "initiate"
                    }) { Text("${row.jobId} · ₹${row.amount}") }
                }
                if (state.nextSettlementOffset != null) item {
                    TextButton(onClick = viewModel::loadMoreAdminSettlements, enabled = !state.settlementsLoading) {
                        Text(if (state.settlementsLoading) "Loading..." else "Older settlements")
                    }
                }
            }
        }
        if (state.adminClosures.isNotEmpty() || state.nextClosureOffset != null) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.adminClosures, key = { it.workerId }) { request ->
                    OutlinedButton(onClick = { closureReason = ""; verified = false; closure = request }) {
                        Text("${request.name} · ${request.status}")
                    }
                }
                if (state.nextClosureOffset != null) item {
                    TextButton(onClick = viewModel::loadMoreAdminClosures, enabled = !state.closuresLoading) {
                        Text(if (state.closuresLoading) "Loading..." else "Older closure requests")
                    }
                }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.adminTickets, key = { it.id }) { ticket ->
                OutlinedButton(onClick = { viewModel.openAdminTicket(ticket.id) }) { Text("${ticket.subject} · ${ticket.status}") }
            }
            if (state.nextAdminTicketOffset != null) item {
                TextButton(onClick = viewModel::loadMoreAdminTickets, enabled = !state.adminTicketsLoading) {
                    Text(if (state.adminTicketsLoading) "Loading..." else "Older tickets")
                }
            }
        }
        state.authErrorMessage?.let { ErrorText(it) }
        state.uiMessage?.let { FeedbackBanner(it, onDismissMessage) }
        if (state.isAdminReviewLoading && state.adminReviews.isEmpty()) {
            EmptyCard("Loading review queue...")
        } else if (state.adminReviews.isEmpty()) {
            EmptyCard("No partner applications are waiting for review.")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(state.adminReviews, key = { it.workerId }) { review ->
                    PartnerCard {
                        Text(review.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${review.phone}  |  ${review.category}", color = Colors.muted)
                        Text("${review.area}, ${review.city}", color = Colors.muted)
                        Text("Services: ${review.skills.joinToString().ifBlank { "Not listed" }}")
                        Text("Payout: ${review.bankLabel.ifBlank { review.upiId.takeUnless { it == "null" || it.isBlank() } ?: "Missing" }}")
                        Text("Identity: ${review.idType.ifBlank { "Document" }} (${review.kycStatus.ifBlank { "unknown" }})", color = Colors.muted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Government ID" to review.governmentIdUrl, "Selfie" to review.selfieUrl, "Address proof" to review.addressProofUrl)
                                .forEach { (label, url) ->
                                    if (url != null) TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) { Text(label) }
                                }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { rejectionReason = ""; rejectWorker = review }, enabled = !state.isAdminReviewLoading) { Text("Reject") }
                            Button(onClick = { onApprove(review.workerId) }, enabled = !state.isAdminReviewLoading) { Text("Approve") }
                        }
                    }
                }
                if (state.nextAdminReviewOffset != null) item {
                    TextButton(onClick = viewModel::loadMoreAdminReviews, enabled = !state.isAdminReviewLoading) {
                        Text(if (state.isAdminReviewLoading) "Loading..." else "Older applications")
                    }
                }
            }
        }
    }

    settlement?.let { row ->
        AlertDialog(
            onDismissRequest = { settlement = null },
            title = { Text("Record settlement") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Job ${row.jobId}: ₹${row.amount}")
                    Text(if (row.bankReference.isNotBlank()) row.bankLabel else "UPI: ${row.vpa.ifBlank { "Unavailable" }}")
                    if (!row.payoutVerified && (row.vpa.isNotBlank() || row.bankReference.isNotBlank())) {
                        if (row.bankReference.isNotBlank()) {
                            TextButton(onClick = { viewModel.revealBank(row) { revealedBank = it } }) { Text("Review bank details") }
                            revealedBank?.let { Text(it) }
                        }
                        TextButton(enabled = verified && !state.isProfileSaving && (row.bankReference.isBlank() || revealedBank != null), onClick = {
                            viewModel.verifyPayout(row) { settlement = null; verified = false }
                        }) { Text("Mark independently verified") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { payoutOperation = "initiate"; verified = false }) { Text(if (payoutOperation == "initiate") "Cashfree: initiate" else "Initiate") }
                        TextButton(onClick = { payoutOperation = "reconcile"; verified = false }) { Text(if (payoutOperation == "reconcile") "Cashfree: reconcile" else "Reconcile") }
                        TextButton(onClick = { payoutOperation = "manual"; verified = false }) { Text(if (payoutOperation == "manual") "Manual selected" else "Manual") }
                    }
                    if (payoutOperation == "manual") {
                    OutlinedTextField(provider, { provider = it.take(80) }, label = { Text("Provider") })
                    OutlinedTextField(reference, { reference = it.take(200) }, label = { Text("Transfer reference") })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(verified, { verified = it })
                        Text(if (!row.payoutVerified) "I independently verified the beneficiary and account ownership." else if (payoutOperation == "manual") "I verified the successful transfer and amount." else "I confirm this ${payoutOperation} operation for this job.")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (payoutOperation == "manual") { viewModel.recordSettlement(row, provider, reference); settlement = null }
                    else viewModel.cashfreePayout(row.jobId, payoutOperation) { saved -> if (saved) settlement = null }
                }, enabled = row.payoutVerified && verified && (payoutOperation != "manual" || (provider.isNotBlank() && reference.isNotBlank())) &&
                    !state.isProfileSaving) { Text(if (payoutOperation == "manual") "Record" else "Confirm") }
            },
            dismissButton = { TextButton(onClick = { settlement = null }) { Text("Cancel") } },
        )
    }
    closure?.let { request ->
        AlertDialog(
            onDismissRequest = { closure = null },
            title = { Text(if (request.status == "REVIEWED") "Purge partner data" else "Review closure: ${request.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (request.status == "REVIEWED") {
                        Text("This permanently removes partner KYC and payout details. Shared customer identity and financial records remain.")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(verified, { verified = it })
                            Text("Retention checks are complete.")
                        }
                    } else {
                        Text("Record the outcome after completing the required retention and identity checks. This does not delete data.")
                        OutlinedTextField(closureReason, { closureReason = it.take(1000) }, label = { Text("Review outcome") }, minLines = 3)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (request.status == "REVIEWED") viewModel.purgeClosure(request.workerId)
                    else viewModel.reviewClosure(request.workerId, closureReason)
                    closure = null
                }, enabled = (if (request.status == "REVIEWED") verified else closureReason.trim().length >= 10) &&
                    !state.isProfileSaving) { Text(if (request.status == "REVIEWED") "Purge data" else "Record review") }
            },
            dismissButton = { TextButton(onClick = { closure = null }) { Text("Cancel") } },
        )
    }
    rejectWorker?.let { worker ->
        AlertDialog(
            onDismissRequest = { rejectWorker = null },
            title = { Text("Return application") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tell ${worker.name} what needs to be corrected.")
                    OutlinedTextField(
                        value = rejectionReason,
                        onValueChange = { rejectionReason = it.take(1000) },
                        label = { Text("Reason") },
                        minLines = 3,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onReject(worker.workerId, rejectionReason); rejectWorker = null },
                    enabled = rejectionReason.isNotBlank() && !state.isAdminReviewLoading,
                ) { Text("Send back") }
            },
            dismissButton = { TextButton(onClick = { rejectWorker = null }) { Text("Cancel") } },
        )
    }
    if (state.profileEditor == "adminThread") {
        var status by remember(state.adminTicketId) { mutableStateOf("IN_PROGRESS") }
        AlertDialog(
            onDismissRequest = viewModel::closeProfileEditor,
            title = { Text("Support conversation") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.supportThreadLoading) Text("Loading...")
                    state.supportThread?.let { thread ->
                        Text(thread.description)
                        if (thread.nextOffset != null) TextButton(onClick = viewModel::loadOlderSupportMessages,
                            enabled = !state.supportHistoryLoading) { Text("Load earlier messages") }
                        thread.messages.forEach { Text("${it.sender}: ${it.body}") }
                        OutlinedTextField(state.supportReply, viewModel::updateSupportReply, label = { Text("Reply") })
                        FlowChips(listOf("IN_PROGRESS", "RESOLVED", "CLOSED"), setOf(status), { status = it })
                    }
                    state.authErrorMessage?.let { ErrorText(it) }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.sendAdminReply(status) },
                    enabled = !state.supportThreadLoading && state.supportReply.isNotBlank()) { Text("Send") }
            },
            dismissButton = { TextButton(onClick = viewModel::closeProfileEditor) { Text("Close") } },
        )
    }
}

@Composable
private fun PartnerBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
) {
    val items = listOf(
        PartnerBottomItem(HOME_ROUTE, "Home", Icons.Outlined.Home),
        PartnerBottomItem(JOBS_ROUTE, "Jobs", Icons.Outlined.WorkOutline),
        PartnerBottomItem(EARNINGS_ROUTE, "Earnings", Icons.Outlined.CurrencyRupee),
        PartnerBottomItem(PROFILE_ROUTE, "Profile", Icons.Outlined.AccountCircle),
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(24.dp),
        color = Color.White,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Colors.cardBorder),
    ) {
    NavigationBar(modifier = Modifier.height(76.dp), containerColor = Color.White, tonalElevation = 0.dp) {
        items.forEach { item ->
            NavigationBarItem(
                selected = currentRoute == item.route,
                onClick = { onNavigate(item.route) },
                icon = { Icon(item.icon, contentDescription = item.label, modifier = Modifier.size(24.dp)) },
                label = {
                    Text(
                        item.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (currentRoute == item.route) FontWeight.SemiBold else FontWeight.Normal,
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Colors.blue,
                    selectedTextColor = Colors.blue,
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = Colors.muted,
                    unselectedTextColor = Colors.muted,
                ),
            )
        }
    }
    }
}

@Composable
private fun PartnerLoginScreen(
    phoneNumber: String,
    errorMessage: String?,
    busy: Boolean,
    onPhoneNumberChange: (String) -> Unit,
    onContinue: () -> Unit,
    onDebugContinue: () -> Unit,
    onDebugApproved: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Spacer(modifier = Modifier.height(16.dp))
            BrandMark()
            Text("Welcome to Sevam Partner", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Get verified, receive nearby jobs, and manage your earnings from one simple app.",
                color = Color(0xFF64748B),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        item {
            PartnerCard {
                Text("Sign in with phone OTP", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = onPhoneNumberChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Phone number") },
                    placeholder = { Text("+91 98765 43210") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                )
                errorMessage?.let { ErrorText(it) }
                PrimaryAction(if (busy) "Sending..." else "Send OTP", enabled = !busy, onClick = onContinue)
                if (BuildConfig.DEBUG) {
                    DebugModeActions(
                        onStartOnboarding = onDebugContinue,
                        onOpenApprovedHome = onDebugApproved,
                    )
                }
            }
        }
        item {
            TrustRow("Verified jobs", Icons.Outlined.CheckCircle)
            TrustRow("Transparent payout breakdown", Icons.Outlined.CreditCard)
            TrustRow("Support for workers and safety issues", Icons.Outlined.SupportAgent)
        }
    }
}

@Composable
private fun DebugModeActions(
    onStartOnboarding: () -> Unit,
    onOpenApprovedHome: () -> Unit,
) {
    PartnerCard(
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF7ED)),
        contentPadding = 12.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.PendingActions, contentDescription = null, tint = Colors.orange, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Debug mode", fontWeight = FontWeight.SemiBold, color = Colors.text)
                Text("Use demo worker data without typing details.", color = Colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onStartOnboarding,
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0xFFFFC999)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Colors.orange),
            ) {
                Text("Onboarding", maxLines = 1)
            }
            Button(
                onClick = onOpenApprovedHome,
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Colors.orange),
            ) {
                Text("Home", fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PartnerOtpScreen(
    phoneNumber: String,
    otp: String,
    errorMessage: String?,
    busy: Boolean,
    resendAvailableAt: Long,
    message: String?,
    onResend: () -> Unit,
    onOtpChange: (String) -> Unit,
    onBack: () -> Unit,
    onVerify: () -> Unit,
    onDebugContinue: () -> Unit,
    onDebugApproved: () -> Unit,
) {
    var remainingSeconds by remember(resendAvailableAt) {
        mutableStateOf(((resendAvailableAt - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0))
    }
    LaunchedEffect(resendAvailableAt) {
        while (remainingSeconds > 0) {
            kotlinx.coroutines.delay(1_000)
            remainingSeconds = ((resendAvailableAt - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
        }
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Text("Verify your OTP", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("Enter the 6-digit code sent to $phoneNumber.", color = Color(0xFF64748B))
        }
        item {
            OutlinedTextField(
                value = otp,
                onValueChange = onOtpChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("OTP") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
            )
            errorMessage?.let { ErrorText(it) }
            message?.let { Text(it, color = Colors.success, style = MaterialTheme.typography.bodyMedium) }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onBack, enabled = !busy, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)) {
                    Text("Back")
                }
                PrimaryAction(if (busy) "Please wait..." else "Verify", modifier = Modifier.weight(1f), enabled = !busy, onClick = onVerify)
            }
            TextButton(onClick = onResend, enabled = !busy && remainingSeconds == 0L) {
                Text(if (remainingSeconds > 0) "Resend code in ${remainingSeconds}s" else "Resend code")
            }
            if (BuildConfig.DEBUG) {
                DebugModeActions(
                    onStartOnboarding = onDebugContinue,
                    onOpenApprovedHome = onDebugApproved,
                )
            }
        }
    }
}
@Composable
private fun PartnerOnboardingScreen(
    state: SevamPartnerUiState,
    viewModel: SevamAppViewModel,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(18.dp),
        contentPadding = PaddingValues(bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            OnboardingHeader(step = state.onboardingStep)
        }
        if (state.approvalStatus == ApprovalStatus.REJECTED) {
            item {
                PartnerCard {
                    Text("Application needs changes", color = Colors.text, fontWeight = FontWeight.SemiBold)
                    Text(state.reviewRejectionReason ?: "Review your details and resubmit for approval.",
                        color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        state.uiMessage?.let { message ->
            item {
                FeedbackBanner(message = message, onDismiss = viewModel::clearUiMessage)
            }
        }
        item {
            if (state.onboardingSaving) {
                Text("Saving your progress...", color = Colors.muted)
            } else when (state.onboardingStep) {
                OnboardingStep.BASIC_PROFILE -> BasicProfileStep(state, viewModel)
                OnboardingStep.KYC -> KycStep(state, viewModel)
                OnboardingStep.SERVICE_CATEGORY -> CategoryStep(viewModel)
                OnboardingStep.WORK_SETUP -> WorkSetupStep(state, viewModel)
                OnboardingStep.PAYOUT -> PayoutStep(state, viewModel)
                OnboardingStep.ADMIN_REVIEW -> AdminReviewStep(state, viewModel)
                OnboardingStep.APPROVED -> Unit
            }
        }
    }
}

@Composable
private fun OnboardingHeader(step: OnboardingStep) {
    val currentStep = onboardingStepNumber(step)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Set up your partner profile",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Colors.text,
                modifier = Modifier.weight(1f),
            )
            StatusPill("Step $currentStep/6", Colors.blueSoft, Colors.blue)
        }
        Text(stepSubtitle(step), color = Colors.muted, style = MaterialTheme.typography.titleMedium)
        StepProgress(current = step)
    }
}

@Composable
private fun BasicProfileStep(state: SevamPartnerUiState, viewModel: SevamAppViewModel) {
    PartnerCard {
        Text("Basic profile", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Use the same name and area details you want customers and Sevam admin to see.", color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(state.profile.name, viewModel::updateProfileName, label = { Text("Full name") }, modifier = Modifier.fillMaxWidth())
        CompactInfoRow(label = "Phone number", value = state.profile.phone)
        OutlinedTextField(state.profile.city, viewModel::updateProfileCity, label = { Text("City") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(state.profile.area, viewModel::updateProfileArea, label = { Text("Address area") }, modifier = Modifier.fillMaxWidth())
        state.authErrorMessage?.let { ErrorText(it) }
        PrimaryAction("Continue to KYC", onClick = viewModel::submitBasicProfile)
    }
}

@Composable
private fun KycStep(state: SevamPartnerUiState, viewModel: SevamAppViewModel) {
    var selectedDocumentType by rememberSaveable { mutableStateOf("id") }
    var selectedIdType by rememberSaveable { mutableStateOf("") }
    var noticeAcknowledged by rememberSaveable { mutableStateOf(false) }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            if (selectedDocumentType == "id" && selectedIdType != state.kyc.idType) {
                viewModel.reportKycSelectionChanged()
            } else {
                viewModel.uploadKycDocument(selectedDocumentType, uri)
            }
        }
    }
    PartnerCard {
        Text("KYC verification", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Add identity, selfie, and address proof before selecting a service category.", color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
        Text("Sevam uses these documents to verify your partner application. Authorized reviewers can access them for verification. You may choose an alternative to Aadhaar.",
            color = Colors.muted, style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = noticeAcknowledged, onCheckedChange = { noticeAcknowledged = it })
            Text("I have read and acknowledge this KYC notice.", style = MaterialTheme.typography.bodyMedium)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("Aadhaar", "PAN", "Voter ID", "Driving License")) { idType ->
                ChoiceChip(label = idType, selected = state.kyc.idType == idType) {
                    if (!state.kycUploadInProgress) viewModel.selectIdType(idType)
                }
            }
        }
        UploadRow("${state.kyc.idType} document", state.kyc.governmentIdUploaded, noticeAcknowledged && !state.kycUploadInProgress) {
            selectedDocumentType = "id"
            selectedIdType = state.kyc.idType
            documentPicker.launch(arrayOf("image/jpeg", "image/png", "application/pdf"))
        }
        UploadRow("Selfie", state.kyc.selfieUploaded, noticeAcknowledged && !state.kycUploadInProgress) {
            selectedDocumentType = "selfie"
            documentPicker.launch(arrayOf("image/jpeg", "image/png"))
        }
        UploadRow("Address proof", state.kyc.addressProofUploaded, noticeAcknowledged && !state.kycUploadInProgress) {
            selectedDocumentType = "address"
            documentPicker.launch(arrayOf("image/jpeg", "image/png", "application/pdf"))
        }
        StatusPill("Status: ${state.kyc.status.displayName()}", Colors.infoBg, Colors.info)
        state.authErrorMessage?.let { ErrorText(it) }
        PrimaryAction("Submit KYC", enabled = !state.kycUploadInProgress, onClick = viewModel::submitKyc)
    }
}

@Composable
private fun CategoryStep(viewModel: SevamAppViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MockPartnerRepository.serviceCategories.forEach { category ->
            PartnerCard(modifier = Modifier.clickable { viewModel.selectCategory(category) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CategoryArtwork(category = category, modifier = Modifier.size(74.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(category, fontWeight = FontWeight.SemiBold)
                        Text("${MockPartnerRepository.skillsByCategory[category].orEmpty().take(3).joinToString(", ")}...", color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = Color(0xFF94A3B8))
                }
            }
        }
    }
}

@Composable
private fun WorkSetupStep(state: SevamPartnerUiState, viewModel: SevamAppViewModel) {
    PartnerCard {
        Text("${state.profile.category} setup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Choose only the skills and areas where you can reliably accept jobs.", color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
        FlowChips(viewModel.skillsForSelectedCategory(), state.workSetup.skills, viewModel::toggleSkill)
        OutlinedTextField(
            value = state.workSetup.experienceYears,
            onValueChange = viewModel::updateExperience,
            label = { Text("Years of experience") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        ToggleCard("Tools available", state.workSetup.toolsAvailable, viewModel::toggleToolsAvailable)
        OutlinedTextField(state.workSetup.serviceArea, viewModel::updateServiceArea, label = { Text("Service area") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(state.workSetup.availability, viewModel::updateAvailability, label = { Text("Availability") }, modifier = Modifier.fillMaxWidth())
        Text("Preferred work type", fontWeight = FontWeight.SemiBold)
        FlowChips(MockPartnerRepository.workTypes, state.workSetup.preferredWorkTypes, viewModel::togglePreferredWorkType)
        state.authErrorMessage?.let { ErrorText(it) }
        PrimaryAction("Continue to payouts", onClick = viewModel::submitWorkSetup)
    }
}

@Composable
private fun PayoutStep(state: SevamPartnerUiState, viewModel: SevamAppViewModel) {
    PartnerCard {
        Text("Payout details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        PayoutFields(state.payout, viewModel)
        state.authErrorMessage?.let { ErrorText(it) }
        PrimaryAction("Submit for admin review", onClick = viewModel::submitPayout)
    }
}

@Composable
private fun PayoutFields(payout: PayoutDetails, viewModel: SevamAppViewModel) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("UPI", "BANK").forEach { type ->
            FilterChip(selected = payout.type == type, onClick = {
                if (payout.type != type) viewModel.updatePayout(PayoutDetails(type = type))
            }, label = { Text(if (type == "BANK") "Bank account" else "UPI") })
        }
    }
    if (payout.type == "BANK") {
        OutlinedTextField(payout.holder, { viewModel.updatePayout(payout.copy(holder = it.take(120), added = false)) }, label = { Text("Account holder") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(payout.bankName, { viewModel.updatePayout(payout.copy(bankName = it.take(120), added = false)) }, label = { Text("Bank name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(payout.ifsc, { viewModel.updatePayout(payout.copy(ifsc = it.uppercase().take(11), added = false)) }, label = { Text("IFSC") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(payout.accountNumber, { viewModel.updatePayout(payout.copy(accountNumber = it.filter(Char::isDigit).take(18), added = false)) },
            label = { Text("Account number") }, placeholder = { Text(if (payout.last4.isNotEmpty()) "Ending in ${payout.last4}" else "Enter account number") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
    } else {
        OutlinedTextField(payout.upiId, viewModel::updateUpi, label = { Text("UPI ID") }, placeholder = { Text("name@upi") }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun AdminReviewStep(state: SevamPartnerUiState, viewModel: SevamAppViewModel) {
    PartnerCard {
        Icon(Icons.Outlined.PendingActions, contentDescription = null, tint = Colors.blue, modifier = Modifier.size(42.dp))
        Text("Profile under review", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "Your documents, service category, work details, and payout information have been submitted. Sevam admin approval is required before you can go online.",
            color = Color(0xFF64748B),
        )
        StatusPill("Admin status: ${state.approvalStatus.displayName()}", Colors.warningBg, Colors.warning)
        if (BuildConfig.DEBUG) {
            OutlinedButton(onClick = viewModel::approveForDemo, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Text("Debug: preview approved worker home")
            }
        }
    }
}

@Composable
private fun PartnerHomeScreen(state: SevamPartnerUiState, viewModel: SevamAppViewModel, onOpenJobs: (String) -> Unit) {
    val activeJob = state.jobs.firstOrNull { it.status != JobStatus.COMPLETED && it.status != JobStatus.REJECTED }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("partnerHomeList"),
        contentPadding = PaddingValues(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            HomePartnerHeader(
                state = state,
                viewModel = viewModel,
                onNotifications = { viewModel.selectProfileAction("Notifications") },
            )
        }
        state.authErrorMessage?.let { message ->
            item { Box(Modifier.padding(horizontal = 16.dp)) { ErrorText(message) } }
        }
        if (state.availabilityRefreshRequired) item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                TextButton(onClick = viewModel::refreshPartnerData, enabled = !state.isRefreshingPartnerData) {
                    Text("Refresh availability status")
                }
            }
        }
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                MetricGrid(state)
            }
        }
        if (state.jobRefreshRequired) item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                ErrorText("Refresh jobs to confirm the latest status before taking another action.")
                TextButton(onClick = viewModel::refreshPartnerData, enabled = !state.isRefreshingPartnerData) { Text("Refresh jobs") }
            }
        }
        state.uiMessage?.let { message ->
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    FeedbackBanner(message = message, onDismiss = viewModel::clearUiMessage)
                }
            }
        }
        if (state.approvalStatus != ApprovalStatus.APPROVED) {
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    ReviewBanner()
                }
            }
        }
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                HomeServicesSection(
                    category = state.profile.category,
                    additionalCategories = state.workSetup.additionalServices.keys,
                    onAddService = { viewModel.selectProfileAction("Add service") },
                )
            }
        }
        activeJob?.let { job ->
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    JobsSectionTitle("Active Job")
                }
            }
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    HomeActiveJobCard(
                        job = job,
                        onViewJob = { onOpenJobs("Active") },
                    )
                }
            }
        }
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                HomeSectionHeader("New Job Requests", if (state.jobRequests.isEmpty() && state.nextRequestOffset == null) null else "View all") {
                    onOpenJobs("Requests")
                }
            }
        }
        if (state.jobRequests.isEmpty()) {
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    EmptyCard(if (state.nextRequestOffset != null) "More requests are available to search in Jobs." else "No new requests right now. Stay online to receive nearby jobs.")
                }
            }
        } else {
            items(state.jobRequests.take(2)) { job ->
                Box(Modifier.padding(horizontal = 16.dp)) {
                    HomeJobRequestCard(
                        job = job,
                        actionsEnabled = !state.jobActionInProgress && !state.jobRefreshRequired,
                        onAccept = { viewModel.acceptJob(job.id, job) },
                        onReject = { viewModel.rejectJob(job.id) },
                    )
                }
            }
        }
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                HomeSupportCard(onClick = { viewModel.selectSupportCategory("Help & Support") })
            }
        }
    }
}

@Composable
private fun PartnerJobsScreen(state: SevamPartnerUiState, viewModel: SevamAppViewModel) {
    LaunchedEffect(Unit) { viewModel.refreshPartnerData() }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, state.isOnline, state.selectedJobTab, state.isDebugSession) {
        if (state.isOnline && state.selectedJobTab == "Requests" && !state.isDebugSession) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    kotlinx.coroutines.delay(30_000)
                    viewModel.refreshAvailableRequests()
                }
            }
        }
    }
    val tabs = listOf("Requests", "Active", "Completed")
    val selectedTab = state.selectedJobTab.takeIf { it in tabs } ?: "Requests"
    val activeJobs = viewModel.activeJobs()
    val completedJobs = viewModel.completedJobs()
    var completedRange by remember { mutableStateOf(CompletedJobRange.THIS_MONTH) }
    val filteredCompletedJobs = filterCompletedJobsByRange(completedJobs, completedRange)
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Jobs", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Colors.text)
                    Text("Manage your service jobs", color = Colors.muted, style = MaterialTheme.typography.titleMedium)
                }
                TextButton(onClick = viewModel::refreshPartnerData, enabled = !state.isRefreshingPartnerData) {
                    Text(if (state.isRefreshingPartnerData) "Refreshing..." else "Refresh")
                }
                NotificationButton(onClick = { viewModel.selectProfileAction("Notifications") }, count = state.notifications.count { it.readAt == null })
            }
        }
        item {
            JobsTabBar(selected = selectedTab) { tab ->
                viewModel.selectJobTab(tab)
            }
        }
        state.authErrorMessage?.takeIf { selectedTab != "Active" || state.activeJobErrorId == null }?.let { message ->
            item { ErrorText(message) }
        }
        if (state.jobRefreshRequired) item {
            Column(Modifier.fillMaxWidth()) {
                ErrorText("Refresh jobs to confirm the latest status before taking another action.")
                TextButton(onClick = viewModel::refreshPartnerData, enabled = !state.isRefreshingPartnerData) {
                    Text("Refresh jobs")
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                JobsSummaryTile(Icons.Outlined.Description, "New Requests", "${state.jobRequests.size}", Colors.surfaceMuted, Colors.text, Modifier.weight(1f))
                JobsSummaryTile(Icons.Outlined.WorkOutline, "Active Jobs", "${activeJobs.size}", Colors.surfaceMuted, Colors.text, Modifier.weight(1f))
                JobsSummaryTile(Icons.Outlined.CheckCircle, "Completed Jobs", "${completedJobs.size}", Colors.successBg, Colors.success, Modifier.weight(1f))
            }
        }
        state.uiMessage?.let { message ->
            item {
                FeedbackBanner(message = message, onDismiss = viewModel::clearUiMessage)
            }
        }
        when (selectedTab) {
            "Requests" -> {
                item {
                    JobsSectionTitle("New Job Requests")
                }
                if (state.jobRequests.isEmpty()) {
                    item { EmptyCard("No pending requests.") }
                } else {
                    itemsIndexed(state.jobRequests, key = { _, job -> job.id }) { index, job ->
                        JobsRequestCard(
                            job = job,
                            actionsEnabled = !state.jobActionInProgress && !state.jobRefreshRequired,
                            statusLabel = if (index == 0) "New Request" else null,
                            statusColor = Colors.blue,
                            statusBackground = Colors.blueSoft,
                            onAccept = { viewModel.acceptJob(job.id, job) },
                            onReject = { viewModel.rejectJob(job.id) },
                        )
                    }
                }
                if (state.nextRequestOffset != null) item {
                    TextButton(onClick = viewModel::loadMoreRequests, enabled = !state.requestsLoading) {
                        Text(if (state.requestsLoading) "Loading..." else "Search more requests")
                    }
                }
            }
            "Active" -> {
                item { JobsSectionTitle("Active Jobs") }
                if (activeJobs.isEmpty()) item { EmptyCard("No active jobs.") }
                items(activeJobs) { job ->
                    ActiveJobCard(
                        job = job,
                        actionsEnabled = !state.jobActionInProgress && !state.jobRefreshRequired,
                        locationSharingEnabled = !state.isDebugSession,
                        otp = state.jobOtpInputs[job.id].orEmpty(),
                        errorMessage = state.authErrorMessage.takeIf { state.activeJobErrorId == job.id },
                        onOtpChange = { value -> viewModel.updateJobOtp(job.id, value) },
                        onAdvance = { viewModel.advanceJob(job.id) },
                        onRelease = { reason -> viewModel.releaseJob(job.id, reason) },
                        onShareLocation = { lat, lng -> viewModel.shareJobLocation(job.id, lat, lng) },
                    )
                }
                if (state.nextActiveOffset != null) item {
                    TextButton(onClick = viewModel::loadMoreActiveJobs, enabled = !state.activeJobsLoading) {
                        Text(if (state.activeJobsLoading) "Loading..." else "Load more active jobs")
                    }
                }
            }
            "Completed" -> {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        JobsSectionTitle("Completed Jobs", modifier = Modifier.weight(1f))
                        CompletedJobsFilter(selected = completedRange, onSelect = { completedRange = it })
                    }
                }
                if (filteredCompletedJobs.isEmpty()) item { EmptyCard("No completed jobs for ${completedRange.label.lowercase()}.") }
                items(filteredCompletedJobs) { job -> CompletedJobCard(job) }
                if (state.nextCompletedOffset != null) item {
                    TextButton(onClick = viewModel::loadMoreCompletedJobs, enabled = !state.historyLoading) {
                        Text(if (state.historyLoading) "Loading..." else "Load older jobs")
                    }
                }
            }
        }
    }
}

@Composable
private fun JobsTabBar(selected: String, onSelect: (String) -> Unit) {
    val tabs = listOf(
        Triple("Requests", Icons.Outlined.WorkOutline, "Requests"),
        Triple("Active", Icons.Outlined.Schedule, "Active"),
        Triple("Completed", Icons.Outlined.CheckCircle, "Completed"),
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Colors.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Row(modifier = Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { index, tab ->
                val isSelected = selected == tab.first
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(tab.first) },
                    color = if (isSelected) Colors.surfaceMuted else Color.Transparent,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 9.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(tab.second, contentDescription = null, tint = if (isSelected) Colors.action else Colors.muted, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tab.third, color = if (isSelected) Colors.action else Colors.muted, style = MaterialTheme.typography.titleMedium, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold)
                    }
                }
                if (index < tabs.lastIndex) {
                    Surface(modifier = Modifier.width(1.dp).height(28.dp), color = Colors.cardBorder) {}
                }
            }
        }
    }
}

@Composable
private fun JobsSummaryTile(
    icon: ImageVector,
    label: String,
    value: String,
    iconBackground: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.height(80.dp),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Colors.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(label, color = Colors.muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Clip)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(12.dp), color = iconBackground, modifier = Modifier.size(32.dp)) {
                    Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.padding(8.dp))
                }
                Text(value, color = iconColor, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun JobsRequestCard(
    job: PartnerJob,
    actionsEnabled: Boolean,
    statusLabel: String?,
    statusColor: Color,
    statusBackground: Color,
    onAccept: () -> Unit,
    onReject: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(126.dp),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Colors.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServiceArtwork(serviceName = job.serviceName, modifier = Modifier.size(56.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(job.serviceName, color = Colors.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                JobsDetailRow(Icons.Outlined.CalendarMonth, job.scheduledTime.asCompactTimeLabel())
                JobsDetailRow(Icons.Outlined.LocationOn, job.customerArea)
                JobsDetailRow(Icons.Outlined.Map, job.distanceLabel(), tint = Colors.success)
            }
            Column(
                modifier = Modifier
                    .width(128.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                statusLabel?.let { JobsStatusPill(it, statusBackground, statusColor) } ?: Spacer(Modifier.height(26.dp))
                Text("Estimated earning", color = Colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                Text(rupees(job.estimatedEarning), color = Colors.success, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onAccept,
                    enabled = actionsEnabled,
                    modifier = Modifier.weight(1f).height(28.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text("Accept", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onReject,
                    enabled = actionsEnabled,
                    modifier = Modifier.weight(1f).height(28.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFEF4444)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444)),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text("Reject", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
                }
            }
        }
    }
}

@Composable
private fun JobsDetailRow(icon: ImageVector, text: String, tint: Color = Colors.muted) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        Text(text, color = Colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun JobsStatusPill(text: String, background: Color, foreground: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = background) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = foreground,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun CompletedJobsFilter(selected: CompletedJobRange, onSelect: (CompletedJobRange) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            modifier = Modifier.clickable { expanded = true },
            color = Color.White,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Colors.cardBorder),
            shadowElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(selected.label, color = Colors.text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = Colors.muted, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            CompletedJobRange.entries.forEach { range ->
                DropdownMenuItem(
                    text = {
                        Text(
                            range.label,
                            color = if (range == selected) Colors.blue else Colors.text,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (range == selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(range)
                    },
                )
            }
        }
    }
}

@Composable
private fun JobsSectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        color = Colors.text,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        modifier = modifier,
    )
}

@Composable
private fun PartnerEarningsScreen(state: SevamPartnerUiState, viewModel: SevamAppViewModel) {
    val filteredJobs = viewModel.earningJobs().filter { it.status == JobStatus.COMPLETED }
    var range by remember { mutableStateOf(CompletedJobRange.TOTAL) }
    val visibleJobs = filterCompletedJobsByRange(filteredJobs, range)
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            ScreenHeader(
                title = "Earnings",
                subtitle = "Estimated earnings from completed jobs",
                notificationCount = state.notifications.count { it.readAt == null },
                onNotifications = { viewModel.selectProfileAction("Notifications") },
            )
        }
        state.authErrorMessage?.let { message -> item { ErrorText(message) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                EarningSummaryCard("Today (est.)", rupees(state.earnings.today), Icons.Outlined.Payments, Colors.successBg, Colors.success, Modifier.weight(1f))
                EarningSummaryCard("Week (est.)", rupees(state.earnings.weekly), Icons.Outlined.CalendarMonth, Colors.surfaceMuted, Colors.blue, Modifier.weight(1f))
                EarningSummaryCard("Total (est.)", rupees(state.earnings.total), Icons.Outlined.CreditCard, Colors.surfaceMuted, Colors.text, Modifier.weight(1f))
            }
        }
        item {
            Text("Estimates are not confirmed payouts.", color = Colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        state.uiMessage?.let { message ->
            item {
                FeedbackBanner(message = message, onDismiss = viewModel::clearUiMessage)
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Recent Earnings", color = Colors.text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                CompletedJobsFilter(selected = range, onSelect = { range = it })
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EarningsFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.selectedEarningsFilter == filter,
                        onClick = { viewModel.selectEarningsFilter(filter) },
                        label = { Text(filter.displayName()) },
                    )
                }
            }
        }
        if (visibleJobs.isEmpty()) {
            item { EmptyCard("No matching earnings for ${range.label.lowercase()}.") }
        } else {
            items(visibleJobs) { job ->
                EarningHistoryCard(job)
            }
        }
        if (state.nextCompletedOffset != null) item {
            TextButton(onClick = viewModel::loadMoreCompletedJobs, enabled = !state.historyLoading) {
                Text(if (state.historyLoading) "Loading..." else "Load older jobs")
            }
        }
    }
}

@Composable
private fun PartnerProfileScreen(state: SevamPartnerUiState, viewModel: SevamAppViewModel) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ProfileBlueHeader(
                state = state,
                onEditProfile = { viewModel.selectProfileAction("Edit profile") },
            )
        }
        state.authErrorMessage?.let { message ->
            item { Box(Modifier.padding(horizontal = 20.dp)) { ErrorText(message) } }
        }
        item {
            Box(Modifier.padding(horizontal = 20.dp)) {
                ProfileQuickActions(
                    onServices = { viewModel.selectProfileAction("Your services") },
                    onBank = { viewModel.selectProfileAction("Bank account details") },
                    onHelp = { viewModel.selectSupportCategory("Need help") },
                )
            }
        }
        state.uiMessage?.let { message ->
            item {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    FeedbackBanner(message = message, onDismiss = viewModel::clearUiMessage)
                }
            }
        }
        item {
            Box(Modifier.padding(horizontal = 20.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.White,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Colors.cardBorder),
                    shadowElevation = 0.dp,
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    ProfileMenuRow(Icons.Outlined.Person, "Personal Information", Colors.surfaceMuted, Colors.text) {
                        viewModel.selectProfileAction("Personal information")
                    }
                    ProfileDivider()
                    ProfileMenuRow(Icons.Outlined.Verified, "KYC Information", Colors.surfaceMuted, Colors.text) {
                        viewModel.selectProfileAction("KYC information")
                    }
                    ProfileDivider()
                    ProfileMenuRow(Icons.Outlined.CreditCard, "Bank details", Colors.surfaceMuted, Colors.text) {
                        viewModel.selectProfileAction("Bank information")
                    }
                    ProfileDivider()
                    ProfileMenuRow(Icons.Outlined.Description, "Documents", Colors.surfaceMuted, Colors.text) {
                        viewModel.selectProfileAction("Documents")
                    }
                    ProfileDivider()
                    ProfileMenuRow(Icons.Outlined.Notifications, "Notification Settings", Colors.surfaceMuted, Colors.text) {
                        viewModel.selectProfileAction("Notification settings")
                    }
                    ProfileDivider()
                    ProfileMenuRow(Icons.Outlined.SupportAgent, "Help & Support", Colors.surfaceMuted, Colors.text) {
                        viewModel.selectSupportCategory("Help & Support")
                    }
                    ProfileDivider()
                    ProfileMenuRow(Icons.Outlined.Delete, "Account closure", Colors.surfaceMuted, Colors.text) {
                        viewModel.selectProfileAction("Account closure")
                    }
                    }
                }
            }
        }
        item {
            Box(Modifier.padding(horizontal = 20.dp)) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = viewModel::logout),
                    color = Color(0xFFFFFBFB),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color(0xFFFFB4B4)),
                    shadowElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Spacer(Modifier.width(12.dp))
                        ProfileIconTile(Icons.AutoMirrored.Outlined.Logout, Color(0xFFFFEFEF), Color(0xFFEF4444))
                        Text("Logout", color = Color(0xFFEF1F1F), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = Color(0xFFEF1F1F), modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileEditorDialog(state: SevamPartnerUiState, viewModel: SevamAppViewModel) {
    val mode = state.profileEditor ?: return
    if (mode == "adminThread") return
    val title = when (mode) {
        "profile" -> "Edit profile"
        "services" -> "Your services"
        "notifications" -> "Notification settings"
        "inbox" -> "Notifications"
        "thread" -> "Support conversation"
        "kyc" -> "Identity documents"
        "support" -> "Contact support"
        "closure" -> "Account closure"
        else -> "Payout details"
    }
    AlertDialog(
        onDismissRequest = viewModel::closeProfileEditor,
        properties = androidx.compose.ui.window.DialogProperties(
            securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn,
        ),
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (mode) {
                    "closure" -> {
                        Text(if (state.closureStatus == "REQUESTED")
                            "Your partner account closure is awaiting review. You can cancel the request before review."
                        else if (state.closureStatus == "REVIEWED") "Your closure request has been reviewed. Contact support for details."
                        else "Request closure of your partner account. You must finish active jobs first. Your shared customer account is not deleted by this request.")
                    }
                    "thread" -> {
                        if (state.supportThreadLoading) Text("Loading conversation...")
                        state.supportThread?.let { thread ->
                            Text(thread.description, color = Colors.text)
                            if (thread.nextOffset != null) TextButton(onClick = viewModel::loadOlderSupportMessages,
                                enabled = !state.supportHistoryLoading) { Text("Load earlier messages") }
                            thread.messages.forEach { message ->
                                Text(if (message.sender == "SUPPORT") "Sevam support" else "You", fontWeight = FontWeight.SemiBold)
                                Text(message.body, color = Colors.muted)
                            }
                            if (thread.status != "CLOSED") {
                                OutlinedTextField(state.supportReply, viewModel::updateSupportReply, label = { Text("Your reply") })
                            }
                        }
                    }
                    "inbox" -> {
                        when {
                            state.inboxLoading -> Text("Loading notifications...")
                            state.notifications.isEmpty() && state.inboxError == null -> Text("No notifications yet.")
                            else -> state.notifications.forEach { notification ->
                                Column(
                                    modifier = Modifier.fillMaxWidth()
                                        .clickable(enabled = notification.readAt == null) { viewModel.readNotification(notification.id) }
                                        .padding(vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(notification.title, fontWeight = if (notification.readAt == null) FontWeight.Bold else FontWeight.Medium)
                                    Text(notification.body, color = Colors.muted)
                                    if (notification.readAt == null) Text("Unread", color = Colors.blue, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        state.inboxError?.let { message ->
                            ErrorText(message)
                            TextButton(onClick = { if (state.nextInboxOffset != null) viewModel.loadMoreInbox() else viewModel.refreshInbox() }) { Text("Retry") }
                        }
                        if (state.nextInboxOffset != null) TextButton(onClick = viewModel::loadMoreInbox,
                            enabled = !state.inboxLoadingMore && !state.inboxLoading) {
                            Text(if (state.inboxLoadingMore) "Loading..." else "Load older notifications")
                        }
                        TextButton(onClick = { viewModel.selectProfileAction("Notification settings") }) { Text("Notification settings") }
                    }
                    "profile" -> {
                        OutlinedTextField(state.profile.name, viewModel::updateProfileName, label = { Text("Full name") }, singleLine = true)
                        OutlinedTextField(state.profile.city, viewModel::updateProfileCity, label = { Text("City") }, singleLine = true)
                        OutlinedTextField(state.profile.area, viewModel::updateProfileArea, label = { Text("Area") }, singleLine = true)
                    }
                    "services" -> {
                        Text("Select the services you currently provide.", color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
                        val services = MockPartnerRepository.skillsByCategory[state.profile.category].orEmpty()
                        Text(state.profile.category ?: "Primary service", fontWeight = FontWeight.SemiBold)
                        FlowChips(services, state.workSetup.skills, viewModel::toggleSkill)
                        MockPartnerRepository.serviceCategories.filter { it != state.profile.category }.forEach { category ->
                            Text(category, fontWeight = FontWeight.SemiBold)
                            FlowChips(MockPartnerRepository.skillsByCategory[category].orEmpty(),
                                state.workSetup.additionalServices[category].orEmpty()) { skill ->
                                viewModel.toggleAdditionalSkill(category, skill)
                            }
                        }
                    }
                    "notifications" -> {
                        Text("Choose which account events the app should notify you about.", color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
                        DeviceNotificationSettings()
                        ToggleCard("New job requests", state.notificationPreferences.jobRequests) {
                            viewModel.setNotificationPreference("jobRequests", !state.notificationPreferences.jobRequests)
                        }
                        ToggleCard("Job status updates", state.notificationPreferences.jobUpdates) {
                            viewModel.setNotificationPreference("jobUpdates", !state.notificationPreferences.jobUpdates)
                        }
                        ToggleCard("Earnings and payouts", state.notificationPreferences.earnings) {
                            viewModel.setNotificationPreference("earnings", !state.notificationPreferences.earnings)
                        }
                        ToggleCard("Account and security", state.notificationPreferences.accountUpdates) {
                            viewModel.setNotificationPreference("accountUpdates", !state.notificationPreferences.accountUpdates)
                        }
                        ToggleCard("Offers and product updates", state.notificationPreferences.promotions) {
                            viewModel.setNotificationPreference("promotions", !state.notificationPreferences.promotions)
                        }
                    }
                    "kyc" -> {
                        Text("Your identity documents are stored in private Supabase storage.", color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
                        CompactInfoRow("Identity document", if (state.kyc.governmentIdUploaded) "Uploaded" else "Missing")
                        CompactInfoRow("Selfie", if (state.kyc.selfieUploaded) "Uploaded" else "Missing")
                        CompactInfoRow("Address proof", if (state.kyc.addressProofUploaded) "Uploaded" else "Missing")
                        CompactInfoRow("Verification", state.kyc.status.displayName())
                    }
                    "support" -> {
                        Text("Choose a topic and describe what happened. Your request will be sent privately to Sevam support.", color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
                        val supportLabels = mapOf(
                            "GENERAL" to "General",
                            "JOB" to "Jobs",
                            "PAYMENT" to "Payouts",
                            "ACCOUNT" to "Account",
                            "TECHNICAL" to "App issue",
                        )
                        FlowChips(
                            options = supportLabels.values.toList(),
                            selected = setOfNotNull(state.supportCategory?.let(supportLabels::get)),
                            onToggle = viewModel::updateSupportCategory,
                        )
                        OutlinedTextField(
                            value = state.supportSubject,
                            onValueChange = viewModel::updateSupportSubject,
                            label = { Text("Subject") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = state.supportDescription,
                            onValueChange = viewModel::updateSupportDescription,
                            label = { Text("How can we help?") },
                            minLines = 3,
                        )
                        if (state.supportTickets.isNotEmpty()) {
                            Text("Recent requests", fontWeight = FontWeight.SemiBold, color = Colors.text)
                            state.supportTickets.forEach { ticket ->
                                Surface(
                                    color = Color(0xFFF8FAFC),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Colors.cardBorder),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { viewModel.openSupportThread(ticket.id) }.padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(ticket.subject, fontWeight = FontWeight.Medium, color = Colors.text)
                                            Text(ticket.category.lowercase().replaceFirstChar(Char::uppercase), color = Colors.muted, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Text(ticket.status.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase), color = Colors.blue, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Text("Payout details must be verified before payment. Changes require verification.", color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
                        PayoutFields(state.payout, viewModel)
                    }
                }
                state.authErrorMessage?.let { ErrorText(it) }
            }
        },
        confirmButton = {
            if (mode == "closure") {
                if (state.closureStatus != "REVIEWED") TextButton(
                    onClick = { viewModel.updateClosureRequest(state.closureStatus == "REQUESTED") },
                    enabled = !state.isProfileSaving,
                ) { Text(if (state.closureStatus == "REQUESTED") "Cancel request" else "Request closure") }
            } else if (mode == "kyc" || mode == "inbox") {
                TextButton(onClick = viewModel::closeProfileEditor) { Text("Close") }
            } else if (mode == "thread") {
                TextButton(onClick = viewModel::sendSupportReply,
                    enabled = !state.supportThreadLoading && state.supportReply.isNotBlank() && state.supportThread?.status != "CLOSED") {
                    Text("Send reply")
                }
            } else if (mode == "support") {
                TextButton(onClick = viewModel::submitSupportTicket, enabled = !state.isSupportSubmitting) {
                    Text(if (state.isSupportSubmitting) "Sending..." else "Send request")
                }
            } else {
                TextButton(onClick = viewModel::saveProfileEditor, enabled = !state.isProfileSaving) {
                    Text(if (state.isProfileSaving) "Saving..." else "Save")
                }
            }
        },
        dismissButton = {
            if (mode != "kyc" && mode != "inbox") TextButton(onClick = viewModel::closeProfileEditor) { Text("Cancel") }
        },
    )
}

@Composable
private fun ScreenHeader(
    title: String,
    subtitle: String,
    notificationCount: Int?,
    onNotifications: () -> Unit,
) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Colors.text)
            Text(subtitle, color = Colors.muted, style = MaterialTheme.typography.titleMedium)
        }
        NotificationButton(onClick = onNotifications, count = notificationCount)
    }
}

@Composable
private fun MonthFilterButton(onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        color = Color.White,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Colors.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = Colors.text, modifier = Modifier.size(20.dp))
            Text("This Month", color = Colors.text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = Colors.text, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun WorkerScaffold(
    title: String,
    subtitle: String,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 28.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        if (title.isNotBlank() || subtitle.isNotBlank()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (title.isNotBlank()) {
                            Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Colors.text)
                        }
                        if (subtitle.isNotBlank()) {
                            Text(subtitle, color = Colors.muted, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Normal)
                        }
                    }
                    NotificationButton()
                }
            }
        }
        content()
    }
}

@Composable
private fun HeroStatusCard(state: SevamPartnerUiState, viewModel: SevamAppViewModel) {
    val green = Colors.success
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Colors.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Surface(shape = CircleShape, color = Colors.successBg, modifier = Modifier.size(38.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(shape = CircleShape, color = green.copy(alpha = 0.25f), modifier = Modifier.size(24.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Surface(shape = CircleShape, color = if (state.isOnline) green else Colors.muted, shadowElevation = 0.dp, modifier = Modifier.size(10.dp)) {}
                            }
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (state.isOnline) "You are Online" else "You are Offline", color = if (state.isOnline) Colors.successDark else Colors.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        if (state.isOnline) "Ready to receive jobs" else "Go online when you are ready",
                        color = Colors.muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Switch(
                    checked = state.isOnline,
                    onCheckedChange = { viewModel.toggleOnline() },
                    enabled = !state.availabilitySaving && !state.availabilityRefreshRequired && !state.isRefreshingPartnerData,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = green,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0xFFD1D5DB),
                        checkedBorderColor = green,
                        uncheckedBorderColor = Color(0xFFD1D5DB),
                    ),
                )
            }
        }
    }
}

@Composable
private fun MetricGrid(state: SevamPartnerUiState) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        HomeMetricTile(Icons.Outlined.Payments, "Today (est.)", rupees(state.earnings.today), Colors.surfaceMuted, Colors.success, Modifier.weight(1f))
        HomeMetricTile(Icons.Outlined.WorkOutline, "Today's Jobs", "${state.earnings.todayJobs}", Colors.surfaceMuted, Colors.blue, Modifier.weight(1f))
        HomeMetricTile(Icons.Outlined.Star, "Rating", state.profile.rating?.toString() ?: "Not rated", Colors.surfaceMuted, Colors.gold, Modifier.weight(1f))
    }
}

@Composable
private fun JobRequestCard(job: PartnerJob, onAccept: () -> Unit, onReject: () -> Unit) {
    PartnerCard(contentPadding = 16.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                JobIconBubble(job.serviceName)
                StatusPill(if (job.distanceKm in 0.0..3.0) "Nearby" else "New", Colors.blueSoft, Colors.blue)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(job.serviceName.shortServiceName(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Colors.text, modifier = Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Estimated Earning", color = Colors.muted, style = MaterialTheme.typography.bodySmall)
                        Text(rupees(job.estimatedEarning), fontWeight = FontWeight.Bold, color = Colors.success, style = MaterialTheme.typography.headlineSmall)
                    }
                }
                InfoRow(Icons.Outlined.CalendarMonth, job.scheduledTime.asCompactTimeLabel())
                InfoRow(Icons.Outlined.LocationOn, job.customerArea)
                InfoRow(Icons.Outlined.Map, job.distanceLabel())
            }
        }
        HorizontalDivider(color = Colors.border)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onReject,
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Colors.border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Colors.text),
            ) {
                Text("Reject")
            }
            PrimaryAction("Accept Job", modifier = Modifier.weight(1f), onClick = onAccept)
        }
    }
}

@Composable
private fun ActiveJobCard(
    job: PartnerJob,
    actionsEnabled: Boolean,
    locationSharingEnabled: Boolean,
    otp: String,
    errorMessage: String?,
    onOtpChange: (String) -> Unit,
    onAdvance: () -> Unit,
    onRelease: (String) -> Unit,
    onShareLocation: (Double, Double) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var locating by remember(job.id) { mutableStateOf(false) }
    var locationError by remember(job.id) { mutableStateOf<String?>(null) }
    val locationRequest = remember(job.id) { androidx.compose.runtime.mutableStateOf<kotlinx.coroutines.Job?>(null) }
    DisposableEffect(lifecycle, job.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) locationRequest.value?.cancel()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            locationRequest.value?.cancel()
        }
    }
    fun shareLocation() {
        if (locating || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        locating = true
        locationError = null
        locationRequest.value = scope.launch {
            try {
                val location = com.sevam.customer.location.currentLocation(context)
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    if (location == null) locationError = "Location unavailable. Check device location settings."
                    else onShareLocation(location.latitude, location.longitude)
                }
            } finally {
                locating = false
            }
        }
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        if (permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true || permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) shareLocation()
        else locationError = "Location permission is required to share your location."
    }
    var releaseOpen by remember(job.id) { mutableStateOf(false) }
    var releaseReason by remember(job.id) { mutableStateOf<String?>(null) }
    if (releaseOpen) AlertDialog(
        onDismissRequest = { releaseOpen = false },
        title = { Text("Release job?") },
        text = { Column {
            Text("The job will return to the request pool. You cannot accept it again.")
            listOf("UNAVAILABLE" to "Unavailable", "TRAVEL_ISSUE" to "Travel issue",
                "SERVICE_MISMATCH" to "Service mismatch", "OTHER" to "Other").forEach { (value, label) ->
                TextButton(onClick = { releaseReason = value }) { Text(if (releaseReason == value) "Selected: $label" else label) }
            }
        } },
        confirmButton = { TextButton(onClick = { releaseReason?.let(onRelease); releaseOpen = false; releaseReason = null },
            enabled = releaseReason != null && actionsEnabled) { Text("Release job") } },
        dismissButton = { TextButton(onClick = { releaseOpen = false }) { Text("Keep job") } },
    )
    PartnerCard(contentPadding = 20.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            JobIconBubble(job.serviceName)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(job.status.displayName(), Colors.infoBg, Colors.info)
                Text(job.serviceName.shortServiceName(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Colors.text)
                Text(job.customerName, color = Colors.muted)
                InfoRow(Icons.Outlined.LocationOn, job.fullAddress)
                InfoRow(Icons.Outlined.CalendarMonth, job.scheduledTime.asCompactTimeLabel())
            }
            Text(rupees(job.estimatedEarning), fontWeight = FontWeight.Bold, color = Colors.success, style = MaterialTheme.typography.titleLarge)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${job.customerPhone}"))) },
                enabled = job.customerPhone.isNotBlank(),
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Colors.border),
            ) {
                Icon(Icons.Outlined.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(if (job.customerPhone.isBlank()) " Contact N/A" else " Call")
            }
            OutlinedButton(
                onClick = {
                    val destination = Uri.parse("geo:0,0?q=${Uri.encode(job.fullAddress)}")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, destination)) }
                },
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Colors.border),
            ) {
                Icon(Icons.Outlined.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(" Map")
            }
        }
        if (job.status == JobStatus.ARRIVED || job.status == JobStatus.STARTED) {
            OutlinedTextField(
                value = otp,
                onValueChange = onOtpChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (job.status == JobStatus.ARRIVED) "Customer start OTP" else "Customer completion OTP") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
            )
            Text(
                if (job.status == JobStatus.ARRIVED) {
                    "Ask the customer for the start OTP before beginning work."
                } else {
                    "Ask the customer for the completion OTP after the job is done."
                },
                color = Colors.warning,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (locationSharingEnabled && job.status in setOf(JobStatus.ON_THE_WAY, JobStatus.ARRIVED, JobStatus.STARTED)) {
            OutlinedButton(onClick = {
                if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) shareLocation()
                else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            }, enabled = actionsEnabled && !locating) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(if (locating) " Getting location..." else " Share current location")
            }
            locationError?.let { ErrorText(it) }
        }
        errorMessage?.let { ErrorText(it) }
        PrimaryAction(nextJobAction(job.status), enabled = actionsEnabled, onClick = onAdvance)
        if (job.status in setOf(JobStatus.ACCEPTED, JobStatus.ON_THE_WAY, JobStatus.ARRIVED)) {
            TextButton(onClick = { releaseReason = null; releaseOpen = true }, enabled = actionsEnabled) { Text("Release job") }
        }
    }
}

@Composable
private fun CompletedJobCard(job: PartnerJob) {
    PartnerCard(contentPadding = 20.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            JobIconBubble(job.serviceName)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill("Completed", Colors.successBg, Colors.success)
                Text(job.serviceName.shortServiceName(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Colors.text)
                Text(job.customerArea, color = Colors.muted)
                if (job.completedAt.isNotBlank()) Text(job.completedAt.asCompactTimeLabel(), color = Colors.muted)
            }
            Text(rupees(job.estimatedEarning), fontWeight = FontWeight.Bold, color = Colors.text, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun PayoutHistoryCard(job: PartnerJob) {
    PartnerCard {
        Text(job.serviceName, fontWeight = FontWeight.SemiBold)
        InfoList(
            listOf(
                "Job price" to rupees(job.customerPaid),
                "Estimated fee" to rupees(job.sevamFee),
                "Estimated earning" to rupees(job.estimatedEarning),
            ),
        )
    }
}

@Composable
private fun HomePartnerHeader(state: SevamPartnerUiState, viewModel: SevamAppViewModel, onNotifications: () -> Unit) {
    val green = Colors.successLight
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0xFF075CE8),
                        0.68f to Color(0xFF1778F5),
                        0.86f to Color(0xFF4F9BEF),
                        0.97f to Color(0xFFE6EEF7),
                        1.00f to Color.White,
                    ),
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp, bottom = 24.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Avatar(label = state.profile.photoLabel, size = 80.dp)
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(displayName(state.profile.name), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.profile.category ?: "Partner", color = Color.White.copy(alpha = 0.86f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(modifier = Modifier.clickable(onClick = onNotifications)) {
                    Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.16f)) {
                        Icon(Icons.Outlined.Notifications, contentDescription = "Notifications", tint = Color.White, modifier = Modifier.padding(12.dp).size(24.dp))
                    }
                    if (state.notifications.any { it.readAt == null }) {
                        Surface(shape = CircleShape, color = Color(0xFFFF3B4F), modifier = Modifier.align(Alignment.TopEnd).size(12.dp)) {}
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.18f), modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(shape = CircleShape, color = if (state.isOnline) green else Color.White.copy(alpha = 0.62f), modifier = Modifier.size(16.dp)) {}
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (state.isOnline) "You are Online" else "You are Offline", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (state.isOnline) "Ready to receive jobs" else "Go online when you are ready", color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.bodyLarge)
                }
                Switch(
                    checked = state.isOnline,
                    onCheckedChange = { viewModel.toggleOnline() },
                    enabled = !state.availabilitySaving && !state.availabilityRefreshRequired && !state.isRefreshingPartnerData,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = green,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color.White.copy(alpha = 0.35f),
                        checkedBorderColor = Color.Transparent,
                        uncheckedBorderColor = Color.White.copy(alpha = 0.35f),
                    ),
                )
            }
        }
    }
}

@Composable
private fun NotificationButton(onClick: () -> Unit = {}, count: Int? = null) {
    Box(modifier = Modifier.clickable(onClick = onClick)) {
        Surface(shape = CircleShape, color = Color.White, shadowElevation = 0.dp) {
            Icon(Icons.Outlined.Notifications, contentDescription = "Notifications", tint = Colors.text, modifier = Modifier.padding(12.dp).size(24.dp))
        }
        if (count != null && count > 0) Surface(shape = CircleShape, color = Color(0xFFFF3B4F), modifier = Modifier.align(Alignment.TopEnd).size(22.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text("$count", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HomeMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    iconBackground: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.height(92.dp),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Colors.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(label, color = Colors.muted, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeMetricIcon(icon, iconBackground, iconColor)
                Text(value, color = if (iconColor == Colors.success) Colors.success else Colors.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun HomeMetricIcon(icon: ImageVector, background: Color, foreground: Color) {
    Surface(shape = RoundedCornerShape(12.dp), color = background, modifier = Modifier.size(34.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun HomeServicesSection(category: String?, additionalCategories: Set<String>, onAddService: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("YOUR SERVICES", color = Colors.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            items(listOfNotNull(category) + additionalCategories.toList()) { category -> Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(shape = CircleShape, color = Color(0xFFEAF7FB), shadowElevation = 0.dp, border = BorderStroke(1.dp, Color(0xFFCFEAF2)), modifier = Modifier.size(56.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            categoryIcon(category),
                            contentDescription = null,
                            tint = Color(0xFF197E91),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Text(if (category == "Plumber") "Plumbing" else category, color = Colors.text, style = MaterialTheme.typography.bodyMedium)
            } }
            item { Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    shadowElevation = 0.dp,
                    border = BorderStroke(1.dp, Color(0xFFCFEAF2)),
                    modifier = Modifier.size(56.dp).clickable(onClick = onAddService),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = "Add service",
                            tint = Color(0xFF197E91),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            } }
        }
    }
}

@Composable
private fun HomeSectionHeader(title: String, action: String?, onAction: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        JobsSectionTitle(title)
        action?.let {
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)) {
                Text(it, color = Colors.blue, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun HomeActiveJobCard(job: PartnerJob, onViewJob: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Colors.cardBorder),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServiceArtwork(serviceName = job.serviceName, modifier = Modifier.size(54.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(job.serviceName, color = Colors.text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                HomeDetailRow(Icons.Outlined.Person, job.customerName)
                HomeDetailRow(Icons.Outlined.LocationOn, job.customerArea)
                HomeDetailRow(Icons.Outlined.Schedule, "Started at ${job.scheduledTime.asHomeTime()}", tint = Colors.success)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(if (job.status == JobStatus.STARTED) "In Progress" else job.status.displayName(), Colors.blueSoft, Colors.blue)
                OutlinedButton(
                    onClick = onViewJob,
                    modifier = Modifier.width(92.dp).height(38.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Colors.action),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Colors.action),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text("View Job", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun HomeJobRequestCard(job: PartnerJob, actionsEnabled: Boolean, onAccept: () -> Unit, onReject: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Colors.cardBorder),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServiceArtwork(serviceName = job.serviceName, modifier = Modifier.size(64.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(job.serviceName.shortServiceName(), color = Colors.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                HomeDetailRow(Icons.Outlined.CalendarMonth, job.scheduledTime.asCompactTimeLabel())
                HomeDetailRow(Icons.Outlined.LocationOn, job.customerArea)
                HomeDetailRow(Icons.Outlined.Map, job.distanceLabel(), tint = Colors.success)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Estimated earning", color = Colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                Text(rupees(job.estimatedEarning), color = Colors.success, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Button(
                    onClick = onAccept,
                    enabled = actionsEnabled,
                    modifier = Modifier.width(104.dp).height(36.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text("Accept", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onReject,
                    enabled = actionsEnabled,
                    modifier = Modifier.width(104.dp).height(36.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFEF4444)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444)),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text("Reject", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun HomeSupportCard(onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Colors.cardBorder),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(shape = RoundedCornerShape(14.dp), color = Colors.surfaceMuted, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Outlined.SupportAgent, contentDescription = null, tint = Colors.text, modifier = Modifier.padding(12.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Need Help?", color = Colors.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Contact Sevam Support", color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = Colors.muted)
        }
    }
}

@Composable
private fun HomeDetailRow(icon: ImageVector, text: String, tint: Color = Colors.muted) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        Text(text, color = Colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ServiceArtwork(serviceName: String, modifier: Modifier = Modifier) {
    val background = when {
        serviceName.contains("drain", ignoreCase = true) -> Brush.verticalGradient(listOf(Color(0xFFE8F3FF), Color(0xFFF8FBFF)))
        serviceName.contains("leak", ignoreCase = true) || serviceName.contains("pipe", ignoreCase = true) -> Brush.verticalGradient(listOf(Color(0xFFE9F7F2), Color(0xFFF8FCFA)))
        else -> Brush.verticalGradient(listOf(Color(0xFFEAF1FF), Color(0xFFF9FBFF)))
    }
    val foreground = when {
        serviceName.contains("drain", ignoreCase = true) -> Color(0xFF2563EB)
        serviceName.contains("leak", ignoreCase = true) || serviceName.contains("pipe", ignoreCase = true) -> Color(0xFF0F8A43)
        else -> Colors.action
    }
    Surface(shape = RoundedCornerShape(14.dp), color = Color.Transparent, modifier = modifier, border = BorderStroke(1.dp, Colors.cardBorder)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(background),
            contentAlignment = Alignment.Center,
        ) {
            Icon(serviceIcon(serviceName), contentDescription = null, tint = foreground, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun HomeRecentJobCard(job: PartnerJob) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Colors.border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            JobIconBubble(job.serviceName)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(job.homeRecentTitle(), color = Colors.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(job.customerArea, color = Colors.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(rupees(job.estimatedEarning), color = Colors.success, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                StatusPill(
                    if (job.status == JobStatus.COMPLETED) "Completed" else job.status.displayName(),
                    if (job.status == JobStatus.COMPLETED) Color(0xFFD8F7DF) else Colors.warningBg,
                    if (job.status == JobStatus.COMPLETED) Color(0xFF166534) else Colors.warning,
                )
            }
        }
    }
}

@Composable
private fun SegmentedTabs(tabs: List<String>, selected: String, onSelect: (String) -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, Colors.border), shadowElevation = 0.dp) {
        Row(modifier = Modifier.fillMaxWidth()) {
            tabs.forEach { tab ->
                val isSelected = selected == tab
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(tab) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) Colors.blue else Color.Transparent,
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tab, color = if (isSelected) Color.White else Colors.muted, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    icon: ImageVector,
    label: String,
    value: String,
    iconBackground: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
) {
    PartnerCard(modifier = modifier, contentPadding = 12.dp) {
        IconTile(icon, iconBackground, iconColor)
        Text(label, color = Colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = Colors.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EarningSummaryCard(
    label: String,
    value: String,
    icon: ImageVector,
    iconBackground: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
    caption: String? = null,
) {
    Surface(
        modifier = modifier.height(126.dp),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Colors.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            CompactIconTile(icon, iconBackground, iconColor)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(label, color = Colors.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(value, color = Colors.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                caption?.let {
                    Text(it, color = Colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun EarningHistoryCard(job: PartnerJob) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Colors.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp),
        ) {
            ServiceArtwork(serviceName = job.serviceName, modifier = Modifier.size(58.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(job.serviceName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                InfoRow(Icons.Outlined.CalendarMonth, job.completedAt.ifBlank { job.scheduledTime }.asEarningDateTimeLabel())
                InfoRow(Icons.Outlined.LocationOn, job.customerArea)
                Text(job.settlementStatus ?: "Payment status unavailable", color = Colors.muted, style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(rupees(job.estimatedEarning), color = Colors.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (job.status == JobStatus.COMPLETED) {
                    Surface(shape = RoundedCornerShape(999.dp), color = Colors.successBg, border = BorderStroke(1.dp, Colors.cardBorder)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Colors.success, modifier = Modifier.size(16.dp))
                            Text("Completed", color = Colors.success, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileHeroCard(state: SevamPartnerUiState) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Colors.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Avatar(label = state.profile.photoLabel, size = 64.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(displayName(state.profile.name), color = Colors.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(state.profile.category ?: "Partner", color = Colors.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ProfileBlueHeader(state: SevamPartnerUiState, onEditProfile: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0xFF075CE8),
                        0.48f to Color(0xFF1778F5),
                        0.72f to Color(0xFF75ACE6),
                        0.90f to Color(0xFFE6EEF7),
                        1.00f to Color.White,
                    ),
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 24.dp, bottom = 52.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Avatar(label = state.profile.photoLabel, size = 84.dp)
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(displayName(state.profile.name), color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(state.profile.phone.ifBlank { "Phone number unavailable" }, color = Color.White.copy(alpha = 0.84f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
            Row(
                modifier = Modifier
                    .clickable(onClick = onEditProfile)
                    .padding(start = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = null, tint = Color.White.copy(alpha = 0.82f), modifier = Modifier.size(16.dp))
                Text("Edit profile", color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ProfileQuickActions(onServices: () -> Unit, onBank: () -> Unit, onHelp: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        ProfileQuickActionCard(
            icon = Icons.Outlined.Plumbing,
            label = "Your services",
            onClick = onServices,
            modifier = Modifier.weight(1f),
        )
        ProfileQuickActionCard(
            icon = Icons.Outlined.CreditCard,
            label = "Payout details",
            onClick = onBank,
            modifier = Modifier.weight(1f),
        )
        ProfileQuickActionCard(
            icon = Icons.Outlined.SupportAgent,
            label = "Need help",
            onClick = onHelp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ProfileQuickActionCard(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .height(104.dp)
            .clickable(onClick = onClick),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Colors.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Colors.text, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(8.dp))
            Text(label, color = Colors.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ProfileStats(state: SevamPartnerUiState) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        ProfileStat(Icons.Outlined.WorkOutline, "${state.profile.completedJobs}", "Jobs Completed", Colors.surfaceMuted, Colors.text, Modifier.weight(1f))
        ProfileStat(Icons.Outlined.CreditCard, "\u20B924,860", "Total Earnings", Colors.surfaceMuted, Colors.text, Modifier.weight(1f))
        ProfileStat(Icons.Outlined.Star, state.profile.rating?.toString() ?: "Not rated", "Rating", Colors.surfaceMuted, Colors.gold, Modifier.weight(1f))
    }
}

@Composable
private fun ProfileStat(icon: ImageVector, value: String, label: String, iconBackground: Color, iconColor: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.height(88.dp),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Colors.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(label, color = Colors.muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(10.dp), color = iconBackground, modifier = Modifier.size(30.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(18.dp))
                    }
                }
                Text(value, color = iconColor, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ProfileMenuRow(
    icon: ImageVector,
    title: String,
    iconBackground: Color,
    iconColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProfileIconTile(icon, iconBackground, iconColor)
        Text(title, color = Colors.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = Colors.muted, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun ProfileDivider() {
    HorizontalDivider(color = Colors.border, modifier = Modifier.padding(start = 62.dp))
}

@Composable
private fun IconTile(icon: ImageVector, background: Color, foreground: Color) {
    Surface(shape = RoundedCornerShape(12.dp), color = background, modifier = Modifier.size(50.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(25.dp))
        }
    }
}

@Composable
private fun CompactIconTile(icon: ImageVector, background: Color, foreground: Color) {
    Surface(shape = RoundedCornerShape(9.dp), color = background, modifier = Modifier.size(34.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun ProfileIconTile(icon: ImageVector, background: Color, foreground: Color) {
    Surface(shape = RoundedCornerShape(12.dp), color = background, modifier = Modifier.size(42.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(23.dp))
        }
    }
}

@Composable
private fun JobIconBubble(serviceName: String) {
    val icon = serviceIcon(serviceName)
    IconTile(
        icon = icon,
        background = Colors.surfaceMuted,
        foreground = Colors.text,
    )
}

@Composable
private fun VerticalDivider() {
    Surface(modifier = Modifier.width(1.dp).height(92.dp), color = Colors.border) {}
}

@Composable
private fun PartnerCard(
    modifier: Modifier = Modifier,
    colors: androidx.compose.material3.CardColors = CardDefaults.cardColors(containerColor = Color.White),
    contentColor: Color = Color.Unspecified,
    contentPadding: androidx.compose.ui.unit.Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.containerColor,
        contentColor = contentColor,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Colors.border),
    ) {
        Column(modifier = Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun StepProgress(current: OnboardingStep) {
    val steps = listOf(
        OnboardingStep.BASIC_PROFILE,
        OnboardingStep.KYC,
        OnboardingStep.SERVICE_CATEGORY,
        OnboardingStep.WORK_SETUP,
        OnboardingStep.PAYOUT,
        OnboardingStep.ADMIN_REVIEW,
    )
    val currentIndex = steps.indexOf(current).coerceAtLeast(0)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        steps.forEachIndexed { index, _ ->
            Surface(
                modifier = Modifier.weight(1f).height(5.dp),
                shape = RoundedCornerShape(999.dp),
                color = if (index <= currentIndex) Colors.blue else Color(0xFFE2E8F0),
            ) {}
        }
    }
}

@Composable
private fun PrimaryAction(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Colors.blue),
    ) {
        Text(text, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SmallMetric(label: String, value: String, modifier: Modifier = Modifier) {
    PartnerCard(modifier = modifier) {
        Text(label, color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable
private fun FlowChips(options: List<String>, selected: Set<String>, onToggle: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { option ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onToggle(option) },
                        shape = RoundedCornerShape(999.dp),
                        color = if (option in selected) Colors.blueSoft else Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, if (option in selected) Colors.blue else Color(0xFFE2E8F0)),
                    ) {
                        Text(option, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), color = if (option in selected) Colors.blue else Color(0xFF334155))
                    }
                }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun UploadRow(label: String, uploaded: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (uploaded) Colors.successBg else Color(0xFFF8FAFC),
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
        border = BorderStroke(1.dp, if (uploaded) Color(0xFFBBF7D0) else Color(0xFFE2E8F0)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Description, contentDescription = null, tint = if (uploaded) Colors.success else Color(0xFF64748B))
                Text(label, fontWeight = FontWeight.SemiBold)
            }
            Text(if (uploaded) "Added" else "Tap to add", color = if (uploaded) Colors.success else Colors.blue, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CompactInfoRow(label: String, value: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFF8FAFC),
        border = BorderStroke(1.dp, Colors.border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
            Text(value, color = Colors.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ToggleCard(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFFF8FAFC),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, fontWeight = FontWeight.SemiBold)
            Icon(if (selected) Icons.Outlined.ToggleOn else Icons.Outlined.ToggleOff, contentDescription = null, tint = if (selected) Colors.blue else Color(0xFF94A3B8))
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Colors.text)
        subtitle?.let { Text(it, color = Colors.muted, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun ReviewBanner() {
    PartnerCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.PendingActions, contentDescription = null, tint = Colors.warning)
            Column {
                Text("Profile under review", fontWeight = FontWeight.SemiBold)
                Text("You can explore the app, but real jobs unlock after admin approval.", color = Color(0xFF64748B), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun FeedbackBanner(message: String, onDismiss: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Colors.successBg,
        border = BorderStroke(1.dp, Color(0xFFBBF7D0)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Colors.success, modifier = Modifier.size(20.dp))
            Text(message, color = Colors.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = onDismiss) {
                Text("Dismiss", color = Colors.success, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun EmptyCard(message: String) {
    PartnerCard {
        Text(message, color = Color(0xFF64748B))
    }
}

@Composable
private fun InfoList(items: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { (label, value) ->
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(label, color = Color(0xFF64748B))
                Text(value, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = Color.White,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = Colors.blue)
            Text(label, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = Color(0xFF94A3B8))
        }
    }
}

@Composable
private fun InfoRow(icon: ImageVector, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = Colors.muted, modifier = Modifier.size(18.dp))
        Text(text, color = Colors.muted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun StatusPill(text: String, background: Color, foreground: Color) {
    Surface(shape = RoundedCornerShape(999.dp), color = background) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = foreground,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun Avatar(label: String, size: androidx.compose.ui.unit.Dp = 48.dp) {
    Surface(shape = CircleShape, color = Colors.surfaceMuted, shadowElevation = 0.dp, modifier = Modifier.size(size), border = BorderStroke(1.dp, Colors.cardBorder)) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label.ifBlank { "S" }.take(1),
                color = Colors.action,
                fontWeight = FontWeight.Bold,
                style = if (size > 60.dp) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun BrandMark() {
    Surface(shape = CircleShape, color = Colors.orange, shadowElevation = 0.dp) {
        Text(
            "S",
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun TrustRow(text: String, icon: ImageVector) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(14.dp), color = Colors.blueSoft) {
            Icon(icon, contentDescription = null, tint = Colors.blue, modifier = Modifier.padding(10.dp).size(20.dp))
        }
        Text(text, color = Color(0xFF475569), fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ErrorText(message: String) {
    Text(message, color = Color(0xFFDC2626), style = MaterialTheme.typography.bodySmall)
}

private fun stepSubtitle(step: OnboardingStep): String {
    return when (step) {
        OnboardingStep.BASIC_PROFILE -> "Start with your basic details."
        OnboardingStep.KYC -> "Verify your identity and address."
        OnboardingStep.SERVICE_CATEGORY -> "Choose the type of work you provide."
        OnboardingStep.WORK_SETUP -> "Add skills, experience, tools, and availability."
        OnboardingStep.PAYOUT -> "Add payout details for worker earnings."
        OnboardingStep.ADMIN_REVIEW -> "Wait for Sevam admin approval."
        OnboardingStep.APPROVED -> "You are ready to receive jobs."
    }
}

private fun onboardingStepNumber(step: OnboardingStep): Int {
    return when (step) {
        OnboardingStep.BASIC_PROFILE -> 1
        OnboardingStep.KYC -> 2
        OnboardingStep.SERVICE_CATEGORY -> 3
        OnboardingStep.WORK_SETUP -> 4
        OnboardingStep.PAYOUT -> 5
        OnboardingStep.ADMIN_REVIEW,
        OnboardingStep.APPROVED -> 6
    }
}

private fun nextJobAction(status: JobStatus): String {
    return when (status) {
        JobStatus.ACCEPTED -> "Mark On the Way"
        JobStatus.ON_THE_WAY -> "Mark Arrived"
        JobStatus.ARRIVED -> "Start Job with OTP"
        JobStatus.STARTED -> "Complete Job with OTP"
        else -> "Done"
    }
}

@Composable
private fun CategoryArtwork(category: String, modifier: Modifier = Modifier) {
    val photoRes = categoryPhotoRes(category)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Colors.surfaceMuted,
        border = BorderStroke(1.dp, Colors.cardBorder),
    ) {
        if (photoRes != null) {
            Image(
                painter = painterResource(photoRes),
                contentDescription = category,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0xFFF8FAFC), Color(0xFFEFF5FF)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(categoryIcon(category), contentDescription = null, tint = Colors.blue, modifier = Modifier.size(30.dp))
            }
        }
    }
}

private fun categoryPhotoRes(category: String): Int? {
    return when (category) {
        "Electrician" -> R.drawable.category_electrician
        "Haircut/Grooming" -> R.drawable.category_grooming
        "Carpentry" -> R.drawable.category_carpentry
        "Plumber" -> R.drawable.category_plumber
        "House Help" -> R.drawable.category_house_help
        "House Cooking" -> R.drawable.category_house_cooking
        "Labour" -> R.drawable.category_labour
        "Miscellaneous" -> R.drawable.category_miscellaneous
        "Appliance Repair" -> R.drawable.category_appliance_repair
        "Pest Control" -> R.drawable.category_pest_control
        else -> null
    }
}

private fun categoryIcon(category: String): ImageVector {
    return when (category) {
        "Labour" -> Icons.Outlined.Engineering
        "Plumber" -> Icons.Outlined.Plumbing
        "Electrician" -> Icons.Outlined.ElectricalServices
        "House Help" -> Icons.Outlined.CleaningServices
        "House Cooking" -> Icons.Outlined.Restaurant
        "Haircut/Grooming" -> Icons.Outlined.ContentCut
        "Carpentry" -> Icons.Outlined.Chair
        "Miscellaneous" -> Icons.Outlined.WorkOutline
        "Appliance Repair" -> Icons.Outlined.Build
        "Pest Control" -> Icons.Outlined.PestControl
        else -> Icons.Outlined.WorkOutline
    }
}

private fun serviceIcon(serviceName: String): ImageVector {
    val name = serviceName.lowercase()
    return when {
        listOf("pest", "cockroach", "ant control", "bed bug").any { it in name } -> Icons.Outlined.PestControl
        "washing machine" in name || "laundry" in name -> Icons.Outlined.LocalLaundryService
        "ac service" in name || "refrigerator" in name -> Icons.Outlined.AcUnit
        "microwave" in name || "ro repair" in name -> Icons.Outlined.Build
        "errand" in name -> Icons.Outlined.ShoppingBasket
        "mcb" in name || "wiring" in name -> Icons.Outlined.ElectricalServices
        "vegetarian" in name || "indian" in name -> Icons.Outlined.Restaurant
        "facial" in name || "waxing" in name || "mehendi" in name -> Icons.Outlined.ContentCut
        "furniture" in name || "cabinet" in name -> Icons.Outlined.Chair
        "custom service" in name || "general home assistance" in name -> Icons.Outlined.Tune
        listOf("plumb", "tap", "faucet", "pipe", "leak", "drain", "toilet", "flush", "shower", "sink")
            .any { serviceName.contains(it, ignoreCase = true) } -> Icons.Outlined.Plumbing
        serviceName.contains("carpentr", ignoreCase = true) ||
            serviceName.contains("furniture", ignoreCase = true) ||
            serviceName.contains("cabinet", ignoreCase = true) -> Icons.Outlined.Build
        serviceName.contains("electric", ignoreCase = true) ||
            serviceName.contains("switch", ignoreCase = true) ||
            serviceName.contains("fan", ignoreCase = true) -> Icons.Outlined.ElectricalServices
        serviceName.contains("clean", ignoreCase = true) -> Icons.Outlined.CleaningServices
        serviceName.contains("cook", ignoreCase = true) ||
            serviceName.contains("kitchen", ignoreCase = true) -> Icons.Outlined.Restaurant
        serviceName.contains("hair", ignoreCase = true) ||
            serviceName.contains("groom", ignoreCase = true) -> Icons.Outlined.ContentCut
        serviceName.contains("labour", ignoreCase = true) ||
            serviceName.contains("assist", ignoreCase = true) -> Icons.Outlined.Engineering
        else -> Icons.Outlined.Build
    }
}

private fun KycStatus.displayName(): String {
    return when (this) {
        KycStatus.NOT_STARTED -> "Not Started"
        KycStatus.SUBMITTED -> "Submitted"
        KycStatus.UNDER_REVIEW -> "Under Review"
        KycStatus.VERIFIED -> "Verified"
        KycStatus.REJECTED -> "Rejected"
    }
}

private fun ApprovalStatus.displayName(): String {
    return when (this) {
        ApprovalStatus.NOT_SUBMITTED -> "Not Submitted"
        ApprovalStatus.UNDER_REVIEW -> "Under Review"
        ApprovalStatus.APPROVED -> "Approved"
        ApprovalStatus.REJECTED -> "Rejected"
    }
}

private fun JobStatus.displayName(): String {
    return when (this) {
        JobStatus.REQUESTED -> "Requested"
        JobStatus.ACCEPTED -> "Accepted"
        JobStatus.ON_THE_WAY -> "On the Way"
        JobStatus.ARRIVED -> "Arrived"
        JobStatus.STARTED -> "Started"
        JobStatus.COMPLETED -> "Completed"
        JobStatus.REJECTED -> "Rejected"
    }
}

private fun EarningsFilter.displayName(): String {
    return when (this) {
        EarningsFilter.ALL -> "All"
        EarningsFilter.PAID -> "Paid"
        EarningsFilter.PENDING -> "Not settled"
    }
}

private fun displayName(name: String): String {
    return name.ifBlank { "Partner" }.replace("%20", " ")
}

private fun String.shortServiceName(): String {
    return replace("Leak ", "")
        .replace("Bathroom Tap", "Tap")
        .replace("Assistance", "")
        .trim()
}

private fun PartnerJob.distanceLabel(): String =
    if (distanceKm >= 0.0) "${"%.1f".format(distanceKm)} km away" else "Nearby"

private fun PartnerJob.homeRecentTitle(): String {
    val customerParts = customerName.split(" ").filter { it.isNotBlank() }
    val shortCustomer = if (customerParts.size >= 2) {
        "${customerParts.first()} ${customerParts.last().take(1)}."
    } else {
        customerName
    }
    return "${serviceName.shortServiceName()} for client $shortCustomer"
}

private fun String.asCompactTimeLabel(): String {
    return formatPartnerTimestamp(this).replace(",", "  \u2022").replace("  ", " ")
}

private fun String.asEarningDateTimeLabel(): String {
    return asCompactTimeLabel()
}

private fun String.asHomeTime(): String {
    val formatted = formatPartnerTimestamp(this)
    return formatted.substringAfter(", ", formatted).trim()
}

private fun rupees(amount: Int): String = rupees(amount.toLong())
private fun rupees(amount: Long): String = if (amount < 0) "Unavailable" else "\u20B9%,d".format(amount)

private object Colors {
    val text = Color(0xFF111827)
    val muted = Color(0xFF6B7280)
    val border = Color(0xFFE8EBF0)
    val cardBorder = Color(0xFFEDEFF3)
    val surfaceMuted = Color(0xFFF4F4F5)
    val blue = Color(0xFF0B5FFF)
    val blueSoft = Color(0xFFEFF5FF)
    val action = blue
    val orange = Color(0xFFFF6B1A)
    val success = Color(0xFF0F8A43)
    val successLight = Color(0xFF22C55E)
    val successDark = Color(0xFF0B6B33)
    val successBg = Color(0xFFF1F8F3)
    val gold = Color(0xFFF4B400)
    val warning = Color(0xFF8A6B10)
    val warningBg = Color(0xFFF7F3E8)
    val info = action
    val infoBg = surfaceMuted
}
