package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.TradeBias
import com.example.data.model.UserProfile
import com.example.data.model.UserTier
import com.example.ui.theme.BearishCrimson
import com.example.ui.theme.BgPrimary
import com.example.ui.theme.BorderGlass
import com.example.ui.theme.BullishEmerald
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldAccentDim
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHigher
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.FxVisionViewModel
import com.example.ui.viewmodel.UiState

@Composable
fun VipUpgradeModal(
    profile: UserProfile?,
    onActivateTrial: () -> Unit,
    onRedeemCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var promoCodeInput by remember { mutableStateOf("") }
    val isVip = profile?.tierEnum == UserTier.VIP
    val trialUsed = profile?.trialActivated == true

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.WorkspacePremium, contentDescription = null, tint = GoldAccent)
                Spacer(Modifier.width(8.dp))
                Text("FX Vision VIP Pro", color = TextPrimary)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isVip) "Your VIP Pro access is active!" else "Unlock institutional edge across all pairs:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                VipPerkRow("Unlimited Gemini AI Chart Vision scans")
                VipPerkRow("Full 7-Pair Multi-Timeframe Confluence Scanner")
                VipPerkRow("Real-time All-Users Entry Signal Broadcasts")
                VipPerkRow("AI Central Bank Sentiment & News Guard")

                if (!isVip && !trialUsed) {
                    Button(
                        onClick = {
                            onActivateTrial()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("activate_vip_trial_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldAccent,
                            contentColor = BgPrimary
                        )
                    ) {
                        Text("Activate Free VIP Pro Trial", fontWeight = FontWeight.Bold)
                    }
                }

                if (!isVip) {
                    HorizontalDivider(color = BorderGlass)
                    OutlinedTextField(
                        value = promoCodeInput,
                        onValueChange = { promoCodeInput = it },
                        label = { Text("Have a Promo / Voucher Code?") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            if (promoCodeInput.isNotBlank()) {
                                onRedeemCode(promoCodeInput)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Redeem Code")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = TextMuted)
            }
        }
    )
}

@Composable
private fun VipPerkRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = BullishEmerald, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
    }
}

@Composable
fun ProfileSettingsModal(
    profile: UserProfile?,
    isAdmin: Boolean,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onOpenVipModal: () -> Unit,
    onOpenAdminStudio: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = {
            Text(profile?.displayName ?: "Trader Account", color = TextPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = profile?.email?.ifBlank { "Google Account Connected" } ?: "Google Account Connected",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgPrimary)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Access Tier", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = if (isAdmin) "ADMIN • PRO" else profile?.tier ?: "FREE",
                        color = GoldAccent,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Entry Found Push Notifications", color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = if (hasNotificationPermission) "System notifications permitted" else "Tap to grant Android notification permission",
                            color = TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = (profile?.notificationsEnabled ?: true) && hasNotificationPermission,
                        onCheckedChange = { enabled ->
                            if (enabled && !hasNotificationPermission) {
                                onRequestNotificationPermission()
                            }
                            onToggleNotifications(enabled)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgPrimary,
                            checkedTrackColor = BullishEmerald
                        )
                    )
                }

                if (!hasNotificationPermission) {
                    OutlinedButton(
                        onClick = onRequestNotificationPermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Enable System Notifications")
                    }
                }

                if (profile?.tierEnum != UserTier.VIP) {
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenVipModal()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = BgPrimary)
                    ) {
                        Icon(Icons.Default.WorkspacePremium, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upgrade to VIP Pro", fontWeight = FontWeight.Bold)
                    }
                }

                if (isAdmin) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenAdminStudio()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_admin_studio_button"),
                        border = androidx.compose.foundation.BorderStroke(1.dp, GoldAccent)
                    ) {
                        Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Admin Studio", color = GoldAccent)
                    }
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onSignOut()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sign_out_button"),
                    border = androidx.compose.foundation.BorderStroke(1.dp, BearishCrimson.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Default.Logout, contentDescription = null, tint = BearishCrimson, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sign Out", color = BearishCrimson)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = BullishEmerald)
            }
        }
    )
}

@Composable
fun AdminStudioModal(
    viewModel: FxVisionViewModel,
    onDismiss: () -> Unit
) {
    val usersState by viewModel.adminUsersState.collectAsStateWithLifecycle()
    val promosState by viewModel.adminPromoCodesState.collectAsStateWithLifecycle()

    var newPromoCode by remember { mutableStateOf("FXVIP2026") }
    var newPromoDesc by remember { mutableStateOf("Launch VIP Pass") }
    var alertPair by remember { mutableStateOf("XAUUSD") }
    var alertEntry by remember { mutableStateOf("2658.00") }
    var alertSl by remember { mutableStateOf("2650.00") }
    var alertTp1 by remember { mutableStateOf("2674.00") }
    var alertSummary by remember { mutableStateOf("Institutional Demand OB + London Killzone sweep.") }
    var alertBias by remember { mutableStateOf(TradeBias.BULLISH) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = GoldAccent)
                Spacer(Modifier.width(8.dp))
                Text("Admin Studio", color = TextPrimary)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Broadcast Official Entry Alert", style = MaterialTheme.typography.titleSmall, color = GoldAccent)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = alertPair,
                        onValueChange = { alertPair = it.uppercase() },
                        label = { Text("Pair") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceHigher)
                            .clickable {
                                alertBias = if (alertBias == TradeBias.BULLISH) TradeBias.BEARISH else TradeBias.BULLISH
                            }
                            .padding(horizontal = 12.dp, vertical = 16.dp)
                    ) {
                        Text(
                            text = alertBias.name,
                            color = if (alertBias == TradeBias.BULLISH) BullishEmerald else BearishCrimson,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = alertEntry, onValueChange = { alertEntry = it }, label = { Text("Entry") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = alertSl, onValueChange = { alertSl = it }, label = { Text("SL") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = alertTp1, onValueChange = { alertTp1 = it }, label = { Text("TP1") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = alertSummary, onValueChange = { alertSummary = it }, label = { Text("Alert Reason") }, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
                        viewModel.adminBroadcastMarketAlert(
                            pair = alertPair,
                            timeframe = "M15",
                            bias = alertBias,
                            entryZone = alertEntry,
                            stopLoss = alertSl,
                            tp1 = alertTp1,
                            tp2 = alertTp1,
                            summary = alertSummary
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = BullishEmerald, contentColor = BgPrimary)
                ) {
                    Text("Send Alert to All Users", fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = BorderGlass)
                Text("Create VIP Promo Code", style = MaterialTheme.typography.titleSmall, color = GoldAccent)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = newPromoCode, onValueChange = { newPromoCode = it.uppercase() }, label = { Text("Code") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = newPromoDesc, onValueChange = { newPromoDesc = it }, label = { Text("Note") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedButton(
                    onClick = { viewModel.adminCreatePromoCode(newPromoCode, newPromoDesc) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Promo Code")
                }

                val promos = (promosState as? UiState.Success)?.data.orEmpty()
                promos.forEach { p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgPrimary)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${p.code} (${if (p.active) "Active" else "Paused"})", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { viewModel.adminTogglePromoCode(p.code, !p.active) }) {
                            Text(if (p.active) "Disable" else "Enable", color = GoldAccent)
                        }
                    }
                }

                HorizontalDivider(color = BorderGlass)
                Text("Users & Subscriptions", style = MaterialTheme.typography.titleSmall, color = GoldAccent)
                val users = (usersState as? UiState.Success)?.data.orEmpty()
                users.take(10).forEach { u ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgPrimary)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(u.displayName, color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                            Text(u.email.ifBlank { u.userId }, color = TextMuted, style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(
                            onClick = {
                                val nextTier = if (u.tierEnum == UserTier.VIP) UserTier.FREE else UserTier.VIP
                                viewModel.adminSetUserTier(u.userId, nextTier)
                            }
                        ) {
                            Text(u.tier, color = if (u.tierEnum == UserTier.VIP) GoldAccent else BullishEmerald, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = TextMuted)
            }
        }
    )
}
