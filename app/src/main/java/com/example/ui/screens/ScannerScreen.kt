package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.EntryAlert
import com.example.data.model.MarketInstrument
import com.example.data.model.TradeBias
import com.example.data.model.UserTier
import com.example.ui.components.BiasBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.LegalDisclaimerFooter
import com.example.ui.components.TrendPill
import com.example.ui.theme.BearishCrimson
import com.example.ui.theme.BgPrimary
import com.example.ui.theme.BorderGlass
import com.example.ui.theme.BullishEmerald
import com.example.ui.theme.BullishEmeraldDim
import com.example.ui.theme.CyanSignal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldAccentDim
import com.example.ui.theme.SurfaceHigher
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.AppTab
import com.example.ui.viewmodel.FxVisionViewModel
import com.example.ui.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScannerScreen(
    viewModel: FxVisionViewModel,
    onOpenVipModal: () -> Unit
) {
    val sessions by viewModel.sessionStatuses.collectAsStateWithLifecycle()
    val marketMap by viewModel.liveMarketState.collectAsStateWithLifecycle()
    val alertsState by viewModel.entryAlertsState.collectAsStateWithLifecycle()
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val isVipOrAdmin = viewModel.isAdminUser || profile?.tierEnum == UserTier.VIP

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 720.dp)) {
            // 1. TRADING SESSION & KILLZONE TRACKER
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = CyanSignal,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "SESSION & KILLZONE TRACKER",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanSignal,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sessions.forEach { s ->
                        val accent = when {
                            s.isKillzone -> GoldAccent
                            s.isOpen -> BullishEmerald
                            else -> TextMuted
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BgPrimary)
                                .border(
                                    1.dp,
                                    if (s.isKillzone) GoldAccent.copy(alpha = 0.55f) else BorderGlass,
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(10.dp)
                        ) {
                            Text(
                                text = s.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = when {
                                    s.isKillzone -> "KILLZONE"
                                    s.isOpen -> "OPEN"
                                    else -> "CLOSED"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = s.countdownLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 2. MULTI-TIMEFRAME CONFLUENCE WATCHLIST (ZERO HORIZONTAL SCROLL)
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Multi-Timeframe Scanner",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Tap any pair to open Live Chart & AI scan",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    if (!isVipOrAdmin) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(GoldAccentDim)
                                .clickable { onOpenVipModal() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "UNLOCK VIP",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Table header (compact, fits 360dp cleanly without horizontal scroll)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("PAIR", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(1.35f))
                    Text("H4", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(0.75f))
                    Text("H1", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(0.75f))
                    Text("M15", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(0.75f))
                    Text("CONF", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(0.75f))
                    Spacer(Modifier.width(36.dp))
                }

                HorizontalDivider(color = BorderGlass)

                val instruments = marketMap.values.toList()
                if (instruments.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = GoldAccent, modifier = Modifier.size(24.dp))
                    }
                } else {
                    instruments.forEachIndexed { idx, inst ->
                        val locked = !isVipOrAdmin && idx >= 2
                        ScannerWatchlistRow(
                            instrument = inst,
                            locked = locked,
                            onSelectPair = {
                                if (locked) {
                                    onOpenVipModal()
                                } else {
                                    viewModel.selectPair(inst.symbol)
                                    viewModel.selectTab(AppTab.ANALYZE)
                                }
                            },
                            onBroadcast = {
                                if (locked) {
                                    onOpenVipModal()
                                } else {
                                    viewModel.broadcastScannerInstrumentEntry(inst)
                                }
                            }
                        )
                        if (idx < instruments.lastIndex) {
                            HorizontalDivider(color = BorderGlass)
                        }
                    }
                }

                if (!isVipOrAdmin) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onOpenVipModal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("scanner_unlock_vip_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldAccent,
                            contentColor = BgPrimary
                        )
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Unlock All 7 MTF Pairs (Free VIP Trial)", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 3. ALL-USERS ENTRY ALERTS FEED
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = BullishEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "All-Users Entry Alerts Feed",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(BullishEmeraldDim)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "REAL-TIME",
                            style = MaterialTheme.typography.labelSmall,
                            color = BullishEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                when (val state = alertsState) {
                    is UiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = BullishEmerald, modifier = Modifier.size(24.dp))
                        }
                    }

                    is UiState.Error -> {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = BearishCrimson
                        )
                    }

                    is UiState.Success -> {
                        if (state.data.isEmpty()) {
                            Text(
                                text = "No entry alerts broadcast yet. Scan a chart or tap 'Alert All' on any live pair to notify all app users.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        } else {
                            state.data.take(12).forEach { alert ->
                                EntryAlertItemCard(
                                    alert = alert,
                                    onOpenChart = {
                                        viewModel.selectPair(alert.pair)
                                        viewModel.selectTab(AppTab.ANALYZE)
                                    }
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }

            LegalDisclaimerFooter()
        }
    }
}

@Composable
private fun ScannerWatchlistRow(
    instrument: MarketInstrument,
    locked: Boolean,
    onSelectPair: () -> Unit,
    onBroadcast: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelectPair() }
            .padding(vertical = 10.dp)
            .alpha(if (locked) 0.45f else 1f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1.35f)) {
            Text(
                text = instrument.symbol,
                style = MaterialTheme.typography.titleSmall,
                color = if (instrument.symbol == "XAUUSD") GoldAccent else TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = instrument.formatPrice(instrument.livePrice),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
        Box(modifier = Modifier.weight(0.75f).padding(end = 3.dp)) {
            TrendPill(direction = instrument.h4Trend)
        }
        Box(modifier = Modifier.weight(0.75f).padding(end = 3.dp)) {
            TrendPill(direction = instrument.h1Trend)
        }
        Box(modifier = Modifier.weight(0.75f).padding(end = 3.dp)) {
            TrendPill(direction = instrument.m15Trend)
        }
        Text(
            text = "${instrument.confluenceScore}%",
            style = MaterialTheme.typography.labelMedium,
            color = if (instrument.confluenceScore >= 75) BullishEmerald else GoldAccent,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(0.75f)
        )
        IconButton(
            onClick = onBroadcast,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = if (locked) Icons.Default.Lock else Icons.Default.Campaign,
                contentDescription = "Broadcast ${instrument.symbol} entry alert",
                tint = if (locked) TextMuted else GoldAccent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun EntryAlertItemCard(
    alert: EntryAlert,
    onOpenChart: () -> Unit
) {
    val accent = if (alert.biasEnum == TradeBias.BEARISH) BearishCrimson else BullishEmerald
    val timeStr = alert.createdAt?.toDate()?.let {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(it)
    } ?: "Just now"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BgPrimary)
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clickable { onOpenChart() }
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${alert.pair} ${alert.timeframe}",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                BiasBadge(bias = alert.biasEnum)
            }
            Text(
                text = "${alert.confidence}% • $timeStr",
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Entry ${alert.entryZone}  |  SL ${alert.stopLoss}  |  TP1 ${alert.tp1}  (${alert.riskReward})",
            style = MaterialTheme.typography.labelMedium,
            color = GoldAccent
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = alert.summary,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Signal by ${alert.createdByName} • ${alert.sourceEnum.name.replace('_', ' ')}",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
    }
}
