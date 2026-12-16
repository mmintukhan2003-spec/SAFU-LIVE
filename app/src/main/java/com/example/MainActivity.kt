package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.RumivoTranslator
import com.example.audio.StudioAudioEngine
import com.example.data.RoomAndEconomyRepository
import com.example.data.UserAndSocialRepository
import com.example.data.configureAppCheck
import com.example.ui.PendingAuthOnboarding
import com.example.ui.RumivoViewModel
import com.example.ui.UiState
import com.example.ui.admin.HostAgencyPanelScreen
import com.example.ui.admin.SuperAdminPanelScreen
import com.example.ui.auth.CountryAndLanguageSetupScreen
import com.example.ui.auth.RumivoBrandSplashScreen
import com.example.ui.auth.RumivoLoginScreen
import com.example.ui.auth.attemptAutoSignIn
import com.example.ui.auth.signOutRumivo
import com.example.ui.components.GlobalMegaGiftBanner
import com.example.ui.components.RoyalBackdrop
import com.example.ui.economy.CpSpaceScreen
import com.example.ui.economy.FrameMallScreen
import com.example.ui.economy.RechargeCelebrationDialog
import com.example.ui.economy.RechargeScreen
import com.example.ui.home.HomeRoomsScreen
import com.example.ui.messages.MessagesInboxScreen
import com.example.ui.moments.MomentsFeedScreen
import com.example.ui.profile.ProfileMeScreen
import com.example.ui.room.VoiceRoomScreen
import com.example.ui.theme.BurnishedGold
import com.example.ui.theme.ImperialRose
import com.example.ui.theme.OnGoldDark
import com.example.ui.theme.RoyalBlueElevated
import com.example.ui.theme.RoyalNavyBg
import com.example.ui.theme.RoyalNavyDeep
import com.example.ui.theme.RumivoTheme
import com.example.ui.theme.TextIvory
import com.example.ui.theme.TextSilverBlue
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

private const val OWNER_ADMIN_EMAIL = "mmintukhan2003@gmail.com"

private enum class RumivoSubRoute {
    NONE,
    RECHARGE,
    FRAME_MALL,
    CP_SPACE,
    HOST_AGENCY,
    SUPER_ADMIN
}

private data class RumivoTab(
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

private val RUMIVO_TABS = listOf(
    RumivoTab("Home", Icons.Default.Home, "nav_tab_home"),
    RumivoTab("Moments", Icons.Default.DynamicFeed, "nav_tab_moments"),
    RumivoTab("Messages", Icons.Default.Mail, "nav_tab_messages"),
    RumivoTab("Me", Icons.Default.Person, "nav_tab_me")
)

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // CRITICAL: Configure Firebase App Check (with synchronous debug token storage)
        // BEFORE any UI, ViewModel, or Firebase AI / Firestore call!
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            RumivoTheme {
                RumivoRootApp()
            }
        }
    }
}

@Composable
private fun RumivoRootApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val authUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var splashDone by remember { mutableStateOf(false) }
    var pendingOnboarding by remember { mutableStateOf<PendingAuthOnboarding?>(null) }

    // Attempt silent Google Auto Sign-In while the Royal Blue & Gold brand splash plays
    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { /* authStateFlow updates automatically */ },
            onUnauthenticated = { /* Login screen will appear after splash */ },
            scope = scope
        )
    }

    when {
        !splashDone -> {
            RumivoBrandSplashScreen(
                onSplashFinished = { splashDone = true }
            )
        }

        authUser == null -> {
            RumivoLoginScreen(
                onAuthCompleted = { onboarding ->
                    pendingOnboarding = onboarding
                }
            )
        }

        else -> {
            val user = authUser ?: return
            key(user.uid) {
                RumivoAuthenticatedShell(
                    firebaseUser = user,
                    initialOnboarding = pendingOnboarding,
                    onSignOut = {
                        pendingOnboarding = null
                        signOutRumivo(credentialManager, scope) {}
                    }
                )
            }
        }
    }
}

@Composable
private fun RumivoAuthenticatedShell(
    firebaseUser: FirebaseUser,
    initialOnboarding: PendingAuthOnboarding?,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val isOwnerAdmin = remember(firebaseUser.email, firebaseUser.isEmailVerified) {
        firebaseUser.email.equals(OWNER_ADMIN_EMAIL, ignoreCase = true) && firebaseUser.isEmailVerified
    }

    val viewModel: RumivoViewModel = viewModel(
        key = firebaseUser.uid,
        factory = viewModelFactory {
            initializer {
                val dbId = context.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                val auth = Firebase.auth
                val socialRepo = UserAndSocialRepository(db, auth)
                val roomRepo = RoomAndEconomyRepository(db, socialRepo, auth)
                val translator = RumivoTranslator()
                val audioEngine = StudioAudioEngine(context)
                RumivoViewModel(
                    socialRepo = socialRepo,
                    roomRepo = roomRepo,
                    translator = translator,
                    audioEngine = audioEngine,
                    currentUserId = firebaseUser.uid,
                    isOwnerAdmin = isOwnerAdmin,
                    initialOnboarding = initialOnboarding
                )
            }
        }
    )

    val userState by viewModel.userState.collectAsStateWithLifecycle()
    val currentUserAccount = (userState as? UiState.Success)?.data
    val roomsState by viewModel.roomsState.collectAsStateWithLifecycle()
    val activeRoom by viewModel.activeRoomState.collectAsStateWithLifecycle()
    val roomMessages by viewModel.roomMessages.collectAsStateWithLifecycle()
    val translatedMessages by viewModel.translatedMessages.collectAsStateWithLifecycle()
    val translatingIds by viewModel.translatingIds.collectAsStateWithLifecycle()
    val translationError by viewModel.translationError.collectAsStateWithLifecycle()
    val audioStatus by viewModel.audioStatus.collectAsStateWithLifecycle()
    val zegoLiveStatus by viewModel.zegoLiveStatus.collectAsStateWithLifecycle()
    val directory by viewModel.directoryState.collectAsStateWithLifecycle()
    val momentsState by viewModel.momentsState.collectAsStateWithLifecycle()
    val inboxMessages by viewModel.inboxState.collectAsStateWithLifecycle()
    val cpProposals by viewModel.cpProposalsState.collectAsStateWithLifecycle()
    val agencies by viewModel.agenciesState.collectAsStateWithLifecycle()
    val hostRequests by viewModel.hostRequestsState.collectAsStateWithLifecycle()
    val platformConfig by viewModel.platformConfig.collectAsStateWithLifecycle()
    val platformTreasury by viewModel.platformTreasury.collectAsStateWithLifecycle()
    val showWelcomeBanner by viewModel.showWelcomeOfficialBanner.collectAsStateWithLifecycle()
    val activeGlobalBanner by viewModel.activeGlobalBanner.collectAsStateWithLifecycle()
    val activeMegaGift by viewModel.activeMegaGiftOverlay.collectAsStateWithLifecycle()
    val rechargeCelebration by viewModel.rechargeCelebration.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var subRoute by remember { mutableStateOf(RumivoSubRoute.NONE) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissStatus()
    }

    val pendingCpCount = remember(cpProposals, firebaseUser.uid) {
        cpProposals.count { it.status == "PENDING" && it.receiverUid == firebaseUser.uid }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Inside-App Post-Login Step: After logging in and creating an ID, users choose their Country & Language inside the app
        val userNeedsRegionSelection = currentUserAccount != null && !currentUserAccount.firstEntryCompleted
        if (userNeedsRegionSelection) {
            CountryAndLanguageSetupScreen(
                user = currentUserAccount!!,
                onConfirm = { lang, country ->
                    viewModel.completePostLoginCountryAndLanguage(lang, country)
                }
            )
        } else {
        // Priority 1: Full-Screen Sub-Routes (Recharge / Frame Mall / CP Space / Host & Agency / Super Admin)
        when (subRoute) {
            RumivoSubRoute.RECHARGE -> {
                RechargeScreen(
                    user = currentUserAccount,
                    platformConfig = platformConfig,
                    onCompleteRecharge = { pkg -> viewModel.completeInrRecharge(pkg) },
                    onBack = { subRoute = RumivoSubRoute.NONE }
                )
            }

            RumivoSubRoute.FRAME_MALL -> {
                FrameMallScreen(
                    user = currentUserAccount,
                    onBuyFrame = { prod, is30 -> viewModel.buyFrame(prod, is30) },
                    onEquipFrame = { frameId -> viewModel.equipFrame(frameId) },
                    onOpenRecharge = { subRoute = RumivoSubRoute.RECHARGE },
                    onBack = { subRoute = RumivoSubRoute.NONE }
                )
            }

            RumivoSubRoute.CP_SPACE -> {
                CpSpaceScreen(
                    user = currentUserAccount,
                    directory = directory,
                    cpProposals = cpProposals,
                    onSendCpProposal = { target, ring, cost -> viewModel.sendCpProposal(target, ring, cost) },
                    onRespondCpProposal = { prop, accept -> viewModel.respondToCpProposal(prop, accept) },
                    onBreakUpCp = { viewModel.breakUpCp() },
                    onBack = { subRoute = RumivoSubRoute.NONE }
                )
            }

            RumivoSubRoute.HOST_AGENCY -> {
                HostAgencyPanelScreen(
                    user = currentUserAccount,
                    rooms = (roomsState as? UiState.Success)?.data.orEmpty(),
                    agencies = agencies,
                    hostRequests = hostRequests,
                    onCreateAgency = { name -> viewModel.createAgency(name) },
                    onApproveHostIntoAgency = { agency, digId, shift, target ->
                        viewModel.approveHostIntoAgency(agency, digId, shift, target)
                    },
                    onSubmitHostRequest = { type, details -> viewModel.submitHostRequest(type, details) },
                    onBack = { subRoute = RumivoSubRoute.NONE }
                )
            }

            RumivoSubRoute.SUPER_ADMIN -> {
                SuperAdminPanelScreen(
                    isOwnerAdmin = isOwnerAdmin,
                    treasury = platformTreasury,
                    platformConfig = platformConfig,
                    rooms = (roomsState as? UiState.Success)?.data.orEmpty(),
                    directory = directory,
                    agencies = agencies,
                    hostRequests = hostRequests,
                    onUpdateUserByDigitalId = { digId, vip, gamer, lv100, customName, frameId, banned ->
                        viewModel.superAdminUpdateUser(digId, vip, gamer, lv100, customName, frameId, banned)
                    },
                    onToggleRoomPublic = { room, makePublic -> viewModel.superAdminToggleRoomPublic(room, makePublic) },
                    onUpdatePlatformConfig = { upi, merchant, boardTitle ->
                        viewModel.superAdminUpdateConfig(upi, merchant, boardTitle)
                    },
                    onApproveAgency = { agencyId, approve -> viewModel.superAdminApproveAgency(agencyId, approve) },
                    onResolveHostRequest = { reqId, approve -> viewModel.superAdminResolveHostRequest(reqId, approve) },
                    onBack = { subRoute = RumivoSubRoute.NONE }
                )
            }

            RumivoSubRoute.NONE -> {
                val roomNow = activeRoom
                if (roomNow != null) {
                    // Priority 2: Active Live Voice Room Stage (or 24/7 Official Board)
                    VoiceRoomScreen(
                        room = roomNow,
                        user = currentUserAccount,
                        isOwnerAdmin = isOwnerAdmin,
                        messages = roomMessages,
                        translatedMessages = translatedMessages,
                        translatingIds = translatingIds,
                        translationError = translationError,
                        audioStatus = audioStatus,
                        zegoLiveStatus = zegoLiveStatus,
                        directory = directory,
                        showWelcomeBanner = showWelcomeBanner,
                        activeMegaGift = activeMegaGift,
                        onDismissWelcomeBanner = { viewModel.dismissWelcomeBanner() },
                        onDismissTranslationError = { viewModel.dismissTranslationError() },
                        onReplayTranslatedVoice = { text -> viewModel.replayTranslatedVoice(text) },
                        onQuickResizeSeats = { count -> viewModel.quickResizeSeats(count) },
                        onQuickToggleCoupleMode = { enabled -> viewModel.quickToggleCoupleMode(enabled) },
                        onLeaveRoom = { viewModel.leaveActiveRoom() },
                        onTapSeat = { idx -> viewModel.takeOrLeaveSeat(idx) },
                        onToggleMic = { viewModel.toggleStudioMic() },
                        onToggleDeafen = { viewModel.toggleDeafen() },
                        onSpeakAndTranslate = { viewModel.startVoiceTransferCapture() },
                        onSendChat = { text, img -> viewModel.sendRoomChatMessage(roomNow.id, text, img) },
                        onSendGift = { gift, recipient -> viewModel.sendGift(gift, recipient) },
                        onCatchRocket = { viewModel.catchRocket() },
                        onPlaySoundboard = { effect -> viewModel.playSoundboard(effect) },
                        onToggleMicQueue = { viewModel.toggleMicQueue() },
                        onUpdateRoomSettings = { seats, couple, pub, theme, pin, ytTitle, ytUrl, playing ->
                            viewModel.updateRoomSettings(seats, couple, pub, theme, pin, ytTitle, ytUrl, playing)
                        },
                        onManageAdmin = { targetUid, add -> viewModel.manageRoomAdmin(targetUid, add) },
                        onOpenRecharge = { subRoute = RumivoSubRoute.RECHARGE }
                    )
                } else {
                    // Priority 3: Ultra-Simple 4-Tab Main Navigation (Adaptive NavigationBar / NavigationRail)
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useRail = maxWidth >= 600.dp

                        RoyalBackdrop {
                            if (useRail) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    NavigationRail(
                                        containerColor = RoyalNavyDeep,
                                        contentColor = BurnishedGold,
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .statusBarsPadding()
                                    ) {
                                        RUMIVO_TABS.forEachIndexed { index, tab ->
                                            NavigationRailItem(
                                                selected = selectedTab == index,
                                                onClick = { selectedTab = index },
                                                icon = {
                                                    TabBadgeIcon(tab.icon, tab.label, if (index == 2) pendingCpCount else 0)
                                                },
                                                label = { Text(tab.label) },
                                                modifier = Modifier.testTag(tab.testTag),
                                                colors = NavigationRailItemDefaults.colors(
                                                    selectedIconColor = OnGoldDark,
                                                    selectedTextColor = BurnishedGold,
                                                    indicatorColor = BurnishedGold,
                                                    unselectedIconColor = TextSilverBlue,
                                                    unselectedTextColor = TextSilverBlue
                                                )
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .statusBarsPadding()
                                    ) {
                                        RumivoTabContent(
                                            selectedTab = selectedTab,
                                            user = currentUserAccount,
                                            roomsState = roomsState,
                                            momentsState = momentsState,
                                            inboxMessages = inboxMessages,
                                            cpProposals = cpProposals,
                                            directory = directory,
                                            viewModel = viewModel,
                                            onNavigateSubRoute = { subRoute = it },
                                            onSignOut = onSignOut
                                        )
                                    }
                                }
                            } else {
                                Scaffold(
                                    containerColor = Color.Transparent,
                                    bottomBar = {
                                        NavigationBar(
                                            containerColor = RoyalNavyDeep,
                                            contentColor = BurnishedGold
                                        ) {
                                            RUMIVO_TABS.forEachIndexed { index, tab ->
                                                NavigationBarItem(
                                                    selected = selectedTab == index,
                                                    onClick = { selectedTab = index },
                                                    icon = {
                                                        TabBadgeIcon(tab.icon, tab.label, if (index == 2) pendingCpCount else 0)
                                                    },
                                                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                                    modifier = Modifier.testTag(tab.testTag),
                                                    colors = NavigationBarItemDefaults.colors(
                                                        selectedIconColor = OnGoldDark,
                                                        selectedTextColor = BurnishedGold,
                                                        indicatorColor = BurnishedGold,
                                                        unselectedIconColor = TextSilverBlue,
                                                        unselectedTextColor = TextSilverBlue
                                                    )
                                                )
                                            }
                                        }
                                    }
                                ) { innerPadding ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(innerPadding)
                                    ) {
                                        RumivoTabContent(
                                            selectedTab = selectedTab,
                                            user = currentUserAccount,
                                            roomsState = roomsState,
                                            momentsState = momentsState,
                                            inboxMessages = inboxMessages,
                                            cpProposals = cpProposals,
                                            directory = directory,
                                            viewModel = viewModel,
                                            onNavigateSubRoute = { subRoute = it },
                                            onSignOut = onSignOut
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // Persistent All-Room 6-Second Global Broadcast Banner across TOP of every active room, board, and tab
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        ) {
            GlobalMegaGiftBanner(broadcast = activeGlobalBanner)
        }

        // Global Status Snackbar
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 86.dp, start = 14.dp, end = 14.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = RoyalBlueElevated,
                contentColor = TextIvory,
                actionColor = BurnishedGold
            )
        }

        // Golden Recharge Celebration Popup
        val celebration = rechargeCelebration
        if (celebration != null) {
            RechargeCelebrationDialog(
                celebration = celebration,
                onDismiss = { viewModel.dismissRechargeCelebration() }
            )
        }
    }
}

@Composable
private fun TabBadgeIcon(icon: ImageVector, label: String, badgeCount: Int) {
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge(containerColor = ImperialRose, contentColor = TextIvory) {
                    Text(badgeCount.toString())
                }
            }
        ) {
            Icon(icon, contentDescription = label)
        }
    } else {
        Icon(icon, contentDescription = label)
    }
}

@Composable
private fun RumivoTabContent(
    selectedTab: Int,
    user: com.example.data.UserAccount?,
    roomsState: UiState<List<com.example.data.VoiceRoom>>,
    momentsState: UiState<List<com.example.data.MomentPost>>,
    inboxMessages: List<com.example.data.InboxMessage>,
    cpProposals: List<com.example.data.CpProposal>,
    directory: List<com.example.data.DirectoryProfile>,
    viewModel: RumivoViewModel,
    onNavigateSubRoute: (RumivoSubRoute) -> Unit,
    onSignOut: () -> Unit
) {
    when (selectedTab) {
        0 -> HomeRoomsScreen(
            user = user,
            roomsState = roomsState,
            onEnterRoom = { room -> viewModel.enterRoom(room) },
            onCreateRoom = { title, seats, pub, pin -> viewModel.createVoiceRoom(title, seats, pub, pin) },
            onUpdateLanguageAndCountry = { lang, country -> viewModel.updateLanguageAndCountry(lang, country) },
            onOpenRecharge = { onNavigateSubRoute(RumivoSubRoute.RECHARGE) }
        )

        1 -> MomentsFeedScreen(
            user = user,
            momentsState = momentsState,
            onCreateMoment = { caption, imageUri -> viewModel.createMoment(caption, imageUri) },
            onToggleLike = { post -> viewModel.toggleLikeMoment(post) }
        )

        2 -> MessagesInboxScreen(
            user = user,
            inboxMessages = inboxMessages,
            cpProposals = cpProposals,
            directory = directory,
            onRespondCpProposal = { proposal, accept -> viewModel.respondToCpProposal(proposal, accept) },
            onSendPrivateMessage = { toUid, title, body -> viewModel.sendPrivateMessage(toUid, title, body) },
            onSendCpProposal = { target, ring, cost -> viewModel.sendCpProposal(target, ring, cost) }
        )

        3 -> ProfileMeScreen(
            user = user,
            onOpenRecharge = { onNavigateSubRoute(RumivoSubRoute.RECHARGE) },
            onOpenFrameMall = { onNavigateSubRoute(RumivoSubRoute.FRAME_MALL) },
            onOpenCpSpace = { onNavigateSubRoute(RumivoSubRoute.CP_SPACE) },
            onOpenHostAgencyPanel = { onNavigateSubRoute(RumivoSubRoute.HOST_AGENCY) },
            onOpenSuperAdminPanel = { onNavigateSubRoute(RumivoSubRoute.SUPER_ADMIN) },
            onUpdateLanguageAndCountry = { lang, country -> viewModel.updateLanguageAndCountry(lang, country) },
            onUpdateAvatar = { uri, isGif -> viewModel.updateAvatar(uri, isGif) },
            onEquipFrame = { frameId -> viewModel.equipFrame(frameId) },
            onPlayCoinGame = { viewModel.playCoinMiniGame() },
            onSignOut = onSignOut
        )
    }
}
