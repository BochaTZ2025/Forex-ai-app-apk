package com.example.data.repository

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.CurrencySentiment
import com.example.data.model.CurrencyStrength
import com.example.data.model.EconomicEvent
import com.example.data.model.TradeBias
import com.example.data.model.TradeSetup
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.max

class AiVisionRepository {
    companion object {
        private const val TAG = "AiVisionRepo"
        private const val MODEL_NAME = "gemini-3.8-flash"
    }

    private val setupSchema = Schema.obj(
        properties = mapOf(
            "pair" to Schema.string("Detected currency pair or index such as XAUUSD, EURUSD, GBPUSD, USDJPY, GBPJPY, US30, NAS100"),
            "timeframe" to Schema.string("Detected chart timeframe such as M5, M15, M30, H1, H4, D1"),
            "bias" to Schema.enumeration(
                values = listOf("BULLISH", "BEARISH", "CONSOLIDATION"),
                description = "Primary directional market bias"
            ),
            "confidence" to Schema.integer("Confidence score from 0 to 100"),
            "marketStructure" to Schema.string("Summary of HH/HL, LH/LL, BOS, or CHoCH market structure"),
            "entryZone" to Schema.string("Exact entry price or narrow price range"),
            "stopLoss" to Schema.string("Exact invalidation stop loss price"),
            "tp1" to Schema.string("First conservative take profit price"),
            "tp2" to Schema.string("Second extended take profit price"),
            "riskReward" to Schema.string("Calculated Risk-to-Reward ratio formatted like 1:2.8"),
            "slPips" to Schema.double("Stop loss distance in pips (positive number)"),
            "reasoning" to Schema.array(
                items = Schema.string(),
                description = "3 to 5 concise Smart Money Concepts and Price Action technical confluence bullets"
            ),
            "invalidation" to Schema.string("Specific price action condition that invalidates this setup")
        )
    )

    private val sentimentSchema = Schema.obj(
        properties = mapOf(
            "currencies" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "currency" to Schema.enumeration(listOf("USD", "EUR", "GBP", "JPY", "GOLD")),
                        "strength" to Schema.enumeration(listOf("STRONG", "NEUTRAL", "WEAK")),
                        "score" to Schema.integer("Directional macro strength score 0 to 100"),
                        "summary" to Schema.string("1-sentence macro/central bank driver summary")
                    )
                ),
                description = "Sentiment assessments for USD, EUR, GBP, JPY, and GOLD"
            )
        )
    )

    private val chartVisionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = setupSchema
                temperature = 0.2f
            }
        )
    }

    private val newsSentimentModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = sentimentSchema
                temperature = 0.2f
            }
        )
    }

    suspend fun analyzeChartImage(bitmap: Bitmap, pairHint: String? = null): TradeSetup {
        val scaledBitmap = scaleDownIfNeeded(bitmap, maxDim = 1440)
        val promptText = buildString {
            append(
                "You are an institutional Smart Money Concepts (SMC) & Price Action forex analyst. " +
                    "Analyze this candlestick chart screenshot carefully. Identify the instrument pair, timeframe, " +
                    "market structure (BOS, CHoCH, liquidity sweeps), Order Blocks, Fair Value Gaps (FVGs), " +
                    "Support/Resistance, and EMA/RSI confluence visible on the chart. " +
                    "Read the price axis numbers accurately to compute realistic Entry Zone, Stop Loss, TP1, TP2, " +
                    "Risk-to-Reward ratio (e.g. 1:2.6), and SL distance in pips."
            )
            if (!pairHint.isNullOrBlank()) {
                append(" If the ticker label is cropped or unclear, use context hint '$pairHint'.")
            }
        }

        try {
            val response = withTimeout(60_000L) {
                chartVisionModel.generateContent(
                    content {
                        image(scaledBitmap)
                        text(promptText)
                    }
                )
            }
            val rawJson = response.text
                ?: throw IllegalStateException("AI Vision returned an empty response.")
            return parseTradeSetupJson(rawJson)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Chart analysis timed out", e)
            throw IllegalStateException("Chart analysis timed out after 60 seconds. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Chart analysis failed", e)
            throw e
        }
    }

    suspend fun analyzeLiveChartMetrics(
        symbol: String,
        timeframe: String,
        livePrice: Double,
        decimals: Int,
        recentCloses: List<Double>,
        ema20: Double,
        obLow: Double,
        obHigh: Double,
        pattern: String
    ): TradeSetup {
        val fmt = "%.${decimals}f"
        val prompt = """
            You are an institutional SMC forex analyst. Evaluate live price action telemetry for $symbol on $timeframe:
            - Current Spot Price: ${fmt.format(livePrice)}
            - EMA-20 Value: ${fmt.format(ema20)}
            - Nearest Order Block Zone: ${fmt.format(obLow)} - ${fmt.format(obHigh)}
            - Detected Structural Pattern: $pattern
            - Last 12 Candle Closes: ${recentCloses.takeLast(12).joinToString(", ") { fmt.format(it) }}
            Produce a structured institutional trade setup with exact Entry Zone, Stop Loss, TP1, TP2, Risk:Reward, SL pips, reasoning, and invalidation.
        """.trimIndent()

        try {
            val response = withTimeout(45_000L) {
                chartVisionModel.generateContent(prompt)
            }
            val rawJson = response.text
                ?: throw IllegalStateException("Live AI scan returned an empty response.")
            return parseTradeSetupJson(rawJson)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Live scan timed out", e)
            throw IllegalStateException("Live AI scan timed out. Please try again.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Live scan failed", e)
            throw e
        }
    }

    suspend fun analyzeMarketNewsSentiment(events: List<EconomicEvent>): List<CurrencySentiment> {
        val digest = events.joinToString("\n") { ev ->
            "- [${ev.currency} | ${ev.impact}] ${ev.title} (Forecast: ${ev.forecast}, Prev: ${ev.previous}): ${ev.aiBrief}"
        }
        val prompt = """
            Analyze these upcoming macroeconomic calendar releases and summarize directional central-bank & macro sentiment
            for USD, EUR, GBP, JPY, and GOLD (XAU):
            $digest
            Return one entry for each of USD, EUR, GBP, JPY, GOLD with strength (STRONG, NEUTRAL, WEAK), score 0..100, and concise 1-sentence rationale.
        """.trimIndent()

        try {
            val response = withTimeout(45_000L) {
                newsSentimentModel.generateContent(prompt)
            }
            val rawJson = response.text
                ?: throw IllegalStateException("AI Sentiment returned empty response.")
            val root = JSONObject(rawJson)
            val arr = root.getJSONArray("currencies")
            val result = mutableListOf<CurrencySentiment>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val currency = obj.optString("currency", "USD")
                val strengthRaw = obj.optString("strength", "NEUTRAL")
                val strength = CurrencyStrength.entries.firstOrNull {
                    it.name.equals(strengthRaw, ignoreCase = true)
                } ?: CurrencyStrength.NEUTRAL
                val score = obj.optInt("score", 50).coerceIn(0, 100)
                val summary = obj.optString("summary", "Balanced macro outlook.")
                result.add(CurrencySentiment(currency, strength, score, summary))
            }
            return result
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "News sentiment timed out", e)
            throw IllegalStateException("AI macro sentiment timed out. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "News sentiment failed", e)
            throw e
        }
    }

    private fun parseTradeSetupJson(rawJson: String): TradeSetup {
        val json = JSONObject(rawJson)
        val reasoningArr = json.optJSONArray("reasoning")
        val reasoningList = mutableListOf<String>()
        if (reasoningArr != null) {
            for (i in 0 until reasoningArr.length()) {
                val item = reasoningArr.optString(i).trim()
                if (item.isNotEmpty()) reasoningList.add(item)
            }
        }
        if (reasoningList.isEmpty()) {
            reasoningList.add("Market structure & institutional order block alignment detected.")
        }
        return TradeSetup(
            pair = json.optString("pair", "XAUUSD").uppercase().ifBlank { "XAUUSD" },
            timeframe = json.optString("timeframe", "M15").uppercase().ifBlank { "M15" },
            bias = TradeBias.fromRaw(json.optString("bias", "BULLISH")),
            confidence = json.optInt("confidence", 80).coerceIn(0, 100),
            entryZone = json.optString("entryZone", "Market"),
            stopLoss = json.optString("stopLoss", "N/A"),
            tp1 = json.optString("tp1", "N/A"),
            tp2 = json.optString("tp2", "N/A"),
            riskReward = json.optString("riskReward", "1:2.5"),
            slPips = json.optDouble("slPips", 25.0).coerceAtLeast(1.0),
            reasoning = reasoningList,
            invalidation = json.optString("invalidation", "Candle close beyond stop loss level."),
            marketStructure = json.optString("marketStructure", "")
        )
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}
