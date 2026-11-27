package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.NotificationHelper
import com.example.core.configureAppCheck
import com.example.data.model.UserTier
import com.example.data.repository.AiVisionRepository
import com.example.data.repository.FirestoreRepository
import com.example.data.repository.MarketDataRepository
import com.example.data.repository.attemptAutoSignIn
import com.example.data.repository.authStateFlow
import com.example.data.repository.signOutUser
import com.example.ui.components.LiveEntryBroadcastBanner
import com.example.ui.screens.AdminStudioModal
import com.example.ui.screens.AnalyzeScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CalculatorScreen
import com.example.ui.screens.JournalScreen
import com.example.ui.screens.NewsScreen
import com.example.ui.screens.ProfileSettingsModal
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.VipUpgradeModal
import com.example.ui.theme.BgPrimary
import com.example.ui.theme.BorderGlass
import com.example.ui.theme.BullishEmerald
import com.example.ui.theme.BullishEmeraldDim
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldAccentDim
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHigher
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.FXVisionTheme
import com.example.ui.viewmodel.AppTab
import com.example.ui.viewmodel.FxVisionViewModel
import com.example.ui.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)
        NotificationHelper.ensureChannel(this)

        enableEdgeToEdge()
        setContent {
            FXVisionTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = BgPrimary
                ) {
                    AppNavigation()
                }
            }
        }
    }
}

@Composable
fun AppNavigation() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        val uid = user.uid
        key(uid) {
            val fxViewModel: FxVisionViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        FxVisionViewModel(
                            firestoreRepo = FirestoreRepository(db, auth),
                            aiRepo = AiVisionRepository(),
                            marketRepo = MarketDataRepository(),
                            currentUserId = uid
                        )
                    }
                }
            )
            FxVisionAppShell(
                viewModel = fxViewModel,
                onSignOut = {
                    signOutUser(credentialManager, scope)
                }
            )
        }
    }
}

@Composable
fun FxVisionAppShell(
    viewModel: FxVisionViewModel,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val activeBannerAlert by viewModel.activeBannerAlert.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val isVip = viewModel.isAdminUser || profile?.tierEnum == UserTier.VIP

    var showVipModal by remember { mutableStateOf(false) }
    var showProfileModal by remember { mutableStateOf(false) }
    var showAdminModal by remember { mutableStateOf(false) }
    var hasNotifPermission by remember {
        mutableStateOf(NotificationHelper.hasNotificationPermission(context))
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        viewModel.notifyToast(
            if (granted) "Entry alert notifications enabled!"
            else "Notifications permission denied; in-app banners remain active."
        )
    }

    // Request POST_NOTIFICATIONS smoothly once signed in on Android 13+
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.newEntryNotificationEvent.collect { alert ->
            NotificationHelper.showEntryAlertNotification(context, alert)
        }
    }

    val navItems = remember {
        listOf(
            Triple(AppTab.ANALYZE, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
            Triple(AppTab.SCANNER, Icons.Filled.CandlestickChart, Icons.Outlined.CandlestickChart),
            Triple(AppTab.NEWS, Icons.Filled.Newspaper, Icons.Outlined.Newspaper),
            Triple(AppTab.CALC, Icons.Filled.Calculate, Icons.Outlined.Calculate),
            Triple(AppTab.JOURNAL, Icons.Filled.Book, Icons.Outlined.Book)
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            containerColor = BgPrimary,
            contentWindowInsets = WindowInsets.navigationBars,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceElevated)
                        .border(1.dp, BorderGlass)
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(BullishEmerald)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "FX Vision AI",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (isVip) GoldAccentDim else SurfaceHigher)
                                    .border(
                                        1.dp,
                                        if (isVip) GoldAccent.copy(alpha = 0.6f) else BorderGlass,
                                        RoundedCornerShape(50)
                                    )
                                    .clickable {
                                        if (viewModel.isAdminUser) showAdminModal = true
                                        else showVipModal = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("vip_badge_button")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.WorkspacePremium,
                                        contentDescription = "VIP Tier",
                                        tint = GoldAccent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (viewModel.isAdminUser) "ADMIN" else if (isVip) "VIP PRO" else "FREE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GoldAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            IconButton(
                                onClick = { viewModel.selectTab(AppTab.SCANNER) },
                                modifier = Modifier.size(42.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.NotificationsActive,
                                    contentDescription = "View all-users entry alerts",
                                    tint = BullishEmerald
                                )
                            }

                            IconButton(
                                onClick = { showProfileModal = true },
                                modifier = Modifier
                                    .size(42.dp)
                                    .testTag("profile_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = "Profile and settings",
                                    tint = TextPrimary
                                )
                            }
                        }
                    }

                    if (activeBannerAlert != null) {
                        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                            LiveEntryBroadcastBanner(
                                alert = activeBannerAlert,
                                onInspect = { alert ->
                                    viewModel.selectPair(alert.pair)
                                    viewModel.selectTab(AppTab.ANALYZE)
                                    viewModel.dismissBannerAlert()
                                },
                                onDismiss = { viewModel.dismissBannerAlert() }
                            )
                        }
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = SurfaceElevated,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        navItems.forEach { (tab, filledIcon, outlinedIcon) ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) filledIcon else outlinedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = BullishEmerald,
                                    selectedTextColor = BullishEmerald,
                                    indicatorColor = BullishEmeraldDim,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = SurfaceElevated,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        navItems.forEach { (tab, filledIcon, outlinedIcon) ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) filledIcon else outlinedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = BullishEmerald,
                                    selectedTextColor = BullishEmerald,
                                    indicatorColor = BullishEmeraldDim,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        AppTab.ANALYZE -> AnalyzeScreen(
                            viewModel = viewModel,
                            onOpenVipModal = { showVipModal = true }
                        )
                        AppTab.SCANNER -> ScannerScreen(
                            viewModel = viewModel,
                            onOpenVipModal = { showVipModal = true }
                        )
                        AppTab.NEWS -> NewsScreen(viewModel = viewModel)
                        AppTab.CALC -> CalculatorScreen(viewModel = viewModel)
                        AppTab.JOURNAL -> JournalScreen(viewModel = viewModel)
                    }
                }
            }
        }
    }

    if (showVipModal) {
        VipUpgradeModal(
            profile = profile,
            onActivateTrial = { viewModel.activateFreeVipTrial() },
            onRedeemCode = { code -> viewModel.redeemPromoCode(code) },
            onDismiss = { showVipModal = false }
        )
    }

    if (showProfileModal) {
        ProfileSettingsModal(
            profile = profile,
            isAdmin = viewModel.isAdminUser,
            hasNotificationPermission = hasNotifPermission,
            onRequestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onToggleNotifications = { viewModel.setNotificationsEnabled(it) },
            onOpenVipModal = { showVipModal = true },
            onOpenAdminStudio = { showAdminModal = true },
            onSignOut = onSignOut,
            onDismiss = { showProfileModal = false }
        )
    }

    if (showAdminModal && viewModel.isAdminUser) {
        AdminStudioModal(
            viewModel = viewModel,
            onDismiss = { showAdminModal = false }
        )
    }
}
