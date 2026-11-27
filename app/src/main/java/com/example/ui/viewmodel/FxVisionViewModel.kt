package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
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
import com.example.data.model.PromoCode
import com.example.data.model.RiskCalculationResult
import com.example.data.model.TradeBias
import com.example.data.model.TradeSetup
import com.example.data.model.UserProfile
import com.example.data.model.UserTier
import com.example.data.repository.AiVisionRepository
import com.example.data.repository.FirestoreRepository
import com.example.data.repository.MarketDataRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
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
import kotlin.math.abs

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

data class RiskCalcUiState(
    val accountBalanceInput: String = "10000",
    val riskPercent: Double = 1.0,
    val selectedPair: String = "XAUUSD",
    val stopLossPipsInput: String = "25.0",
    val propGuardrailEnabled: Boolean = true,
    val dailyDrawdownLimitPct: Double = 4.0
)

class FxVisionViewModel(
    private val firestoreRepo: FirestoreRepository,
    private val aiRepo: AiVisionRepository,
    private val marketRepo: MarketDataRepository,
    private val currentUserId: String
) : ViewModel() {

    companion object {
        private const val TAG = "FxVisionVM"
        private const val STOP_TIMEOUT_MS = 5000L
        private const val FREE_DAILY_LIMIT = 3L
        private const val ADMIN_EMAIL = "boazchapile2004@gmail.com"
    }

    val isAdminUser: Boolean = Firebase.auth.currentUser?.let {
        it.isEmailVerified && (it.email?.equals(ADMIN_EMAIL, ignoreCase = true) == true)
    } == true

    private val _selectedTab = MutableStateFlow(AppTab.ANALYZE)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _selectedPair = MutableStateFlow("XAUUSD")
    val selectedPair: StateFlow<String> = _selectedPair.asStateFlow()

    private val _selectedTimeframe = MutableStateFlow("M15")
    val selectedTimeframe: StateFlow<String> = _selectedTimeframe.asStateFlow()

    private val _selectedImageUri = MutableStateFlow<Uri?>(null)
    val selectedImageUri: StateFlow<Uri?> = _selectedImageUri.asStateFlow()

    private val _isDemoChartActive = MutableStateFlow(false)
    val isDemoChartActive: StateFlow<Boolean> = _isDemoChartActive.asStateFlow()

    private val _analysisState = MutableStateFlow<AiAnalysisState>(AiAnalysisState.Idle)
    val analysisState: StateFlow<AiAnalysisState> = _analysisState.asStateFlow()

    private val _autoBroadcastEntries = MutableStateFlow(true)
    val autoBroadcastEntries: StateFlow<Boolean> = _autoBroadcastEntries.asStateFlow()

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

    val userProfileState: StateFlow<UiState<UserProfile?>> = firestoreRepo.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing user profile", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val journalState: StateFlow<UiState<List<JournalEntry>>> = firestoreRepo.observeJournalEntries(currentUserId)
        .map<List<JournalEntry>, UiState<List<JournalEntry>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing journal entries", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to observe trade journal"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val entryAlertsState: StateFlow<UiState<List<EntryAlert>>> = firestoreRepo.observeEntryAlerts(currentUserId)
        .map<List<EntryAlert>, UiState<List<EntryAlert>>> { alerts ->
            processIncomingAlerts(alerts)
            UiState.Success(alerts)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing entry alerts", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to observe entry alerts"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val liveMarketState: StateFlow<Map<String, MarketInstrument>> =
        marketRepo.observeLiveMarket { _selectedTimeframe.value }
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

    val adminUsersState: StateFlow<UiState<List<UserProfile>>> = if (isAdminUser) {
        firestoreRepo.observeAllUsersForAdmin(currentUserId)
            .map<List<UserProfile>, UiState<List<UserProfile>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(UiState.Error((firestoreError ?: error).message ?: "Admin users load error"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )
    } else {
        MutableStateFlow(UiState.Success(emptyList()))
    }

    val adminPromoCodesState: StateFlow<UiState<List<PromoCode>>> = if (isAdminUser) {
        firestoreRepo.observePromoCodesForAdmin(currentUserId)
            .map<List<PromoCode>, UiState<List<PromoCode>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(UiState.Error((firestoreError ?: error).message ?: "Promo codes load error"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )
    } else {
        MutableStateFlow(UiState.Success(emptyList()))
    }

    init {
        viewModelScope.launch {
            firestoreRepo.ensureUserProfile()
        }
    }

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

    fun setAutoBroadcastEntries(enabled: Boolean) {
        _autoBroadcastEntries.value = enabled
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

    fun canRunAiAnalysis(): Boolean {
        val profile = (userProfileState.value as? UiState.Success)?.data ?: return true
        if (profile.tierEnum == UserTier.VIP || isAdminUser) return true
        val today = firestoreRepo.currentUtcDateKey()
        val usedToday = if (profile.lastAnalysisDate == today) profile.dailyAnalysisCount else 0L
        return usedToday < FREE_DAILY_LIMIT
    }

    fun remainingFreeAnalysesToday(): Int {
        val profile = (userProfileState.value as? UiState.Success)?.data ?: return FREE_DAILY_LIMIT.toInt()
        if (profile.tierEnum == UserTier.VIP || isAdminUser) return Int.MAX_VALUE
        val today = firestoreRepo.currentUtcDateKey()
        val usedToday = if (profile.lastAnalysisDate == today) profile.dailyAnalysisCount else 0L
        return (FREE_DAILY_LIMIT - usedToday).coerceAtLeast(0L).toInt()
    }

    fun analyzeChartBitmap(bitmap: Bitmap, pairHint: String? = null) {
        if (!canRunAiAnalysis()) {
            _analysisState.value = AiAnalysisState.Error(
                "Daily Free limit (3/3 AI analyses) reached. Upgrade to VIP Pro for unlimited chart scans."
            )
            return
        }
        viewModelScope.launch {
            _analysisState.value = AiAnalysisState.Analyzing("Scanning SMC structure, Order Blocks & FVGs...")
            try {
                val setup = aiRepo.analyzeChartImage(bitmap, pairHint)
                _analysisState.value = AiAnalysisState.Success(setup)
                recordUsageAfterSuccess()
                if (_autoBroadcastEntries.value &&
                    setup.bias != TradeBias.CONSOLIDATION &&
                    setup.confidence >= 75
                ) {
                    broadcastSetupInternal(setup, AlertSource.AI_VISION, silentIfSuccessful = true)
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
        if (!canRunAiAnalysis()) {
            _analysisState.value = AiAnalysisState.Error(
                "Daily Free limit (3/3 AI analyses) reached. Upgrade to VIP Pro for unlimited live scans."
            )
            return
        }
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
                recordUsageAfterSuccess()
                if (_autoBroadcastEntries.value &&
                    setup.bias != TradeBias.CONSOLIDATION &&
                    setup.confidence >= 75
                ) {
                    broadcastSetupInternal(setup, AlertSource.LIVE_SCANNER, silentIfSuccessful = true)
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

    private suspend fun recordUsageAfterSuccess() {
        val profile = (userProfileState.value as? UiState.Success)?.data
        firestoreRepo.recordAiAnalysisUsage(
            userId = currentUserId,
            existingCount = profile?.dailyAnalysisCount ?: 0L,
            existingDate = profile?.lastAnalysisDate ?: ""
        )
    }

    fun broadcastSetupToAllUsers(setup: TradeSetup, source: AlertSource = AlertSource.AI_VISION) {
        if (setup.bias == TradeBias.CONSOLIDATION) {
            _toastMessage.tryEmit("Consolidation setups cannot be broadcast as active entries.")
            return
        }
        viewModelScope.launch {
            broadcastSetupInternal(setup, source, silentIfSuccessful = false)
        }
    }

    fun broadcastScannerInstrumentEntry(instrument: MarketInstrument) {
        val bias = if (instrument.h1Trend == com.example.data.model.TrendDirection.BEARISH) {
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
            val res = firestoreRepo.broadcastEntryAlert(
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
                _toastMessage.tryEmit("Entry alert sent to all FX Vision AI users!")
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Failed to broadcast entry alert")
            }
        }
    }

    private suspend fun broadcastSetupInternal(
        setup: TradeSetup,
        source: AlertSource,
        silentIfSuccessful: Boolean
    ) {
        val summary = setup.reasoning.firstOrNull() ?: setup.marketStructure.ifBlank {
            "Entry found on ${setup.pair} ${setup.timeframe}"
        }
        val res = firestoreRepo.broadcastEntryAlert(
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
                if (silentIfSuccessful) "Entry found & notified to all app users (${setup.pair})"
                else "Entry alert broadcast to all app users!"
            )
        }.onFailure { err ->
            _toastMessage.tryEmit(err.localizedMessage ?: "Alert broadcast failed")
        }
    }

    private fun processIncomingAlerts(alerts: List<EntryAlert>) {
        if (!hasLoadedInitialAlerts) {
            alerts.forEach { if (it.id.isNotBlank()) seenAlertIds.add(it.id) }
            hasLoadedInitialAlerts = true
            return
        }
        val profile = (userProfileState.value as? UiState.Success)?.data
        val notificationsEnabled = profile?.notificationsEnabled ?: true
        val newestUnseen = alerts.firstOrNull { it.id.isNotBlank() && !seenAlertIds.contains(it.id) }
        alerts.forEach { if (it.id.isNotBlank()) seenAlertIds.add(it.id) }
        if (newestUnseen != null) {
            _activeBannerAlert.value = newestUnseen
            if (notificationsEnabled) {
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
            val res = firestoreRepo.saveJournalEntry(currentUserId, setup, session)
            res.onSuccess {
                _toastMessage.tryEmit("Saved ${setup.pair} setup to AI Trade Journal")
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Failed to save to journal")
            }
        }
    }

    fun updateJournalOutcome(entryId: String, status: JournalStatus, rMultiple: Double, notes: String) {
        viewModelScope.launch {
            val res = firestoreRepo.updateJournalEntryOutcome(currentUserId, entryId, status, rMultiple, notes)
            res.onSuccess {
                _toastMessage.tryEmit("Updated trade outcome to ${status.name}")
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Failed to update journal entry")
            }
        }
    }

    fun deleteJournalEntry(entryId: String) {
        viewModelScope.launch {
            val res = firestoreRepo.deleteJournalEntry(currentUserId, entryId)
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

    // Risk Calculator updates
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

    // VIP & Notifications
    fun activateFreeVipTrial() {
        viewModelScope.launch {
            val res = firestoreRepo.activateFreeVipTrial(currentUserId)
            res.onSuccess {
                _toastMessage.tryEmit("VIP Pro activated! Unlimited AI scans unlocked.")
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Failed to activate VIP trial")
            }
        }
    }

    fun redeemPromoCode(code: String) {
        viewModelScope.launch {
            val res = firestoreRepo.redeemPromoCode(currentUserId, code)
            res.onSuccess {
                _toastMessage.tryEmit("Promo code redeemed! Welcome to VIP Pro.")
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Invalid or inactive promo code")
            }
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val res = firestoreRepo.updateNotificationsEnabled(currentUserId, enabled)
            res.onSuccess {
                _toastMessage.tryEmit(if (enabled) "Entry notifications enabled" else "Entry notifications muted")
            }
        }
    }

    // Admin Studio Actions
    fun adminSetUserTier(targetUid: String, tier: UserTier) {
        if (!isAdminUser) return
        viewModelScope.launch {
            firestoreRepo.adminSetUserTier(targetUid, tier)
                .onSuccess { _toastMessage.tryEmit("Updated user tier to ${tier.name}") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Tier update failed") }
        }
    }

    fun adminCreatePromoCode(code: String, description: String) {
        if (!isAdminUser) return
        viewModelScope.launch {
            firestoreRepo.adminCreatePromoCode(code, description)
                .onSuccess { _toastMessage.tryEmit("Created promo code ${code.uppercase()}") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Promo creation failed") }
        }
    }

    fun adminTogglePromoCode(code: String, active: Boolean) {
        if (!isAdminUser) return
        viewModelScope.launch {
            firestoreRepo.adminTogglePromoCode(code, active)
                .onSuccess { _toastMessage.tryEmit("Promo $code set to ${if (active) "active" else "inactive"}") }
        }
    }

    fun adminBroadcastMarketAlert(
        pair: String,
        timeframe: String,
        bias: TradeBias,
        entryZone: String,
        stopLoss: String,
        tp1: String,
        tp2: String,
        summary: String
    ) {
        if (!isAdminUser) return
        viewModelScope.launch {
            firestoreRepo.broadcastEntryAlert(
                pair = pair,
                timeframe = timeframe,
                bias = bias,
                confidence = 92,
                entryZone = entryZone,
                stopLoss = stopLoss,
                tp1 = tp1,
                tp2 = tp2,
                riskReward = "1:3.0",
                summary = summary,
                source = AlertSource.ADMIN_BROADCAST
            ).onSuccess {
                _toastMessage.tryEmit("Admin signal broadcast to all app users!")
            }.onFailure {
                _toastMessage.tryEmit(it.localizedMessage ?: "Admin broadcast failed")
            }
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
