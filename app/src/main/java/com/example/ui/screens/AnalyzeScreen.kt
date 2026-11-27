package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AlertSource
import com.example.data.model.TradeBias
import com.example.data.model.TradeSetup
import com.example.ui.components.BiasBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.LegalDisclaimerFooter
import com.example.ui.components.LiveCandlestickChart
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
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHigher
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.AiAnalysisState
import com.example.ui.viewmodel.FxVisionViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AnalyzeScreen(
    viewModel: FxVisionViewModel,
    onOpenVipModal: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val selectedPair by viewModel.selectedPair.collectAsStateWithLifecycle()
    val selectedTimeframe by viewModel.selectedTimeframe.collectAsStateWithLifecycle()
    val marketMap by viewModel.liveMarketState.collectAsStateWithLifecycle()
    val pickedUri by viewModel.selectedImageUri.collectAsStateWithLifecycle()
    val isDemoActive by viewModel.isDemoChartActive.collectAsStateWithLifecycle()
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val autoBroadcast by viewModel.autoBroadcastEntries.collectAsStateWithLifecycle()

    val currentInstrument = marketMap[selectedPair] ?: marketMap.values.firstOrNull()
    val imminentNews = viewModel.hasImminentRedFolderNews()
    val remainingFree = viewModel.remainingFreeAnalysesToday()

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setPickedImageUri(uri)
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { decodeBitmapFromUri(context, uri) }
                if (bmp != null) {
                    viewModel.analyzeChartBitmap(bmp, selectedPair)
                } else {
                    viewModel.notifyToast("Could not decode selected chart image.")
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 720.dp)) {
            VolatilityLockoutBanner(event = imminentNews)
            if (imminentNews != null) Spacer(Modifier.height(12.dp))

            // 1. LIVE INTERACTIVE CANDLESTICK CHART
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(BullishEmerald)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "LIVE MARKET TERMINAL",
                                style = MaterialTheme.typography.labelSmall,
                                color = BullishEmerald,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = currentInstrument?.let {
                                "${it.symbol}  ${it.formatPrice(it.livePrice)}"
                            } ?: "$selectedPair  Loading...",
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary
                        )
                    }

                    if (currentInstrument != null) {
                        val isPositive = currentInstrument.changePct >= 0.0
                        val pctColor = if (isPositive) BullishEmerald else BearishCrimson
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isPositive) BullishEmeraldDim else BearishCrimsonDim)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${if (isPositive) "+" else ""}%.2f%%".format(currentInstrument.changePct),
                                style = MaterialTheme.typography.labelMedium,
                                color = pctColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Pair selector chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("XAUUSD", "EURUSD", "GBPUSD", "USDJPY", "GBPJPY", "US30", "NAS100").forEach { sym ->
                        val active = sym == selectedPair
                        FilterChip(
                            selected = active,
                            onClick = { viewModel.selectPair(sym) },
                            label = {
                                Text(
                                    text = sym,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (sym == "XAUUSD") GoldAccentDim else BullishEmeraldDim,
                                selectedLabelColor = if (sym == "XAUUSD") GoldAccent else BullishEmerald,
                                containerColor = SurfaceHigher,
                                labelColor = TextMuted
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = active,
                                borderColor = BorderGlass,
                                selectedBorderColor = if (sym == "XAUUSD") GoldAccent else BullishEmerald
                            )
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Timeframe selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("M5", "M15", "H1", "H4").forEach { tf ->
                        val selected = tf == selectedTimeframe
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) CyanSignal.copy(alpha = 0.2f) else SurfaceHigher)
                                .border(
                                    1.dp,
                                    if (selected) CyanSignal else BorderGlass,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { viewModel.selectTimeframe(tf) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = tf,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) CyanSignal else TextMuted,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (currentInstrument?.isLiveFeedConnected == true) "Spot Synced" else "Live Stream",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }

                Spacer(Modifier.height(10.dp))

                if (currentInstrument != null) {
                    val activeSetup = (analysisState as? AiAnalysisState.Success)?.setup
                    LiveCandlestickChart(
                        instrument = currentInstrument,
                        activeSetup = activeSetup
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(BgPrimary),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = GoldAccent)
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { viewModel.scanSelectedLiveChart() },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("scan_live_chart_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BullishEmerald,
                            contentColor = BgPrimary
                        )
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI Scan Live Chart", fontWeight = FontWeight.Bold)
                    }

                    if (currentInstrument != null) {
                        OutlinedButton(
                            onClick = { viewModel.broadcastScannerInstrumentEntry(currentInstrument) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("broadcast_live_entry_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, GoldAccent.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Icon(Icons.Default.Campaign, contentDescription = "Broadcast live entry", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Alert All", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 2. AI CHART SCREENSHOT VISION ANALYZER
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Chart Vision Analyzer",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Upload MT4, MT5 or TradingView screenshot",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    if (remainingFree != Int.MAX_VALUE) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(GoldAccentDim)
                                .clickable { onOpenVipModal() }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "$remainingFree/3 Free",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(GoldAccentDim)
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "VIP UNLIMITED",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Screenshot preview or upload zone
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(175.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(BgPrimary)
                        .border(1.5.dp, BorderGlass, RoundedCornerShape(14.dp))
                        .clickable {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .testTag("chart_upload_zone"),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        pickedUri != null -> {
                            AsyncImage(
                                model = pickedUri,
                                contentDescription = "Uploaded chart screenshot",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                        isDemoActive -> {
                            Image(
                                painter = painterResource(id = R.drawable.img_demo_xauusd_chart),
                                contentDescription = "Demo XAUUSD candlestick chart",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                        else -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.AddPhotoAlternate,
                                    contentDescription = "Pick chart screenshot",
                                    tint = BullishEmerald,
                                    modifier = Modifier.size(38.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Tap to pick chart screenshot",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Zero-permission Photo Picker • Instant SMC extraction",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Auto-broadcast entry alert toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Notify All Users on Entry Found",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "Broadcasts setups >= 75% confidence to all app users",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    Switch(
                        checked = autoBroadcast,
                        onCheckedChange = { viewModel.setAutoBroadcastEntries(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgPrimary,
                            checkedTrackColor = BullishEmerald
                        )
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pick_chart_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderGlass)
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick Chart")
                    }

                    Button(
                        onClick = {
                            viewModel.prepareDemoChartPreview()
                            val demoBmp = BitmapFactory.decodeResource(
                                context.resources,
                                R.drawable.img_demo_xauusd_chart
                            )
                            if (demoBmp != null) {
                                viewModel.analyzeChartBitmap(demoBmp, "XAUUSD")
                            }
                        },
                        modifier = Modifier
                            .weight(1.15f)
                            .height(48.dp)
                            .testTag("load_demo_chart_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldAccent,
                            contentColor = BgPrimary
                        )
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Load Demo Chart", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 3. STRUCTURED AI TRADE SETUP RESULT
            when (val state = analysisState) {
                is AiAnalysisState.Idle -> {
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Ready to analyze. Tap 'AI Scan Live Chart' or 'Load Demo Chart' for an instant Gemini Vision setup.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted
                            )
                        }
                    }
                }

                is AiAnalysisState.Analyzing -> {
                    GlassCard(borderColor = GoldAccent.copy(alpha = 0.4f)) {
                        Text(
                            text = "GEMINI VISION SMC ENGINE",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldAccent,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = BullishEmerald,
                            trackColor = SurfaceHigher
                        )
                    }
                }

                is AiAnalysisState.Error -> {
                    GlassCard(borderColor = BearishCrimson.copy(alpha = 0.55f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "Analysis error",
                                tint = BearishCrimson
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = BearishCrimson,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.scanSelectedLiveChart() },
                                modifier = Modifier.height(44.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retry Scan")
                            }
                            if (remainingFree <= 0) {
                                Button(
                                    onClick = onOpenVipModal,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GoldAccent,
                                        contentColor = BgPrimary
                                    )
                                ) {
                                    Text("Unlock VIP Pro", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                is AiAnalysisState.Success -> {
                    TradeSetupResultCard(
                        setup = state.setup,
                        onCopy = { label, value ->
                            clipboard.setText(AnnotatedString(value))
                            viewModel.notifyToast("Copied $label: $value")
                        },
                        onCalculateLot = { viewModel.calculateLotSizeFromSetup(state.setup) },
                        onSaveToJournal = { viewModel.saveSetupToJournal(state.setup) },
                        onBroadcastAlert = { viewModel.broadcastSetupToAllUsers(state.setup, AlertSource.AI_VISION) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            LegalDisclaimerFooter()
        }
    }
}

@Composable
private fun TradeSetupResultCard(
    setup: TradeSetup,
    onCopy: (String, String) -> Unit,
    onCalculateLot: () -> Unit,
    onSaveToJournal: () -> Unit,
    onBroadcastAlert: () -> Unit
) {
    val accent = when (setup.bias) {
        TradeBias.BULLISH -> BullishEmerald
        TradeBias.BEARISH -> BearishCrimson
        TradeBias.CONSOLIDATION -> GoldAccent
    }
    GlassCard(borderColor = accent.copy(alpha = 0.45f)) {
        // Header: Pair, Timeframe, Bias, Confidence
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = setup.pair,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceHigher)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = setup.timeframe,
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanSignal
                    )
                }
                Spacer(Modifier.width(8.dp))
                BiasBadge(bias = setup.bias)
            }

            Text(
                text = "${setup.confidence}% AI",
                style = MaterialTheme.typography.titleSmall,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }

        if (setup.marketStructure.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = setup.marketStructure,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }

        Spacer(Modifier.height(12.dp))

        // Execution Levels Grid (2x2 + R:R)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LevelBox(
                label = "ENTRY ZONE",
                value = setup.entryZone,
                color = CyanSignal,
                modifier = Modifier.weight(1f),
                onCopy = { onCopy("Entry Zone", setup.entryZone) }
            )
            LevelBox(
                label = "STOP LOSS (${setup.slPips.toInt()}p)",
                value = setup.stopLoss,
                color = BearishCrimson,
                modifier = Modifier.weight(1f),
                onCopy = { onCopy("Stop Loss", setup.stopLoss) }
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LevelBox(
                label = "TAKE PROFIT 1",
                value = setup.tp1,
                color = BullishEmerald,
                modifier = Modifier.weight(1f),
                onCopy = { onCopy("TP1", setup.tp1) }
            )
            LevelBox(
                label = "TAKE PROFIT 2",
                value = setup.tp2,
                color = BullishEmerald,
                modifier = Modifier.weight(1f),
                onCopy = { onCopy("TP2", setup.tp2) }
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(GoldAccentDim)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Risk : Reward Ratio",
                style = MaterialTheme.typography.labelLarge,
                color = GoldAccent
            )
            Text(
                text = setup.riskReward,
                style = MaterialTheme.typography.titleMedium,
                color = GoldAccent,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = "CONFLUENCE & SMC REASONING",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        setup.reasoning.forEach { bullet ->
            Row(modifier = Modifier.padding(vertical = 2.dp)) {
                Text("• ", color = accent, style = MaterialTheme.typography.bodySmall)
                Text(bullet, color = TextPrimary, style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(BearishCrimsonDim)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Shield, contentDescription = null, tint = BearishCrimson, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Invalidation: ${setup.invalidation}",
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary
            )
        }

        Spacer(Modifier.height(14.dp))

        // Action buttons: Calculate Lot Size, Save to Journal, Alert All Users
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onCalculateLot,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("calculate_lot_size_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceHigher,
                    contentColor = TextPrimary
                )
            ) {
                Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Lot Size", style = MaterialTheme.typography.labelLarge)
            }

            Button(
                onClick = onSaveToJournal,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("save_to_journal_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BullishEmerald,
                    contentColor = BgPrimary
                )
            ) {
                Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save", fontWeight = FontWeight.Bold)
            }
        }

        if (setup.bias != TradeBias.CONSOLIDATION) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onBroadcastAlert,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("broadcast_setup_alert_button"),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, GoldAccent.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent)
            ) {
                Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Send Entry Alert to All App Users", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun LevelBox(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    onCopy: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(BgPrimary)
            .border(1.dp, BorderGlass, RoundedCornerShape(12.dp))
            .clickable { onCopy() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
        IconButton(
            onClick = onCopy,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = "Copy $label",
                tint = TextMuted,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

private fun decodeBitmapFromUri(context: android.content.Context, uri: Uri): Bitmap? {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.isMutableRequired = true
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
    } catch (_: Exception) {
        null
    }
}
