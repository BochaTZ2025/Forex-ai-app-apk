package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CurrencySentiment
import com.example.data.model.CurrencyStrength
import com.example.data.model.EconomicEvent
import com.example.data.model.NewsImpact
import com.example.ui.components.GlassCard
import com.example.ui.components.LegalDisclaimerFooter
import com.example.ui.components.VolatilityLockoutBanner
import com.example.ui.theme.BearishCrimson
import com.example.ui.theme.BearishCrimsonDim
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
import com.example.ui.viewmodel.FxVisionViewModel
import com.example.ui.viewmodel.UiState

@Composable
fun NewsScreen(
    viewModel: FxVisionViewModel
) {
    val events by viewModel.economicEvents.collectAsStateWithLifecycle()
    val sentimentsState by viewModel.currencySentimentsState.collectAsStateWithLifecycle()
    val imminent = viewModel.hasImminentRedFolderNews()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 720.dp)) {
            VolatilityLockoutBanner(event = imminent)
            if (imminent != null) Spacer(Modifier.height(12.dp))

            // 1. AI CURRENCY SENTIMENT METER
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Currency Sentiment Guard",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Central bank & macro bias via Gemini 3.8 Flash",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    Button(
                        onClick = { viewModel.refreshAiMacroSentiment() },
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("refresh_ai_sentiment_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SurfaceHigher,
                            contentColor = GoldAccent
                        )
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AI Refresh", style = MaterialTheme.typography.labelLarge)
                    }
                }

                Spacer(Modifier.height(12.dp))

                when (val sState = sentimentsState) {
                    is UiState.Loading -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(color = GoldAccent, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Analyzing central bank macro drivers...", color = TextMuted)
                        }
                    }

                    is UiState.Error -> {
                        Text(
                            text = sState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = BearishCrimson
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { viewModel.refreshAiMacroSentiment() }) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Retry")
                        }
                    }

                    is UiState.Success -> {
                        sState.data.forEach { sentiment ->
                            SentimentMeterRow(sentiment)
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 2. HIGH-IMPACT ECONOMIC CALENDAR
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = BearishCrimson,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "High-Impact Economic Calendar",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Spacer(Modifier.height(10.dp))

                events.forEach { ev ->
                    EconomicEventCard(ev)
                    Spacer(Modifier.height(10.dp))
                }
            }

            LegalDisclaimerFooter()
        }
    }
}

@Composable
private fun SentimentMeterRow(sentiment: CurrencySentiment) {
    val (color, label) = when (sentiment.strength) {
        CurrencyStrength.STRONG -> BullishEmerald to "STRONG"
        CurrencyStrength.NEUTRAL -> GoldAccent to "NEUTRAL"
        CurrencyStrength.WEAK -> BearishCrimson to "WEAK"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BgPrimary)
            .border(1.dp, BorderGlass, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = sentiment.currency,
                style = MaterialTheme.typography.titleSmall,
                color = if (sentiment.currency == "GOLD") GoldAccent else TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "$label (${sentiment.score}/100)",
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { sentiment.score / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = color,
            trackColor = SurfaceHigher
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = sentiment.summary,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
    }
}

@Composable
private fun EconomicEventCard(event: EconomicEvent) {
    val isHigh = event.impact == NewsImpact.HIGH
    val badgeBg = if (isHigh) BearishCrimsonDim else GoldAccentDim
    val badgeFg = if (isHigh) BearishCrimson else GoldAccent
    val minsLeft = ((event.timestampMillis - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L)
    val countdownText = if (minsLeft >= 60) {
        "in ${minsLeft / 60}h ${minsLeft % 60}m"
    } else {
        "in ${minsLeft}m"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BgPrimary)
            .border(1.dp, if (isHigh && minsLeft <= 30) BearishCrimson.copy(alpha = 0.55f) else BorderGlass, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${event.currency} • ${if (isHigh) "RED FOLDER" else "MEDIUM"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeFg,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = countdownText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (minsLeft <= 30 && isHigh) BearishCrimson else CyanSignal,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = event.title,
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Forecast: ${event.forecast}   •   Previous: ${event.previous}",
            style = MaterialTheme.typography.labelSmall,
            color = GoldAccent
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = event.aiBrief,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted
        )
    }
}
