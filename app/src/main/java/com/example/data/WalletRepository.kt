package com.example.data

import android.content.Context
import com.example.R
import com.example.domain.AccountingValidationResult
import com.example.domain.AllocationMode
import com.example.domain.AuditLog
import com.example.domain.ExpenseCategory
import com.example.domain.GroupMember
import com.example.domain.InviteEntry
import com.example.domain.MemberRole
import com.example.domain.MoneyUtils
import com.example.domain.PaymentMethod
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.domain.TripGroup
import com.example.domain.WalletAccountingEngine
import com.example.domain.WalletStateSnapshot
import com.example.domain.WalletTransaction
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class SyncedCollection<T>(
    val items: List<T>,
    val hasPendingWrites: Boolean,
    val fromCache: Boolean
)

class WalletRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        createConfiguredFirestore(context.applicationContext)
    )

    companion object {
        fun createConfiguredFirestore(context: Context): FirebaseFirestore {
            val dbId = context.applicationContext.getString(R.string.firestore_database_id)
            val instance = FirebaseFirestore.getInstance(dbId)
            try {
                instance.firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(
                        PersistentCacheSettings.newBuilder().build()
                    )
                }
            } catch (_: IllegalStateException) {
                // Settings already configured on this Firestore instance
            } catch (_: Exception) {
                try {
                    instance.firestoreSettings = firestoreSettings {
                        setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                    }
                } catch (_: Exception) {
                }
            }
            return instance
        }
    }

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun currentActorName(): String {
        val user = auth.currentUser
        return user?.displayName?.takeIf { it.isNotBlank() }
            ?: user?.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
            ?: "Member"
    }

    private fun generateInviteCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) {
                append(chars[(chars.indices).random()])
            }
        }
    }

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            val displayName = (user.displayName ?: user.email?.substringBefore("@") ?: "Friend")
                .trim().take(80).ifEmpty { "Friend" }
            val email = (user.email ?: "").trim().take(200)
            val photoUrl = user.photoUrl?.toString()?.take(500)

            if (existing.exists()) {
                val updateMap = mutableMapOf<String, Any>(
                    "displayName" to displayName,
                    "email" to email,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (photoUrl != null) {
                    updateMap["photoUrl"] = photoUrl
                }
                docRef.update(updateMap).await()
            } else {
                val createMap = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (photoUrl != null) {
                    createMap["photoUrl"] = photoUrl
                }
                docRef.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserGroups(userId: String): Flow<SyncedCollection<TripGroup>> = flow {
        require(userId.isNotBlank()) { "Authenticated userId required." }
        val path = "groups"
        emitAll(
            db.collection("groups")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    val groups = snapshot.toObjects(
                        TripGroup::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.toDate()?.time ?: it.tripStartMillis }
                    SyncedCollection(
                        items = groups,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                        fromCache = snapshot.metadata.isFromCache
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exToLog = firestoreError ?: (error as? Exception)
                    if (exToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMembers(groupId: String, userId: String): Flow<SyncedCollection<GroupMember>> = flow {
        require(groupId.isNotBlank() && userId.isNotBlank())
        val path = "groups/$groupId/members"
        emitAll(
            db.collection("groups").document(groupId).collection("members")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    val members = snapshot.toObjects(
                        GroupMember::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(compareByDescending<GroupMember> { it.role == MemberRole.ADMIN.name }.thenBy { it.name.lowercase() })
                    SyncedCollection(
                        items = members,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                        fromCache = snapshot.metadata.isFromCache
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exToLog = firestoreError ?: (error as? Exception)
                    if (exToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTransactions(groupId: String, userId: String): Flow<SyncedCollection<WalletTransaction>> = flow {
        require(groupId.isNotBlank() && userId.isNotBlank())
        val path = "groups/$groupId/transactions"
        emitAll(
            db.collection("groups").document(groupId).collection("transactions")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    val txs = snapshot.toObjects(
                        WalletTransaction::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<WalletTransaction> { it.transactionTimeMillis }
                            .thenByDescending { it.createdAt?.toDate()?.time ?: 0L }
                    )
                    SyncedCollection(
                        items = txs,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                        fromCache = snapshot.metadata.isFromCache
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exToLog = firestoreError ?: (error as? Exception)
                    if (exToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAuditLogs(groupId: String, userId: String): Flow<List<AuditLog>> = flow {
        require(groupId.isNotBlank() && userId.isNotBlank())
        val path = "groups/$groupId/auditLogs"
        emitAll(
            db.collection("groups").document(groupId).collection("auditLogs")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AuditLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exToLog = firestoreError ?: (error as? Exception)
                    if (exToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createGroup(
        name: String,
        description: String,
        baseCurrency: String,
        tripStartMillis: Long,
        tripEndMillis: Long,
        lowBalanceThresholdCents: Long,
        adminMemberName: String
    ): Result<String> {
        val groupId = newId("grp")
        val path = "groups/$groupId"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Trip name is required." }
            val cleanDesc = description.trim().take(300)
            val cleanCurrency = baseCurrency.trim().uppercase().take(3).ifEmpty { "USD" }
            val cleanAdminName = adminMemberName.trim().take(60).ifEmpty { currentActorName() }
            val inviteCode = generateInviteCode()
            val memberId = newId("mem")
            val logId = newId("log")

            val groupPayload = mapOf(
                "name" to cleanName,
                "description" to cleanDesc,
                "tripStartMillis" to tripStartMillis.coerceAtLeast(0L),
                "tripEndMillis" to tripEndMillis.coerceAtLeast(0L),
                "baseCurrency" to cleanCurrency,
                "adminUid" to uid,
                "memberUids" to listOf(uid),
                "inviteCode" to inviteCode,
                "balanceCents" to 0L,
                "totalContributionsCents" to 0L,
                "totalExpensesCents" to 0L,
                "lowBalanceThresholdCents" to lowBalanceThresholdCents.coerceAtLeast(0L),
                "overdraftEnabled" to false,
                "membersCanAddContribution" to true,
                "membersCanSubmitExpense" to true,
                "activeMemberCount" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val invitePayload = mapOf(
                "groupId" to groupId,
                "groupName" to cleanName,
                "baseCurrency" to cleanCurrency,
                "adminUid" to uid,
                "adminName" to cleanAdminName,
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val memberPayload = mapOf(
                "groupId" to groupId,
                "name" to cleanAdminName,
                "phone" to "",
                "linkedUid" to uid,
                "role" to MemberRole.ADMIN.name,
                "active" to true,
                "memberUids" to listOf(uid),
                "totalContributedCents" to 0L,
                "contributionCount" to 0L,
                "totalAllocatedExpenseCents" to 0L,
                "expenseCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val auditPayload = mapOf(
                "groupId" to groupId,
                "transactionId" to "",
                "action" to "GROUP_CREATED",
                "actorUid" to uid,
                "actorName" to cleanAdminName,
                "summary" to "Created group \"$cleanName\" ($cleanCurrency)",
                "previousSnapshot" to "",
                "newSnapshot" to "Currency: $cleanCurrency",
                "memberUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp()
            )

            val batch = db.batch()
            val groupRef = db.collection("groups").document(groupId)
            batch.set(groupRef, groupPayload)
            batch.set(db.collection("invites").document(inviteCode), invitePayload)
            batch.set(groupRef.collection("members").document(memberId), memberPayload)
            batch.set(groupRef.collection("auditLogs").document(logId), auditPayload)
            batch.commit().await()

            Result.success(groupId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinGroupByInviteCode(
        rawCode: String,
        memberName: String,
        phone: String
    ): Result<String> {
        val code = rawCode.trim().uppercase()
        var path = "invites/$code"
        return try {
            val uid = requireUserId()
            require(code.length in 4..20 && code.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
                "Invalid invite code format."
            }
            val inviteSnap = db.collection("invites").document(code).get().await()
            if (!inviteSnap.exists()) {
                return Result.failure(IllegalArgumentException("Invite code \"$code\" was not found."))
            }
            val invite = inviteSnap.toObject(InviteEntry::class.java)
                ?: return Result.failure(IllegalStateException("Invite data could not be read."))
            if (!invite.active) {
                return Result.failure(IllegalStateException("This invite link has been deactivated by the admin."))
            }

            val groupId = invite.groupId
            path = "groups/$groupId"
            val groupRef = db.collection("groups").document(groupId)

            val cleanName = memberName.trim().take(60).ifEmpty { currentActorName() }
            val cleanPhone = phone.trim().take(30)

            db.runTransaction { tx ->
                val groupSnap = tx.get(groupRef)
                val existingUids = (groupSnap.get("memberUids") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?: emptyList()
                if (uid in existingUids) {
                    return@runTransaction
                }
                val newUids = existingUids + uid
                val currentActiveCount = groupSnap.getLong("activeMemberCount") ?: existingUids.size.toLong()
                tx.update(
                    groupRef,
                    mapOf(
                        "memberUids" to newUids,
                        "lastInviteCode" to code,
                        "activeMemberCount" to currentActiveCount + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val memberRef = groupRef.collection("members").document(newId("mem"))
                tx.set(
                    memberRef,
                    mapOf(
                        "groupId" to groupId,
                        "name" to cleanName,
                        "phone" to cleanPhone,
                        "linkedUid" to uid,
                        "role" to MemberRole.MEMBER.name,
                        "active" to true,
                        "memberUids" to newUids,
                        "totalContributedCents" to 0L,
                        "contributionCount" to 0L,
                        "totalAllocatedExpenseCents" to 0L,
                        "expenseCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val logRef = groupRef.collection("auditLogs").document(newId("log"))
                tx.set(
                    logRef,
                    mapOf(
                        "groupId" to groupId,
                        "transactionId" to "",
                        "action" to "MEMBER_JOINED",
                        "actorUid" to uid,
                        "actorName" to cleanName,
                        "summary" to "$cleanName joined via invite $code",
                        "previousSnapshot" to "",
                        "newSnapshot" to "Role: MEMBER",
                        "memberUids" to newUids,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(groupId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * When a new app user joins a group via invite, existing subcollection documents may still
     * carry the older memberUids array. The admin client keeps memberUids synchronized across
     * subcollection documents so every group member sees full ledger history seamlessly.
     */
    suspend fun syncMemberUidsIfAdmin(
        group: TripGroup,
        members: List<GroupMember>,
        transactions: List<WalletTransaction>,
        auditLogs: List<AuditLog>
    ) {
        val uid = auth.currentUser?.uid ?: return
        if (group.adminUid != uid) return
        val targetUids = group.memberUids
        val outOfSyncMembers = members.filter { it.memberUids != targetUids }
        val outOfSyncTxs = transactions.filter { it.memberUids != targetUids }
        val outOfSyncLogs = auditLogs.filter { it.memberUids != targetUids }
        if (outOfSyncMembers.isEmpty() && outOfSyncTxs.isEmpty() && outOfSyncLogs.isEmpty()) return

        try {
            val groupRef = db.collection("groups").document(group.id)
            val batch = db.batch()
            var ops = 0
            for (m in outOfSyncMembers) {
                if (ops >= 400) break
                batch.update(
                    groupRef.collection("members").document(m.id),
                    mapOf("memberUids" to targetUids, "updatedAt" to FieldValue.serverTimestamp())
                )
                ops++
            }
            for (tx in outOfSyncTxs) {
                if (ops >= 450) break
                batch.update(
                    groupRef.collection("transactions").document(tx.id),
                    mapOf("memberUids" to targetUids, "updatedAt" to FieldValue.serverTimestamp())
                )
                ops++
            }
            for (log in outOfSyncLogs) {
                if (ops >= 490) break
                batch.update(
                    groupRef.collection("auditLogs").document(log.id),
                    mapOf("memberUids" to targetUids)
                )
                ops++
            }
            if (ops > 0) {
                batch.commit().await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "groups/${group.id}")
        }
    }

    suspend fun addMember(
        group: TripGroup,
        name: String,
        phone: String
    ): Result<Unit> {
        val path = "groups/${group.id}/members"
        return try {
            val uid = requireUserId()
            require(group.adminUid == uid) { "Only the group administrator can add members." }
            val cleanName = name.trim().take(60)
            require(cleanName.isNotEmpty()) { "Member name is required." }
            val cleanPhone = phone.trim().take(30)
            val memberId = newId("mem")
            val logId = newId("log")

            val groupRef = db.collection("groups").document(group.id)
            db.runTransaction { tx ->
                val groupSnap = tx.get(groupRef)
                val currentActive = groupSnap.getLong("activeMemberCount") ?: 0L
                val groupUids = (groupSnap.get("memberUids") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?: group.memberUids

                tx.set(
                    groupRef.collection("members").document(memberId),
                    mapOf(
                        "groupId" to group.id,
                        "name" to cleanName,
                        "phone" to cleanPhone,
                        "linkedUid" to "",
                        "role" to MemberRole.MEMBER.name,
                        "active" to true,
                        "memberUids" to groupUids,
                        "totalContributedCents" to 0L,
                        "contributionCount" to 0L,
                        "totalAllocatedExpenseCents" to 0L,
                        "expenseCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    groupRef,
                    mapOf(
                        "activeMemberCount" to currentActive + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    groupRef.collection("auditLogs").document(logId),
                    mapOf(
                        "groupId" to group.id,
                        "transactionId" to "",
                        "action" to "MEMBER_ADDED",
                        "actorUid" to uid,
                        "actorName" to currentActorName(),
                        "summary" to "Added member $cleanName",
                        "previousSnapshot" to "",
                        "newSnapshot" to "Name: $cleanName",
                        "memberUids" to groupUids,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMember(
        group: TripGroup,
        member: GroupMember,
        newName: String,
        newPhone: String,
        newActive: Boolean
    ): Result<Unit> {
        val path = "groups/${group.id}/members/${member.id}"
        return try {
            val uid = requireUserId()
            require(group.adminUid == uid) { "Only the group administrator can edit members." }
            val cleanName = newName.trim().take(60)
            require(cleanName.isNotEmpty()) { "Member name is required." }
            val cleanPhone = newPhone.trim().take(30)

            val groupRef = db.collection("groups").document(group.id)
            val memberRef = groupRef.collection("members").document(member.id)
            val logRef = groupRef.collection("auditLogs").document(newId("log"))

            db.runTransaction { tx ->
                val groupSnap = tx.get(groupRef)
                val currentActive = groupSnap.getLong("activeMemberCount") ?: 0L
                val deltaActive = when {
                    !member.active && newActive -> 1L
                    member.active && !newActive -> -1L
                    else -> 0L
                }
                tx.update(
                    memberRef,
                    mapOf(
                        "name" to cleanName,
                        "phone" to cleanPhone,
                        "active" to newActive,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (deltaActive != 0L) {
                    tx.update(
                        groupRef,
                        mapOf(
                            "activeMemberCount" to (currentActive + deltaActive).coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(
                    logRef,
                    mapOf(
                        "groupId" to group.id,
                        "transactionId" to "",
                        "action" to "MEMBER_UPDATED",
                        "actorUid" to uid,
                        "actorName" to currentActorName(),
                        "summary" to "Updated member $cleanName (active=$newActive)",
                        "previousSnapshot" to "Name: ${member.name}, Active: ${member.active}",
                        "newSnapshot" to "Name: $cleanName, Active: $newActive",
                        "memberUids" to group.memberUids,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateGroupSettings(
        group: TripGroup,
        name: String,
        description: String,
        baseCurrency: String,
        tripStartMillis: Long,
        tripEndMillis: Long,
        lowBalanceThresholdCents: Long,
        overdraftEnabled: Boolean,
        membersCanAddContribution: Boolean,
        membersCanSubmitExpense: Boolean
    ): Result<Unit> {
        val path = "groups/${group.id}"
        return try {
            val uid = requireUserId()
            require(group.adminUid == uid) { "Only the group administrator can change group settings." }
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Group name cannot be empty." }
            if (!overdraftEnabled && group.balanceCents < 0L) {
                return Result.failure(
                    IllegalStateException("Cannot disable overdraft while wallet balance is negative.")
                )
            }

            val groupRef = db.collection("groups").document(group.id)
            val logRef = groupRef.collection("auditLogs").document(newId("log"))
            val batch = db.batch()
            batch.update(
                groupRef,
                mapOf(
                    "name" to cleanName,
                    "description" to description.trim().take(300),
                    "baseCurrency" to baseCurrency.trim().uppercase().take(3),
                    "tripStartMillis" to tripStartMillis.coerceAtLeast(0L),
                    "tripEndMillis" to tripEndMillis.coerceAtLeast(0L),
                    "lowBalanceThresholdCents" to lowBalanceThresholdCents.coerceAtLeast(0L),
                    "overdraftEnabled" to overdraftEnabled,
                    "membersCanAddContribution" to membersCanAddContribution,
                    "membersCanSubmitExpense" to membersCanSubmitExpense,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                logRef,
                mapOf(
                    "groupId" to group.id,
                    "transactionId" to "",
                    "action" to "SETTINGS_UPDATED",
                    "actorUid" to uid,
                    "actorName" to currentActorName(),
                    "summary" to "Updated group settings for $cleanName",
                    "previousSnapshot" to "Overdraft=${group.overdraftEnabled}, Contrib=${group.membersCanAddContribution}, SubmitExp=${group.membersCanSubmitExpense}",
                    "newSnapshot" to "Overdraft=$overdraftEnabled, Contrib=$membersCanAddContribution, SubmitExp=$membersCanSubmitExpense",
                    "memberUids" to group.memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordContribution(
        group: TripGroup,
        member: GroupMember,
        amountCents: Long,
        originalCurrency: String,
        originalAmountCents: Long,
        exchangeRate: String,
        paymentMethod: PaymentMethod,
        referenceNumber: String,
        notes: String,
        transactionTimeMillis: Long,
        clientRequestId: String,
        isOnline: Boolean
    ): Result<Unit> {
        val txId = "tx_$clientRequestId"
        val path = "groups/${group.id}/transactions/$txId"
        return try {
            val uid = requireUserId()
            val isAdmin = group.adminUid == uid
            if (!isAdmin && !group.membersCanAddContribution) {
                return Result.failure(
                    IllegalStateException("Administrator has disabled member contributions.")
                )
            }
            when (val validation = WalletAccountingEngine.validateContribution(amountCents, member)) {
                is AccountingValidationResult.Invalid -> {
                    return Result.failure(IllegalArgumentException(validation.reason))
                }
                AccountingValidationResult.Valid -> Unit
            }

            val groupRef = db.collection("groups").document(group.id)
            val txRef = groupRef.collection("transactions").document(txId)
            val memberRef = groupRef.collection("members").document(member.id)
            val logRef = groupRef.collection("auditLogs").document(newId("log"))

            val txPayload = mapOf(
                "groupId" to group.id,
                "type" to TransactionType.CONTRIBUTION.name,
                "status" to TransactionStatus.COMPLETED.name,
                "title" to "Contribution from ${member.name}".take(120),
                "category" to ExpenseCategory.CONTRIBUTION.name,
                "amountCents" to amountCents,
                "originalCurrency" to originalCurrency.trim().uppercase().take(3),
                "originalAmountCents" to originalAmountCents,
                "exchangeRate" to exchangeRate.take(24),
                "paymentMethod" to paymentMethod.name,
                "referenceNumber" to referenceNumber.trim().take(100),
                "notes" to notes.trim().take(500),
                "memberId" to member.id,
                "memberName" to member.name.take(80),
                "paidByLabel" to member.name.take(80),
                "allocationMode" to AllocationMode.EVERYONE.name,
                "allocations" to emptyMap<String, Long>(),
                "receiptUri" to "",
                "transactionTimeMillis" to transactionTimeMillis.coerceAtLeast(0L),
                "createdByUid" to uid,
                "memberUids" to group.memberUids,
                "clientRequestId" to clientRequestId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val formattedAmount = MoneyUtils.formatCents(amountCents, group.baseCurrency)
            val auditPayload = mapOf(
                "groupId" to group.id,
                "transactionId" to txId,
                "action" to "CREATE_CONTRIBUTION",
                "actorUid" to uid,
                "actorName" to currentActorName(),
                "summary" to "Added contribution $formattedAmount from ${member.name}",
                "previousSnapshot" to "",
                "newSnapshot" to "${member.name}: +$formattedAmount via ${paymentMethod.label}",
                "memberUids" to group.memberUids,
                "createdAt" to FieldValue.serverTimestamp()
            )

            if (isOnline) {
                db.runTransaction { tx ->
                    if (tx.get(txRef).exists()) {
                        // Idempotency guard: prevent duplicate transactions
                        return@runTransaction
                    }
                    val groupSnap = tx.get(groupRef)
                    val memberSnap = tx.get(memberRef)
                    val currentState = WalletStateSnapshot(
                        balanceCents = groupSnap.getLong("balanceCents") ?: 0L,
                        totalContributionsCents = groupSnap.getLong("totalContributionsCents") ?: 0L,
                        totalExpensesCents = groupSnap.getLong("totalExpensesCents") ?: 0L
                    )
                    val newState = WalletStateSnapshot(
                        balanceCents = currentState.balanceCents + amountCents,
                        totalContributionsCents = currentState.totalContributionsCents + amountCents,
                        totalExpensesCents = currentState.totalExpensesCents
                    )
                    val mContrib = memberSnap.getLong("totalContributedCents") ?: 0L
                    val mCount = memberSnap.getLong("contributionCount") ?: 0L

                    tx.set(txRef, txPayload)
                    tx.update(
                        groupRef,
                        mapOf(
                            "balanceCents" to newState.balanceCents,
                            "totalContributionsCents" to newState.totalContributionsCents,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.update(
                        memberRef,
                        mapOf(
                            "totalContributedCents" to mContrib + amountCents,
                            "contributionCount" to mCount + 1L,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.set(logRef, auditPayload)
                }.await()
            } else {
                // Offline queue mode: Firestore local cache stores the atomic WriteBatch and flushes when online
                val batch = db.batch()
                batch.set(txRef, txPayload)
                batch.update(
                    groupRef,
                    mapOf(
                        "balanceCents" to FieldValue.increment(amountCents),
                        "totalContributionsCents" to FieldValue.increment(amountCents),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    memberRef,
                    mapOf(
                        "totalContributedCents" to FieldValue.increment(amountCents),
                        "contributionCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(logRef, auditPayload)
                batch.commit()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordOrSubmitExpense(
        group: TripGroup,
        title: String,
        category: ExpenseCategory,
        amountCents: Long,
        originalCurrency: String,
        originalAmountCents: Long,
        exchangeRate: String,
        description: String,
        receiptUri: String,
        allocationMode: AllocationMode,
        allocations: Map<String, Long>,
        transactionTimeMillis: Long,
        clientRequestId: String,
        isOnline: Boolean
    ): Result<TransactionStatus> {
        val txId = "tx_$clientRequestId"
        val path = "groups/${group.id}/transactions/$txId"
        return try {
            val uid = requireUserId()
            val isAdmin = group.adminUid == uid
            if (!isAdmin && !group.membersCanSubmitExpense) {
                return Result.failure(
                    IllegalStateException("Administrator has disabled expense submissions for members.")
                )
            }
            val cleanTitle = title.trim().take(120)
            val validation = WalletAccountingEngine.validateExpense(
                title = cleanTitle,
                amountCents = amountCents,
                currentBalanceCents = group.balanceCents,
                overdraftEnabled = group.overdraftEnabled,
                allocations = allocations,
                currencyCode = group.baseCurrency
            )
            if (validation is AccountingValidationResult.Invalid) {
                return Result.failure(IllegalArgumentException(validation.reason))
            }

            val targetStatus = if (isAdmin) {
                TransactionStatus.COMPLETED
            } else {
                TransactionStatus.PENDING_APPROVAL
            }

            val groupRef = db.collection("groups").document(group.id)
            val txRef = groupRef.collection("transactions").document(txId)
            val logRef = groupRef.collection("auditLogs").document(newId("log"))

            val txPayload = mapOf(
                "groupId" to group.id,
                "type" to TransactionType.EXPENSE.name,
                "status" to targetStatus.name,
                "title" to cleanTitle,
                "category" to category.name,
                "amountCents" to amountCents,
                "originalCurrency" to originalCurrency.trim().uppercase().take(3),
                "originalAmountCents" to originalAmountCents,
                "exchangeRate" to exchangeRate.take(24),
                "paymentMethod" to PaymentMethod.GROUP_WALLET.name,
                "referenceNumber" to "",
                "notes" to description.trim().take(500),
                "memberId" to "",
                "memberName" to "Group Wallet",
                "paidByLabel" to "Group Wallet",
                "allocationMode" to allocationMode.name,
                "allocations" to allocations,
                "receiptUri" to receiptUri.take(500),
                "transactionTimeMillis" to transactionTimeMillis.coerceAtLeast(0L),
                "createdByUid" to uid,
                "memberUids" to group.memberUids,
                "clientRequestId" to clientRequestId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val formattedAmount = MoneyUtils.formatCents(amountCents, group.baseCurrency)
            val auditPayload = mapOf(
                "groupId" to group.id,
                "transactionId" to txId,
                "action" to if (targetStatus == TransactionStatus.COMPLETED) "CREATE_EXPENSE" else "SUBMIT_EXPENSE",
                "actorUid" to uid,
                "actorName" to currentActorName(),
                "summary" to "${if (targetStatus == TransactionStatus.COMPLETED) "Recorded" else "Submitted"} expense \"$cleanTitle\" ($formattedAmount)",
                "previousSnapshot" to "",
                "newSnapshot" to "$cleanTitle: -$formattedAmount (${allocations.size} beneficiaries)",
                "memberUids" to group.memberUids,
                "createdAt" to FieldValue.serverTimestamp()
            )

            if (isOnline) {
                db.runTransaction { tx ->
                    if (tx.get(txRef).exists()) {
                        return@runTransaction
                    }
                    val groupSnap = tx.get(groupRef)
                    val liveBalance = groupSnap.getLong("balanceCents") ?: 0L
                    val liveContrib = groupSnap.getLong("totalContributionsCents") ?: 0L
                    val liveExpenses = groupSnap.getLong("totalExpensesCents") ?: 0L
                    val liveOverdraft = groupSnap.getBoolean("overdraftEnabled") ?: false

                    if (targetStatus == TransactionStatus.COMPLETED) {
                        if (!liveOverdraft && amountCents > liveBalance) {
                            throw IllegalStateException(
                                "Insufficient wallet balance (${MoneyUtils.formatCents(liveBalance, group.baseCurrency)} available)."
                            )
                        }
                        val memberRefsAndSnaps = allocations.keys.map { mId ->
                            val ref = groupRef.collection("members").document(mId)
                            ref to tx.get(ref)
                        }
                        tx.set(txRef, txPayload)
                        tx.update(
                            groupRef,
                            mapOf(
                                "balanceCents" to liveContrib - (liveExpenses + amountCents),
                                "totalExpensesCents" to liveExpenses + amountCents,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        for ((mRef, mSnap) in memberRefsAndSnaps) {
                            val share = allocations[mRef.id] ?: 0L
                            val prevAlloc = mSnap.getLong("totalAllocatedExpenseCents") ?: 0L
                            val prevCount = mSnap.getLong("expenseCount") ?: 0L
                            tx.update(
                                mRef,
                                mapOf(
                                    "totalAllocatedExpenseCents" to prevAlloc + share,
                                    "expenseCount" to prevCount + 1L,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                    } else {
                        tx.set(txRef, txPayload)
                    }
                    tx.set(logRef, auditPayload)
                }.await()
            } else {
                val batch = db.batch()
                batch.set(txRef, txPayload)
                if (targetStatus == TransactionStatus.COMPLETED) {
                    batch.update(
                        groupRef,
                        mapOf(
                            "balanceCents" to FieldValue.increment(-amountCents),
                            "totalExpensesCents" to FieldValue.increment(amountCents),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    for ((mId, share) in allocations) {
                        batch.update(
                            groupRef.collection("members").document(mId),
                            mapOf(
                                "totalAllocatedExpenseCents" to FieldValue.increment(share),
                                "expenseCount" to FieldValue.increment(1L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
                batch.set(logRef, auditPayload)
                batch.commit()
            }
            Result.success(targetStatus)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun approvePendingExpense(
        group: TripGroup,
        txItem: WalletTransaction
    ): Result<Unit> {
        val path = "groups/${group.id}/transactions/${txItem.id}"
        return try {
            val uid = requireUserId()
            require(group.adminUid == uid) { "Only the administrator can approve expenses." }

            val groupRef = db.collection("groups").document(group.id)
            val txRef = groupRef.collection("transactions").document(txItem.id)
            val logRef = groupRef.collection("auditLogs").document(newId("log"))

            db.runTransaction { tx ->
                val txSnap = tx.get(txRef)
                val status = txSnap.getString("status") ?: ""
                if (status != TransactionStatus.PENDING_APPROVAL.name) {
                    throw IllegalStateException("This expense is no longer pending approval.")
                }
                val amount = txSnap.getLong("amountCents") ?: 0L
                val groupSnap = tx.get(groupRef)
                val liveBalance = groupSnap.getLong("balanceCents") ?: 0L
                val liveContrib = groupSnap.getLong("totalContributionsCents") ?: 0L
                val liveExpenses = groupSnap.getLong("totalExpensesCents") ?: 0L
                val liveOverdraft = groupSnap.getBoolean("overdraftEnabled") ?: false

                if (!liveOverdraft && amount > liveBalance) {
                    throw IllegalStateException(
                        "Insufficient wallet balance (${MoneyUtils.formatCents(liveBalance, group.baseCurrency)} available)."
                    )
                }

                val memberRefsAndSnaps = txItem.allocations.keys.map { mId ->
                    val ref = groupRef.collection("members").document(mId)
                    ref to tx.get(ref)
                }

                tx.update(
                    txRef,
                    mapOf(
                        "status" to TransactionStatus.COMPLETED.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    groupRef,
                    mapOf(
                        "balanceCents" to liveContrib - (liveExpenses + amount),
                        "totalExpensesCents" to liveExpenses + amount,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                for ((mRef, mSnap) in memberRefsAndSnaps) {
                    val share = txItem.allocations[mRef.id] ?: 0L
                    val prevAlloc = mSnap.getLong("totalAllocatedExpenseCents") ?: 0L
                    val prevCount = mSnap.getLong("expenseCount") ?: 0L
                    tx.update(
                        mRef,
                        mapOf(
                            "totalAllocatedExpenseCents" to prevAlloc + share,
                            "expenseCount" to prevCount + 1L,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(
                    logRef,
                    mapOf(
                        "groupId" to group.id,
                        "transactionId" to txItem.id,
                        "action" to "APPROVE_EXPENSE",
                        "actorUid" to uid,
                        "actorName" to currentActorName(),
                        "summary" to "Approved expense \"${txItem.title}\" (${MoneyUtils.formatCents(amount, group.baseCurrency)})",
                        "previousSnapshot" to "Status: PENDING_APPROVAL",
                        "newSnapshot" to "Status: COMPLETED",
                        "memberUids" to group.memberUids,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun editTransaction(
        group: TripGroup,
        existingTx: WalletTransaction,
        newTitle: String,
        newAmountCents: Long,
        newNotes: String,
        newCategory: ExpenseCategory,
        newAllocations: Map<String, Long>,
        newAllocationMode: AllocationMode
    ): Result<Unit> {
        val path = "groups/${group.id}/transactions/${existingTx.id}"
        return try {
            val uid = requireUserId()
            require(group.adminUid == uid) { "Only the administrator can edit transactions." }
            require(newAmountCents > 0L) { "Amount must be greater than zero." }
            val cleanTitle = newTitle.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Title cannot be empty." }

            val txType = TransactionType.fromRaw(existingTx.type)
            if (txType == TransactionType.EXPENSE) {
                val allocValidation = WalletAccountingEngine.validateCustomAmounts(newAmountCents, newAllocations)
                if (allocValidation is AccountingValidationResult.Invalid) {
                    return Result.failure(IllegalArgumentException(allocValidation.reason))
                }
            }

            val groupRef = db.collection("groups").document(group.id)
            val txRef = groupRef.collection("transactions").document(existingTx.id)
            val logRef = groupRef.collection("auditLogs").document(newId("log"))

            db.runTransaction { tx ->
                val txSnap = tx.get(txRef)
                val status = TransactionStatus.fromRaw(txSnap.getString("status"))
                if (status == TransactionStatus.CANCELLED) {
                    throw IllegalStateException("Cancelled transactions cannot be edited.")
                }

                val oldAmount = txSnap.getLong("amountCents") ?: existingTx.amountCents
                val groupSnap = tx.get(groupRef)
                val liveContrib = groupSnap.getLong("totalContributionsCents") ?: 0L
                val liveExpenses = groupSnap.getLong("totalExpensesCents") ?: 0L
                val liveOverdraft = groupSnap.getBoolean("overdraftEnabled") ?: false

                var newContrib = liveContrib
                var newExpenses = liveExpenses

                if (status == TransactionStatus.COMPLETED) {
                    if (txType == TransactionType.CONTRIBUTION) {
                        newContrib = (liveContrib - oldAmount) + newAmountCents
                    } else {
                        newExpenses = (liveExpenses - oldAmount) + newAmountCents
                    }
                    val projectedBalance = newContrib - newExpenses
                    if (!liveOverdraft && projectedBalance < 0L) {
                        throw IllegalStateException(
                            "Insufficient wallet balance for this edit."
                        )
                    }
                }

                tx.update(
                    txRef,
                    mapOf(
                        "title" to cleanTitle,
                        "amountCents" to newAmountCents,
                        "originalAmountCents" to newAmountCents,
                        "originalCurrency" to group.baseCurrency,
                        "exchangeRate" to "1.0",
                        "notes" to newNotes.trim().take(500),
                        "category" to if (txType == TransactionType.EXPENSE) newCategory.name else ExpenseCategory.CONTRIBUTION.name,
                        "allocations" to if (txType == TransactionType.EXPENSE) newAllocations else emptyMap(),
                        "allocationMode" to if (txType == TransactionType.EXPENSE) newAllocationMode.name else AllocationMode.EVERYONE.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (status == TransactionStatus.COMPLETED) {
                    tx.update(
                        groupRef,
                        mapOf(
                            "balanceCents" to newContrib - newExpenses,
                            "totalContributionsCents" to newContrib,
                            "totalExpensesCents" to newExpenses,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val oldFmt = MoneyUtils.formatCents(oldAmount, group.baseCurrency)
                val newFmt = MoneyUtils.formatCents(newAmountCents, group.baseCurrency)
                tx.set(
                    logRef,
                    mapOf(
                        "groupId" to group.id,
                        "transactionId" to existingTx.id,
                        "action" to "EDIT_TRANSACTION",
                        "actorUid" to uid,
                        "actorName" to currentActorName(),
                        "summary" to "Edited \"${existingTx.title}\" ($oldFmt -> $newFmt)",
                        "previousSnapshot" to "${existingTx.title}: $oldFmt",
                        "newSnapshot" to "$cleanTitle: $newFmt",
                        "memberUids" to group.memberUids,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelTransaction(
        group: TripGroup,
        existingTx: WalletTransaction,
        reason: String
    ): Result<Unit> {
        val path = "groups/${group.id}/transactions/${existingTx.id}"
        return try {
            val uid = requireUserId()
            require(group.adminUid == uid) { "Only the administrator can cancel transactions." }

            val groupRef = db.collection("groups").document(group.id)
            val txRef = groupRef.collection("transactions").document(existingTx.id)
            val logRef = groupRef.collection("auditLogs").document(newId("log"))

            db.runTransaction { tx ->
                val txSnap = tx.get(txRef)
                val currentStatus = TransactionStatus.fromRaw(txSnap.getString("status"))
                if (currentStatus == TransactionStatus.CANCELLED) {
                    return@runTransaction
                }

                val amount = txSnap.getLong("amountCents") ?: existingTx.amountCents
                val txType = TransactionType.fromRaw(txSnap.getString("type"))
                val groupSnap = tx.get(groupRef)
                val liveContrib = groupSnap.getLong("totalContributionsCents") ?: 0L
                val liveExpenses = groupSnap.getLong("totalExpensesCents") ?: 0L
                val liveOverdraft = groupSnap.getBoolean("overdraftEnabled") ?: false

                var newContrib = liveContrib
                var newExpenses = liveExpenses
                if (currentStatus == TransactionStatus.COMPLETED) {
                    if (txType == TransactionType.CONTRIBUTION) {
                        newContrib = (liveContrib - amount).coerceAtLeast(0L)
                    } else {
                        newExpenses = (liveExpenses - amount).coerceAtLeast(0L)
                    }
                    val projectedBalance = newContrib - newExpenses
                    if (!liveOverdraft && projectedBalance < 0L) {
                        throw IllegalStateException(
                            "Cannot cancel this contribution because remaining balance would drop below zero."
                        )
                    }
                }

                val noteSuffix = if (reason.isBlank()) "" else " | Cancelled: ${reason.trim()}"
                tx.update(
                    txRef,
                    mapOf(
                        "status" to TransactionStatus.CANCELLED.name,
                        "notes" to (existingTx.notes + noteSuffix).take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (currentStatus == TransactionStatus.COMPLETED) {
                    tx.update(
                        groupRef,
                        mapOf(
                            "balanceCents" to newContrib - newExpenses,
                            "totalContributionsCents" to newContrib,
                            "totalExpensesCents" to newExpenses,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val fmt = MoneyUtils.formatCents(amount, group.baseCurrency)
                tx.set(
                    logRef,
                    mapOf(
                        "groupId" to group.id,
                        "transactionId" to existingTx.id,
                        "action" to "CANCEL_TRANSACTION",
                        "actorUid" to uid,
                        "actorName" to currentActorName(),
                        "summary" to "Cancelled ${txType.label} \"${existingTx.title}\" ($fmt)",
                        "previousSnapshot" to "Status: ${currentStatus.name}, Amount: $fmt",
                        "newSnapshot" to "Status: CANCELLED${if (reason.isBlank()) "" else " ($reason)"}",
                        "memberUids" to group.memberUids,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
