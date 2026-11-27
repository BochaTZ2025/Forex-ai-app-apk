package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AlertSource
import com.example.data.model.EntryAlert
import com.example.data.model.JournalEntry
import com.example.data.model.JournalStatus
import com.example.data.model.PromoCode
import com.example.data.model.TradeBias
import com.example.data.model.TradeSetup
import com.example.data.model.TradingSession
import com.example.data.model.UserProfile
import com.example.data.model.UserTier
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class FirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun currentUtcDateKey(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date())
    }

    suspend fun ensureUserProfile(): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val user = auth.currentUser ?: error("Not authenticated")
            val uid = user.uid
            docPath = "users/$uid"
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeName = (user.displayName?.takeIf { it.isNotBlank() }
                    ?: user.email?.substringBefore('@')
                    ?: "FX Trader").take(80)
                val safeEmail = (user.email ?: "").take(120)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "tier" to UserTier.FREE.name,
                    "dailyAnalysisCount" to 0L,
                    "lastAnalysisDate" to currentUtcDateKey(),
                    "trialActivated" to false,
                    "notificationsEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun recordAiAnalysisUsage(
        userId: String,
        existingCount: Long,
        existingDate: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cross-user write rejected" }
            val today = currentUtcDateKey()
            val nextCount = if (existingDate == today) (existingCount + 1L).coerceAtMost(1000L) else 1L
            db.collection("users").document(userId).update(
                mapOf(
                    "dailyAnalysisCount" to nextCount,
                    "lastAnalysisDate" to today,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun activateFreeVipTrial(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(userId).update(
                mapOf(
                    "tier" to UserTier.VIP.name,
                    "trialActivated" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun redeemPromoCode(userId: String, rawCode: String): Result<Unit> {
        val normalized = rawCode.trim().uppercase(Locale.US)
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(normalized.length in 3..32 && normalized.matches(Regex("^[A-Z0-9_\\-]+$"))) {
                "Promo code must be 3-32 alphanumeric characters."
            }
            val codeSnap = db.collection("promo_codes").document(normalized).get().await()
            if (!codeSnap.exists() || codeSnap.getBoolean("active") != true) {
                return Result.failure(IllegalArgumentException("Promo code '$normalized' is invalid or inactive."))
            }
            db.collection("users").document(userId).update(
                mapOf(
                    "tier" to UserTier.VIP.name,
                    "redeemedPromoCode" to normalized,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateNotificationsEnabled(userId: String, enabled: Boolean): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(userId).update(
                mapOf(
                    "notificationsEnabled" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeJournalEntries(userId: String): Flow<List<JournalEntry>> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "users/$userId/journal_entries"
        emitAll(
            db.collection("users").document(userId)
                .collection("journal_entries")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        JournalEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveJournalEntry(
        userId: String,
        setup: TradeSetup,
        session: TradingSession,
        notes: String = ""
    ): Result<String> {
        var docPath = "users/$userId/journal_entries"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(userId)
                .collection("journal_entries").document()
            docPath = docRef.path
            val safeReasoning = setup.reasoning.take(12).map { it.take(200) }
            val payload = mapOf(
                "userId" to uid,
                "pair" to setup.pair.trim().take(20).ifBlank { "XAUUSD" },
                "timeframe" to setup.timeframe.trim().take(10).ifBlank { "M15" },
                "bias" to setup.bias.name,
                "confidence" to setup.confidence.coerceIn(0, 100).toLong(),
                "entryZone" to setup.entryZone.trim().take(60).ifBlank { "Market" },
                "stopLoss" to setup.stopLoss.trim().take(60).ifBlank { "N/A" },
                "tp1" to setup.tp1.trim().take(60).ifBlank { "N/A" },
                "tp2" to setup.tp2.trim().take(60).ifBlank { "N/A" },
                "riskReward" to setup.riskReward.trim().take(24).ifBlank { "1:2.0" },
                "slPips" to setup.slPips.coerceIn(0.1, 100000.0),
                "reasoning" to safeReasoning,
                "invalidation" to setup.invalidation.trim().take(300).ifBlank { "Break of structure invalidates setup." },
                "status" to JournalStatus.PENDING.name,
                "session" to session.name,
                "rMultipleResult" to 0.0,
                "notes" to notes.trim().take(500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateJournalEntryOutcome(
        userId: String,
        entryId: String,
        status: JournalStatus,
        rMultipleResult: Double,
        notes: String
    ): Result<Unit> {
        val docPath = "users/$userId/journal_entries/$entryId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(entryId.isNotBlank())
            db.collection("users").document(userId)
                .collection("journal_entries").document(entryId)
                .update(
                    mapOf(
                        "status" to status.name,
                        "rMultipleResult" to rMultipleResult.coerceIn(-20.0, 100.0),
                        "notes" to notes.trim().take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteJournalEntry(userId: String, entryId: String): Result<Unit> {
        val docPath = "users/$userId/journal_entries/$entryId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(entryId.isNotBlank())
            db.collection("users").document(userId)
                .collection("journal_entries").document(entryId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // Shared Real-Time Entry Signal Feed for ALL App Users
    fun observeEntryAlerts(currentUserId: String): Flow<List<EntryAlert>> = flow {
        require(currentUserId.isNotBlank())
        val path = "entry_alerts"
        emitAll(
            db.collection("entry_alerts")
                .whereEqualTo("audience", "ALL_USERS")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        EntryAlert::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == currentUserId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun broadcastEntryAlert(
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
    ): Result<EntryAlert> {
        var docPath = "entry_alerts"
        return try {
            val user = auth.currentUser ?: error("User must be signed in before broadcasting alerts.")
            val uid = user.uid
            val senderName = (user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore('@')
                ?: "FX Vision Trader").take(60)
            require(bias == TradeBias.BULLISH || bias == TradeBias.BEARISH) {
                "Only actionable BULLISH or BEARISH entries can be broadcast."
            }
            val docRef = db.collection("entry_alerts").document()
            docPath = docRef.path
            val safeConfidence = confidence.coerceIn(50, 100)
            val safePair = pair.trim().take(20).ifBlank { "XAUUSD" }
            val safeTf = timeframe.trim().take(10).ifBlank { "M15" }
            val safeEntry = entryZone.trim().take(60).ifBlank { "Market" }
            val safeSl = stopLoss.trim().take(60).ifBlank { "N/A" }
            val safeTp1 = tp1.trim().take(60).ifBlank { "N/A" }
            val safeTp2 = tp2.trim().take(60).ifBlank { "N/A" }
            val safeRr = riskReward.trim().take(24).ifBlank { "1:2.0" }
            val safeSummary = summary.trim().take(300).ifBlank { "High-probability entry detected." }

            val payload = mapOf(
                "audience" to "ALL_USERS",
                "createdByUid" to uid,
                "createdByName" to senderName,
                "pair" to safePair,
                "timeframe" to safeTf,
                "bias" to bias.name,
                "confidence" to safeConfidence.toLong(),
                "entryZone" to safeEntry,
                "stopLoss" to safeSl,
                "tp1" to safeTp1,
                "tp2" to safeTp2,
                "riskReward" to safeRr,
                "summary" to safeSummary,
                "source" to source.name,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(
                EntryAlert(
                    id = docRef.id,
                    audience = "ALL_USERS",
                    createdByUid = uid,
                    createdByName = senderName,
                    pair = safePair,
                    timeframe = safeTf,
                    bias = bias.name,
                    confidence = safeConfidence.toLong(),
                    entryZone = safeEntry,
                    stopLoss = safeSl,
                    tp1 = safeTp1,
                    tp2 = safeTp2,
                    riskReward = safeRr,
                    summary = safeSummary,
                    source = source.name
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    // Admin Studio Queries & Mutations
    fun observeAllUsersForAdmin(adminUid: String): Flow<List<UserProfile>> = flow {
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == adminUid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun adminSetUserTier(targetUserId: String, tier: UserTier): Result<Unit> {
        val path = "users/$targetUserId"
        return try {
            requireUserId()
            db.collection("users").document(targetUserId).update(
                mapOf(
                    "tier" to tier.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observePromoCodesForAdmin(adminUid: String): Flow<List<PromoCode>> = flow {
        val path = "promo_codes"
        emitAll(
            db.collection("promo_codes")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PromoCode::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == adminUid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun adminCreatePromoCode(rawCode: String, description: String): Result<Unit> {
        val code = rawCode.trim().uppercase(Locale.US)
        val path = "promo_codes/$code"
        return try {
            val uid = requireUserId()
            require(code.length in 3..32 && code.matches(Regex("^[A-Z0-9_\\-]+$"))) {
                "Code must be 3-32 uppercase alphanumeric characters."
            }
            val payload = mapOf(
                "code" to code,
                "active" to true,
                "description" to description.trim().take(120),
                "createdByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("promo_codes").document(code).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminTogglePromoCode(code: String, active: Boolean): Result<Unit> {
        val path = "promo_codes/$code"
        return try {
            requireUserId()
            db.collection("promo_codes").document(code).update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
