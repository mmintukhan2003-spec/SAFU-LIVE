package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.RumivoTranslator
import com.example.audio.StudioAudioEngine
import com.example.audio.StudioAudioStatus
import com.example.audio.ZegoLiveStatus
import com.example.data.Agency
import com.example.data.CpProposal
import com.example.data.DirectoryProfile
import com.example.data.FrameProduct
import com.example.data.GiftItem
import com.example.data.GiftSendOutcome
import com.example.data.GlobalBroadcast
import com.example.data.HostRequest
import com.example.data.InboxMessage
import com.example.data.MomentPost
import com.example.data.PlatformConfig
import com.example.data.PlatformTreasury
import com.example.data.RechargePackage
import com.example.data.RocketCatchOutcome
import com.example.data.RoomAndEconomyRepository
import com.example.data.RoomMessage
import com.example.data.RumivoCatalogs
import com.example.data.SoundboardEffect
import com.example.data.UserAccount
import com.example.data.UserAndSocialRepository
import com.example.data.VoiceRoom
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class RechargeCelebration(
    val packageBought: RechargePackage,
    val extrasNote: String
)

data class PendingAuthOnboarding(
    val displayName: String,
    val country: String,
    val accountLanguage: String,
    val loginProvider: String,
    val phoneNumber: String = ""
)

@OptIn(ExperimentalCoroutinesApi::class)
class RumivoViewModel(
    private val socialRepo: UserAndSocialRepository,
    private val roomRepo: RoomAndEconomyRepository,
    private val translator: RumivoTranslator,
    private val audioEngine: StudioAudioEngine,
    val currentUserId: String,
    val isOwnerAdmin: Boolean,
    private val initialOnboarding: PendingAuthOnboarding?
) : ViewModel() {

    private val tag = "RumivoViewModel"

    val audioStatus: StateFlow<StudioAudioStatus> = audioEngine.status
    val zegoLiveStatus: StateFlow<ZegoLiveStatus> = audioEngine.zegoLiveStatus

    private val _activeRoomId = MutableStateFlow<String?>(null)
    val activeRoomId: StateFlow<String?> = _activeRoomId.asStateFlow()

    private val _showWelcomeOfficialBanner = MutableStateFlow(false)
    val showWelcomeOfficialBanner: StateFlow<Boolean> = _showWelcomeOfficialBanner.asStateFlow()

    private val _activeGlobalBanner = MutableStateFlow<GlobalBroadcast?>(null)
    val activeGlobalBanner: StateFlow<GlobalBroadcast?> = _activeGlobalBanner.asStateFlow()

    private val _activeMegaGiftOverlay = MutableStateFlow<GiftItem?>(null)
    val activeMegaGiftOverlay: StateFlow<GiftItem?> = _activeMegaGiftOverlay.asStateFlow()

    private val _rechargeCelebration = MutableStateFlow<RechargeCelebration?>(null)
    val rechargeCelebration: StateFlow<RechargeCelebration?> = _rechargeCelebration.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _translatedMessages = MutableStateFlow<Map<String, String>>(emptyMap())
    val translatedMessages: StateFlow<Map<String, String>> = _translatedMessages.asStateFlow()

    private val _translatingIds = MutableStateFlow<Set<String>>(emptySet())
    val translatingIds: StateFlow<Set<String>> = _translatingIds.asStateFlow()

    private val _translationError = MutableStateFlow<String?>(null)
    val translationError: StateFlow<String?> = _translationError.asStateFlow()

    private var globalBannerJob: Job? = null
    private var lastShownBroadcastId: String? = null
    private var lastSpokenMessageId: String? = null
    private var didAutoRouteFirstUser = false

    val userState: StateFlow<UiState<UserAccount?>> = socialRepo.observeUserAccount(currentUserId)
        .map<UserAccount?, UiState<UserAccount?>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, "Failed to load user account")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val roomsState: StateFlow<UiState<List<VoiceRoom>>> = roomRepo.observeVisibleRooms(currentUserId, isOwnerAdmin)
        .map<List<VoiceRoom>, UiState<List<VoiceRoom>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, "Failed to load rooms")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val activeRoomState: StateFlow<VoiceRoom?> = _activeRoomId
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) flowOf(null)
            else roomRepo.observeRoom(id).catch { emit(null) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val roomMessages: StateFlow<List<RoomMessage>> = _activeRoomId
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) flowOf(emptyList())
            else roomRepo.observeRoomMessages(id).catch { emit(emptyList()) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val directoryState: StateFlow<List<DirectoryProfile>> = socialRepo.observeDirectory()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val momentsState: StateFlow<UiState<List<MomentPost>>> = socialRepo.observeMoments()
        .map<List<MomentPost>, UiState<List<MomentPost>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, "Failed to load moments")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val inboxState: StateFlow<List<InboxMessage>> = socialRepo.observeInbox(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val cpProposalsState: StateFlow<List<CpProposal>> = socialRepo.observeCpProposals(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val agenciesState: StateFlow<List<Agency>> = roomRepo.observeAgencies()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val hostRequestsState: StateFlow<List<HostRequest>> = roomRepo.observeHostRequests(currentUserId, isOwnerAdmin)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val platformConfig: StateFlow<PlatformConfig> = roomRepo.observePlatformConfig()
        .catch { emit(PlatformConfig()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PlatformConfig())

    val platformTreasury: StateFlow<PlatformTreasury> = if (isOwnerAdmin) {
        roomRepo.observePlatformTreasury()
            .catch { emit(PlatformTreasury()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PlatformTreasury())
    } else {
        MutableStateFlow(PlatformTreasury()).asStateFlow()
    }

    init {
        initializeUserAndOfficialBoard()
        observeGlobalBroadcastEvents()
        observeRoomMessagesForAutoTranslation()
        observeCpAutoRefundSweep()
    }

    private fun initializeUserAndOfficialBoard() {
        viewModelScope.launch {
            val onboarding = initialOnboarding ?: PendingAuthOnboarding(
                displayName = "Royal Member",
                country = "India",
                accountLanguage = "English",
                loginProvider = "GOOGLE"
            )
            val profileResult = socialRepo.ensureUserProfile(
                displayName = onboarding.displayName,
                country = onboarding.country,
                accountLanguage = onboarding.accountLanguage,
                loginProvider = onboarding.loginProvider,
                phoneNumber = onboarding.phoneNumber
            )
            profileResult.onSuccess { user ->
                roomRepo.ensureOfficialBoardAndPlatformDocs(user)
                // First-time ID creation stays on the inside-app Country & Language setup screen
                // until firstEntryCompleted becomes true via completePostLoginCountryAndLanguage().
            }.onFailure { err ->
                postStatus("Account init error: ${err.localizedMessage ?: "retry"}")
            }
        }
    }

    private fun observeGlobalBroadcastEvents() {
        viewModelScope.launch {
            roomRepo.observeGlobalBroadcasts()
                .catch { /* logged in repo */ }
                .collect { events ->
                    val latest = events.firstOrNull() ?: return@collect
                    val ageSec = (System.currentTimeMillis() / 1000L) - (latest.createdAt?.seconds ?: 0L)
                    if (latest.id != lastShownBroadcastId && ageSec <= 15L) {
                        lastShownBroadcastId = latest.id
                        triggerSixSecondGlobalBanner(latest)
                    }
                }
        }
    }

    private fun triggerSixSecondGlobalBanner(event: GlobalBroadcast) {
        globalBannerJob?.cancel()
        globalBannerJob = viewModelScope.launch {
            _activeGlobalBanner.value = event
            delay(6_000L)
            _activeGlobalBanner.value = null
        }
    }

    /**
     * Automatic Per-User ID Language Transfer:
     * Translates every incoming room message/voice transcript into the current listener's Account Language
     * with zero manual clicks, and speaks translated voice transcripts via TTS unless Deafened!
     */
    private fun observeRoomMessagesForAutoTranslation() {
        viewModelScope.launch {
            roomMessages.collect { messages ->
                val user = currentUser() ?: return@collect
                val targetLang = user.accountLanguage.ifBlank { "English" }
                for (msg in messages) {
                    if (msg.id.isBlank()) continue
                    if (msg.sourceLanguage.equals(targetLang, ignoreCase = true)) {
                        if (msg.voiceTranscript && msg.senderUid != currentUserId && msg.id != lastSpokenMessageId) {
                            lastSpokenMessageId = msg.id
                            audioEngine.speakTranslatedVoice(msg.originalText, targetLang)
                        }
                        continue
                    }
                    if (msg.id in _translatedMessages.value || msg.id in _translatingIds.value) continue
                    _translatingIds.value = _translatingIds.value + msg.id
                    launch {
                        val res = translator.translateForListener(
                            text = msg.originalText,
                            sourceLanguage = msg.sourceLanguage,
                            targetLanguage = targetLang
                        )
                        res.onSuccess { translated ->
                            _translationError.value = null
                            _translatedMessages.value = _translatedMessages.value + (msg.id to translated)
                            if (msg.voiceTranscript && msg.senderUid != currentUserId && msg.id != lastSpokenMessageId) {
                                lastSpokenMessageId = msg.id
                                audioEngine.speakTranslatedVoice(translated, targetLang)
                            }
                        }.onFailure { err ->
                            Log.e(tag, "Auto-translation failed for ${msg.id}", err)
                            _translationError.value = err.localizedMessage ?: "Live translation temporarily unavailable."
                        }
                        _translatingIds.value = _translatingIds.value - msg.id
                    }
                }
            }
        }
    }

    private fun observeCpAutoRefundSweep() {
        viewModelScope.launch {
            cpProposalsState.collect { proposals ->
                val user = currentUser() ?: return@collect
                val refunded = socialRepo.sweepExpiredProposals(user, proposals)
                if (refunded > 0) {
                    postStatus("Auto-refunded $refunded expired CP proposal(s) (100% coins returned).")
                }
            }
        }
    }

    fun currentUser(): UserAccount? = (userState.value as? UiState.Success)?.data

    fun dismissStatus() {
        _statusBanner.value = null
    }

    fun dismissWelcomeBanner() {
        _showWelcomeOfficialBanner.value = false
    }

    fun dismissRechargeCelebration() {
        _rechargeCelebration.value = null
    }

    fun dismissTranslationError() {
        _translationError.value = null
    }

    fun replayTranslatedVoice(text: String) {
        val targetLang = currentUser()?.accountLanguage?.ifBlank { "English" } ?: "English"
        if (audioStatus.value.deafened) {
            postStatus("Personal Sound Mute (Deafen) is ON — un-deafen to hear voice playback.")
            return
        }
        audioEngine.speakTranslatedVoice(text, targetLang)
    }

    fun quickResizeSeats(seatCount: Int) {
        val room = activeRoomState.value ?: return
        viewModelScope.launch {
            roomRepo.updateRoomSettings(room = room, seatCount = seatCount)
                .onSuccess { postStatus("Stage resized to $seatCount seats.") }
                .onFailure { postStatus(it.localizedMessage ?: "Could not resize seats") }
        }
    }

    fun quickToggleCoupleMode(enabled: Boolean) {
        val room = activeRoomState.value ?: return
        viewModelScope.launch {
            roomRepo.updateRoomSettings(room = room, coupleModeEnabled = enabled)
                .onSuccess { postStatus(if (enabled) "💖 Couple Dual-Seat Mode Activated!" else "Switched to Standard Voice Stage.") }
                .onFailure { postStatus(it.localizedMessage ?: "Could not toggle Couple Mode") }
        }
    }

    private fun postStatus(message: String) {
        _statusBanner.value = message
    }

    // --- ROOM ACTIONS ---

    fun enterRoom(room: VoiceRoom) {
        val user = currentUser() ?: return
        if (user.banned) {
            postStatus("Account suspended by Master Super Admin.")
            return
        }
        val canEnterClosed = room.officialBoard || room.ownerUid == currentUserId || currentUserId in room.adminUids
        if (!room.isRoomCurrentlyLive() && !canEnterClosed) {
            postStatus("Room is Offline/Closed. Opens automatically when Host or Admin enters.")
            return
        }
        viewModelScope.launch {
            roomRepo.enterRoom(room, user).onSuccess {
                _activeRoomId.value = room.id
                audioEngine.joinZegoRoom(room.id, currentUserId, user.displayName)
            }.onFailure { postStatus(it.localizedMessage ?: "Could not enter room") }
        }
    }

    fun leaveActiveRoom() {
        val room = activeRoomState.value
        audioEngine.stopStudioMic()
        audioEngine.leaveZegoRoom()
        _activeRoomId.value = null
        _showWelcomeOfficialBanner.value = false
        if (room != null) {
            viewModelScope.launch {
                roomRepo.leaveRoom(room)
            }
        }
    }

    fun createVoiceRoom(title: String, seatCount: Int, publicRoom: Boolean, pin: String) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            roomRepo.createVoiceRoom(user, title, seatCount, publicRoom, pin)
                .onSuccess { newId ->
                    roomRepo.enterRoomById(newId, user)
                    postStatus("Room created & LIVE! Auto-closes when all hosts/admins leave.")
                    _activeRoomId.value = newId
                    audioEngine.joinZegoRoom(newId, currentUserId, user.displayName)
                }
                .onFailure { postStatus(it.localizedMessage ?: "Failed to create room") }
        }
    }

    fun takeOrLeaveSeat(seatIndex: Int) {
        val room = activeRoomState.value ?: return
        val user = currentUser() ?: return
        viewModelScope.launch {
            roomRepo.takeOrLeaveSeat(room, seatIndex, user)
                .onSuccess { postStatus(it) }
                .onFailure { postStatus(it.localizedMessage ?: "Cannot take seat") }
        }
    }

    fun toggleMicQueue() {
        val room = activeRoomState.value ?: return
        viewModelScope.launch {
            roomRepo.toggleMicQueue(room)
                .onSuccess { joined -> postStatus(if (joined) "Joined Mic Queue" else "Left Mic Queue") }
                .onFailure { postStatus(it.localizedMessage ?: "Mic queue update failed") }
        }
    }

    fun updateRoomSettings(
        seatCount: Int,
        coupleMode: Boolean,
        publicRoom: Boolean,
        themeId: String,
        pin: String,
        youtubeTitle: String,
        youtubeUrl: String,
        musicPlaying: Boolean
    ) {
        val room = activeRoomState.value ?: return
        viewModelScope.launch {
            roomRepo.updateRoomSettings(
                room = room,
                seatCount = seatCount,
                coupleModeEnabled = coupleMode,
                publicRoom = publicRoom,
                themeId = themeId,
                passwordPin = pin,
                youtubeTitle = youtubeTitle,
                youtubeUrl = youtubeUrl,
                musicPlaying = musicPlaying
            ).onSuccess { postStatus("Room settings updated.") }
                .onFailure { postStatus(it.localizedMessage ?: "Failed to update room settings") }
        }
    }

    fun manageRoomAdmin(targetUid: String, add: Boolean) {
        val room = activeRoomState.value ?: return
        viewModelScope.launch {
            roomRepo.addOrRemoveRoomAdmin(room, targetUid, add)
                .onSuccess { postStatus("Updated Room Admins ($it)") }
                .onFailure { postStatus(it.localizedMessage ?: "Admin update failed") }
        }
    }

    fun toggleStudioMic(): Boolean {
        return if (audioStatus.value.micActive) {
            audioEngine.stopStudioMic()
            false
        } else {
            val started = audioEngine.startStudioMic()
            if (started) {
                val roomId = _activeRoomId.value
                if (!roomId.isNullOrBlank()) {
                    audioEngine.startZegoPublishing(roomId, currentUserId)
                }
                val liveMsg = if (zegoLiveStatus.value.configured) {
                    "Zego Live Audio + Studio DSP (NS•EC•AGC) ON"
                } else {
                    "Studio Audio Active: Noise Cancellation + Echo + Auto Gain ON"
                }
                postStatus(liveMsg)
            }
            started
        }
    }

    fun toggleDeafen() {
        val next = !audioStatus.value.deafened
        audioEngine.setDeafened(next)
        postStatus(if (next) "Personal Sound Muted (Deafened)" else "Room Audio Restored")
    }

    fun startVoiceTransferCapture() {
        val user = currentUser() ?: return
        val roomId = _activeRoomId.value ?: return
        audioEngine.startVoiceTranscriptCapture(
            accountLanguage = user.accountLanguage,
            onTranscriptReady = { spokenText ->
                sendRoomChatMessage(roomId, spokenText, voiceTranscript = true)
            },
            onError = { err -> postStatus(err) }
        )
    }

    fun playSoundboard(effect: SoundboardEffect) {
        audioEngine.playSoundboardEffect(effect)
        val roomId = _activeRoomId.value ?: return
        sendRoomChatMessage(roomId, "${effect.emoji} Played Soundboard: ${effect.label}")
    }

    fun sendRoomChatMessage(
        roomId: String,
        text: String,
        imageUri: String = "",
        voiceTranscript: Boolean = false
    ) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            roomRepo.sendRoomMessage(roomId, user, text, imageUri, voiceTranscript)
                .onFailure { postStatus(it.localizedMessage ?: "Failed to send message") }
        }
    }

    fun sendGift(gift: GiftItem, recipientName: String) {
        val room = activeRoomState.value ?: return
        val user = currentUser() ?: return
        viewModelScope.launch {
            roomRepo.sendGift(room, user, gift, recipientName)
                .onSuccess { outcome: GiftSendOutcome ->
                    if (gift.isMegaLuxury) {
                        launch {
                            _activeMegaGiftOverlay.value = gift
                            delay(4_000L)
                            _activeMegaGiftOverlay.value = null
                        }
                    }
                    when {
                        outcome.reached150MRocketReward ->
                            postStatus("🚀 150M MEGA ROCKET! Awarded 100M Coins + Golden Rocket Frame + PK Card! (25% to Treasury)")
                        outcome.triggeredRocketTier > 0 ->
                            postStatus("🚀 Tier ${outcome.triggeredRocketTier} Rocket Launched! Tap to catch within 20s!")
                        outcome.triggeredGlobalBanner ->
                            postStatus("👑 Sent ${gift.name}! Global Golden Banner broadcasting across ALL rooms for 6s!")
                        else ->
                            postStatus("Sent ${gift.emoji} ${gift.name}!")
                    }
                }
                .onFailure { postStatus(it.localizedMessage ?: "Gift send failed") }
        }
    }

    fun catchRocket() {
        val room = activeRoomState.value ?: return
        val user = currentUser() ?: return
        viewModelScope.launch {
            roomRepo.catchActiveRocket(room, user)
                .onSuccess { res: RocketCatchOutcome ->
                    postStatus("🚀 Caught Rocket! Won ${RumivoCatalogs.formatCoins(res.coinsWon)} Coins + 3d Rocket ID Frame + 3d Entry Frame!")
                }
                .onFailure { postStatus(it.localizedMessage ?: "Could not catch rocket") }
        }
    }

    // --- MOMENTS, INBOX, CP, MALL, RECHARGE & GAMES ---

    fun createMoment(caption: String, imageUri: String = "") {
        val user = currentUser() ?: return
        viewModelScope.launch {
            socialRepo.createMomentPost(user, caption, imageUri)
                .onSuccess { postStatus("Moment shared to RUMIVO Feed!") }
                .onFailure { postStatus(it.localizedMessage ?: "Could not share moment") }
        }
    }

    fun toggleLikeMoment(post: MomentPost) {
        viewModelScope.launch {
            socialRepo.toggleLikeMoment(post)
        }
    }

    fun sendPrivateMessage(recipientUid: String, title: String, body: String) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            socialRepo.sendPrivateMessage(user, recipientUid, title, body)
                .onSuccess { postStatus("Private message delivered!") }
                .onFailure { postStatus(it.localizedMessage ?: "Failed to send message") }
        }
    }

    fun sendCpProposal(target: DirectoryProfile, ringName: String, costCoins: Long) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            socialRepo.sendCpProposal(user, target, ringName, costCoins)
                .onSuccess { postStatus("Interactive CP Card sent to ${target.displayName}'s Inbox! (24h 100% refund guard)") }
                .onFailure { postStatus(it.localizedMessage ?: "CP Proposal failed") }
        }
    }

    fun respondToCpProposal(proposal: CpProposal, accept: Boolean) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            socialRepo.respondToCpProposal(user, proposal, accept)
                .onSuccess { postStatus(it) }
                .onFailure { postStatus(it.localizedMessage ?: "CP action failed") }
        }
    }

    fun breakUpCp() {
        val user = currentUser() ?: return
        viewModelScope.launch {
            socialRepo.breakUpCp(user)
                .onSuccess { postStatus(it) }
                .onFailure { postStatus(it.localizedMessage ?: "Breakup failed") }
        }
    }

    fun buyFrame(product: FrameProduct, is30Days: Boolean) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            roomRepo.purchaseFrame(user, product, is30Days)
                .onSuccess { postStatus("Equipped ${product.title}!") }
                .onFailure { postStatus(it.localizedMessage ?: "Purchase failed") }
        }
    }

    fun equipFrame(frameId: String) {
        viewModelScope.launch {
            socialRepo.equipFrame(frameId)
                .onSuccess { postStatus("Frame equipped!") }
                .onFailure { postStatus(it.localizedMessage ?: "Equip failed") }
        }
    }

    fun completeInrRecharge(pkg: RechargePackage) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            roomRepo.completeInrRecharge(user, pkg)
                .onSuccess { extras ->
                    _rechargeCelebration.value = RechargeCelebration(pkg, extras)
                }
                .onFailure { postStatus(it.localizedMessage ?: "Recharge failed") }
        }
    }

    fun playCoinMiniGame() {
        val user = currentUser() ?: return
        viewModelScope.launch {
            roomRepo.playCoinMiniGame(user)
                .onSuccess { (won, gamerUnlocked) ->
                    val gamerMsg = if (gamerUnlocked) " • Glowing GAMER Tag Activated!" else ""
                    postStatus("🎮 Coin Spin Result: Won ${RumivoCatalogs.formatCoins(won)} Coins!$gamerMsg")
                }
                .onFailure { postStatus(it.localizedMessage ?: "Game failed") }
        }
    }

    fun completePostLoginCountryAndLanguage(language: String, country: String) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            socialRepo.updateLanguageAndCountry(language, country)
                .onSuccess {
                    socialRepo.markFirstEntryCompleted()
                    if (!didAutoRouteFirstUser) {
                        didAutoRouteFirstUser = true
                        _showWelcomeOfficialBanner.value = true
                        _activeRoomId.value = "official_board"
                        audioEngine.joinZegoRoom("official_board", currentUserId, user.displayName)
                    }
                    postStatus("Country ($country) & Language ($language) saved! Welcome to RUMIVO.")
                }
                .onFailure { postStatus(it.localizedMessage ?: "Could not save selection") }
        }
    }

    fun updateLanguageAndCountry(language: String, country: String) {
        viewModelScope.launch {
            socialRepo.updateLanguageAndCountry(language, country)
                .onSuccess { postStatus("Account Language updated to $language ($country) — auto-translation live!") }
                .onFailure { postStatus(it.localizedMessage ?: "Update failed") }
        }
    }

    fun updateAvatar(uri: String, isAnimatedGif: Boolean) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            socialRepo.updateAvatarUri(uri, isAnimatedGif, user.effectiveVipLevel())
                .onSuccess { postStatus(if (isAnimatedGif) "VIP 12 Animated GIF DP updated!" else "Profile avatar updated!") }
                .onFailure { postStatus(it.localizedMessage ?: "Avatar update failed") }
        }
    }

    // --- PANEL 1: MASTER SUPER ADMIN ---

    fun superAdminUpdateUser(
        digitalId: String,
        vipLevel: Int?,
        gamerTag: Boolean?,
        grantLv100: Boolean?,
        customNameFrameText: String?,
        specialFrameId: String?,
        banned: Boolean?
    ) {
        viewModelScope.launch {
            roomRepo.superAdminUpdateUserByDigitalId(
                digitalId, vipLevel, gamerTag, grantLv100, customNameFrameText, specialFrameId, banned
            ).onSuccess { postStatus(it) }
                .onFailure { postStatus(it.localizedMessage ?: "Super Admin update failed") }
        }
    }

    fun superAdminToggleRoomPublic(room: VoiceRoom, makePublic: Boolean) {
        viewModelScope.launch {
            roomRepo.updateRoomSettings(room = room, publicRoom = makePublic)
                .onSuccess { postStatus("${room.title} is now ${if (makePublic) "PUBLIC" else "UNPUBLIC (Hidden)"}.") }
                .onFailure { postStatus(it.localizedMessage ?: "Toggle failed") }
        }
    }

    fun superAdminUpdateConfig(upiId: String, merchantName: String, boardTitle: String) {
        viewModelScope.launch {
            roomRepo.superAdminUpdatePlatformConfig(upiId, merchantName, boardTitle)
                .onSuccess { postStatus("Owner Merchant UPI & Official Board updated!") }
                .onFailure { postStatus(it.localizedMessage ?: "Config update failed") }
        }
    }

    fun superAdminApproveAgency(agencyId: String, approve: Boolean) {
        viewModelScope.launch {
            roomRepo.approveAgencyBySuperAdmin(agencyId, approve)
                .onSuccess { postStatus(if (approve) "Agency Approved!" else "Agency Suspended") }
                .onFailure { postStatus(it.localizedMessage ?: "Agency action failed") }
        }
    }

    fun superAdminResolveHostRequest(requestId: String, approve: Boolean) {
        viewModelScope.launch {
            roomRepo.resolveHostRequest(requestId, approve)
                .onSuccess { postStatus("Host request ${if (approve) "Approved" else "Rejected"}.") }
                .onFailure { postStatus(it.localizedMessage ?: "Request update failed") }
        }
    }

    // --- PANEL 2: HOST & AGENCY ---

    fun createAgency(name: String) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            roomRepo.createAgency(user, name)
                .onSuccess { postStatus("Agency '$name' submitted for Master Super Admin approval!") }
                .onFailure { postStatus(it.localizedMessage ?: "Agency creation failed") }
        }
    }

    fun approveHostIntoAgency(agency: Agency, digitalId: String, shift: String, targetCoins: Long) {
        viewModelScope.launch {
            roomRepo.addHostToAgencyByDigitalId(agency, digitalId, shift, targetCoins)
                .onSuccess { postStatus(it) }
                .onFailure { postStatus(it.localizedMessage ?: "Host approval failed") }
        }
    }

    fun submitHostRequest(requestType: String, details: String) {
        val user = currentUser() ?: return
        viewModelScope.launch {
            roomRepo.submitHostRequest(user, requestType, details)
                .onSuccess { postStatus("Request sent directly to Master Super Admin!") }
                .onFailure { postStatus(it.localizedMessage ?: "Request failed") }
        }
    }

    private fun unwrapFirestoreError(error: Throwable, fallback: String): UiState.Error {
        val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsErr == null && error is CancellationException) throw error
        val root = fsErr ?: error
        Log.w(tag, fallback, root)
        return UiState.Error(root.message ?: fallback)
    }

    override fun onCleared() {
        super.onCleared()
        audioEngine.release()
    }
}
