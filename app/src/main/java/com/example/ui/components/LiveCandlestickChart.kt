package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.MarketInstrument
import com.example.data.model.TradeBias
import com.example.data.model.TradeSetup
import com.example.ui.theme.BearishCrimson
import com.example.ui.theme.BgPrimary
import com.example.ui.theme.BorderGlass
import com.example.ui.theme.BullishEmerald
import com.example.ui.theme.CyanSignal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Composable
fun LiveCandlestickChart(
    instrument: MarketInstrument,
    activeSetup: TradeSetup?,
    modifier: Modifier = Modifier
) {
    val candles = instrument.candles
    if (candles.isEmpty()) return

    var inspectedIndex by remember(instrument.symbol, candles.size) {
        mutableIntStateOf(-1)
    }

    val inspectedCandle = candles.getOrNull(inspectedIndex) ?: candles.last()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(BgPrimary)
            .border(1.dp, BorderGlass, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        // Live OHLC telemetry bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "O ${instrument.formatPrice(inspectedCandle.open)}  " +
                    "H ${instrument.formatPrice(inspectedCandle.high)}  " +
                    "L ${instrument.formatPrice(inspectedCandle.low)}  " +
                    "C ${instrument.formatPrice(inspectedCandle.close)}",
                style = MaterialTheme.typography.labelSmall,
                color = if (inspectedCandle.close >= inspectedCandle.open) BullishEmerald else BearishCrimson
            )
            Text(
                text = "EMA20",
                style = MaterialTheme.typography.labelSmall,
                color = CyanSignal,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(candles.size) {
                        detectTapGestures(
                            onTap = { offset ->
                                val step = size.width / candles.size.toFloat()
                                val idx = (offset.x / step).toInt().coerceIn(0, candles.lastIndex)
                                inspectedIndex = if (inspectedIndex == idx) -1 else idx
                            }
                        )
                    }
                    .pointerInput(candles.size) {
                        detectHorizontalDragGestures(
                            onDragEnd = { inspectedIndex = -1 },
                            onDragCancel = { inspectedIndex = -1 },
                            onHorizontalDrag = { change, _ ->
                                val step = size.width / candles.size.toFloat()
                                val idx = (change.position.x / step).toInt().coerceIn(0, candles.lastIndex)
                                inspectedIndex = idx
                            }
                        )
                    }
            ) {
                val chartWidth = size.width - 12.dp.toPx()
                val chartHeight = size.height

                val rawMin = min(
                    candles.minOf { it.low },
                    instrument.orderBlockLow
                )
                val rawMax = max(
                    candles.maxOf { it.high },
                    instrument.orderBlockHigh
                )
                val range = (rawMax - rawMin).coerceAtLeast(instrument.pipSize * 4.0)
                val pad = range * 0.12
                val minP = rawMin - pad
                val maxP = rawMax + pad
                val totalRange = (maxP - minP).coerceAtLeast(1e-6)

                fun priceToY(price: Double): Float {
                    val norm = ((price - minP) / totalRange).toFloat().coerceIn(0f, 1f)
                    return chartHeight * (1f - norm)
                }

                // Subtle grid lines
                val gridDash = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f)
                for (i in 1..3) {
                    val y = chartHeight * (i / 4f)
                    drawLine(
                        color = Color.White.copy(alpha = 0.06f),
                        start = Offset(0f, y),
                        end = Offset(chartWidth, y),
                        strokeWidth = 1f,
                        pathEffect = gridDash
                    )
                }

                // Order Block highlight band
                val obTopY = priceToY(instrument.orderBlockHigh)
                val obBottomY = priceToY(instrument.orderBlockLow)
                drawRect(
                    color = GoldAccent.copy(alpha = 0.11f),
                    topLeft = Offset(0f, min(obTopY, obBottomY)),
                    size = Size(chartWidth, max(4f, abs(obBottomY - obTopY)))
                )

                val stepX = chartWidth / candles.size.toFloat()
                val bodyWidth = (stepX * 0.58f).coerceIn(3f, 18f)
                val maxVol = candles.maxOf { it.volume }.coerceAtLeast(1.0)

                // Draw volume histogram & candles
                candles.forEachIndexed { idx, c ->
                    val centerX = idx * stepX + stepX / 2f
                    val isBull = c.close >= c.open
                    val candleColor = if (isBull) BullishEmerald else BearishCrimson

                    // Volume bar at bottom 16%
                    val volHeight = ((c.volume / maxVol) * chartHeight * 0.16f).toFloat()
                    drawRect(
                        color = candleColor.copy(alpha = 0.14f),
                        topLeft = Offset(centerX - bodyWidth / 2f, chartHeight - volHeight),
                        size = Size(bodyWidth, volHeight)
                    )

                    // Wick
                    val highY = priceToY(c.high)
                    val lowY = priceToY(c.low)
                    drawLine(
                        color = candleColor,
                        start = Offset(centerX, highY),
                        end = Offset(centerX, lowY),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Body
                    val openY = priceToY(c.open)
                    val closeY = priceToY(c.close)
                    val topY = min(openY, closeY)
                    val bodyH = max(2.dp.toPx(), abs(closeY - openY))
                    drawRect(
                        color = candleColor,
                        topLeft = Offset(centerX - bodyWidth / 2f, topY),
                        size = Size(bodyWidth, bodyH)
                    )
                }

                // EMA 20 curve
                val ema = instrument.ema20Series
                if (ema.size == candles.size && ema.size > 1) {
                    val path = Path()
                    ema.forEachIndexed { idx, value ->
                        val x = idx * stepX + stepX / 2f
                        val y = priceToY(value)
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = CyanSignal.copy(alpha = 0.9f),
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // Live price line
                val liveY = priceToY(instrument.livePrice)
                drawLine(
                    color = GoldAccent.copy(alpha = 0.85f),
                    start = Offset(0f, liveY),
                    end = Offset(chartWidth, liveY),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                )

                // Active setup SL/TP reference lines if matching pair
                if (activeSetup != null && activeSetup.pair.equals(instrument.symbol, ignoreCase = true)) {
                    val slVal = activeSetup.stopLoss.filter { it.isDigit() || it == '.' }.toDoubleOrNull()
                    val tp1Val = activeSetup.tp1.filter { it.isDigit() || it == '.' }.toDoubleOrNull()
                    if (slVal != null && slVal in minP..maxP) {
                        val slY = priceToY(slVal)
                        drawLine(
                            color = BearishCrimson,
                            start = Offset(0f, slY),
                            end = Offset(chartWidth, slY),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                    if (tp1Val != null && tp1Val in minP..maxP) {
                        val tpY = priceToY(tp1Val)
                        drawLine(
                            color = BullishEmerald,
                            start = Offset(0f, tpY),
                            end = Offset(chartWidth, tpY),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                }

                // Crosshair if inspecting
                if (inspectedIndex in candles.indices) {
                    val cx = inspectedIndex * stepX + stepX / 2f
                    val cy = priceToY(candles[inspectedIndex].close)
                    drawLine(
                        color = Color.White.copy(alpha = 0.45f),
                        start = Offset(cx, 0f),
                        end = Offset(cx, chartHeight),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawCircle(
                        color = if (activeSetup?.bias == TradeBias.BEARISH) BearishCrimson else GoldAccent,
                        radius = 4.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                }
            }

            // Live spot pill overlay on right edge
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SurfaceElevated.copy(alpha = 0.92f))
                    .border(1.dp, GoldAccent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = instrument.formatPrice(instrument.livePrice),
                    style = MaterialTheme.typography.labelMedium,
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "OB Zone: ${instrument.formatPrice(instrument.orderBlockLow)} - ${instrument.formatPrice(instrument.orderBlockHigh)}",
                style = MaterialTheme.typography.labelSmall,
                color = GoldAccent
            )
            Text(
                text = instrument.detectedPattern,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
    }
}
