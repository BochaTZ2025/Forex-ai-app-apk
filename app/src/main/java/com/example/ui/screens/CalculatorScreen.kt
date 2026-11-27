package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.GlassCard
import com.example.ui.components.LegalDisclaimerFooter
import com.example.ui.theme.BearishCrimson
import com.example.ui.theme.BearishCrimsonDim
import com.example.ui.theme.BgPrimary
import com.example.ui.theme.BorderGlass
import com.example.ui.theme.BullishEmerald
import com.example.ui.theme.BullishEmeraldDim
import com.example.ui.theme.CyanSignal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldAccentDim
import com.example.ui.theme.SurfaceHigher
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.FxVisionViewModel

@Composable
fun CalculatorScreen(
    viewModel: FxVisionViewModel
) {
    val state by viewModel.riskCalcState.collectAsStateWithLifecycle()
    val result = viewModel.computeRiskResult(state)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 720.dp)) {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Calculate,
                        contentDescription = null,
                        tint = BullishEmerald,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Smart Position Size & Risk Calculator",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }

                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = state.accountBalanceInput,
                    onValueChange = { viewModel.updateBalanceInput(it) },
                    label = { Text("Account Balance (USD)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calc_balance_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BullishEmerald,
                        unfocusedBorderColor = BorderGlass,
                        focusedLabelColor = BullishEmerald,
                        unfocusedLabelColor = TextMuted
                    )
                )

                Spacer(Modifier.height(12.dp))

                Text(
                    text = "Risk Percentage",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0.5, 1.0, 2.0, 5.0).forEach { pct ->
                        val active = state.riskPercent == pct
                        FilterChip(
                            selected = active,
                            onClick = { viewModel.updateRiskPercent(pct) },
                            label = {
                                Text(
                                    text = "${pct}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (pct >= 5.0) BearishCrimsonDim else BullishEmeraldDim,
                                selectedLabelColor = if (pct >= 5.0) BearishCrimson else BullishEmerald,
                                containerColor = SurfaceHigher,
                                labelColor = TextMuted
                            )
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = "Instrument",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("XAUUSD", "EURUSD", "GBPUSD", "USDJPY", "GBPJPY", "US30", "NAS100").forEach { sym ->
                        val active = state.selectedPair == sym
                        FilterChip(
                            selected = active,
                            onClick = { viewModel.updateCalcPair(sym) },
                            label = { Text(sym, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = GoldAccentDim,
                                selectedLabelColor = GoldAccent,
                                containerColor = SurfaceHigher,
                                labelColor = TextMuted
                            )
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = state.stopLossPipsInput,
                    onValueChange = { viewModel.updateStopLossPips(it) },
                    label = { Text("Stop Loss Distance (Pips)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calc_sl_pips_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GoldAccent,
                        unfocusedBorderColor = BorderGlass,
                        focusedLabelColor = GoldAccent,
                        unfocusedLabelColor = TextMuted
                    )
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Prop-Firm Daily Drawdown Guardrail",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "Warns if single-trade risk exceeds 4.0% daily max",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    Switch(
                        checked = state.propGuardrailEnabled,
                        onCheckedChange = { viewModel.togglePropGuardrail(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = BgPrimary,
                            checkedTrackColor = GoldAccent
                        )
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            if (result.exceedsPropGuardrail) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(BearishCrimsonDim)
                        .border(1.dp, BearishCrimson.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = BearishCrimson)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "PROP-FIRM BREACH WARNING: ${state.riskPercent}% risk exceeds the 4.0% daily drawdown safety threshold!",
                        style = MaterialTheme.typography.bodySmall,
                        color = BearishCrimson,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // OUTPUTS CARD
            GlassCard(borderColor = BullishEmerald.copy(alpha = 0.4f)) {
                Text(
                    text = "CALCULATED POSITION SIZE",
                    style = MaterialTheme.typography.labelSmall,
                    color = BullishEmerald,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CalcMetricBox(
                        label = "STANDARD LOTS",
                        value = "%.2f".format(result.standardLots),
                        color = BullishEmerald,
                        modifier = Modifier.weight(1f)
                    )
                    CalcMetricBox(
                        label = "MINI LOTS",
                        value = "%.2f".format(result.miniLots),
                        color = GoldAccent,
                        modifier = Modifier.weight(1f)
                    )
                    CalcMetricBox(
                        label = "MICRO LOTS",
                        value = "%.1f".format(result.microLots),
                        color = CyanSignal,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CalcMetricBox(
                        label = "DOLLAR RISK",
                        value = "$%.2f".format(result.dollarRisk),
                        color = BearishCrimson,
                        modifier = Modifier.weight(1f)
                    )
                    CalcMetricBox(
                        label = "TP1 (1:2.0)",
                        value = "+$%.2f".format(result.projectedProfitTp1),
                        color = BullishEmerald,
                        modifier = Modifier.weight(1f)
                    )
                    CalcMetricBox(
                        label = "TP2 (1:3.5)",
                        value = "+$%.2f".format(result.projectedProfitTp2),
                        color = BullishEmerald,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            LegalDisclaimerFooter()
        }
    }
}

@Composable
private fun CalcMetricBox(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(BgPrimary)
            .border(1.dp, BorderGlass, RoundedCornerShape(12.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}
