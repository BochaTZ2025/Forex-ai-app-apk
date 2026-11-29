package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.CorrelationGuard
import com.example.core.StrategyBacktester
import com.example.core.TradeReportExporter
import com.example.core.TradingStrategyEngine
import com.example.data.model.Candle
import com.example.data.model.EntryAlert
import com.example.data.model.SignalOutcome
import com.example.data.model.StrategyConfig
import com.example.data.model.StrategyType
import com.example.data.model.TradeBias
import com.example.data.model.TradeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("FX Vision AI", appName)
    }

    @Test
    fun `main activity launches and navigates across all tabs`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_tab_analyze").assertExists()
        composeTestRule.onNodeWithTag("nav_tab_scanner").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("trade_type_filter_scalp").assertExists()
        composeTestRule.onNodeWithTag("trade_type_filter_swing").assertExists()
        composeTestRule.onNodeWithTag("nav_tab_news").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_tab_calc").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_prop_firm_button").assertExists()
        composeTestRule.onNodeWithTag("nav_tab_journal").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_tab_analyze").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `trade type maps timeframes cleanly`() {
        assertEquals(TradeType.SCALP, TradeType.fromTimeframe("M5"))
        assertEquals(TradeType.SCALP, TradeType.fromTimeframe("M15"))
        assertEquals(TradeType.DAY_TRADE, TradeType.fromTimeframe("M30"))
        assertEquals(TradeType.DAY_TRADE, TradeType.fromTimeframe("H1"))
        assertEquals(TradeType.SWING, TradeType.fromTimeframe("H4"))
        assertEquals(TradeType.SWING, TradeType.fromTimeframe("D1"))
    }

    @Test
    fun `strategy engine evaluates scalp day and swing with custom config`() {
        val baseSec = 1_700_000_000L
        val candles = (0 until 240).map { i ->
            val p = 2600.0 + i * 0.4
            Candle(
                timestampSec = baseSec + i * 900L,
                open = p - 0.5,
                high = p + 1.2,
                low = p - 1.1,
                close = p,
                volume = 100.0 + i
            )
        }
        val customConfig = StrategyConfig(
            fastEmaPeriod = 5,
            midEmaPeriod = 13,
            slowEmaPeriod = 34,
            scalpRiskReward = 2.5,
            maxSpreadPoints = 30
        )
        val signals = TradingStrategyEngine.evaluateAll(
            activeCandles = candles,
            m15Candles = candles,
            h4Candles = candles.takeLast(60),
            d1Candles = candles,
            timeframe = "M15",
            bidPrice = 2696.0,
            askPrice = 2696.2,
            spreadPoints = 20,
            decimals = 2,
            pipSize = 0.10,
            config = customConfig
        )
        assertEquals(3, signals.size)
        assertTrue(signals.any { it.tradeType == TradeType.SCALP })
        assertTrue(signals.any { it.tradeType == TradeType.DAY_TRADE })
        assertTrue(signals.any { it.tradeType == TradeType.SWING })
        assertTrue(signals.all { it.name.isNotBlank() })
    }

    @Test
    fun `backtester simulates trades chronologically across historical candles`() {
        val baseSec = 1_700_000_000L
        val candles = (0 until 180).map { i ->
            val wave = kotlin.math.sin(i / 6.0) * 8.0
            val p = 2600.0 + wave + (i * 0.15)
            Candle(
                timestampSec = baseSec + i * 900L,
                open = p - 0.8,
                high = p + 2.5,
                low = p - 2.4,
                close = p,
                volume = 150.0
            )
        }
        val summary = StrategyBacktester.runBacktest(
            strategyType = StrategyType.SCALP_EMA_ATR,
            pair = "XAUUSD",
            timeframe = "M15",
            candles = candles,
            h4Candles = candles.takeLast(60),
            d1Candles = candles,
            decimals = 2,
            pipSize = 0.10,
            spreadPoints = 15,
            accountBalance = 10_000.0,
            riskPercent = 1.0
        )
        assertEquals("XAUUSD", summary.pair)
        assertEquals(TradeType.SCALP, summary.tradeType)
        assertTrue(summary.barsTested >= 180)
    }

    @Test
    fun `correlation guard detects stacked same-direction currency exposure`() {
        val alerts = listOf(
            EntryAlert(
                id = "a1",
                pair = "EURUSD",
                bias = TradeBias.BULLISH.name,
                outcome = SignalOutcome.ACTIVE.name
            ),
            EntryAlert(
                id = "a2",
                pair = "GBPUSD",
                bias = TradeBias.BULLISH.name,
                outcome = SignalOutcome.ACTIVE.name
            )
        )
        val warnings = CorrelationGuard.analyzeExposure(
            alerts = alerts,
            journalEntries = emptyList(),
            riskPercentPerTrade = 1.5
        )
        assertTrue(warnings.any { it.currency == "USD" && it.direction == "SHORT" && it.activeCount >= 2 })
    }

    @Test
    fun `csv trade report exporter formats signal history and timestamps`() {
        val alerts = listOf(
            EntryAlert(
                id = "sig_1",
                pair = "XAUUSD",
                timeframe = "M15",
                tradeType = TradeType.SCALP.name,
                bias = TradeBias.BULLISH.name,
                entryZone = "2650.00",
                stopLoss = "2645.00",
                tp1 = "2660.00",
                tp2 = "2668.00",
                outcome = SignalOutcome.TP1_HIT.name,
                createdAtMillis = 1_700_000_000_000L,
                hitTimestampMillis = 1_700_001_200_000L,
                hitPrice = "2660.00",
                resultPips = 100.0,
                resultR = 2.0
            )
        )
        val csv = TradeReportExporter.buildCsvReport(
            alerts = alerts,
            journalEntries = emptyList(),
            accountBalance = 10_000.0,
            riskPercent = 1.0
        )
        assertTrue(csv.contains("RecordType,Pair,Timeframe,TradeType"))
        assertTrue(csv.contains("XAUUSD"))
        assertTrue(csv.contains("Scalp"))
        assertTrue(csv.contains("TP1_HIT"))
        assertTrue(csv.contains("200.00"))
    }
}
