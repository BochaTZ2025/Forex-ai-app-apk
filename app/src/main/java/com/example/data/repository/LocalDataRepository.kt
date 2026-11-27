package com.example.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AlertSource
import com.example.data.model.EntryAlert
import com.example.data.model.JournalEntry
import com.example.data.model.JournalStatus
import com.example.data.model.TradeBias
import com.example.data.model.TradeSetup
import com.example.data.model.TradingSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.fxDataStore by preferencesDataStore(name = "fx_vision_local_store")

class LocalDataRepository(private val context: Context) {

    private companion object {
        val KEY_JOURNAL_JSON = stringPreferencesKey("journal_entries_json")
        val KEY_ALERTS_JSON = stringPreferencesKey("entry_alerts_json")
        val KEY_NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
    }

    val notificationsEnabledFlow: Flow<Boolean> = context.fxDataStore.data.map { prefs ->
        prefs[KEY_NOTIFICATIONS_ENABLED] ?: true
    }

    val journalEntriesFlow: Flow<List<JournalEntry>> = context.fxDataStore.data.map { prefs ->
        decodeJournalList(prefs[KEY_JOURNAL_JSON].orEmpty())
    }

    val entryAlertsFlow: Flow<List<EntryAlert>> = context.fxDataStore.data.map { prefs ->
        decodeAlertList(prefs[KEY_ALERTS_JSON].orEmpty())
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.fxDataStore.edit { prefs ->
            prefs[KEY_NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun saveJournalEntry(
        setup: TradeSetup,
        session: TradingSession,
        notes: String = ""
    ): Result<String> = runCatching {
        val id = UUID.randomUUID().toString()
        val nowMillis = System.currentTimeMillis()
        val newEntry = JournalEntry(
            id = id,
            userId = "local",
            pair = setup.pair.trim().ifBlank { "XAUUSD" },
            timeframe = setup.timeframe.trim().ifBlank { "M15" },
            bias = setup.bias.name,
            confidence = setup.confidence.coerceIn(0, 100).toLong(),
            entryZone = setup.entryZone.trim().ifBlank { "Market" },
            stopLoss = setup.stopLoss.trim().ifBlank { "N/A" },
            tp1 = setup.tp1.trim().ifBlank { "N/A" },
            tp2 = setup.tp2.trim().ifBlank { "N/A" },
            riskReward = setup.riskReward.trim().ifBlank { "1:2.0" },
            slPips = setup.slPips.coerceAtLeast(1.0),
            reasoning = setup.reasoning.take(12),
            invalidation = setup.invalidation.trim().ifBlank { "Break of structure invalidates setup." },
            status = JournalStatus.PENDING.name,
            session = session.name,
            rMultipleResult = 0.0,
            notes = notes.trim().take(500),
            createdAtMillis = nowMillis,
            updatedAtMillis = nowMillis
        )
        context.fxDataStore.edit { prefs ->
            val current = decodeJournalList(prefs[KEY_JOURNAL_JSON].orEmpty()).toMutableList()
            current.add(0, newEntry)
            prefs[KEY_JOURNAL_JSON] = encodeJournalList(current)
        }
        id
    }

    suspend fun updateJournalEntryOutcome(
        entryId: String,
        status: JournalStatus,
        rMultipleResult: Double,
        notes: String
    ): Result<Unit> = runCatching {
        val nowMillis = System.currentTimeMillis()
        context.fxDataStore.edit { prefs ->
            val updated = decodeJournalList(prefs[KEY_JOURNAL_JSON].orEmpty()).map { entry ->
                if (entry.id == entryId) {
                    entry.copy(
                        status = status.name,
                        rMultipleResult = rMultipleResult.coerceIn(-20.0, 100.0),
                        notes = notes.trim().take(500),
                        updatedAtMillis = nowMillis
                    )
                } else {
                    entry
                }
            }
            prefs[KEY_JOURNAL_JSON] = encodeJournalList(updated)
        }
    }

    suspend fun deleteJournalEntry(entryId: String): Result<Unit> = runCatching {
        context.fxDataStore.edit { prefs ->
            val remaining = decodeJournalList(prefs[KEY_JOURNAL_JSON].orEmpty())
                .filterNot { it.id == entryId }
            prefs[KEY_JOURNAL_JSON] = encodeJournalList(remaining)
        }
    }

    suspend fun addEntryAlert(
        pair: String,
        timeframe: String,
        bias: TradeBias,
        confidence: Int,
        entryZone: String,
        stopLoss: String,
        tp1: String,
        tp2: String,
        riskReward: String,
        summary: String,
        source: AlertSource
    ): Result<EntryAlert> = runCatching {
        require(bias == TradeBias.BULLISH || bias == TradeBias.BEARISH) {
            "Only directional BULLISH or BEARISH entries can trigger alerts."
        }
        val nowMillis = System.currentTimeMillis()
        val alert = EntryAlert(
            id = UUID.randomUUID().toString(),
            audience = "ALL_USERS",
            createdByUid = "fx_vision_engine",
            createdByName = "FX Vision AI",
            pair = pair.trim().ifBlank { "XAUUSD" },
            timeframe = timeframe.trim().ifBlank { "M15" },
            bias = bias.name,
            confidence = confidence.coerceIn(50, 100).toLong(),
            entryZone = entryZone.trim().ifBlank { "Market" },
            stopLoss = stopLoss.trim().ifBlank { "N/A" },
            tp1 = tp1.trim().ifBlank { "N/A" },
            tp2 = tp2.trim().ifBlank { "N/A" },
            riskReward = riskReward.trim().ifBlank { "1:2.0" },
            summary = summary.trim().ifBlank { "High-probability entry detected." },
            source = source.name,
            createdAtMillis = nowMillis
        )
        context.fxDataStore.edit { prefs ->
            val current = decodeAlertList(prefs[KEY_ALERTS_JSON].orEmpty()).toMutableList()
            current.add(0, alert)
            prefs[KEY_ALERTS_JSON] = encodeAlertList(current.take(40))
        }
        alert
    }

    private fun encodeJournalList(list: List<JournalEntry>): String {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("pair", e.pair)
                    put("timeframe", e.timeframe)
                    put("bias", e.bias)
                    put("confidence", e.confidence)
                    put("entryZone", e.entryZone)
                    put("stopLoss", e.stopLoss)
                    put("tp1", e.tp1)
                    put("tp2", e.tp2)
                    put("riskReward", e.riskReward)
                    put("slPips", e.slPips)
                    put("reasoning", JSONArray(e.reasoning))
                    put("invalidation", e.invalidation)
                    put("status", e.status)
                    put("session", e.session)
                    put("rMultipleResult", e.rMultipleResult)
                    put("notes", e.notes)
                    put("createdAtMillis", e.createdAtMillis)
                    put("updatedAtMillis", e.updatedAtMillis)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeJournalList(raw: String): List<JournalEntry> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val rArr = obj.optJSONArray("reasoning")
                val reasons = if (rArr != null) {
                    (0 until rArr.length()).map { idx -> rArr.optString(idx) }
                } else emptyList()
                JournalEntry(
                    id = obj.optString("id"),
                    userId = "local",
                    pair = obj.optString("pair", "XAUUSD"),
                    timeframe = obj.optString("timeframe", "M15"),
                    bias = obj.optString("bias", TradeBias.BULLISH.name),
                    confidence = obj.optLong("confidence", 80L),
                    entryZone = obj.optString("entryZone"),
                    stopLoss = obj.optString("stopLoss"),
                    tp1 = obj.optString("tp1"),
                    tp2 = obj.optString("tp2"),
                    riskReward = obj.optString("riskReward", "1:2.0"),
                    slPips = obj.optDouble("slPips", 25.0),
                    reasoning = reasons,
                    invalidation = obj.optString("invalidation"),
                    status = obj.optString("status", JournalStatus.PENDING.name),
                    session = obj.optString("session", TradingSession.LONDON.name),
                    rMultipleResult = obj.optDouble("rMultipleResult", 0.0),
                    notes = obj.optString("notes"),
                    createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                    updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeAlertList(list: List<EntryAlert>): String {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("pair", a.pair)
                    put("timeframe", a.timeframe)
                    put("bias", a.bias)
                    put("confidence", a.confidence)
                    put("entryZone", a.entryZone)
                    put("stopLoss", a.stopLoss)
                    put("tp1", a.tp1)
                    put("tp2", a.tp2)
                    put("riskReward", a.riskReward)
                    put("summary", a.summary)
                    put("source", a.source)
                    put("createdByName", a.createdByName)
                    put("createdAtMillis", a.createdAtMillis)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeAlertList(raw: String): List<EntryAlert> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                EntryAlert(
                    id = obj.optString("id"),
                    audience = "ALL_USERS",
                    createdByUid = "fx_vision_engine",
                    createdByName = obj.optString("createdByName", "FX Vision AI"),
                    pair = obj.optString("pair", "XAUUSD"),
                    timeframe = obj.optString("timeframe", "M15"),
                    bias = obj.optString("bias", TradeBias.BULLISH.name),
                    confidence = obj.optLong("confidence", 85L),
                    entryZone = obj.optString("entryZone"),
                    stopLoss = obj.optString("stopLoss"),
                    tp1 = obj.optString("tp1"),
                    tp2 = obj.optString("tp2"),
                    riskReward = obj.optString("riskReward", "1:2.5"),
                    summary = obj.optString("summary"),
                    source = obj.optString("source", AlertSource.AI_VISION.name),
                    createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
