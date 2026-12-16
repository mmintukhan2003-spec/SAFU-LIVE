package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

data class GiftSendOutcome(
    val gift: GiftItem,
    val triggeredGlobalBanner: Boolean,
    val triggeredRocketTier: Int,
    val reached150MRocketReward: Boolean
)

data class RocketCatchOutcome(
    val coinsWon: Long,
    val awardedRocketIdFrame3d: Boolean,
    val awardedCdEntryFrame3d: Boolean
)

class RoomAndEconomyRepository(
    private val db: FirebaseFirestore,
    private val socialRepo: UserAndSocialRepository,
    private val auth: FirebaseAuth = Firebase.auth
) {

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Google Sign-In required.")

    /**
     * Observes Public rooms + rooms owned by current user (matching firestore.rules without blanket list).
     * Admins also see all Unpublic rooms cleanly.
     */
    fun observeVisibleRooms(uid: String, isAdmin: Boolean): Flow<List<VoiceRoom>> = flow {
        val publicFlow = db.collection("rooms")
            .whereEqualTo("publicRoom", true)
            .snapshots()
            .map { it.toObjects(VoiceRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

        val ownedFlow = db.collection("rooms")
            .whereEqualTo("ownerUid", uid)
            .snapshots()
            .map { it.toObjects(VoiceRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

        val mergedFlow = if (isAdmin) {
            db.collection("rooms")
                .snapshots()
                .map { it.toObjects(VoiceRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        } else {
            combine(publicFlow, ownedFlow) { pub, own ->
                (pub + own).distinctBy { it.id }
            }
        }

        emitAll(
            mergedFlow
                .map { list ->
                    list.sortedWith(
                        compareByDescending<VoiceRoom> { it.officialBoard }
                            .thenByDescending { it.isRoomCurrentlyLive() }
                            .thenByDescending { it.listenerCount }
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, "rooms")
                    }
                    throw error
                }
        )
    }

    fun observeRoom(roomId: String): Flow<VoiceRoom?> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomId"
        emitAll(
            db.collection("rooms").document(roomId)
                .snapshots()
                .map { it.toObject(VoiceRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeRoomMessages(roomId: String): Flow<List<RoomMessage>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomId/messages"
        emitAll(
            db.collection("rooms").document(roomId).collection("messages")
                .whereEqualTo("roomId", roomId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RoomMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: 0L }
                        .takeLast(80)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeGlobalBroadcasts(): Flow<List<GlobalBroadcast>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("globalBroadcasts")
                .whereEqualTo("activeBroadcast", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GlobalBroadcast::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                        .take(5)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, "globalBroadcasts")
                    }
                    throw error
                }
        )
    }

    fun observePlatformConfig(): Flow<PlatformConfig> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("platformConfig").document("public")
                .snapshots()
                .map { snap ->
                    snap.toObject(PlatformConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: PlatformConfig()
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, "platformConfig/public")
                    }
                    throw error
                }
        )
    }

    fun observePlatformTreasury(): Flow<PlatformTreasury> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("platformLedger").document("treasury")
                .snapshots()
                .map { snap ->
                    snap.toObject(PlatformTreasury::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: PlatformTreasury()
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, "platformLedger/treasury")
                    }
                    throw error
                }
        )
    }

    fun observeAgencies(): Flow<List<Agency>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("agencies")
                .whereEqualTo("publicListing", true)
                .snapshots()
                .map { it.toObjects(Agency::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, "agencies")
                    }
                    throw error
                }
        )
    }

    fun observeHostRequests(uid: String, isAdmin: Boolean): Flow<List<HostRequest>> = flow {
        val query = if (isAdmin) {
            db.collection("hostRequests")
        } else {
            db.collection("hostRequests").whereEqualTo("hostUid", uid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(HostRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, "hostRequests")
                    }
                    throw error
                }
        )
    }

    /** Ensures the 24/7 Official Board, PlatformConfig, and Treasury docs exist cleanly on first launch. */
    suspend fun ensureOfficialBoardAndPlatformDocs(currentUser: UserAccount): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val boardRef = db.collection("rooms").document("official_board")
            if (!boardRef.get().await().exists()) {
                val officialSeats = (0 until 10).map { idx ->
                    mapOf(
                        "seatIndex" to idx,
                        "occupantUid" to "",
                        "occupantName" to "",
                        "occupantDigitalId" to "",
                        "occupantVipLevel" to 0,
                        "occupantAccountLevel" to 1,
                        "occupantFrameId" to "",
                        "occupantCustomNameFrame" to "",
                        "occupantGamerTag" to false,
                        "muted" to false,
                        "locked" to false,
                        "vipOnlySeat" to (idx < 2) // Top 2 seats reserved for Level 100 / VIP privileges
                    )
                }
                boardRef.set(
                    mapOf(
                        "ownerUid" to uid,
                        "ownerName" to "RUMIVO Official",
                        "ownerDigitalId" to "RM-000001",
                        "title" to "RUMIVO Official Board",
                        "officialBoard" to true,
                        "publicRoom" to true,
                        "liveActive" to true,
                        "activeHostOrAdminUids" to listOf("rumivo_official_24x7"),
                        "adminUids" to emptyList<String>(),
                        "roomLevel" to 125,
                        "roomExp" to 1_500_000L,
                        "seatCount" to 10,
                        "coupleModeEnabled" to false,
                        "themeId" to "royal_palace",
                        "passwordPin" to "",
                        "youtubeTitle" to "RUMIVO Royal Gala Mix",
                        "youtubeUrl" to "https://www.youtube.com/watch?v=jfKfPfyJRdk",
                        "musicPlaying" to true,
                        "rocketPoolCoins" to 12_500_000L,
                        "rocketTier" to 0,
                        "rocketActiveUntilMs" to 0L,
                        "rocketLauncherName" to "",
                        "rocketCaughtUids" to emptyList<String>(),
                        "seats" to officialSeats,
                        "micQueueUids" to emptyList<String>(),
                        "listenerCount" to 128,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val configRef = db.collection("platformConfig").document("public")
            if (!configRef.get().await().exists()) {
                configRef.set(
                    mapOf(
                        "ownerUpiId" to "rumivo.official@upi",
                        "ownerMerchantName" to "RUMIVO Official Entertainment",
                        "officialBoardTitle" to "RUMIVO Official Board",
                        "welcomeCoins" to 50_000L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val treasuryRef = db.collection("platformLedger").document("treasury")
            try {
                if (!treasuryRef.get().await().exists()) {
                    treasuryRef.set(
                        mapOf(
                            "totalInrRevenue" to 0L,
                            "companyRocketVaultCoins" to 0L,
                            "totalRechargesCount" to 0L,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } catch (_: Exception) {
                // Already exists or non-admin; safe to ignore on bootstrap
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "rooms/official_board")
            Result.failure(e)
        }
    }

    /** Creates a new user Voice Room (Offline/Closed by default until Owner or Admin enters). */
    suspend fun createVoiceRoom(
        owner: UserAccount,
        title: String,
        seatCount: Int = 10,
        publicRoom: Boolean = true,
        passwordPin: String = ""
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanTitle = title.trim().ifBlank { "${owner.displayName}'s Royal Party" }.take(80)
        val validSeats = if (seatCount in listOf(10, 15, 21)) seatCount else 10
        val docRef = db.collection("rooms").document()
        return try {
            val seats = (0 until validSeats).map { idx -> emptySeatMap(idx) }
            docRef.set(
                mapOf(
                    "ownerUid" to uid,
                    "ownerName" to owner.displayName.take(60),
                    "ownerDigitalId" to owner.digitalId.take(24),
                    "title" to cleanTitle,
                    "officialBoard" to false,
                    "publicRoom" to publicRoom,
                    "liveActive" to false, // Strict Rule: Offline/Closed by default until Host/Admin enters
                    "activeHostOrAdminUids" to emptyList<String>(),
                    "adminUids" to emptyList<String>(),
                    "roomLevel" to 1,
                    "roomExp" to 0L,
                    "seatCount" to validSeats,
                    "coupleModeEnabled" to false,
                    "themeId" to "royal_palace",
                    "passwordPin" to passwordPin.trim().take(12),
                    "youtubeTitle" to "Lofi Royal Lounge Beats",
                    "youtubeUrl" to "https://www.youtube.com/watch?v=jfKfPfyJRdk",
                    "musicPlaying" to false,
                    "rocketPoolCoins" to 0L,
                    "rocketTier" to 0,
                    "rocketActiveUntilMs" to 0L,
                    "rocketLauncherName" to "",
                    "rocketCaughtUids" to emptyList<String>(),
                    "seats" to seats,
                    "micQueueUids" to emptyList<String>(),
                    "listenerCount" to 0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Strict Room Activation Rule:
     * Regular rooms become Active/Live ONLY when Owner or an assigned Room Admin enters.
     * Official Board remains Active/Live 24/7.
     */
    suspend fun enterRoom(room: VoiceRoom, user: UserAccount): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val isHostOrAdmin = room.ownerUid == uid || uid in room.adminUids
        val roomRef = db.collection("rooms").document(room.id)
        return try {
            val updates = mutableMapOf<String, Any>(
                "listenerCount" to (room.listenerCount + 1).coerceAtLeast(1),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isHostOrAdmin) {
                val updatedHosts = (room.activeHostOrAdminUids + uid).distinct().take(15)
                updates["activeHostOrAdminUids"] = updatedHosts
                updates["liveActive"] = true
            }
            roomRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    /** Fetches a room by ID and activates it cleanly when the Host or Admin enters right after creation. */
    suspend fun enterRoomById(roomId: String, user: UserAccount): Result<Unit> {
        return try {
            val snap = db.collection("rooms").document(roomId).get().await()
            val room = snap.toObject(VoiceRoom::class.java)
                ?: return Result.failure(IllegalStateException("Room not found."))
            enterRoom(room, user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "rooms/$roomId")
            Result.failure(e)
        }
    }

    /**
     * Strict Room Auto-Close Rule:
     * When Owner/Admin leaves, remove them from activeHostOrAdminUids; if empty and not Official Board, auto-close!
     */
    suspend fun leaveRoom(room: VoiceRoom): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val isHostOrAdmin = room.ownerUid == uid || uid in room.adminUids
        val roomRef = db.collection("rooms").document(room.id)
        return try {
            val cleanedSeats = room.seats.map { seat ->
                if (seat.occupantUid == uid) emptySeatMap(seat.seatIndex, seat.vipOnlySeat) else seatToMap(seat)
            }
            val updates = mutableMapOf<String, Any>(
                "seats" to cleanedSeats,
                "micQueueUids" to room.micQueueUids.filterNot { it == uid },
                "listenerCount" to (room.listenerCount - 1).coerceAtLeast(if (room.officialBoard) 1 else 0),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isHostOrAdmin && !room.officialBoard) {
                val remaining = room.activeHostOrAdminUids.filterNot { it == uid }
                updates["activeHostOrAdminUids"] = remaining
                updates["liveActive"] = remaining.isNotEmpty()
            }
            roomRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun takeOrLeaveSeat(room: VoiceRoom, seatIndex: Int, user: UserAccount): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val existingSeats = buildNormalizedSeats(room)
        if (seatIndex !in existingSeats.indices) {
            return Result.failure(IllegalArgumentException("Invalid seat index"))
        }
        val target = existingSeats[seatIndex]
        if (target.vipOnlySeat && room.officialBoard && !user.hasLevel100Privilege() && user.effectiveVipLevel() < 6) {
            return Result.failure(IllegalStateException("VIP Official Board Seat requires Account Level 100 or VIP 6+."))
        }
        if (target.occupantUid.isNotBlank() && target.occupantUid != uid) {
            return Result.failure(IllegalStateException("Seat is already occupied."))
        }

        val updatedSeats = existingSeats.map { s ->
            when {
                s.seatIndex == seatIndex && s.occupantUid == uid -> emptySeatMap(s.seatIndex, s.vipOnlySeat)
                s.seatIndex == seatIndex -> mapOf(
                    "seatIndex" to s.seatIndex,
                    "occupantUid" to uid,
                    "occupantName" to user.displayName.take(60),
                    "occupantDigitalId" to user.digitalId.take(24),
                    "occupantVipLevel" to user.effectiveVipLevel(),
                    "occupantAccountLevel" to user.accountLevel,
                    "occupantFrameId" to user.activeFrameId,
                    "occupantCustomNameFrame" to user.customNameFrameText,
                    "occupantGamerTag" to user.hasActiveGamerTag(),
                    "muted" to false,
                    "locked" to false,
                    "vipOnlySeat" to s.vipOnlySeat
                )
                s.occupantUid == uid -> emptySeatMap(s.seatIndex, s.vipOnlySeat)
                else -> seatToMap(s)
            }
        }

        val roomRef = db.collection("rooms").document(room.id)
        return try {
            roomRef.update(
                mapOf(
                    "seats" to updatedSeats,
                    "micQueueUids" to room.micQueueUids.filterNot { it == uid },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val message = if (target.occupantUid == uid) "Stepped down from Seat #${seatIndex + 1}" else "Seated on Mic #${seatIndex + 1}"
            Result.success(message)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun toggleMicQueue(room: VoiceRoom): Result<Boolean> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val inQueue = uid in room.micQueueUids
        val updated = if (inQueue) room.micQueueUids.filterNot { it == uid } else (room.micQueueUids + uid).distinct().take(30)
        return updateRoomFields(room.id, mapOf("micQueueUids" to updated)).map { !inQueue }
    }

    suspend fun updateRoomSettings(
        room: VoiceRoom,
        seatCount: Int = room.seatCount,
        coupleModeEnabled: Boolean = room.coupleModeEnabled,
        publicRoom: Boolean = room.publicRoom,
        themeId: String = room.themeId,
        passwordPin: String = room.passwordPin,
        youtubeTitle: String = room.youtubeTitle,
        youtubeUrl: String = room.youtubeUrl,
        musicPlaying: Boolean = room.musicPlaying
    ): Result<Unit> {
        val validSeats = if (seatCount in listOf(10, 15, 21)) seatCount else 10
        val currentSeats = buildNormalizedSeats(room)
        val resizedSeats = (0 until validSeats).map { idx ->
            val existing = currentSeats.getOrNull(idx)
            if (existing != null) seatToMap(existing) else emptySeatMap(idx, room.officialBoard && idx < 2)
        }
        return updateRoomFields(
            room.id,
            mapOf(
                "seatCount" to validSeats,
                "seats" to resizedSeats,
                "coupleModeEnabled" to coupleModeEnabled,
                "publicRoom" to publicRoom,
                "themeId" to themeId.take(40),
                "passwordPin" to passwordPin.trim().take(12),
                "youtubeTitle" to youtubeTitle.trim().take(120),
                "youtubeUrl" to youtubeUrl.trim().take(300),
                "musicPlaying" to musicPlaying
            )
        )
    }

    /** Enforces exact Room Admin Limit: max 5 for Room Lv.1-119, max 10 for Room Lv.120+. */
    suspend fun addOrRemoveRoomAdmin(room: VoiceRoom, targetUid: String, add: Boolean): Result<String> {
        val maxAdmins = room.maxAdminSlots()
        val updated = if (add) {
            if (targetUid in room.adminUids) return Result.success("User is already a Room Admin.")
            if (room.adminUids.size >= maxAdmins) {
                return Result.failure(
                    IllegalStateException(
                        if (room.roomLevel < 120) "Admin limit reached (${room.adminUids.size}/5). Reach Room Level 120 to unlock 10 admin slots!"
                        else "Maximum 10 Room Admins reached (10/10)."
                    )
                )
            }
            room.adminUids + targetUid
        } else {
            room.adminUids.filterNot { it == targetUid }
        }
        return updateRoomFields(room.id, mapOf("adminUids" to updated)).map {
            "Admins: ${updated.size}/$maxAdmins"
        }
    }

    suspend fun sendRoomMessage(
        roomId: String,
        sender: UserAccount,
        text: String,
        imageUri: String = "",
        voiceTranscript: Boolean = false
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (imageUri.isNotBlank() && sender.effectiveVipLevel() < 1) {
            return Result.failure(IllegalStateException("Chat photo sharing is exclusive to VIP 1–12 members."))
        }
        val cleanText = text.trim().ifBlank { if (imageUri.isNotBlank()) "📷 Shared a VIP Photo" else "" }.take(500)
        if (cleanText.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty"))

        val msgRef = db.collection("rooms").document(roomId).collection("messages").document()
        return try {
            val payload = mutableMapOf<String, Any>(
                "roomId" to roomId,
                "senderUid" to uid,
                "senderName" to sender.displayName.take(60),
                "senderVipLevel" to sender.effectiveVipLevel(),
                "senderAccountLevel" to sender.accountLevel.coerceIn(1, 500),
                "senderGamerTag" to sender.hasActiveGamerTag(),
                "originalText" to cleanText,
                "sourceLanguage" to sender.accountLanguage.ifBlank { "English" }.take(40),
                "voiceTranscript" to voiceTranscript,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (imageUri.isNotBlank()) {
                payload["imageUri"] = imageUri.take(600)
            }
            msgRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    /**
     * Tiered Gift Box (50 Coins up to 50M Royal Palace) + CP Gifts + 5M+ All-Room Global Broadcast Banner
     * + 5-Tier Rocket Event (15M, 75M, 99M, 130M, 150M) with 25% routed to Company Treasury!
     */
    suspend fun sendGift(
        room: VoiceRoom,
        sender: UserAccount,
        gift: GiftItem,
        recipientName: String
    ): Result<GiftSendOutcome> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (gift.isCpOnly && sender.cpPartnerUid.isBlank()) {
            return Result.failure(IllegalStateException("CP Gifts are exclusively unlocked for paired Couples!"))
        }
        if (sender.coins < gift.coins) {
            return Result.failure(IllegalStateException("Not enough coins (${RumivoCatalogs.formatCoins(gift.coins)} required). Recharge INR to top up!"))
        }

        return try {
            val newBalance = sender.coins - gift.coins
            val newAccountLevel = (sender.accountLevel + (gift.coins / 250_000L).toInt().coerceAtLeast(if (gift.coins >= 5000) 1 else 0)).coerceAtMost(500)
            val updatedFrames = sender.ownedFrames.toMutableList()
            val leveledUpTo100 = sender.accountLevel < 100 && newAccountLevel >= 100
            if (leveledUpTo100 && "frame_lv100" !in updatedFrames) {
                updatedFrames.add("frame_lv100")
            }

            // Room EXP & Level growth + 5-Tier Rocket Pool check
            val oldPool = room.rocketPoolCoins
            val newPool = oldPool + gift.coins
            val newRoomExp = room.roomExp + (gift.coins / 100L).coerceAtLeast(10L)
            val newRoomLevel = (room.roomLevel + (gift.coins / 5_000_000L).toInt()).coerceAtMost(500)

            var triggeredTier = 0
            for (i in RumivoCatalogs.rocketMilestones.indices) {
                val threshold = RumivoCatalogs.rocketMilestones[i]
                if (oldPool < threshold && newPool >= threshold) {
                    triggeredTier = i + 1
                }
            }

            val reached150M = triggeredTier == 5
            var bonusCoins = 0L
            var pkCardDelta = 0
            if (reached150M) {
                // 150M Milestone: gives Host/Top Gifter 100M Coins + Golden Rocket Frame + PK Card
                bonusCoins = 100_000_000L
                pkCardDelta = 1
                if ("frame_golden_rocket" !in updatedFrames) updatedFrames.add("frame_golden_rocket")
            }

            // CP Level boost for CP Gifts
            val newCpLevel = if (gift.isCpOnly && sender.cpPartnerUid.isNotBlank()) {
                val gain = when {
                    gift.coins >= 5_000_000L -> 15
                    gift.coins >= 500_000L -> 5
                    gift.coins >= 100_000L -> 3
                    else -> 1
                }
                (sender.cpLevel + gain).coerceAtMost(200)
            } else sender.cpLevel

            // Update sender wallet & progression
            val userUpdates = mutableMapOf<String, Any>(
                "coins" to (newBalance + bonusCoins),
                "accountLevel" to newAccountLevel,
                "ownedFrames" to updatedFrames.take(60),
                "cpLevel" to newCpLevel,
                "pkCards" to (sender.pkCards + pkCardDelta),
                "dailyGiftEarnings" to (sender.dailyGiftEarnings + gift.coins),
                "monthlyGiftEarnings" to (sender.monthlyGiftEarnings + gift.coins),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (leveledUpTo100) {
                userUpdates["activeFrameId"] = "frame_lv100"
            }
            db.collection("users").document(uid).update(userUpdates).await()
            db.collection("directory").document(uid).update(
                mapOf(
                    "accountLevel" to newAccountLevel,
                    "cpLevel" to newCpLevel,
                    "activeFrameId" to (if (leveledUpTo100) "frame_lv100" else sender.activeFrameId),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Update room exp, rocket pool, and launch 20-second Rocket Catch Window if milestone crossed
            val roomUpdates = mutableMapOf<String, Any>(
                "roomExp" to newRoomExp,
                "roomLevel" to newRoomLevel,
                "rocketPoolCoins" to (if (reached150M) 0L else newPool),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (triggeredTier > 0) {
                roomUpdates["rocketTier"] = triggeredTier
                roomUpdates["rocketActiveUntilMs"] = System.currentTimeMillis() + 20_000L
                roomUpdates["rocketLauncherName"] = sender.displayName.take(60)
                roomUpdates["rocketCaughtUids"] = emptyList<String>()

                // Route 25% of Rocket Pool milestone directly to Company Treasury Vault
                val milestoneCoins = RumivoCatalogs.rocketMilestones[triggeredTier - 1]
                val companyVaultShare = (milestoneCoins * 25L) / 100L
                creditTreasury(inrDelta = 0L, rocketVaultCoinsDelta = companyVaultShare, rechargesDelta = 0L)
            }
            db.collection("rooms").document(room.id).update(roomUpdates).await()

            // All-Room Global Broadcast Banner for Mega Gifts (5M+ Coins)
            val triggerBanner = gift.coins >= 5_000_000L
            if (triggerBanner) {
                db.collection("globalBroadcasts").document().set(
                    mapOf(
                        "senderUid" to uid,
                        "senderName" to sender.displayName.take(60),
                        "receiverName" to recipientName.ifBlank { room.ownerName }.take(60),
                        "giftName" to gift.name.take(60),
                        "giftCoins" to gift.coins,
                        "roomTitle" to room.title.take(80),
                        "activeBroadcast" to true,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // Announce gift in room chat
            sendRoomMessage(
                roomId = room.id,
                sender = sender,
                text = "Sent ${gift.emoji} ${gift.name} (${RumivoCatalogs.formatCoins(gift.coins)} Coins) to ${recipientName.ifBlank { room.ownerName }}!"
            )

            Result.success(
                GiftSendOutcome(
                    gift = gift,
                    triggeredGlobalBanner = triggerBanner,
                    triggeredRocketTier = triggeredTier,
                    reached150MRocketReward = reached150M
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "rooms/${room.id}")
            Result.failure(e)
        }
    }

    /**
     * Unlimited users can catch an active Rocket within its 20-second window to win:
     * 3-day Rocket ID Frame + 3-day CD/Entry Frame + random 1,000-10,000 coins!
     */
    suspend fun catchActiveRocket(room: VoiceRoom, user: UserAccount): Result<RocketCatchOutcome> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val nowMs = System.currentTimeMillis()
        if (room.rocketTier <= 0 || nowMs > room.rocketActiveUntilMs) {
            return Result.failure(IllegalStateException("Rocket catch window (20s) has ended."))
        }
        if (uid in room.rocketCaughtUids) {
            return Result.failure(IllegalStateException("You already caught this Rocket!"))
        }

        val coinsWon = Random.nextLong(1_000L, 10_001L)
        return try {
            val updatedFrames = user.ownedFrames.toMutableList()
            if ("frame_rocket_id_3d" !in updatedFrames) updatedFrames.add("frame_rocket_id_3d")
            if ("frame_cd_entry_3d" !in updatedFrames) updatedFrames.add("frame_cd_entry_3d")

            db.collection("users").document(uid).update(
                mapOf(
                    "coins" to (user.coins + coinsWon),
                    "ownedFrames" to updatedFrames.take(60),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val updatedCaught = (room.rocketCaughtUids + uid).distinct().take(200)
            db.collection("rooms").document(room.id).update(
                mapOf(
                    "rocketCaughtUids" to updatedCaught,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            socialRepo.sendInboxReceipt(
                recipientUid = uid,
                title = "Tier ${room.rocketTier} Rocket Caught!",
                body = "Won ${RumivoCatalogs.formatCoins(coinsWon)} Coins + 3-Day Rocket ID Frame + 3-Day CD/Entry Frame!",
                coinsDelta = coinsWon
            )

            Result.success(
                RocketCatchOutcome(
                    coinsWon = coinsWon,
                    awardedRocketIdFrame3d = true,
                    awardedCdEntryFrame3d = true
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "rooms/${room.id}")
            Result.failure(e)
        }
    }

    /** Coin Frame Store (Frame Mall): Buy 7-day or 30-day frame with coins. */
    suspend fun purchaseFrame(user: UserAccount, product: FrameProduct, is30Days: Boolean): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val price = if (is30Days) product.price30Days else product.price7Days
        if (user.coins < price) {
            return Result.failure(IllegalStateException("Insufficient coins (${RumivoCatalogs.formatCoins(price)} required)."))
        }
        return try {
            val frames = (user.ownedFrames + product.id).distinct().take(60)
            db.collection("users").document(uid).update(
                mapOf(
                    "coins" to (user.coins - price),
                    "ownedFrames" to frames,
                    "activeFrameId" to product.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("directory").document(uid).update(
                mapOf(
                    "activeFrameId" to product.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val durationLabel = if (is30Days) "30-Day" else "7-Day"
            socialRepo.sendInboxReceipt(
                recipientUid = uid,
                title = "Frame Mall Purchase: ${product.title}",
                body = "Unlocked $durationLabel ${product.title} for ${RumivoCatalogs.formatCoins(price)} Coins and equipped it!",
                coinsDelta = -price
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    /** Play Coin Spin Mini-Game (contributes to the ₹15,000 Recharge + Coin Gameplay GAMER tag rule). */
    suspend fun playCoinMiniGame(user: UserAccount, wager: Long = 5_000L): Result<Pair<Long, Boolean>> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (user.coins < wager) {
            return Result.failure(IllegalStateException("Need ${RumivoCatalogs.formatCoins(wager)} Coins to play Coin Spin."))
        }
        val wonCoins = listOf(0L, wager, wager * 2, wager * 3).random()
        val netCoins = (user.coins - wager + wonCoins).coerceAtLeast(0L)
        // Strict Rule: Zero GAMER tag for non-recharge free play; requires >= ₹15,000 Recharge + Coin Gameplay
        val unlockGamerTag = user.cumulativeRechargeInr >= 15_000L
        return try {
            val newGamer = user.gamerTag || unlockGamerTag
            db.collection("users").document(uid).update(
                mapOf(
                    "coins" to netCoins,
                    "playedCoinGame" to true,
                    "gamerTag" to newGamer,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("directory").document(uid).update(
                mapOf(
                    "gamerTag" to newGamer,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(wonCoins to (unlockGamerTag && !user.gamerTag))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    /**
     * 100% Owner-Direct INR (₹) Auto-Recharge:
     * Credits coins immediately, tracks cumulative INR for ₹10,000 Custom Name Frame & ₹15,000 + Coin Game GAMER tag,
     * auto-grants VIP progression (with strict 7-day cap on VIP 1), logs 100% INR to Owner Treasury, and sends Inbox receipt.
     */
    suspend fun completeInrRecharge(user: UserAccount, pkg: RechargePackage): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val newCoins = user.coins + pkg.coins
            val newCumulativeInr = user.cumulativeRechargeInr + pkg.inrAmount
            val unlockedCustomFrame = newCumulativeInr >= 10_000L
            val unlockedGamerTag = newCumulativeInr >= 15_000L && user.playedCoinGame

            val frames = user.ownedFrames.toMutableList()
            var customText = user.customNameFrameText
            if (unlockedCustomFrame) {
                if ("custom_name" !in frames) frames.add("custom_name")
                if (customText.isBlank()) customText = user.displayName.take(24)
            }

            // VIP progression: VIP 1 strictly expires after 7 days!
            var newVipLevel = user.effectiveVipLevel()
            var newVipExpiresMs = user.vipExpiresAtMs
            val targetVip = when {
                newCumulativeInr >= 50_000L -> 12
                newCumulativeInr >= 25_000L -> 9
                newCumulativeInr >= 15_000L -> 6
                newCumulativeInr >= 5_000L -> 3
                newCumulativeInr >= 1_000L -> 2
                else -> 1
            }
            if (targetVip > newVipLevel) {
                newVipLevel = targetVip
                newVipExpiresMs = if (newVipLevel == 1) {
                    System.currentTimeMillis() + 7L * 24L * 60L * 60L * 1000L
                } else {
                    System.currentTimeMillis() + 30L * 24L * 60L * 60L * 1000L
                }
            }

            val finalGamerTag = user.gamerTag || unlockedGamerTag
            db.collection("users").document(uid).update(
                mapOf(
                    "coins" to newCoins,
                    "cumulativeRechargeInr" to newCumulativeInr,
                    "vipLevel" to newVipLevel,
                    "vipExpiresAtMs" to newVipExpiresMs,
                    "gamerTag" to finalGamerTag,
                    "ownedFrames" to frames.take(60),
                    "customNameFrameText" to customText,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("directory").document(uid).update(
                mapOf(
                    "vipLevel" to newVipLevel,
                    "gamerTag" to finalGamerTag,
                    "customNameFrameText" to customText,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Route 100% of INR revenue to Owner Treasury Ledger
            creditTreasury(inrDelta = pkg.inrAmount, rocketVaultCoinsDelta = 0L, rechargesDelta = 1L)

            val extras = buildList {
                if (unlockedCustomFrame && !user.hasCustomNameFrameUnlocked()) add("₹10,000 Custom Name Frame Unlocked!")
                if (unlockedGamerTag && !user.gamerTag) add("Glowing GAMER Tag Unlocked!")
                if (newVipLevel == 1) add("VIP 1 Activated (7-Day Strictly Timed)")
            }.joinToString(" • ")

            socialRepo.sendInboxReceipt(
                recipientUid = uid,
                title = "INR Recharge Receipt — ₹${pkg.inrAmount}",
                body = "Credited ${RumivoCatalogs.formatCoins(pkg.coins)} Coins instantly! Owner-Direct UPI Payment confirmed. ${extras}",
                amountInr = pkg.inrAmount,
                coinsDelta = pkg.coins
            )
            Result.success(extras.ifBlank { "Instant auto-credit complete!" })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    // --- PANEL 1: MASTER SUPER ADMIN CONTROLS ---

    suspend fun superAdminUpdateUserByDigitalId(
        digitalId: String,
        vipLevel: Int?,
        gamerTag: Boolean?,
        grantLv100: Boolean?,
        customNameFrameText: String?,
        specialFrameId: String?,
        banned: Boolean?
    ): Result<String> {
        return try {
            val snap = db.collection("directory")
                .whereEqualTo("digitalId", digitalId.trim())
                .whereEqualTo("publicVisible", true)
                .get()
                .await()
            val dirDoc = snap.documents.firstOrNull()
                ?: return Result.failure(IllegalArgumentException("No user found with Digital ID $digitalId"))
            val targetUid = dirDoc.id
            val userSnap = db.collection("users").document(targetUid).get().await()
            val targetUser = userSnap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("User record unavailable."))

            val userUpdates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            val dirUpdates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            val frames = targetUser.ownedFrames.toMutableList()

            if (vipLevel != null) {
                val clamped = vipLevel.coerceIn(0, 12)
                userUpdates["vipLevel"] = clamped
                dirUpdates["vipLevel"] = clamped
                userUpdates["vipExpiresAtMs"] = when (clamped) {
                    0 -> 0L
                    1 -> System.currentTimeMillis() + 7L * 24L * 60L * 60L * 1000L // Strict 7-day cap
                    else -> System.currentTimeMillis() + 30L * 24L * 60L * 60L * 1000L
                }
            }
            if (gamerTag != null) {
                userUpdates["gamerTag"] = gamerTag
                dirUpdates["gamerTag"] = gamerTag
            }
            if (grantLv100 == true) {
                userUpdates["accountLevel"] = targetUser.accountLevel.coerceAtLeast(100)
                dirUpdates["accountLevel"] = targetUser.accountLevel.coerceAtLeast(100)
                if ("frame_lv100" !in frames) frames.add("frame_lv100")
                userUpdates["activeFrameId"] = "frame_lv100"
                dirUpdates["activeFrameId"] = "frame_lv100"
            }
            if (!customNameFrameText.isNullOrBlank()) {
                val cleanText = customNameFrameText.trim().take(40)
                if ("custom_name" !in frames) frames.add("custom_name")
                userUpdates["customNameFrameText"] = cleanText
                dirUpdates["customNameFrameText"] = cleanText
                userUpdates["activeFrameId"] = "custom_name"
                dirUpdates["activeFrameId"] = "custom_name"
            }
            if (!specialFrameId.isNullOrBlank()) {
                if (specialFrameId !in frames) frames.add(specialFrameId)
                userUpdates["activeFrameId"] = specialFrameId
                dirUpdates["activeFrameId"] = specialFrameId
            }
            if (banned != null) {
                userUpdates["banned"] = banned
                dirUpdates["banned"] = banned
            }
            userUpdates["ownedFrames"] = frames.take(60)

            db.collection("users").document(targetUid).update(userUpdates).await()
            db.collection("directory").document(targetUid).update(dirUpdates).await()

            socialRepo.sendInboxReceipt(
                recipientUid = targetUid,
                title = "RUMIVO Official Privilege Update",
                body = "Master Super Admin updated your Royal privileges (VIP/Frames/Status)."
            )
            Result.success("Updated ${targetUser.displayName} (${targetUser.digitalId}) successfully.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users")
            Result.failure(e)
        }
    }

    suspend fun superAdminUpdatePlatformConfig(upiId: String, merchantName: String, boardTitle: String): Result<Unit> {
        val docRef = db.collection("platformConfig").document("public")
        return try {
            docRef.update(
                mapOf(
                    "ownerUpiId" to upiId.trim().take(100),
                    "ownerMerchantName" to merchantName.trim().take(80),
                    "officialBoardTitle" to boardTitle.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("rooms").document("official_board").update(
                mapOf(
                    "title" to boardTitle.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    // --- PANEL 2: HOST & AGENCY MANAGEMENT ---

    suspend fun createAgency(owner: UserAccount, agencyName: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = db.collection("agencies").document()
        return try {
            docRef.set(
                mapOf(
                    "ownerUid" to uid,
                    "ownerName" to owner.displayName.take(60),
                    "agencyName" to agencyName.trim().take(80),
                    "approved" to false,
                    "hostUids" to listOf(uid),
                    "hostRecords" to listOf(
                        mapOf(
                            "hostUid" to uid,
                            "hostName" to owner.displayName.take(60),
                            "hostDigitalId" to owner.digitalId.take(24),
                            "activeHours" to owner.activeShiftHours,
                            "dutyShift" to "Prime 8PM-11PM",
                            "giftCoinTarget" to 10_000_000L,
                            "giftCoinsAchieved" to owner.monthlyGiftEarnings
                        )
                    ),
                    "publicListing" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun approveAgencyBySuperAdmin(agencyId: String, approved: Boolean): Result<Unit> {
        val docRef = db.collection("agencies").document(agencyId)
        return try {
            docRef.update(
                mapOf("approved" to approved, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun addHostToAgencyByDigitalId(agency: Agency, digitalId: String, dutyShift: String, targetCoins: Long): Result<String> {
        return try {
            val snap = db.collection("directory")
                .whereEqualTo("digitalId", digitalId.trim())
                .whereEqualTo("publicVisible", true)
                .get()
                .await()
            val dir = snap.documents.firstOrNull()
                ?.toObject(DirectoryProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalArgumentException("No Host found for Digital ID $digitalId"))

            val updatedUids = (agency.hostUids + dir.userId).distinct().take(50)
            val newRecord = mapOf(
                "hostUid" to dir.userId,
                "hostName" to dir.displayName.take(60),
                "hostDigitalId" to dir.digitalId.take(24),
                "activeHours" to 2,
                "dutyShift" to dutyShift.trim().ifBlank { "Evening 8PM-11PM" },
                "giftCoinTarget" to targetCoins.coerceAtLeast(1_000_000L),
                "giftCoinsAchieved" to 0L
            )
            val existingRecords = agency.hostRecords
                .filterNot { it.hostUid == dir.userId }
                .map {
                    mapOf(
                        "hostUid" to it.hostUid,
                        "hostName" to it.hostName,
                        "hostDigitalId" to it.hostDigitalId,
                        "activeHours" to it.activeHours,
                        "dutyShift" to it.dutyShift,
                        "giftCoinTarget" to it.giftCoinTarget,
                        "giftCoinsAchieved" to it.giftCoinsAchieved
                    )
                }
            db.collection("agencies").document(agency.id).update(
                mapOf(
                    "hostUids" to updatedUids,
                    "hostRecords" to (existingRecords + newRecord).take(50),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success("Approved ${dir.displayName} (${dir.digitalId}) into ${agency.agencyName}!")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "agencies/${agency.id}")
            Result.failure(e)
        }
    }

    suspend fun submitHostRequest(host: UserAccount, requestType: String, details: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = db.collection("hostRequests").document()
        return try {
            docRef.set(
                mapOf(
                    "hostUid" to uid,
                    "hostName" to host.displayName.take(60),
                    "hostDigitalId" to host.digitalId.take(24),
                    "requestType" to requestType,
                    "details" to details.trim().take(300),
                    "status" to "PENDING",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun resolveHostRequest(requestId: String, approve: Boolean): Result<Unit> {
        val docRef = db.collection("hostRequests").document(requestId)
        return try {
            docRef.update(
                mapOf(
                    "status" to if (approve) "APPROVED" else "REJECTED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    private suspend fun creditTreasury(inrDelta: Long, rocketVaultCoinsDelta: Long, rechargesDelta: Long) {
        val docRef = db.collection("platformLedger").document("treasury")
        try {
            docRef.update(
                mapOf(
                    "totalInrRevenue" to FieldValue.increment(inrDelta),
                    "companyRocketVaultCoins" to FieldValue.increment(rocketVaultCoinsDelta),
                    "totalRechargesCount" to FieldValue.increment(rechargesDelta),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
        }
    }

    private suspend fun updateRoomFields(roomId: String, fields: Map<String, Any>): Result<Unit> {
        val docRef = db.collection("rooms").document(roomId)
        return try {
            val payload = fields.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    private fun buildNormalizedSeats(room: VoiceRoom): List<SeatSlot> {
        val existingByIndex = room.seats.associateBy { it.seatIndex }
        return (0 until room.seatCount).map { idx ->
            existingByIndex[idx] ?: SeatSlot(
                seatIndex = idx,
                vipOnlySeat = room.officialBoard && idx < 2
            )
        }
    }

    private fun emptySeatMap(index: Int, vipOnly: Boolean = false): Map<String, Any> = mapOf(
        "seatIndex" to index,
        "occupantUid" to "",
        "occupantName" to "",
        "occupantDigitalId" to "",
        "occupantVipLevel" to 0,
        "occupantAccountLevel" to 1,
        "occupantFrameId" to "",
        "occupantCustomNameFrame" to "",
        "occupantGamerTag" to false,
        "muted" to false,
        "locked" to false,
        "vipOnlySeat" to vipOnly
    )

    private fun seatToMap(seat: SeatSlot): Map<String, Any> = mapOf(
        "seatIndex" to seat.seatIndex,
        "occupantUid" to seat.occupantUid,
        "occupantName" to seat.occupantName,
        "occupantDigitalId" to seat.occupantDigitalId,
        "occupantVipLevel" to seat.occupantVipLevel,
        "occupantAccountLevel" to seat.occupantAccountLevel,
        "occupantFrameId" to seat.occupantFrameId,
        "occupantCustomNameFrame" to seat.occupantCustomNameFrame,
        "occupantGamerTag" to seat.occupantGamerTag,
        "muted" to seat.muted,
        "locked" to seat.locked,
        "vipOnlySeat" to seat.vipOnlySeat
    )
}
