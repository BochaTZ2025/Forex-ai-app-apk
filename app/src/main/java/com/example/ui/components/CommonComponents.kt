package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.EconomicEvent
import com.example.data.model.EntryAlert
import com.example.data.model.TradeBias
import com.example.data.model.TrendDirection
import com.example.ui.theme.BearishCrimson
import com.example.ui.theme.BearishCrimsonDim
import com.example.ui.theme.BorderGlass
import com.example.ui.theme.BullishEmerald
import com.example.ui.theme.BullishEmeraldDim
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldAccentDim
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHigher
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtle

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = BorderGlass,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun BiasBadge(bias: TradeBias, modifier: Modifier = Modifier) {
    val (bg, fg, label) = when (bias) {
        TradeBias.BULLISH -> Triple(BullishEmeraldDim, BullishEmerald, "BULLISH")
        TradeBias.BEARISH -> Triple(BearishCrimsonDim, BearishCrimson, "BEARISH")
        TradeBias.CONSOLIDATION -> Triple(GoldAccentDim, GoldAccent, "CONSOLIDATION")
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun TrendPill(direction: TrendDirection, modifier: Modifier = Modifier) {
    val (bg, fg, text) = when (direction) {
        TrendDirection.BULLISH -> Triple(BullishEmeraldDim, BullishEmerald, "BULL")
        TrendDirection.BEARISH -> Triple(BearishCrimsonDim, BearishCrimson, "BEAR")
        TrendDirection.NEUTRAL -> Triple(SurfaceHigher, TextMuted, "FLAT")
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun VolatilityLockoutBanner(event: EconomicEvent?) {
    AnimatedVisibility(visible = event != null) {
        if (event != null) {
            val minsLeft = ((event.timestampMillis - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(BearishCrimsonDim, SurfaceElevated)
                        )
                    )
                    .border(1.dp, BearishCrimson.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "High impact news warning",
                    tint = BearishCrimson,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "VOLATILITY LOCKOUT GUARD • ${event.currency} RED FOLDER",
                        style = MaterialTheme.typography.labelSmall,
                        color = BearishCrimson,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${event.title} in ${minsLeft}m — reduce size or stand aside.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
fun LiveEntryBroadcastBanner(
    alert: EntryAlert?,
    onInspect: (EntryAlert) -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(visible = alert != null) {
        if (alert != null) {
            val accent = if (alert.biasEnum == TradeBias.BEARISH) BearishCrimson else BullishEmerald
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(accent.copy(alpha = 0.18f), SurfaceElevated)
                        )
                    )
                    .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .clickable { onInspect(alert) }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("live_entry_banner"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = "New trade entry alert",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ENTRY FOUND • ${alert.pair} ${alert.timeframe} (${alert.bias} ${alert.confidence}%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Entry ${alert.entryZone} • SL ${alert.stopLoss} • TP1 ${alert.tp1}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss entry alert banner",
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun LegalDisclaimerFooter(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Disclaimer: AI-generated analysis is for educational and informational purposes only and does not constitute financial advice. Trading forex and CFDs carries a high level of risk.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtle,
            textAlign = TextAlign.Center
        )
    }
}
