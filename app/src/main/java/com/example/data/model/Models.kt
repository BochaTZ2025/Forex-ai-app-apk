package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserTier {
    FREE,
    VIP;

    companion object {
        fun fromRaw(raw: String?): UserTier =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FREE
    }
}

enum class TradeBias {
    BULLISH,
    BEARISH,
    CONSOLIDATION;

    companion object {
        fun fromRaw(raw: String?): TradeBias =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CONSOLIDATION
    }
}

enum class JournalStatus {
    PENDING,
    WIN,
    LOSS,
    BREAKEVEN;

    companion object {
        fun fromRaw(raw: String?): JournalStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

enum class TradingSession {
    ASIAN,
    LONDON,
    NEW_YORK,
    OVERLAP;

    companion object {
        fun fromRaw(raw: String?): TradingSession =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LONDON
    }
}

enum class AlertSource {
    AI_VISION,
    LIVE_SCANNER,
    ADMIN_BROADCAST;

    companion object {
        fun fromRaw(raw: String?): AlertSource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AI_VISION
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Trader",
    val email: String = "",
    val tier: String = UserTier.FREE.name,
    val dailyAnalysisCount: Long = 0L,
    val lastAnalysisDate: String = "",
    val trialActivated: Boolean = false,
    val redeemedPromoCode: String? = null,
    val notificationsEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val tierEnum: UserTier
        get() = UserTier.fromRaw(tier)
}

data class TradeSetup(
    val pair: String,
    val timeframe: String,
    val bias: TradeBias,
    val confidence: Int,
    val entryZone: String,
    val stopLoss: String,
    val tp1: String,
    val tp2: String,
    val riskReward: String,
    val slPips: Double,
    val reasoning: List<String>,
    val invalidation: String,
    val marketStructure: String = ""
)

@Keep
@IgnoreExtraProperties
data class JournalEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val pair: String = "XAUUSD",
    val timeframe: String = "M15",
    val bias: String = TradeBias.BULLISH.name,
    val confidence: Long = 80L,
    val entryZone: String = "",
    val stopLoss: String = "",
    val tp1: String = "",
    val tp2: String = "",
    val riskReward: String = "1:2.5",
    val slPips: Double = 25.0,
    val reasoning: List<String> = emptyList(),
    val invalidation: String = "",
    val status: String = JournalStatus.PENDING.name,
    val session: String = TradingSession.LONDON.name,
    val rMultipleResult: Double = 0.0,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val biasEnum: TradeBias get() = TradeBias.fromRaw(bias)
    val statusEnum: JournalStatus get() = JournalStatus.fromRaw(status)
    val sessionEnum: TradingSession get() = TradingSession.fromRaw(session)
}

@Keep
@IgnoreExtraProperties
data class EntryAlert(
    @DocumentId val id: String = "",
    val audience: String = "ALL_USERS",
    val createdByUid: String = "",
    val createdByName: String = "FX Vision Signal",
    val pair: String = "XAUUSD",
    val timeframe: String = "M15",
    val bias: String = TradeBias.BULLISH.name,
    val confidence: Long = 85L,
    val entryZone: String = "",
    val stopLoss: String = "",
    val tp1: String = "",
    val tp2: String = "",
    val riskReward: String = "1:2.5",
    val summary: String = "",
    val source: String = AlertSource.AI_VISION.name,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val biasEnum: TradeBias get() = TradeBias.fromRaw(bias)
    val sourceEnum: AlertSource get() = AlertSource.fromRaw(source)
}

@Keep
@IgnoreExtraProperties
data class PromoCode(
    @DocumentId val id: String = "",
    val code: String = "",
    val active: Boolean = true,
    val description: String = "",
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class Candle(
    val timestampSec: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

enum class TrendDirection {
    BULLISH,
    BEARISH,
    NEUTRAL
}

data class MarketInstrument(
    val symbol: String,
    val displayName: String,
    val livePrice: Double,
    val changePct: Double,
    val decimals: Int,
    val pipSize: Double,
    val pipValuePerStandardLotUsd: Double,
    val candles: List<Candle>,
    val ema20Series: List<Double>,
    val orderBlockHigh: Double,
    val orderBlockLow: Double,
    val detectedPattern: String,
    val h4Trend: TrendDirection,
    val h1Trend: TrendDirection,
    val m15Trend: TrendDirection,
    val m5Trend: TrendDirection,
    val confluenceScore: Int,
    val isLiveFeedConnected: Boolean
) {
    fun formatPrice(price: Double): String = "%.${decimals}f".format(price)
}

enum class NewsImpact {
    HIGH,
    MEDIUM,
    LOW
}

data class EconomicEvent(
    val id: String,
    val title: String,
    val currency: String,
    val impact: NewsImpact,
    val timestampMillis: Long,
    val forecast: String,
    val previous: String,
    val actual: String,
    val aiBrief: String
)

enum class CurrencyStrength {
    STRONG,
    NEUTRAL,
    WEAK
}

data class CurrencySentiment(
    val currency: String,
    val strength: CurrencyStrength,
    val score: Int,
    val summary: String
)

data class RiskCalculationResult(
    val standardLots: Double,
    val miniLots: Double,
    val microLots: Double,
    val dollarRisk: Double,
    val projectedProfitTp1: Double,
    val projectedProfitTp2: Double,
    val exceedsPropGuardrail: Boolean
)
