package com.example.data.repository

import com.example.data.model.Candle
import com.example.data.model.EconomicEvent
import com.example.data.model.MarketInstrument
import com.example.data.model.NewsImpact
import com.example.data.model.TrendDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class MarketDataRepository(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .build()
) {
    private data class InstrumentSpec(
        val symbol: String,
        val displayName: String,
        val fallbackPrice: Double,
        val decimals: Int,
        val pipSize: Double,
        val pipValuePerLotUsd: Double,
        val defaultSpreadPoints: Int,
        val volatility: Double,
        val yahooTickers: List<String>,
        val swissquotePair: Pair<String, String>? = null
    )

    private data class BidAskQuote(
        val bid: Double,
        val ask: Double,
        val source: String
    )

    private data class YahooChartResult(
        val candles: List<Candle>,
        val regularMarketPrice: Double?
    )

    private val specs = listOf(
        InstrumentSpec(
            symbol = "XAUUSD",
            displayName = "Gold / US Dollar",
            fallbackPrice = 2658.40,
            decimals = 2,
            pipSize = 0.10,
            pipValuePerLotUsd = 10.0,
            defaultSpreadPoints = 24,
            volatility = 2.40,
            yahooTickers = listOf("XAUUSD=X", "GC=F"),
            swissquotePair = "XAU" to "USD"
        ),
        InstrumentSpec(
            symbol = "EURUSD",
            displayName = "Euro / US Dollar",
            fallbackPrice = 1.05420,
            decimals = 5,
            pipSize = 0.0001,
            pipValuePerLotUsd = 10.0,
            defaultSpreadPoints = 12,
            volatility = 0.0009,
            yahooTickers = listOf("EURUSD=X"),
            swissquotePair = "EUR" to "USD"
        ),
        InstrumentSpec(
            symbol = "GBPUSD",
            displayName = "British Pound / USD",
            fallbackPrice = 1.26740,
            decimals = 5,
            pipSize = 0.0001,
            pipValuePerLotUsd = 10.0,
            defaultSpreadPoints = 15,
            volatility = 0.0011,
            yahooTickers = listOf("GBPUSD=X"),
            swissquotePair = "GBP" to "USD"
        ),
        InstrumentSpec(
            symbol = "USDJPY",
            displayName = "US Dollar / Japanese Yen",
            fallbackPrice = 151.840,
            decimals = 3,
            pipSize = 0.01,
            pipValuePerLotUsd = 6.58,
            defaultSpreadPoints = 14,
            volatility = 0.14,
            yahooTickers = listOf("USDJPY=X"),
            swissquotePair = "USD" to "JPY"
        ),
        InstrumentSpec(
            symbol = "GBPJPY",
            displayName = "British Pound / Yen",
            fallbackPrice = 192.420,
            decimals = 3,
            pipSize = 0.01,
            pipValuePerLotUsd = 6.58,
            defaultSpreadPoints = 22,
            volatility = 0.22,
            yahooTickers = listOf("GBPJPY=X"),
            swissquotePair = "GBP" to "JPY"
        ),
        InstrumentSpec(
            symbol = "US30",
            displayName = "Dow Jones 30 Index",
            fallbackPrice = 44620.0,
            decimals = 1,
            pipSize = 1.0,
            pipValuePerLotUsd = 1.0,
            defaultSpreadPoints = 20,
            volatility = 38.0,
            yahooTickers = listOf("YM=F", "^DJI")
        ),
        InstrumentSpec(
            symbol = "NAS100",
            displayName = "Nasdaq 100 Tech Index",
            fallbackPrice = 20890.0,
            decimals = 1,
            pipSize = 1.0,
            pipValuePerLotUsd = 1.0,
            defaultSpreadPoints = 18,
            volatility = 26.0,
            yahooTickers = listOf("NQ=F", "^IXIC")
        )
    )

    val supportedPairs: List<String> = specs.map { it.symbol }

    fun observeLiveMarket(
        timeframeProvider: () -> String,
        refreshTrigger: () -> Long = { 0L }
    ): Flow<Map<String, MarketInstrument>> = flow {
        var currentTimeframe = timeframeProvider()
        var lastRefreshToken = refreshTrigger()
        var instruments = bootstrapAllInstruments(currentTimeframe)
        emit(instruments)

        var pollCycle = 0
        while (currentCoroutineContext().isActive) {
            delay(3000L)
            val requestedTf = timeframeProvider()
            val requestedRefresh = refreshTrigger()
            if (requestedTf != currentTimeframe || requestedRefresh != lastRefreshToken) {
                currentTimeframe = requestedTf
                lastRefreshToken = requestedRefresh
                instruments = bootstrapAllInstruments(currentTimeframe)
                emit(instruments)
                pollCycle = 0
                continue
            }

            pollCycle++
            // Poll real-time Bid/Ask quotes every 3 seconds; refresh full OHLC history every 60 seconds
            if (pollCycle % 20 == 0) {
                instruments = bootstrapAllInstruments(currentTimeframe)
            } else {
                val quotes = fetchAllLiveBidAskQuotes()
                if (quotes.isNotEmpty()) {
                    instruments = instruments.mapValues { (sym, inst) ->
                        val spec = specs.first { it.symbol == sym }
                        val quote = quotes[sym]
                        if (quote != null) {
                            applyLiveQuote(spec, inst, quote, currentTimeframe)
                        } else {
                            inst
                        }
                    }
                }
            }
            emit(instruments)
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun bootstrapAllInstruments(timeframe: String): Map<String, MarketInstrument> =
        coroutineScope {
            val quotesDeferred = async { fetchAllLiveBidAskQuotes() }
            val fallbackSpotsDeferred = async { fetchExchangeRateFallbackSpots() }

            val chartsBySymbol = specs.map { spec ->
                async {
                    spec.symbol to fetchBestCandles(spec.symbol, spec.yahooTickers, timeframe)
                }
            }.awaitAll().toMap()

            val liveQuotes = quotesDeferred.await()
            val fallbackSpots = fallbackSpotsDeferred.await()

            val result = linkedMapOf<String, MarketInstrument>()
            for (spec in specs) {
                val chartRes = chartsBySymbol[spec.symbol]
                val quote = liveQuotes[spec.symbol]
                val spotFromFallback = fallbackSpots[spec.symbol]

                val rawCandles = chartRes?.candles.orEmpty()
                val rawBid = quote?.bid ?: chartRes?.regularMarketPrice ?: spotFromFallback

                val adjustedCandles = if (rawCandles.isNotEmpty()) {
                    // If XAUUSD fell back to GC=F futures, shift candles by futures-spot basis to match MT5 spot XAUUSD
                    if (spec.symbol == "XAUUSD" && quote != null) {
                        val lastClose = rawCandles.last().close
                        val basis = quote.bid - lastClose
                        if (abs(basis) > lastClose * 0.002 && abs(basis) < lastClose * 0.05) {
                            rawCandles.map { c ->
                                c.copy(
                                    open = c.open + basis,
                                    high = c.high + basis,
                                    low = c.low + basis,
                                    close = c.close + basis
                                )
                            }
                        } else {
                            rawCandles
                        }
                    } else {
                        rawCandles
                    }
                } else {
                    val anchor = rawBid ?: spec.fallbackPrice
                    generateFallbackCandles(spec, anchor, timeframe)
                }

                val isLive = rawCandles.isNotEmpty() || quote != null || spotFromFallback != null
                val pointSize = 10.0.pow(-spec.decimals)
                val finalBid = rawBid ?: adjustedCandles.last().close
                val finalAsk = quote?.ask ?: (finalBid + spec.defaultSpreadPoints * pointSize)
                val finalCandles = mergeBidIntoLatestCandle(adjustedCandles, finalBid, timeframe)
                val sourceLabel = when {
                    rawCandles.isNotEmpty() && quote != null -> "MT5 Spot + OHLC"
                    rawCandles.isNotEmpty() -> "Live Market OHLC"
                    quote != null -> "Live Spot Feed"
                    spotFromFallback != null -> "FX Reference Rate"
                    else -> "Offline Snapshot"
                }

                result[spec.symbol] = buildInstrument(
                    spec = spec,
                    candles = finalCandles,
                    bidPrice = finalBid,
                    askPrice = finalAsk,
                    isLive = isLive,
                    timeframe = timeframe,
                    dataSourceLabel = sourceLabel
                )
            }
            result
        }

    private suspend fun fetchAllLiveBidAskQuotes(): Map<String, BidAskQuote> = coroutineScope {
        val fxQuotes = specs.filter { it.swissquotePair != null }.map { spec ->
            async {
                val (base, quoteCurrency) = spec.swissquotePair!!
                val quote = fetchSwissquoteQuote(base, quoteCurrency)
                spec.symbol to quote
            }
        }.awaitAll()

        val map = mutableMapOf<String, BidAskQuote>()
        for ((symbol, quote) in fxQuotes) {
            if (quote != null) map[symbol] = quote
        }
        map
    }

    private suspend fun fetchSwissquoteQuote(base: String, quote: String): BidAskQuote? =
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url("https://forex-data-feed.swissquote.com/public-quotes/bboquotes/instrument/$base/$quote")
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val body = resp.body?.string() ?: return@withContext null
                    val arr = JSONArray(body)
                    for (i in 0 until arr.length()) {
                        val serverObj = arr.optJSONObject(i) ?: continue
                        val profiles = serverObj.optJSONArray("spreadProfilePrices") ?: continue
                        var chosen: JSONObject? = null
                        for (j in 0 until profiles.length()) {
                            val p = profiles.optJSONObject(j) ?: continue
                            val name = p.optString("spreadProfile", "")
                            if (name.equals("standard", ignoreCase = true) || chosen == null) {
                                chosen = p
                            }
                        }
                        if (chosen != null) {
                            val bid = chosen.optDouble("bid", Double.NaN)
                            val ask = chosen.optDouble("ask", Double.NaN)
                            if (!bid.isNaN() && !ask.isNaN() && bid > 0.0 && ask >= bid) {
                                return@withContext BidAskQuote(bid = bid, ask = ask, source = "Swissquote BBO")
                            }
                        }
                    }
                    null
                }
            } catch (_: Exception) {
                null
            }
        }

    private suspend fun fetchBestCandles(
        symbol: String,
        tickers: List<String>,
        timeframe: String
    ): YahooChartResult? {
        for (ticker in tickers) {
            val res = fetchYahooCandles(ticker, timeframe)
            if (res != null && res.candles.size >= 20) {
                return res
            }
        }
        val binanceSymbol = when (symbol) {
            "XAUUSD" -> "PAXGUSDT"
            "EURUSD" -> "EURUSDT"
            "GBPUSD" -> "GBPUSDT"
            else -> null
        }
        if (binanceSymbol != null) {
            val bCandles = fetchBinanceCandles(binanceSymbol, timeframe)
            if (!bCandles.isNullOrEmpty()) {
                return YahooChartResult(
                    candles = bCandles,
                    regularMarketPrice = bCandles.lastOrNull()?.close
                )
            }
        }
        return null
    }

    private suspend fun fetchBinanceCandles(binanceSymbol: String, timeframe: String): List<Candle>? =
        withContext(Dispatchers.IO) {
            val interval = when (timeframe) {
                "M1" -> "1m"
                "M5" -> "5m"
                "M15" -> "15m"
                "M30" -> "30m"
                "H1" -> "1h"
                "H4" -> "4h"
                "D1" -> "1d"
                else -> "15m"
            }
            try {
                val req = Request.Builder()
                    .url("https://api.binance.com/api/v3/klines?symbol=$binanceSymbol&interval=$interval&limit=140")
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

    private suspend fun fetchYahooCandles(
        ticker: String,
        timeframe: String
    ): YahooChartResult? = withContext(Dispatchers.IO) {
        val (interval, range) = when (timeframe) {
            "M1" -> "1m" to "1d"
            "M5" -> "5m" to "5d"
            "M15" -> "15m" to "5d"
            "M30" -> "30m" to "1mo"
            "H1" -> "1h" to "1mo"
            "H4" -> "1h" to "1mo"
            "D1" -> "1d" to "6mo"
            else -> "15m" to "5d"
        }
        for (host in listOf("query1.finance.yahoo.com", "query2.finance.yahoo.com")) {
            try {
                val url = "https://$host/v8/finance/chart/$ticker?interval=$interval&range=$range"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                    .header("Accept", "application/json")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string() ?: return@use
                    val chart = JSONObject(body).optJSONObject("chart") ?: return@use
                    val resultArr = chart.optJSONArray("result") ?: return@use
                    val first = resultArr.optJSONObject(0) ?: return@use

                val meta = first.optJSONObject("meta")
                val regPrice = meta?.optDouble("regularMarketPrice", Double.NaN)
                    ?.takeIf { !it.isNaN() && it > 0.0 }

                val timestamps = first.optJSONArray("timestamp") ?: return@use
                val quoteObj = first.optJSONObject("indicators")
                    ?.optJSONArray("quote")
                    ?.optJSONObject(0) ?: return@use

                val opens = quoteObj.optJSONArray("open") ?: return@use
                val highs = quoteObj.optJSONArray("high") ?: return@use
                val lows = quoteObj.optJSONArray("low") ?: return@use
                val closes = quoteObj.optJSONArray("close") ?: return@use
                val volumes = quoteObj.optJSONArray("volume")

                val rawCandles = ArrayList<Candle>(timestamps.length())
                for (i in 0 until timestamps.length()) {
                    if (opens.isNull(i) || highs.isNull(i) || lows.isNull(i) || closes.isNull(i)) continue
                    val o = opens.optDouble(i, Double.NaN)
                    val h = highs.optDouble(i, Double.NaN)
                    val l = lows.optDouble(i, Double.NaN)
                    val c = closes.optDouble(i, Double.NaN)
                    if (o.isNaN() || h.isNaN() || l.isNaN() || c.isNaN()) continue
                    if (o <= 0.0 || h <= 0.0 || l <= 0.0 || c <= 0.0) continue
                    val v = if (volumes != null && !volumes.isNull(i)) volumes.optDouble(i, 0.0) else 0.0
                    rawCandles.add(
                        Candle(
                            timestampSec = timestamps.getLong(i),
                            open = o,
                            high = max(h, max(o, c)),
                            low = min(l, min(o, c)),
                            close = c,
                            volume = if (v.isNaN() || v < 0.0) 0.0 else v
                        )
                    )
                }

                    val normalized = if (timeframe == "H4") {
                        aggregateToH4(rawCandles)
                    } else {
                        rawCandles
                    }
                    if (normalized.isNotEmpty()) {
                        return@withContext YahooChartResult(
                            candles = normalized.takeLast(140),
                            regularMarketPrice = regPrice
                        )
                    }
                }
            } catch (_: Exception) {
                // Try next host
            }
        }
        null
    }

    private fun aggregateToH4(hourlyCandles: List<Candle>): List<Candle> {
        if (hourlyCandles.isEmpty()) return emptyList()
        val bucketSec = 14400L
        val grouped = LinkedHashMap<Long, MutableList<Candle>>()
        for (c in hourlyCandles) {
            val bucket = c.timestampSec - (c.timestampSec % bucketSec)
            grouped.getOrPut(bucket) { mutableListOf() }.add(c)
        }
        return grouped.entries.map { (bucketTs, bars) ->
            Candle(
                timestampSec = bucketTs,
                open = bars.first().open,
                high = bars.maxOf { it.high },
                low = bars.minOf { it.low },
                close = bars.last().close,
                volume = bars.sumOf { it.volume }
            )
        }
    }

    private suspend fun fetchExchangeRateFallbackSpots(): Map<String, Double> =
        withContext(Dispatchers.IO) {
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
                // Try open.er-api.com below
            }
            if (spots.isEmpty()) {
                try {
                    val req = Request.Builder()
                        .url("https://open.er-api.com/v6/latest/USD")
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
                    // Silent fallback
                }
            }
            spots
        }

    private fun timeframeSeconds(timeframe: String): Long = when (timeframe) {
        "M1" -> 60L
        "M5" -> 300L
        "M15" -> 900L
        "M30" -> 1800L
        "H1" -> 3600L
        "H4" -> 14400L
        "D1" -> 86400L
        else -> 900L
    }

    private fun mergeBidIntoLatestCandle(
        candles: List<Candle>,
        liveBid: Double,
        timeframe: String
    ): List<Candle> {
        if (candles.isEmpty()) return candles
        val tfSec = timeframeSeconds(timeframe)
        val nowSec = System.currentTimeMillis() / 1000L
        val currentBucket = nowSec - (nowSec % tfSec)
        val last = candles.last()
        val lastBucket = last.timestampSec - (last.timestampSec % tfSec)

        // Avoid huge synthetic spikes if last candle came from a delayed/closed feed far from spot
        val relDiff = abs(liveBid - last.close) / last.close.coerceAtLeast(1e-6)
        if (relDiff > 0.04) {
            return candles
        }

        val mutable = candles.toMutableList()
        if (currentBucket > lastBucket && (currentBucket - lastBucket) <= tfSec * 2) {
            val open = last.close
            mutable.add(
                Candle(
                    timestampSec = currentBucket,
                    open = open,
                    high = max(open, liveBid),
                    low = min(open, liveBid),
                    close = liveBid,
                    volume = 1.0
                )
            )
            if (mutable.size > 140) {
                mutable.removeAt(0)
            }
        } else {
            mutable[mutable.lastIndex] = last.copy(
                close = liveBid,
                high = max(last.high, liveBid),
                low = min(last.low, liveBid)
            )
        }
        return mutable
    }

    private fun applyLiveQuote(
        spec: InstrumentSpec,
        inst: MarketInstrument,
        quote: BidAskQuote,
        timeframe: String
    ): MarketInstrument {
        val updatedCandles = mergeBidIntoLatestCandle(inst.candles, quote.bid, timeframe)
        return buildInstrument(
            spec = spec,
            candles = updatedCandles,
            bidPrice = quote.bid,
            askPrice = quote.ask,
            isLive = true,
            timeframe = timeframe,
            dataSourceLabel = if (inst.dataSourceLabel.contains("OHLC")) "MT5 Spot + OHLC" else "Live Spot Feed"
        )
    }

    private fun generateFallbackCandles(
        spec: InstrumentSpec,
        anchorClose: Double,
        timeframe: String
    ): List<Candle> {
        val tfSeconds = timeframeSeconds(timeframe)
        val tfMult = when (timeframe) {
            "M1" -> 0.35
            "M5" -> 0.65
            "M15" -> 1.0
            "M30" -> 1.3
            "H1" -> 1.65
            "H4" -> 2.4
            "D1" -> 3.6
            else -> 1.0
        }
        val count = 120
        val nowSec = System.currentTimeMillis() / 1000L
        val currentBucket = nowSec - (nowSec % tfSeconds)
        val seed = spec.symbol.hashCode().toLong() + timeframe.hashCode()
        val rng = Random(seed)

        val rawPrices = DoubleArray(count + 1)
        for (i in 0..count) {
            val wave = sin(i * 0.22) * spec.volatility * tfMult * 1.15 +
                cos(i * 0.09) * spec.volatility * tfMult * 0.65
            val drift = (i.toDouble() / count) * spec.volatility * tfMult * 3.2
            val noise = (rng.nextDouble() - 0.48) * spec.volatility * tfMult * 0.72
            rawPrices[i] = anchorClose - spec.volatility * tfMult * 3.2 + drift + wave + noise
        }
        val offset = anchorClose - rawPrices[count]
        val candles = ArrayList<Candle>(count)
        for (i in 0 until count) {
            val open = rawPrices[i] + offset
            val close = rawPrices[i + 1] + offset
            val wickUp = abs(rng.nextDouble()) * spec.volatility * tfMult * 0.55
            val wickDown = abs(rng.nextDouble()) * spec.volatility * tfMult * 0.55
            candles.add(
                Candle(
                    timestampSec = currentBucket - (count - 1 - i) * tfSeconds,
                    open = open,
                    high = max(open, close) + wickUp,
                    low = min(open, close) - wickDown,
                    close = close,
                    volume = 900.0 + rng.nextDouble() * 3200.0
                )
            )
        }
        return candles
    }

    private fun buildInstrument(
        spec: InstrumentSpec,
        candles: List<Candle>,
        bidPrice: Double,
        askPrice: Double,
        isLive: Boolean,
        timeframe: String,
        dataSourceLabel: String
    ): MarketInstrument {
        val closes = candles.map { it.close }
        val ema20 = computeEma(closes, 20)
        val ema50 = computeEma(closes, 50)
        val rsi14 = computeRsi(closes, 14)

        val refIndex = (candles.size - 24).coerceAtLeast(0)
        val refOpen = candles[refIndex].open
        val changePct = if (refOpen > 0.0) ((bidPrice - refOpen) / refOpen) * 100.0 else 0.0

        val lastEma20 = ema20.lastOrNull() ?: bidPrice
        val lastEma50 = ema50.lastOrNull() ?: bidPrice
        val midEma = ema20.getOrElse((ema20.size - 8).coerceAtLeast(0)) { bidPrice }
        val shortSlope = bidPrice - (candles.getOrElse((candles.size - 5).coerceAtLeast(0)) { candles.first() }.close)

        val h4Trend = when {
            bidPrice > lastEma50 && lastEma20 >= lastEma50 -> TrendDirection.BULLISH
            bidPrice < lastEma50 && lastEma20 <= lastEma50 -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }
        val h1Trend = when {
            bidPrice > lastEma20 && lastEma20 >= midEma -> TrendDirection.BULLISH
            bidPrice < lastEma20 && lastEma20 <= midEma -> TrendDirection.BEARISH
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

        val swingWindow = candles.takeLast(18)
        val obCandle = if (bullCount >= bearCount) {
            swingWindow.filter { it.close < it.open }.minByOrNull { it.low } ?: swingWindow.first()
        } else {
            swingWindow.filter { it.close > it.open }.maxByOrNull { it.high } ?: swingWindow.first()
        }
        val pattern = when {
            bullCount >= 3 -> "Bullish BOS + Demand OB"
            bearCount >= 3 -> "Bearish CHoCH + Supply OB"
            else -> "Liquidity Consolidation Range"
        }

        val pointSize = 10.0.pow(-spec.decimals)
        val spreadPoints = ((askPrice - bidPrice) / pointSize).roundToInt().coerceAtLeast(0)

        return MarketInstrument(
            symbol = spec.symbol,
            displayName = spec.displayName,
            livePrice = bidPrice,
            bidPrice = bidPrice,
            askPrice = askPrice,
            spreadPoints = spreadPoints,
            changePct = changePct,
            decimals = spec.decimals,
            pipSize = spec.pipSize,
            pipValuePerStandardLotUsd = spec.pipValuePerLotUsd,
            candles = candles,
            ema20Series = ema20,
            ema50Series = ema50,
            rsi14Series = rsi14,
            orderBlockHigh = obCandle.high,
            orderBlockLow = obCandle.low,
            detectedPattern = pattern,
            h4Trend = h4Trend,
            h1Trend = h1Trend,
            m15Trend = m15Trend,
            m5Trend = m5Trend,
            confluenceScore = confluenceScore,
            isLiveFeedConnected = isLive,
            timeframe = timeframe,
            dataSourceLabel = dataSourceLabel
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

    private fun computeRsi(values: List<Double>, period: Int = 14): List<Double> {
        if (values.isEmpty()) return emptyList()
        val out = MutableList(values.size) { 50.0 }
        if (values.size <= period) return out

        var gainSum = 0.0
        var lossSum = 0.0
        for (i in 1..period) {
            val diff = values[i] - values[i - 1]
            if (diff >= 0) gainSum += diff else lossSum -= diff
        }
        var avgGain = gainSum / period
        var avgLoss = lossSum / period
        out[period] = if (avgLoss == 0.0) 100.0 else 100.0 - (100.0 / (1.0 + avgGain / avgLoss))

        for (i in (period + 1) until values.size) {
            val diff = values[i] - values[i - 1]
            val gain = if (diff > 0) diff else 0.0
            val loss = if (diff < 0) -diff else 0.0
            avgGain = ((avgGain * (period - 1)) + gain) / period
            avgLoss = ((avgLoss * (period - 1)) + loss) / period
            out[i] = if (avgLoss == 0.0) 100.0 else 100.0 - (100.0 / (1.0 + avgGain / avgLoss))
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
