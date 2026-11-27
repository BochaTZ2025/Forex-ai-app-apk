package com.example.data.repository

import com.example.data.model.Candle
import com.example.data.model.EconomicEvent
import com.example.data.model.MarketInstrument
import com.example.data.model.NewsImpact
import com.example.data.model.TrendDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class MarketDataRepository(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()
) {
    private data class InstrumentSpec(
        val symbol: String,
        val displayName: String,
        val fallbackPrice: Double,
        val decimals: Int,
        val pipSize: Double,
        val pipValuePerLotUsd: Double,
        val volatility: Double,
        val binanceSymbol: String? = null
    )

    private val specs = listOf(
        InstrumentSpec("XAUUSD", "Gold / US Dollar", 2658.40, 2, 0.10, 10.0, 2.40, "PAXGUSDT"),
        InstrumentSpec("EURUSD", "Euro / US Dollar", 1.0542, 4, 0.0001, 10.0, 0.0009, "EURUSDT"),
        InstrumentSpec("GBPUSD", "British Pound / USD", 1.2674, 4, 0.0001, 10.0, 0.0011, "GBPUSDT"),
        InstrumentSpec("USDJPY", "US Dollar / Japanese Yen", 151.84, 2, 0.01, 6.58, 0.14),
        InstrumentSpec("GBPJPY", "British Pound / Yen", 192.42, 2, 0.01, 6.58, 0.22),
        InstrumentSpec("US30", "Dow Jones 30 Index", 44620.0, 1, 1.0, 1.0, 38.0),
        InstrumentSpec("NAS100", "Nasdaq 100 Tech Index", 20890.0, 1, 1.0, 1.0, 26.0)
    )

    val supportedPairs: List<String> = specs.map { it.symbol }

    fun observeLiveMarket(timeframeProvider: () -> String): Flow<Map<String, MarketInstrument>> = flow {
        var currentTimeframe = timeframeProvider()
        var instruments = bootstrapAllInstruments(currentTimeframe)
        emit(instruments)

        var tickCount = 0
        while (currentCoroutineContext().isActive) {
            delay(1500L)
            val requestedTf = timeframeProvider()
            if (requestedTf != currentTimeframe) {
                currentTimeframe = requestedTf
                instruments = bootstrapAllInstruments(currentTimeframe)
                emit(instruments)
                continue
            }

            tickCount++
            // Periodically resync live spot anchors every ~30 seconds
            if (tickCount % 20 == 0) {
                val liveSpots = fetchLiveSpotPrices()
                instruments = instruments.mapValues { (sym, inst) ->
                    val anchor = liveSpots[sym]
                    tickInstrument(inst, anchor, liveSpots.containsKey(sym))
                }
            } else {
                instruments = instruments.mapValues { (_, inst) ->
                    tickInstrument(inst, null, inst.isLiveFeedConnected)
                }
            }
            emit(instruments)
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun bootstrapAllInstruments(timeframe: String): Map<String, MarketInstrument> {
        val liveSpots = fetchLiveSpotPrices()
        val interval = when (timeframe) {
            "M5" -> "5m"
            "M15" -> "15m"
            "H1" -> "1h"
            "H4" -> "4h"
            else -> "15m"
        }

        val result = linkedMapOf<String, MarketInstrument>()
        for (spec in specs) {
            val remoteCandles = spec.binanceSymbol?.let { fetchBinanceKlines(it, interval) }
            val spot = liveSpots[spec.symbol] ?: remoteCandles?.lastOrNull()?.close ?: spec.fallbackPrice
            val candles = if (!remoteCandles.isNullOrEmpty()) {
                remoteCandles
            } else {
                generateRealisticCandles(spec, spot, timeframe)
            }
            result[spec.symbol] = buildInstrument(
                spec = spec,
                candles = candles,
                isLive = !remoteCandles.isNullOrEmpty() || liveSpots.containsKey(spec.symbol)
            )
        }
        return result
    }

    private suspend fun fetchLiveSpotPrices(): Map<String, Double> = withContext(Dispatchers.IO) {
        val spots = mutableMapOf<String, Double>()
        try {
            val req = Request.Builder()
                .url("https://api.frankfurter.app/latest?from=USD&to=EUR,GBP,JPY")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val rates = JSONObject(body).optJSONObject("rates")
                    if (rates != null) {
                        val eurPerUsd = rates.optDouble("EUR", 0.0)
                        val gbpPerUsd = rates.optDouble("GBP", 0.0)
                        val jpyPerUsd = rates.optDouble("JPY", 0.0)
                        if (eurPerUsd > 0.0) spots["EURUSD"] = 1.0 / eurPerUsd
                        if (gbpPerUsd > 0.0) spots["GBPUSD"] = 1.0 / gbpPerUsd
                        if (jpyPerUsd > 0.0) spots["USDJPY"] = jpyPerUsd
                        if (gbpPerUsd > 0.0 && jpyPerUsd > 0.0) {
                            spots["GBPJPY"] = (1.0 / gbpPerUsd) * jpyPerUsd
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Fallback to Binance / seeded values silently
        }
        spots
    }

    private suspend fun fetchBinanceKlines(binanceSymbol: String, interval: String): List<Candle>? =
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url("https://api.binance.com/api/v3/klines?symbol=$binanceSymbol&interval=$interval&limit=48")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val body = resp.body?.string() ?: return@withContext null
                    val arr = JSONArray(body)
                    val list = ArrayList<Candle>(arr.length())
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONArray(i)
                        list.add(
                            Candle(
                                timestampSec = item.getLong(0) / 1000L,
                                open = item.getString(1).toDouble(),
                                high = item.getString(2).toDouble(),
                                low = item.getString(3).toDouble(),
                                close = item.getString(4).toDouble(),
                                volume = item.getString(5).toDouble()
                            )
                        )
                    }
                    list
                }
            } catch (_: Exception) {
                null
            }
        }

    private fun generateRealisticCandles(
        spec: InstrumentSpec,
        anchorClose: Double,
        timeframe: String
    ): List<Candle> {
        val tfSeconds = when (timeframe) {
            "M5" -> 300L
            "M15" -> 900L
            "H1" -> 3600L
            "H4" -> 14400L
            else -> 900L
        }
        val tfMult = when (timeframe) {
            "M5" -> 0.65
            "M15" -> 1.0
            "H1" -> 1.65
            "H4" -> 2.4
            else -> 1.0
        }
        val count = 48
        val nowSec = System.currentTimeMillis() / 1000L
        val seed = spec.symbol.hashCode().toLong() + timeframe.hashCode()
        val rng = Random(seed)

        val rawPrices = DoubleArray(count + 1)
        var p = anchorClose - spec.volatility * tfMult * 3.0
        for (i in 0..count) {
            val wave = sin(i * 0.28) * spec.volatility * tfMult * 0.9 +
                cos(i * 0.13) * spec.volatility * tfMult * 0.45
            val drift = (i.toDouble() / count) * spec.volatility * tfMult * 3.0
            val noise = (rng.nextDouble() - 0.48) * spec.volatility * tfMult * 0.75
            p = anchorClose - spec.volatility * tfMult * 3.0 + drift + wave + noise
            rawPrices[i] = p
        }
        val offset = anchorClose - rawPrices[count]
        val candles = ArrayList<Candle>(count)
        for (i in 0 until count) {
            val open = rawPrices[i] + offset
            val close = rawPrices[i + 1] + offset
            val wickUp = abs(rng.nextDouble()) * spec.volatility * tfMult * 0.55
            val wickDown = abs(rng.nextDouble()) * spec.volatility * tfMult * 0.55
            val high = max(open, close) + wickUp
            val low = min(open, close) - wickDown
            candles.add(
                Candle(
                    timestampSec = nowSec - (count - i) * tfSeconds,
                    open = open,
                    high = high,
                    low = low,
                    close = close,
                    volume = 1200.0 + rng.nextDouble() * 3800.0
                )
            )
        }
        return candles
    }

    private fun tickInstrument(
        inst: MarketInstrument,
        externalAnchor: Double?,
        isLive: Boolean
    ): MarketInstrument {
        val spec = specs.first { it.symbol == inst.symbol }
        val candles = inst.candles.toMutableList()
        if (candles.isEmpty()) return inst
        val last = candles.last()
        val delta = if (externalAnchor != null) {
            (externalAnchor - last.close) * 0.45
        } else {
            (Random.nextDouble() - 0.49) * spec.volatility * 0.18
        }
        val nextClose = (last.close + delta).coerceAtLeast(spec.pipSize * 10)
        val updatedLast = last.copy(
            close = nextClose,
            high = max(last.high, nextClose),
            low = min(last.low, nextClose),
            volume = last.volume + Random.nextDouble(5.0, 45.0)
        )
        candles[candles.lastIndex] = updatedLast
        return buildInstrument(spec, candles, isLive)
    }

    private fun buildInstrument(
        spec: InstrumentSpec,
        candles: List<Candle>,
        isLive: Boolean
    ): MarketInstrument {
        val closes = candles.map { it.close }
        val ema20 = computeEma(closes, 20)
        val firstOpen = candles.first().open
        val lastClose = candles.last().close
        val changePct = if (firstOpen > 0.0) ((lastClose - firstOpen) / firstOpen) * 100.0 else 0.0

        val lastEma = ema20.lastOrNull() ?: lastClose
        val midEma = ema20.getOrElse((ema20.size - 8).coerceAtLeast(0)) { lastClose }
        val shortSlope = lastClose - (candles.getOrElse((candles.size - 5).coerceAtLeast(0)) { candles.first() }.close)

        val h4Trend = when {
            lastClose > lastEma && lastEma >= midEma -> TrendDirection.BULLISH
            lastClose < lastEma && lastEma <= midEma -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }
        val h1Trend = when {
            lastClose > lastEma -> TrendDirection.BULLISH
            lastClose < lastEma -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }
        val m15Trend = when {
            shortSlope > spec.pipSize * 2 -> TrendDirection.BULLISH
            shortSlope < -spec.pipSize * 2 -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }
        val m5Trend = when {
            candles.last().close > candles.last().open -> TrendDirection.BULLISH
            candles.last().close < candles.last().open -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }

        val trends = listOf(h4Trend, h1Trend, m15Trend, m5Trend)
        val bullCount = trends.count { it == TrendDirection.BULLISH }
        val bearCount = trends.count { it == TrendDirection.BEARISH }
        val alignedCount = max(bullCount, bearCount)
        val baseScore = when (alignedCount) {
            4 -> 91
            3 -> 78
            2 -> 61
            else -> 48
        }
        val confluenceScore = (baseScore + (abs(changePct) * 4).toInt()).coerceIn(45, 97)

        // Identify recent institutional Order Block from swing impulse candle
        val swingWindow = candles.takeLast(14)
        val obCandle = if (bullCount >= bearCount) {
            swingWindow.filter { it.close < it.open }.minByOrNull { it.low } ?: swingWindow.first()
        } else {
            swingWindow.filter { it.close > it.open }.maxByOrNull { it.high } ?: swingWindow.first()
        }
        val pattern = when {
            bullCount >= 3 -> "Bullish BOS + Demand Order Block Retest"
            bearCount >= 3 -> "Bearish CHoCH + Supply FVG Mitigation"
            else -> "Liquidity Sweep Consolidation Range"
        }

        return MarketInstrument(
            symbol = spec.symbol,
            displayName = spec.displayName,
            livePrice = lastClose,
            changePct = changePct,
            decimals = spec.decimals,
            pipSize = spec.pipSize,
            pipValuePerStandardLotUsd = spec.pipValuePerLotUsd,
            candles = candles,
            ema20Series = ema20,
            orderBlockHigh = obCandle.high,
            orderBlockLow = obCandle.low,
            detectedPattern = pattern,
            h4Trend = h4Trend,
            h1Trend = h1Trend,
            m15Trend = m15Trend,
            m5Trend = m5Trend,
            confluenceScore = confluenceScore,
            isLiveFeedConnected = isLive
        )
    }

    private fun computeEma(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val k = 2.0 / (period + 1.0)
        val out = ArrayList<Double>(values.size)
        var ema = values.first()
        out.add(ema)
        for (i in 1 until values.size) {
            ema = values[i] * k + ema * (1.0 - k)
            out.add(ema)
        }
        return out
    }

    fun getUpcomingEconomicEvents(nowMillis: Long = System.currentTimeMillis()): List<EconomicEvent> {
        val minuteMs = 60_000L
        return listOf(
            EconomicEvent(
                id = "ev_cpi",
                title = "US Core CPI (m/m)",
                currency = "USD",
                impact = NewsImpact.HIGH,
                timestampMillis = nowMillis + 22 * minuteMs,
                forecast = "0.3%",
                previous = "0.3%",
                actual = "--",
                aiBrief = "High-volatility inflation release; spreads widen on XAUUSD and USD majors."
            ),
            EconomicEvent(
                id = "ev_nfp",
                title = "US Non-Farm Employment Change (NFP)",
                currency = "USD",
                impact = NewsImpact.HIGH,
                timestampMillis = nowMillis + 195 * minuteMs,
                forecast = "185K",
                previous = "172K",
                actual = "--",
                aiBrief = "Primary labor market catalyst governing Fed rate-cut path and Dollar liquidity."
            ),
            EconomicEvent(
                id = "ev_ecb",
                title = "ECB Monetary Policy Statement",
                currency = "EUR",
                impact = NewsImpact.HIGH,
                timestampMillis = nowMillis + 310 * minuteMs,
                forecast = "3.25%",
                previous = "3.25%",
                actual = "--",
                aiBrief = "Forward guidance tone drives EURUSD H4 institutional order flow."
            ),
            EconomicEvent(
                id = "ev_boe",
                title = "UK GDP (m/m) & BoE Watch",
                currency = "GBP",
                impact = NewsImpact.MEDIUM,
                timestampMillis = nowMillis + 440 * minuteMs,
                forecast = "0.2%",
                previous = "0.1%",
                actual = "--",
                aiBrief = "Services inflation and growth divergence impact GBPUSD and GBPJPY."
            ),
            EconomicEvent(
                id = "ev_boj",
                title = "Tokyo Core CPI (y/y)",
                currency = "JPY",
                impact = NewsImpact.HIGH,
                timestampMillis = nowMillis + 620 * minuteMs,
                forecast = "2.1%",
                previous = "1.8%",
                actual = "--",
                aiBrief = "Sticky Tokyo inflation increases BoJ tightening odds, strengthening JPY."
            ),
            EconomicEvent(
                id = "ev_fomc",
                title = "FOMC Meeting Minutes",
                currency = "USD",
                impact = NewsImpact.HIGH,
                timestampMillis = nowMillis + 920 * minuteMs,
                forecast = "Hawkish Hold",
                previous = "25bp Cut",
                actual = "--",
                aiBrief = "Yield curve repricing directly impacts XAUUSD safe-haven bids."
            )
        )
    }
}
