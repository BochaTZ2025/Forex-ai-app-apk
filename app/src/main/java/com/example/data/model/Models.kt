package com.example.data.model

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

data class JournalEntry(
    val id: String = "",
    val userId: String = "local",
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
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val biasEnum: TradeBias get() = TradeBias.fromRaw(bias)
    val statusEnum: JournalStatus get() = JournalStatus.fromRaw(status)
    val sessionEnum: TradingSession get() = TradingSession.fromRaw(session)
}

data class EntryAlert(
    val id: String = "",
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
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val biasEnum: TradeBias get() = TradeBias.fromRaw(bias)
    val sourceEnum: AlertSource get() = AlertSource.fromRaw(source)
}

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
    val bidPrice: Double = livePrice,
    val askPrice: Double = livePrice,
    val spreadPoints: Int = 0,
    val changePct: Double,
    val decimals: Int,
    val pipSize: Double,
    val pipValuePerStandardLotUsd: Double,
    val candles: List<Candle>,
    val ema20Series: List<Double>,
    val ema50Series: List<Double> = emptyList(),
    val rsi14Series: List<Double> = emptyList(),
    val orderBlockHigh: Double,
    val orderBlockLow: Double,
    val detectedPattern: String,
    val h4Trend: TrendDirection,
    val h1Trend: TrendDirection,
    val m15Trend: TrendDirection,
    val m5Trend: TrendDirection,
    val confluenceScore: Int,
    val isLiveFeedConnected: Boolean,
    val timeframe: String = "M15",
    val dataSourceLabel: String = "Live Feed"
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
