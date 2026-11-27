package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.MarketSessionStatus
import com.example.core.SessionClock
import com.example.data.model.AlertSource
import com.example.data.model.CurrencySentiment
import com.example.data.model.CurrencyStrength
import com.example.data.model.EconomicEvent
import com.example.data.model.EntryAlert
import com.example.data.model.JournalEntry
import com.example.data.model.JournalStatus
import com.example.data.model.MarketInstrument
import com.example.data.model.NewsImpact
import com.example.data.model.RiskCalculationResult
import com.example.data.model.TradeBias
import com.example.data.model.TradeSetup
import com.example.data.model.TrendDirection
import com.example.data.repository.AiVisionRepository
import com.example.data.repository.LocalDataRepository
import com.example.data.repository.MarketDataRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiAnalysisState {
    data object Idle : AiAnalysisState
    data class Analyzing(val message: String) : AiAnalysisState
    data class Success(val setup: TradeSetup) : AiAnalysisState
    data class Error(val message: String) : AiAnalysisState
}

enum class AppTab(val label: String) {
    ANALYZE("Analyze"),
    SCANNER("Scanner"),
    NEWS("News"),
    CALC("Risk Calc"),
    JOURNAL("Journal")
}

enum class ChartSource(val label: String) {
    DERIV("Deriv"),
    TRADINGVIEW("TradingView"),
    SMC_OVERLAY("SMC Overlay")
}

data class RiskCalcUiState(
    val accountBalanceInput: String = "10000",
    val riskPercent: Double = 1.0,
    val selectedPair: String = "XAUUSD",
    val stopLossPipsInput: String = "25.0",
    val propGuardrailEnabled: Boolean = true,
    val dailyDrawdownLimitPct: Double = 4.0
)

class FxVisionViewModel(
    private val localRepo: LocalDataRepository,
    private val aiRepo: AiVisionRepository,
    private val marketRepo: MarketDataRepository
) : ViewModel() {

    companion object {
        private const val STOP_TIMEOUT_MS = 5000L
    }

    private val _selectedTab = MutableStateFlow(AppTab.ANALYZE)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _selectedPair = MutableStateFlow("XAUUSD")
    val selectedPair: StateFlow<String> = _selectedPair.asStateFlow()

    private val _selectedTimeframe = MutableStateFlow("M15")
    val selectedTimeframe: StateFlow<String> = _selectedTimeframe.asStateFlow()

    private val _selectedChartSource = MutableStateFlow(ChartSource.TRADINGVIEW)
    val selectedChartSource: StateFlow<ChartSource> = _selectedChartSource.asStateFlow()

    private val _marketRefreshToken = MutableStateFlow(0L)

    private val _selectedImageUri = MutableStateFlow<Uri?>(null)
    val selectedImageUri: StateFlow<Uri?> = _selectedImageUri.asStateFlow()

    private val _isDemoChartActive = MutableStateFlow(false)
    val isDemoChartActive: StateFlow<Boolean> = _isDemoChartActive.asStateFlow()

    private val _analysisState = MutableStateFlow<AiAnalysisState>(AiAnalysisState.Idle)
    val analysisState: StateFlow<AiAnalysisState> = _analysisState.asStateFlow()

    private val _autoNotifyEntries = MutableStateFlow(true)
    val autoNotifyEntries: StateFlow<Boolean> = _autoNotifyEntries.asStateFlow()

    private val _riskCalcState = MutableStateFlow(RiskCalcUiState())
    val riskCalcState: StateFlow<RiskCalcUiState> = _riskCalcState.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _newEntryNotificationEvent = MutableSharedFlow<EntryAlert>(extraBufferCapacity = 8)
    val newEntryNotificationEvent: SharedFlow<EntryAlert> = _newEntryNotificationEvent.asSharedFlow()

    private val _activeBannerAlert = MutableStateFlow<EntryAlert?>(null)
    val activeBannerAlert: StateFlow<EntryAlert?> = _activeBannerAlert.asStateFlow()

    private val seenAlertIds = mutableSetOf<String>()
    private var hasLoadedInitialAlerts = false
    private val lastAutoAlertKeyBySymbol = mutableMapOf<String, String>()

    val notificationsEnabled: StateFlow<Boolean> = localRepo.notificationsEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = true
        )

    val journalState: StateFlow<UiState<List<JournalEntry>>> = localRepo.journalEntriesFlow
        .map<List<JournalEntry>, UiState<List<JournalEntry>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            emit(UiState.Error(error.message ?: "Failed to read trade journal"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val entryAlertsState: StateFlow<UiState<List<EntryAlert>>> = localRepo.entryAlertsFlow
        .map<List<EntryAlert>, UiState<List<EntryAlert>>> { alerts ->
            processIncomingAlerts(alerts)
            UiState.Success(alerts)
        }
        .catch { error ->
            if (error is CancellationException) throw error
            emit(UiState.Error(error.message ?: "Failed to read entry alerts"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val liveMarketState: StateFlow<Map<String, MarketInstrument>> =
        marketRepo.observeLiveMarket(
            timeframeProvider = { _selectedTimeframe.value },
            refreshTrigger = { _marketRefreshToken.value }
        )
            .map { market ->
                checkLiveMarketForEntries(market)
                market
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyMap()
            )

    val sessionStatuses: StateFlow<List<MarketSessionStatus>> = flow {
        while (true) {
            emit(SessionClock.getSessionStatuses())
            delay(1000L)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = SessionClock.getSessionStatuses()
    )

    private val _economicEvents = MutableStateFlow(marketRepo.getUpcomingEconomicEvents())
    val economicEvents: StateFlow<List<EconomicEvent>> = _economicEvents.asStateFlow()

    private val _currencySentimentsState = MutableStateFlow<UiState<List<CurrencySentiment>>>(
        UiState.Success(defaultSentiments())
    )
    val currencySentimentsState: StateFlow<UiState<List<CurrencySentiment>>> = _currencySentimentsState.asStateFlow()

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun selectPair(pair: String) {
        _selectedPair.value = pair
        _riskCalcState.update { it.copy(selectedPair = pair) }
    }

    fun selectTimeframe(tf: String) {
        _selectedTimeframe.value = tf
    }

    fun selectChartSource(source: ChartSource) {
        _selectedChartSource.value = source
    }

    fun refreshMarketFeed() {
        _marketRefreshToken.value = System.currentTimeMillis()
        _toastMessage.tryEmit("Syncing live MT5 market candles...")
    }

    fun setAutoNotifyEntries(enabled: Boolean) {
        _autoNotifyEntries.value = enabled
    }

    fun dismissBannerAlert() {
        _activeBannerAlert.value = null
    }

    fun setPickedImageUri(uri: Uri?) {
        _isDemoChartActive.value = false
        _selectedImageUri.value = uri
    }

    fun prepareDemoChartPreview() {
        _selectedImageUri.value = null
        _isDemoChartActive.value = true
    }

    fun analyzeChartBitmap(bitmap: Bitmap, pairHint: String? = null) {
        viewModelScope.launch {
            _analysisState.value = AiAnalysisState.Analyzing("Scanning SMC structure, Order Blocks & FVGs...")
            try {
                val setup = aiRepo.analyzeChartImage(bitmap, pairHint)
                _analysisState.value = AiAnalysisState.Success(setup)
                if (_autoNotifyEntries.value &&
                    setup.bias != TradeBias.CONSOLIDATION &&
                    setup.confidence >= 75
                ) {
                    emitSetupAlertInternal(setup, AlertSource.AI_VISION, silentIfSuccessful = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _analysisState.value = AiAnalysisState.Error(
                    e.localizedMessage ?: "AI chart analysis failed. Please try again."
                )
            }
        }
    }

    fun scanSelectedLiveChart() {
        val inst = liveMarketState.value[_selectedPair.value] ?: run {
            _toastMessage.tryEmit("Live market data still initializing...")
            return
        }
        val tf = _selectedTimeframe.value
        viewModelScope.launch {
            _analysisState.value = AiAnalysisState.Analyzing("Evaluating live ${inst.symbol} $tf order flow with Gemini AI...")
            try {
                val setup = aiRepo.analyzeLiveChartMetrics(
                    symbol = inst.symbol,
                    timeframe = tf,
                    livePrice = inst.livePrice,
                    decimals = inst.decimals,
                    recentCloses = inst.candles.map { it.close },
                    ema20 = inst.ema20Series.lastOrNull() ?: inst.livePrice,
                    obLow = inst.orderBlockLow,
                    obHigh = inst.orderBlockHigh,
                    pattern = inst.detectedPattern
                )
                _analysisState.value = AiAnalysisState.Success(setup)
                if (_autoNotifyEntries.value &&
                    setup.bias != TradeBias.CONSOLIDATION &&
                    setup.confidence >= 75
                ) {
                    emitSetupAlertInternal(setup, AlertSource.LIVE_SCANNER, silentIfSuccessful = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _analysisState.value = AiAnalysisState.Error(
                    e.localizedMessage ?: "Live chart AI scan failed."
                )
            }
        }
    }

    fun triggerSetupAlert(setup: TradeSetup, source: AlertSource = AlertSource.AI_VISION) {
        if (setup.bias == TradeBias.CONSOLIDATION) {
            _toastMessage.tryEmit("Consolidation setups cannot trigger directional entry alerts.")
            return
        }
        viewModelScope.launch {
            emitSetupAlertInternal(setup, source, silentIfSuccessful = false)
        }
    }

    fun triggerScannerInstrumentAlert(instrument: MarketInstrument) {
        val bias = if (instrument.h1Trend == TrendDirection.BEARISH) {
            TradeBias.BEARISH
        } else {
            TradeBias.BULLISH
        }
        val entry = instrument.livePrice
        val slDist = instrument.pipSize * 25.0
        val sl = if (bias == TradeBias.BULLISH) entry - slDist else entry + slDist
        val tp1 = if (bias == TradeBias.BULLISH) entry + slDist * 2.0 else entry - slDist * 2.0
        val tp2 = if (bias == TradeBias.BULLISH) entry + slDist * 3.5 else entry - slDist * 3.5

        viewModelScope.launch {
            val res = localRepo.addEntryAlert(
                pair = instrument.symbol,
                timeframe = _selectedTimeframe.value,
                bias = bias,
                confidence = instrument.confluenceScore.coerceIn(50, 99),
                entryZone = instrument.formatPrice(entry),
                stopLoss = instrument.formatPrice(sl),
                tp1 = instrument.formatPrice(tp1),
                tp2 = instrument.formatPrice(tp2),
                riskReward = "1:2.5",
                summary = "${instrument.detectedPattern} (${instrument.confluenceScore}% MTF Confluence)",
                source = AlertSource.LIVE_SCANNER
            )
            res.onSuccess {
                _toastMessage.tryEmit("Entry alert triggered for ${instrument.symbol}!")
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Failed to create entry alert")
            }
        }
    }

    private fun checkLiveMarketForEntries(market: Map<String, MarketInstrument>) {
        if (!_autoNotifyEntries.value) return
        val topConfluence = market.values
            .filter { it.confluenceScore >= 88 && it.h1Trend != TrendDirection.NEUTRAL }
            .maxByOrNull { it.confluenceScore } ?: return

        val bias = if (topConfluence.h1Trend == TrendDirection.BEARISH) TradeBias.BEARISH else TradeBias.BULLISH
        val key = "${topConfluence.symbol}_${_selectedTimeframe.value}_${bias.name}"
        if (lastAutoAlertKeyBySymbol[topConfluence.symbol] == key) return

        lastAutoAlertKeyBySymbol[topConfluence.symbol] = key
        triggerScannerInstrumentAlert(topConfluence)
    }

    private suspend fun emitSetupAlertInternal(
        setup: TradeSetup,
        source: AlertSource,
        silentIfSuccessful: Boolean
    ) {
        val summary = setup.reasoning.firstOrNull() ?: setup.marketStructure.ifBlank {
            "Entry found on ${setup.pair} ${setup.timeframe}"
        }
        val res = localRepo.addEntryAlert(
            pair = setup.pair,
            timeframe = setup.timeframe,
            bias = setup.bias,
            confidence = setup.confidence.coerceIn(50, 100),
            entryZone = setup.entryZone,
            stopLoss = setup.stopLoss,
            tp1 = setup.tp1,
            tp2 = setup.tp2,
            riskReward = setup.riskReward,
            summary = summary,
            source = source
        )
        res.onSuccess {
            _toastMessage.tryEmit(
                if (silentIfSuccessful) "Entry found & notified (${setup.pair})"
                else "Entry alert sent!"
            )
        }.onFailure { err ->
            _toastMessage.tryEmit(err.localizedMessage ?: "Alert failed")
        }
    }

    private fun processIncomingAlerts(alerts: List<EntryAlert>) {
        if (!hasLoadedInitialAlerts) {
            alerts.forEach { if (it.id.isNotBlank()) seenAlertIds.add(it.id) }
            hasLoadedInitialAlerts = true
            return
        }
        val newestUnseen = alerts.firstOrNull { it.id.isNotBlank() && !seenAlertIds.contains(it.id) }
        alerts.forEach { if (it.id.isNotBlank()) seenAlertIds.add(it.id) }
        if (newestUnseen != null) {
            _activeBannerAlert.value = newestUnseen
            if (notificationsEnabled.value) {
                _newEntryNotificationEvent.tryEmit(newestUnseen)
            }
        }
    }

    fun calculateLotSizeFromSetup(setup: TradeSetup) {
        val normalizedPair = marketRepo.supportedPairs.firstOrNull {
            setup.pair.contains(it, ignoreCase = true)
        } ?: "XAUUSD"
        _riskCalcState.update {
            it.copy(
                selectedPair = normalizedPair,
                stopLossPipsInput = "%.1f".format(setup.slPips.coerceAtLeast(1.0))
            )
        }
        _selectedTab.value = AppTab.CALC
        _toastMessage.tryEmit("Imported ${setup.pair} SL (${"%.1f".format(setup.slPips)} pips) into Risk Calc")
    }

    fun saveSetupToJournal(setup: TradeSetup) {
        viewModelScope.launch {
            val session = SessionClock.activeSession()
            val res = localRepo.saveJournalEntry(setup, session)
            res.onSuccess {
                _toastMessage.tryEmit("Saved ${setup.pair} setup to AI Trade Journal")
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Failed to save to journal")
            }
        }
    }

    fun updateJournalOutcome(entryId: String, status: JournalStatus, rMultiple: Double, notes: String) {
        viewModelScope.launch {
            val res = localRepo.updateJournalEntryOutcome(entryId, status, rMultiple, notes)
            res.onSuccess {
                _toastMessage.tryEmit("Updated trade outcome to ${status.name}")
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Failed to update journal entry")
            }
        }
    }

    fun deleteJournalEntry(entryId: String) {
        viewModelScope.launch {
            val res = localRepo.deleteJournalEntry(entryId)
            res.onSuccess {
                _toastMessage.tryEmit("Deleted journal entry")
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Delete failed")
            }
        }
    }

    fun refreshAiMacroSentiment() {
        viewModelScope.launch {
            _currencySentimentsState.value = UiState.Loading
            try {
                val sentiments = aiRepo.analyzeMarketNewsSentiment(_economicEvents.value)
                _currencySentimentsState.value = UiState.Success(sentiments)
                _toastMessage.tryEmit("AI Currency Sentiment updated")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _currencySentimentsState.value = UiState.Error(
                    e.localizedMessage ?: "Failed to refresh AI macro sentiment"
                )
            }
        }
    }

    fun hasImminentRedFolderNews(nowMillis: Long = System.currentTimeMillis()): EconomicEvent? {
        val thirtyMinutesMs = 30 * 60_000L
        return _economicEvents.value.firstOrNull { ev ->
            ev.impact == NewsImpact.HIGH &&
                ev.timestampMillis >= nowMillis - 5 * 60_000L &&
                ev.timestampMillis <= nowMillis + thirtyMinutesMs
        }
    }

    fun updateBalanceInput(value: String) {
        _riskCalcState.update { it.copy(accountBalanceInput = value) }
    }

    fun updateRiskPercent(pct: Double) {
        _riskCalcState.update { it.copy(riskPercent = pct) }
    }

    fun updateCalcPair(pair: String) {
        _riskCalcState.update { it.copy(selectedPair = pair) }
    }

    fun updateStopLossPips(pips: String) {
        _riskCalcState.update { it.copy(stopLossPipsInput = pips) }
    }

    fun togglePropGuardrail(enabled: Boolean) {
        _riskCalcState.update { it.copy(propGuardrailEnabled = enabled) }
    }

    fun computeRiskResult(state: RiskCalcUiState): RiskCalculationResult {
        val balance = state.accountBalanceInput.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val slPips = state.stopLossPipsInput.toDoubleOrNull()?.coerceAtLeast(0.1) ?: 25.0
        val pipValuePerStandardLot = when (state.selectedPair) {
            "USDJPY", "GBPJPY" -> 6.58
            "US30", "NAS100" -> 1.0
            else -> 10.0
        }
        val dollarRisk = balance * (state.riskPercent / 100.0)
        val standardLots = if (slPips > 0.0) dollarRisk / (slPips * pipValuePerStandardLot) else 0.0
        return RiskCalculationResult(
            standardLots = standardLots,
            miniLots = standardLots * 10.0,
            microLots = standardLots * 100.0,
            dollarRisk = dollarRisk,
            projectedProfitTp1 = dollarRisk * 2.0,
            projectedProfitTp2 = dollarRisk * 3.5,
            exceedsPropGuardrail = state.propGuardrailEnabled && state.riskPercent > state.dailyDrawdownLimitPct
        )
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            localRepo.setNotificationsEnabled(enabled)
            _toastMessage.tryEmit(if (enabled) "Entry notifications enabled" else "Entry notifications muted")
        }
    }

    fun notifyToast(msg: String) {
        _toastMessage.tryEmit(msg)
    }

    private fun defaultSentiments(): List<CurrencySentiment> = listOf(
        CurrencySentiment("USD", CurrencyStrength.STRONG, 74, "Sticky core inflation expectations keep front-end Treasury yields bid."),
        CurrencySentiment("GOLD", CurrencyStrength.STRONG, 81, "Geopolitical safe-haven demand & central bank accumulation support XAU dips."),
        CurrencySentiment("EUR", CurrencyStrength.NEUTRAL, 51, "Soft Eurozone PMI balanced against measured ECB easing pace."),
        CurrencySentiment("GBP", CurrencyStrength.NEUTRAL, 55, "Services CPI resilience slows BoE rate cut repricing."),
        CurrencySentiment("JPY", CurrencyStrength.WEAK, 34, "Wide US-Japan yield differential weighs on Yen despite BoJ watch.")
    )
}
