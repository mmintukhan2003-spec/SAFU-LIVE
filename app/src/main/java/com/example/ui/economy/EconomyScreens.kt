package com.example.ui.economy

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.HeartBroken
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CpProposal
import com.example.data.DirectoryProfile
import com.example.data.FrameProduct
import com.example.data.PlatformConfig
import com.example.data.RechargePackage
import com.example.data.RumivoCatalogs
import com.example.data.UserAccount
import com.example.ui.RechargeCelebration
import com.example.ui.components.CopyActionChip
import com.example.ui.components.GoldGradientButton
import com.example.ui.components.RoyalBackdrop
import com.example.ui.components.RoyalFramedAvatar
import com.example.ui.components.RoyalGlassCard
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.BurnishedGold
import com.example.ui.theme.DeepAntiqueGold
import com.example.ui.theme.ImperialRose
import com.example.ui.theme.LightChampagneGold
import com.example.ui.theme.LiveEmerald
import com.example.ui.theme.OnGoldDark
import com.example.ui.theme.RoyalBlueBorder
import com.example.ui.theme.RoyalBlueElevated
import com.example.ui.theme.RoyalNavyBg
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.TextIvory
import com.example.ui.theme.TextSilverBlue

/**
 * 100% Owner-Direct INR (₹) Auto-Recharge Screen:
 * - ₹100 = 1M Coins
 * - ₹130 = 2M Coins
 * - ₹180 = 35M Coins ("BEST VALUE")
 * Launches real Android UPI deep link (`upi://pay`) targeting Owner UPI ID
 * and provides instant auto-credit confirmation + Golden Celebration Popup + System Inbox Receipt.
 */
@Composable
fun RechargeScreen(
    user: UserAccount?,
    platformConfig: PlatformConfig,
    onCompleteRecharge: (RechargePackage) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    var pendingUpiPackage by remember { mutableStateOf<RechargePackage?>(null) }
    var upiLaunchNote by remember { mutableStateOf("") }

    fun launchOwnerDirectUpi(pkg: RechargePackage) {
        val upiUri = Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", platformConfig.ownerUpiId.ifBlank { "rumivo.official@upi" })
            .appendQueryParameter("pn", platformConfig.ownerMerchantName.ifBlank { "RUMIVO Official" })
            .appendQueryParameter("am", pkg.inrAmount.toString())
            .appendQueryParameter("cu", "INR")
            .appendQueryParameter("tn", "RUMIVO ${pkg.label} (${user?.digitalId ?: "ID"})")
            .build()

        val intent = Intent(Intent.ACTION_VIEW, upiUri)
        val launched = try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
        upiLaunchNote = if (launched) {
            "UPI app opened for ₹${pkg.inrAmount} to ${platformConfig.ownerUpiId}. Return here and confirm to trigger instant coin credit."
        } else {
            "No external UPI app detected on this device. Review the Owner-Direct UPI transfer details below and tap Confirm Payment for instant auto-credit."
        }
        pendingUpiPackage = pkg
    }

    RoyalBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .testTag("recharge_screen"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("recharge_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = BurnishedGold)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "INR Direct Auto-Recharge",
                                style = MaterialTheme.typography.headlineMedium,
                                color = BurnishedGold
                            )
                            Text(
                                text = "100% Owner-Direct UPI • Zero Third-Party Fees",
                                style = MaterialTheme.typography.bodySmall,
                                color = LiveEmerald
                            )
                        }
                    }
                }

                // Wallet Balance & Owner UPI Info Card
                item {
                    RoyalGlassCard(goldBorder = true, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Text("CURRENT COIN BALANCE", style = MaterialTheme.typography.labelSmall, color = TextSilverBlue)
                                Text(
                                    text = "${RumivoCatalogs.formatCoins(user?.coins ?: 0L)} Coins",
                                    style = MaterialTheme.typography.displaySmall,
                                    color = BurnishedGold
                                )
                                Text(
                                    text = "Cumulative Recharged: ₹${user?.cumulativeRechargeInr ?: 0L}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LightChampagneGold
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                tint = BurnishedGold,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = Color(0x2222E58B),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, LiveEmerald.copy(alpha = 0.5f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp)
                            ) {
                                Icon(Icons.Default.Verified, contentDescription = null, tint = LiveEmerald, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Verified Owner UPI: ${platformConfig.ownerUpiId}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextIvory
                                    )
                                    Text(
                                        text = "Merchant: ${platformConfig.ownerMerchantName} (GPay • PhonePe • Paytm • BHIM)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSilverBlue
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                CopyActionChip(
                                    textToCopy = platformConfig.ownerUpiId.ifBlank { "rumivo.official@upi" },
                                    label = "Copy UPI",
                                    copiedMessage = "Owner UPI ID copied",
                                    accentColor = LiveEmerald,
                                    testTag = "copy_owner_upi_button"
                                )
                            }
                        }
                    }
                }

                // Exact 3 INR Packages
                item {
                    Text(
                        text = "SELECT OFFICIAL INR (₹) PACKAGE",
                        style = MaterialTheme.typography.labelMedium,
                        color = LightChampagneGold,
                        letterSpacing = 1.2.sp
                    )
                }

                items(RumivoCatalogs.rechargePackages, key = { it.id }) { pkg ->
                    val isBestValue = pkg.badge.isNotBlank()
                    RoyalGlassCard(
                        goldBorder = isBestValue,
                        onClick = { launchOwnerDirectUpi(pkg) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recharge_pkg_${pkg.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "🪙 ${pkg.label}",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = if (isBestValue) BurnishedGold else TextIvory
                                    )
                                    if (isBestValue) {
                                        Surface(
                                            color = BurnishedGold,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = pkg.badge,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                                                color = OnGoldDark,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Instant Auto-Credit + System Inbox Receipt + Cumulative Reward Progress",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSilverBlue
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Surface(
                                color = if (isBestValue) BurnishedGold else RoyalBlueElevated,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.2.dp, BurnishedGold)
                            ) {
                                Text(
                                    text = "₹${pkg.inrAmount}",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = if (isBestValue) OnGoldDark else BurnishedGold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                // Cumulative Recharge Milestones Card
                item {
                    val totalInr = user?.cumulativeRechargeInr ?: 0L
                    RoyalGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Cumulative Recharge Milestone Rewards",
                            style = MaterialTheme.typography.titleMedium,
                            color = BurnishedGold
                        )
                        Spacer(Modifier.height(10.dp))

                        Text(
                            text = "1. ₹10,000 Cumulative → Custom Name Frame (${if (totalInr >= 10_000L) "UNLOCKED" else "₹$totalInr / ₹10,000"})",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (totalInr >= 10_000L) LiveEmerald else TextIvory
                        )
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (totalInr.toFloat() / 10_000f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = BurnishedGold,
                            trackColor = RoyalBlueElevated
                        )

                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SportsEsports, contentDescription = null, tint = LiveEmerald, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "2. ₹15,000 + Coin Gameplay → Glowing GAMER Tag (${if (user?.hasActiveGamerTag() == true) "ACTIVE" else "₹$totalInr / ₹15,000"})",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (user?.hasActiveGamerTag() == true) LiveEmerald else TextIvory
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (totalInr.toFloat() / 15_000f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = LiveEmerald,
                            trackColor = RoyalBlueElevated
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Strict Policy: Free play grants zero GAMER tag. Both ₹15,000+ recharge and Coin Gameplay are required.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSilverBlue
                        )
                    }
                }
            }
        }
    }

    // UPI Direct Confirmation Dialog
    val pending = pendingUpiPackage
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { pendingUpiPackage = null },
            containerColor = RoyalNavyBg,
            title = {
                Text(
                    text = "Confirm Owner-Direct UPI Payment",
                    style = MaterialTheme.typography.headlineMedium,
                    color = BurnishedGold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(upiLaunchNote, style = MaterialTheme.typography.bodySmall, color = TextSilverBlue)
                    Surface(
                        color = RoyalBlueElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BurnishedGold)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "UPI ID: ${platformConfig.ownerUpiId}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextIvory,
                                    modifier = Modifier.weight(1f)
                                )
                                CopyActionChip(
                                    textToCopy = platformConfig.ownerUpiId.ifBlank { "rumivo.official@upi" },
                                    label = "Copy",
                                    copiedMessage = "UPI ID copied",
                                    testTag = "copy_dialog_upi_button"
                                )
                            }
                            Text("Amount: ₹${pending.inrAmount} INR", style = MaterialTheme.typography.titleMedium, color = BurnishedGold)
                            Text("Instant Credit: ${pending.label}", style = MaterialTheme.typography.labelMedium, color = LiveEmerald)
                        }
                    }
                }
            },
            confirmButton = {
                GoldGradientButton(
                    text = "Confirm Paid & Auto-Credit",
                    onClick = {
                        val bought = pending
                        pendingUpiPackage = null
                        onCompleteRecharge(bought)
                    },
                    testTag = "confirm_upi_credit_button"
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingUpiPackage = null }) {
                    Text("Cancel", color = TextSilverBlue)
                }
            }
        )
    }
}

/**
 * Golden Celebration Popup displayed immediately upon instant auto-credit.
 */
@Composable
fun RechargeCelebrationDialog(
    celebration: RechargeCelebration,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0D1B44),
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(LightChampagneGold, BurnishedGold, DeepAntiqueGold))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = OnGoldDark, modifier = Modifier.size(34.dp))
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "RECHARGE SUCCESSFUL!",
                    style = MaterialTheme.typography.headlineMedium,
                    color = BurnishedGold,
                    textAlign = TextAlign.Center
                )
            }
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "+${celebration.packageBought.label}",
                    style = MaterialTheme.typography.displaySmall,
                    color = LightChampagneGold
                )
                Text(
                    text = "₹${celebration.packageBought.inrAmount} Owner-Direct UPI Verified",
                    style = MaterialTheme.typography.labelMedium,
                    color = LiveEmerald
                )
                Text(
                    text = "Coins have been credited immediately and an official System Receipt was delivered to your Messages Inbox.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSilverBlue,
                    textAlign = TextAlign.Center
                )
                if (celebration.extrasNote.isNotBlank()) {
                    Surface(
                        color = Color(0x33F5C542),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BurnishedGold)
                    ) {
                        Text(
                            text = celebration.extrasNote,
                            style = MaterialTheme.typography.labelMedium,
                            color = LightChampagneGold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            GoldGradientButton(
                text = "Awesome!",
                onClick = onDismiss,
                testTag = "dismiss_recharge_celebration"
            )
        }
    )
}

/**
 * Coin Frame Store (Frame Mall):
 * Exact pricing:
 * - Starter: 200K (7 Days) / 500K (30 Days)
 * - Love: 1M (7 Days) / 2.5M (30 Days)
 * - Party Fire: 5M (7 Days) / 12M (30 Days)
 * - Royal Luxury: 15M (7 Days) / 30M (30 Days)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FrameMallScreen(
    user: UserAccount?,
    onBuyFrame: (FrameProduct, Boolean) -> Unit,
    onEquipFrame: (String) -> Unit,
    onOpenRecharge: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    RoyalBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .testTag("frame_mall_screen"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("mall_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = BurnishedGold)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("RUMIVO Frame Mall", style = MaterialTheme.typography.headlineMedium, color = BurnishedGold)
                            Text("7-Day & 30-Day Royal Avatar Frames", style = MaterialTheme.typography.bodySmall, color = TextSilverBlue)
                        }
                        Surface(
                            color = RoyalBlueElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BurnishedGold),
                            modifier = Modifier.clickable { onOpenRecharge() }
                        ) {
                            Text(
                                text = "🪙 ${RumivoCatalogs.formatCoins(user?.coins ?: 0L)} +",
                                style = MaterialTheme.typography.labelMedium,
                                color = BurnishedGold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Live Preview of Equipped Frame
                item {
                    RoyalGlassCard(goldBorder = true, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            RoyalFramedAvatar(
                                displayName = user?.displayName ?: "Royal Member",
                                avatarUrl = user?.avatarUrl ?: "",
                                animatedGifUrl = user?.animatedGifAvatarUrl ?: "",
                                frameId = user?.activeFrameId ?: "starter_welcome",
                                customNameFrameText = user?.customNameFrameText ?: "",
                                vipLevel = user?.effectiveVipLevel() ?: 0,
                                size = 66.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("CURRENTLY EQUIPPED", style = MaterialTheme.typography.labelSmall, color = TextSilverBlue)
                                Text(
                                    text = RumivoCatalogs.frameDisplayName(
                                        user?.activeFrameId ?: "starter_welcome",
                                        user?.customNameFrameText ?: ""
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = BurnishedGold
                                )
                                Text(
                                    text = "Owned Frames: ${user?.ownedFrames?.size ?: 1}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioCyan
                                )
                            }
                        }

                        val owned = user?.ownedFrames.orEmpty()
                        if (owned.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                owned.distinct().forEach { frameId ->
                                    val isEquipped = user?.activeFrameId == frameId
                                    FilterChip(
                                        selected = isEquipped,
                                        onClick = { onEquipFrame(frameId) },
                                        label = {
                                            Text(
                                                text = RumivoCatalogs.frameDisplayName(frameId, user?.customNameFrameText ?: ""),
                                                fontSize = 11.sp
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = BurnishedGold,
                                            selectedLabelColor = OnGoldDark,
                                            containerColor = RoyalBlueElevated,
                                            labelColor = TextIvory
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Storefront, contentDescription = null, tint = BurnishedGold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("OFFICIAL COIN FRAME COLLECTION", style = MaterialTheme.typography.labelMedium, color = LightChampagneGold)
                    }
                }

                items(RumivoCatalogs.frameMallProducts, key = { it.id }) { product ->
                    RoyalGlassCard(
                        goldBorder = product.tierName == "Royal Luxury",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mall_product_${product.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(RoyalNavyBg)
                                    .border(
                                        width = 3.dp,
                                        brush = Brush.sweepGradient(
                                            listOf(product.accentColor, product.secondaryColor, product.accentColor)
                                        ),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(product.iconEmoji, fontSize = 24.sp)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${product.tierName} • ${product.title}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = BurnishedGold
                                )
                                Text(
                                    text = "7 Days: ${RumivoCatalogs.formatCoins(product.price7Days)} Coins  |  30 Days: ${RumivoCatalogs.formatCoins(product.price30Days)} Coins",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSilverBlue
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { onBuyFrame(product, false) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("buy_7d_${product.id}"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, product.accentColor)
                            ) {
                                Text(
                                    text = "7d • ${RumivoCatalogs.formatCoins(product.price7Days)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextIvory,
                                    maxLines = 1
                                )
                            }
                            GoldGradientButton(
                                text = "30d • ${RumivoCatalogs.formatCoins(product.price30Days)}",
                                onClick = { onBuyFrame(product, true) },
                                modifier = Modifier.weight(1f),
                                testTag = "buy_30d_${product.id}"
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Exclusive CP (Couple) Space:
 * - Shows active Couple Bond + CP Level + glowing Heart Bridge
 * - Sends Interactive Proposal Card directly to receiver's Inbox (100% auto-refund if declined or ignored for 24h)
 * - Breakup archives exact CP Level for 72 hours (3 days) so re-coupling restores exact CP Level
 */
@Composable
fun CpSpaceScreen(
    user: UserAccount?,
    directory: List<DirectoryProfile>,
    cpProposals: List<CpProposal>,
    onSendCpProposal: (target: DirectoryProfile, ringName: String, costCoins: Long) -> Unit,
    onRespondCpProposal: (CpProposal, Boolean) -> Unit,
    onBreakUpCp: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var searchQuery by remember { mutableStateOf("") }
    var selectedRingIndex by remember { mutableStateOf(0) }
    var showBreakupConfirm by remember { mutableStateOf(false) }

    val rings = remember {
        listOf(
            Triple("Royal Promise Ring", "💍", 500_000L),
            Triple("Sapphire Eternal Ring", "💎", 2_000_000L),
            Triple("Imperial Crown Ring", "👑", 10_000_000L)
        )
    }

    val candidates = remember(directory, user, searchQuery) {
        directory.filter { profile ->
            profile.userId != user?.userId &&
                (searchQuery.isBlank() ||
                    profile.displayName.contains(searchQuery, ignoreCase = true) ||
                    profile.digitalId.contains(searchQuery, ignoreCase = true))
        }
    }

    val pendingProposals = remember(cpProposals) {
        cpProposals.filter { it.status == "PENDING" }
    }

    RoyalBackdrop {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .testTag("cp_space_screen"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("cp_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = BurnishedGold)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Exclusive CP (Couple) Space", style = MaterialTheme.typography.headlineMedium, color = ImperialRose)
                            Text("24h Auto-Refund Guard • 72h Level Recovery", style = MaterialTheme.typography.bodySmall, color = TextSilverBlue)
                        }
                    }
                }

                // Active CP Bond Card
                item {
                    RoyalGlassCard(goldBorder = true, modifier = Modifier.fillMaxWidth()) {
                        if (!user?.cpPartnerUid.isNullOrBlank()) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    RoyalFramedAvatar(
                                        displayName = user?.displayName ?: "You",
                                        avatarUrl = user?.avatarUrl ?: "",
                                        frameId = user?.activeFrameId ?: "frame_love",
                                        size = 58.dp
                                    )
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = Icons.Default.Favorite,
                                            contentDescription = "Glowing couple heart bridge",
                                            tint = ImperialRose,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Text(
                                            text = "CP Lv.${user?.cpLevel ?: 1}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = BurnishedGold
                                        )
                                    }
                                    RoyalFramedAvatar(
                                        displayName = user?.cpPartnerName ?: "Partner",
                                        avatarUrl = "",
                                        frameId = "frame_love",
                                        size = 58.dp
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "${user?.displayName} ❤️ ${user?.cpPartnerName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = LightChampagneGold
                                )
                                Text(
                                    text = "Send Exclusive CP Gifts inside any Voice Room to level up your CP Bond!",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSilverBlue,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = { showBreakupConfirm = true },
                                    border = BorderStroke(1.dp, AlertCrimson),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("cp_breakup_button")
                                ) {
                                    Icon(Icons.Default.HeartBroken, contentDescription = null, tint = AlertCrimson, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Break Up CP (72-Hour Recovery Window)", color = AlertCrimson)
                                }
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Default.Favorite, contentDescription = null, tint = ImperialRose, modifier = Modifier.size(32.dp))
                                Column {
                                    Text("No Active CP Partner Yet", style = MaterialTheme.typography.titleMedium, color = BurnishedGold)
                                    Text(
                                        "Send an Interactive CP Proposal Card below. If declined or ignored for 24 hours, 100% of spent coins automatically refund. Re-coupling within 72 hours after a breakup restores your exact saved CP Level.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSilverBlue
                                    )
                                }
                            }
                        }
                    }
                }

                // Pending CP Proposals
                if (pendingProposals.isNotEmpty()) {
                    item {
                        Text("PENDING INTERACTIVE CP PROPOSALS", style = MaterialTheme.typography.labelMedium, color = ImperialRose)
                    }
                    items(pendingProposals, key = { it.id }) { proposal ->
                        val isIncoming = proposal.receiverUid == user?.userId
                        RoyalGlassCard(goldBorder = isIncoming, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (isIncoming) "💌 ${proposal.senderName} (${proposal.senderDigitalId}) proposed to you!"
                                else "💌 Sent to ${proposal.receiverName} (${proposal.receiverDigitalId})",
                                style = MaterialTheme.typography.titleSmall,
                                color = LightChampagneGold
                            )
                            Text(
                                text = "${proposal.ringName} • ${RumivoCatalogs.formatCoins(proposal.ringCostCoins)} Coins (100% auto-refund after 24h if unanswered)",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSilverBlue
                            )
                            if (isIncoming) {
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onRespondCpProposal(proposal, true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = ImperialRose),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Accept CP ❤️", color = TextIvory)
                                    }
                                    OutlinedButton(
                                        onClick = { onRespondCpProposal(proposal, false) },
                                        border = BorderStroke(1.dp, TextSilverBlue),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Decline (Refund)", color = TextSilverBlue)
                                    }
                                }
                            }
                        }
                    }
                }

                // Send New Proposal Section
                item {
                    RoyalGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Send Interactive CP Proposal Card", style = MaterialTheme.typography.titleMedium, color = BurnishedGold)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rings.forEachIndexed { idx, (name, emoji, cost) ->
                                FilterChip(
                                    selected = selectedRingIndex == idx,
                                    onClick = { selectedRingIndex = idx },
                                    label = {
                                        Text(
                                            "$emoji ${RumivoCatalogs.formatCoins(cost)}",
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ImperialRose,
                                        selectedLabelColor = TextIvory,
                                        containerColor = RoyalBlueElevated,
                                        labelColor = TextSilverBlue
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Search Member Name or Digital ID (e.g. RM-...)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cp_member_search_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ImperialRose,
                                unfocusedBorderColor = RoyalBlueBorder,
                                focusedTextColor = TextIvory,
                                unfocusedTextColor = TextIvory
                            )
                        )
                    }
                }

                if (candidates.isEmpty()) {
                    item {
                        RoyalGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Other registered RUMIVO members will appear here so you can send them a CP Proposal Card directly to their Inbox.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSilverBlue
                            )
                        }
                    }
                } else {
                    items(candidates.take(20), key = { it.userId }) { member ->
                        val (ringName, _, ringCost) = rings[selectedRingIndex]
                        RoyalGlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    RoyalFramedAvatar(
                                        displayName = member.displayName,
                                        avatarUrl = member.avatarUrl,
                                        frameId = member.activeFrameId,
                                        size = 44.dp
                                    )
                                    Column {
                                        Text(
                                            text = member.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextIvory,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "${member.digitalId} • ${member.accountLanguage}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StudioCyan
                                            )
                                            CopyActionChip(
                                                textToCopy = member.digitalId,
                                                label = "Copy",
                                                copiedMessage = "Digital ID ${member.digitalId} copied",
                                                accentColor = StudioCyan,
                                                testTag = "copy_cp_id_${member.digitalId}"
                                            )
                                        }
                                    }
                                }
                                Button(
                                    onClick = { onSendCpProposal(member, ringName, ringCost) },
                                    colors = ButtonDefaults.buttonColors(containerColor = ImperialRose),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("propose_${member.digitalId}")
                                ) {
                                    Text("Propose ❤️", color = TextIvory, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBreakupConfirm) {
        AlertDialog(
            onDismissRequest = { showBreakupConfirm = false },
            containerColor = RoyalNavyBg,
            title = { Text("Break Up CP Bond?", color = AlertCrimson, style = MaterialTheme.typography.headlineMedium) },
            text = {
                Text(
                    "Your current CP Level (Lv.${user?.cpLevel ?: 1}) will be safely archived for exactly 72 hours (3 days). If you and ${user?.cpPartnerName} re-couple within 72 hours, your exact CP Level will be automatically restored!",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSilverBlue
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBreakupConfirm = false
                        onBreakUpCp()
                    }
                ) {
                    Text("Confirm Breakup", color = AlertCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBreakupConfirm = false }) {
                    Text("Stay Coupled", color = BurnishedGold)
                }
            }
        )
    }
}
