package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ConnectivityObserver
import com.example.data.PreferencesManager
import com.example.data.SyncedCollection
import com.example.data.ThemeMode
import com.example.data.WalletRepository
import com.example.domain.AllocationMode
import com.example.domain.AuditLog
import com.example.domain.CategorySummary
import com.example.domain.DailyExpenseSummary
import com.example.domain.ExpenseCategory
import com.example.domain.GroupMember
import com.example.domain.LedgerEntry
import com.example.domain.MemberReport
import com.example.domain.MemberRole
import com.example.domain.PaymentMethod
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.domain.TripGroup
import com.example.domain.WalletAccountingEngine
import com.example.domain.WalletSummary
import com.example.domain.WalletTransaction
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface GroupsUiState {
    data object Loading : GroupsUiState
    data class Success(val groups: List<TripGroup>) : GroupsUiState
    data class Error(val message: String) : GroupsUiState
}

data class LedgerFilterState(
    val searchQuery: String = "",
    val typeFilter: TransactionType? = null,
    val categoryFilter: ExpenseCategory? = null,
    val memberIdFilter: String? = null,
    val statusFilter: TransactionStatus? = null,
    val dateRangeDays: Int? = null // null = All time, 1 = Today, 7 = Last 7d, 30 = Last 30d
)

data class ActiveGroupDashboardState(
    val group: TripGroup? = null,
    val members: List<GroupMember> = emptyList(),
    val transactions: List<WalletTransaction> = emptyList(),
    val auditLogs: List<AuditLog> = emptyList(),
    val walletSummary: WalletSummary = WalletSummary(0L, 0L, 0L, 0L, 0, false),
    val fullLedger: List<LedgerEntry> = emptyList(),
    val filteredLedger: List<LedgerEntry> = emptyList(),
    val memberReports: List<MemberReport> = emptyList(),
    val categorySummaries: List<CategorySummary> = emptyList(),
    val dailySummaries: List<DailyExpenseSummary> = emptyList(),
    val isAdmin: Boolean = false,
    val isOnline: Boolean = true,
    val hasPendingWrites: Boolean = false,
    val fromCache: Boolean = false,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class WalletViewModel(
    private val repository: WalletRepository,
    private val preferencesManager: PreferencesManager,
    private val connectivityObserver: ConnectivityObserver,
    private val currentUserId: String
) : ViewModel() {

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _filterState = MutableStateFlow(LedgerFilterState())
    val filterState: StateFlow<LedgerFilterState> = _filterState.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = preferencesManager.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ThemeMode.SYSTEM)

    val isOnline: StateFlow<Boolean> = connectivityObserver.isOnline

    private val groupsCollectionFlow: StateFlow<SyncedCollection<TripGroup>?> =
        repository.observeUserGroups(currentUserId)
            .map<SyncedCollection<TripGroup>, SyncedCollection<TripGroup>?> { it }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing groups", root)
                _feedbackMessage.value = root.message ?: "Unable to sync groups"
                emit(null)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val groupsState: StateFlow<GroupsUiState> = repository.observeUserGroups(currentUserId)
        .map<SyncedCollection<TripGroup>, GroupsUiState> { GroupsUiState.Success(it.items) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Groups state error", root)
            emit(GroupsUiState.Error(root.message ?: "Failed to load travelling groups"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), GroupsUiState.Loading)

    val activeGroup: StateFlow<TripGroup?> = combine(
        groupsState,
        preferencesManager.selectedGroupId
    ) { state, savedId ->
        val list = (state as? GroupsUiState.Success)?.groups ?: emptyList()
        list.firstOrNull { it.id == savedId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val activeGroupIdFlow = activeGroup.map { it?.id }

    private val membersFlow = activeGroupIdFlow.flatMapLatest { groupId ->
        if (groupId.isNullOrBlank()) {
            flowOf(SyncedCollection(emptyList(), hasPendingWrites = false, fromCache = false))
        } else {
            repository.observeMembers(groupId, currentUserId)
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    Log.w(TAG, "Members listen error", fe ?: error)
                    emit(SyncedCollection(emptyList(), hasPendingWrites = false, fromCache = true))
                }
        }
    }

    private val transactionsFlow = activeGroupIdFlow.flatMapLatest { groupId ->
        if (groupId.isNullOrBlank()) {
            flowOf(SyncedCollection(emptyList(), hasPendingWrites = false, fromCache = false))
        } else {
            repository.observeTransactions(groupId, currentUserId)
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    Log.w(TAG, "Transactions listen error", fe ?: error)
                    emit(SyncedCollection(emptyList(), hasPendingWrites = false, fromCache = true))
                }
        }
    }

    private val auditLogsFlow = activeGroupIdFlow.flatMapLatest { groupId ->
        if (groupId.isNullOrBlank()) {
            flowOf(emptyList())
        } else {
            repository.observeAuditLogs(groupId, currentUserId)
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    Log.w(TAG, "Audit logs listen error", fe ?: error)
                    emit(emptyList())
                }
        }
    }

    val dashboardState: StateFlow<ActiveGroupDashboardState> = combine(
        activeGroup,
        membersFlow,
        transactionsFlow,
        auditLogsFlow,
        combine(_filterState, isOnline, groupsCollectionFlow) { f, online, gCol -> Triple(f, online, gCol) }
    ) { group, membersCol, txsCol, auditLogs, metaTriple ->
        val (filters, online, groupsCol) = metaTriple
        if (group == null) {
            ActiveGroupDashboardState(isOnline = online)
        } else {
            val members = membersCol.items
            val transactions = txsCol.items
            val activeMembersCount = members.count { it.active }
                .takeIf { members.isNotEmpty() }
                ?: group.activeMemberCount.toInt()

            val summary = WalletAccountingEngine.computeWalletSummary(
                transactions = transactions,
                activeMemberCount = activeMembersCount,
                lowBalanceThresholdCents = group.lowBalanceThresholdCents
            )
            val fullLedger = WalletAccountingEngine.buildChronologicalLedger(
                transactions = transactions,
                includePending = true,
                includeCancelled = true
            )
            val filteredLedger = applyLedgerFilters(fullLedger, filters)
            val memberReports = WalletAccountingEngine.buildMemberReports(members, transactions)
            val categorySummaries = WalletAccountingEngine.buildCategorySummaries(transactions)
            val dailySummaries = WalletAccountingEngine.buildDailyExpenseSummaries(transactions)

            ActiveGroupDashboardState(
                group = group,
                members = members,
                transactions = transactions,
                auditLogs = auditLogs,
                walletSummary = summary,
                fullLedger = fullLedger,
                filteredLedger = filteredLedger,
                memberReports = memberReports,
                categorySummaries = categorySummaries,
                dailySummaries = dailySummaries,
                isAdmin = group.adminUid == currentUserId,
                isOnline = online,
                hasPendingWrites = (groupsCol?.hasPendingWrites == true) || membersCol.hasPendingWrites || txsCol.hasPendingWrites,
                fromCache = (groupsCol?.fromCache == true) || membersCol.fromCache || txsCol.fromCache
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ActiveGroupDashboardState())

    init {
        viewModelScope.launch {
            Firebase.auth.currentUser?.let { user ->
                repository.ensureUserProfile(user)
            }
        }
        // Admin automatically keeps memberUids synchronized on subcollection docs when new members join
        viewModelScope.launch {
            dashboardState.collect { state ->
                val g = state.group ?: return@collect
                if (state.isAdmin && g.memberUids.size > 1) {
                    repository.syncMemberUidsIfAdmin(
                        group = g,
                        members = state.members,
                        transactions = state.transactions,
                        auditLogs = state.auditLogs
                    )
                }
            }
        }
    }

    private fun applyLedgerFilters(
        ledger: List<LedgerEntry>,
        filters: LedgerFilterState
    ): List<LedgerEntry> {
        val q = filters.searchQuery.trim().lowercase()
        val now = System.currentTimeMillis()
        val cutoffMillis = filters.dateRangeDays?.let { days ->
            now - days.toLong() * 24L * 60L * 60L * 1000L
        }

        return ledger.filter { entry ->
            val tx = entry.transaction
            val matchesQuery = q.isEmpty() ||
                tx.title.lowercase().contains(q) ||
                tx.memberName.lowercase().contains(q) ||
                tx.notes.lowercase().contains(q) ||
                tx.id.lowercase().contains(q) ||
                tx.referenceNumber.lowercase().contains(q)

            val matchesType = filters.typeFilter == null ||
                TransactionType.fromRaw(tx.type) == filters.typeFilter

            val matchesCategory = filters.categoryFilter == null ||
                ExpenseCategory.fromRaw(tx.category) == filters.categoryFilter

            val matchesStatus = filters.statusFilter == null ||
                TransactionStatus.fromRaw(tx.status) == filters.statusFilter

            val matchesMember = filters.memberIdFilter == null ||
                tx.memberId == filters.memberIdFilter ||
                tx.allocations.containsKey(filters.memberIdFilter)

            val matchesDate = cutoffMillis == null || tx.transactionTimeMillis >= cutoffMillis

            matchesQuery && matchesType && matchesCategory && matchesStatus && matchesMember && matchesDate
        }.reversed() // Most recent first for convenient scrolling while retaining chronological running balance
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun showFeedback(msg: String) {
        _feedbackMessage.value = msg
    }

    fun selectGroup(groupId: String) {
        viewModelScope.launch {
            preferencesManager.setSelectedGroupId(groupId)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesManager.setThemeMode(mode)
        }
    }

    fun updateFilters(transform: (LedgerFilterState) -> LedgerFilterState) {
        _filterState.value = transform(_filterState.value)
    }

    fun clearFilters() {
        _filterState.value = LedgerFilterState()
    }

    fun createGroup(
        name: String,
        description: String,
        baseCurrency: String,
        tripStartMillis: Long,
        tripEndMillis: Long,
        lowBalanceThresholdCents: Long,
        adminMemberName: String,
        onSuccess: (String) -> Unit = {}
    ) {
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.createGroup(
                name = name,
                description = description,
                baseCurrency = baseCurrency,
                tripStartMillis = tripStartMillis,
                tripEndMillis = tripEndMillis,
                lowBalanceThresholdCents = lowBalanceThresholdCents,
                adminMemberName = adminMemberName
            )
            _isSubmitting.value = false
            result.onSuccess { groupId ->
                preferencesManager.setSelectedGroupId(groupId)
                _feedbackMessage.value = "Group \"$name\" created."
                onSuccess(groupId)
            }.onFailure { e ->
                _feedbackMessage.value = e.localizedMessage ?: "Failed to create group."
            }
        }
    }

    fun joinGroupByInviteCode(
        code: String,
        memberName: String,
        phone: String,
        onSuccess: () -> Unit = {}
    ) {
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.joinGroupByInviteCode(code, memberName, phone)
            _isSubmitting.value = false
            result.onSuccess { groupId ->
                preferencesManager.setSelectedGroupId(groupId)
                _feedbackMessage.value = "Joined group successfully."
                onSuccess()
            }.onFailure { e ->
                _feedbackMessage.value = e.localizedMessage ?: "Unable to join group."
            }
        }
    }

    fun addMember(name: String, phone: String, onSuccess: () -> Unit = {}) {
        val group = dashboardState.value.group ?: return
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.addMember(group, name, phone)
            _isSubmitting.value = false
            result.onSuccess {
                _feedbackMessage.value = "Added $name to ${group.name}."
                onSuccess()
            }.onFailure { e ->
                _feedbackMessage.value = e.localizedMessage ?: "Failed to add member."
            }
        }
    }

    fun updateMember(
        member: GroupMember,
        newName: String,
        newPhone: String,
        newActive: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val group = dashboardState.value.group ?: return
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.updateMember(group, member, newName, newPhone, newActive)
            _isSubmitting.value = false
            result.onSuccess {
                _feedbackMessage.value = "Updated member $newName."
                onSuccess()
            }.onFailure { e ->
                _feedbackMessage.value = e.localizedMessage ?: "Failed to update member."
            }
        }
    }

    fun updateGroupSettings(
        name: String,
        description: String,
        baseCurrency: String,
        tripStartMillis: Long,
        tripEndMillis: Long,
        lowBalanceThresholdCents: Long,
        overdraftEnabled: Boolean,
        membersCanAddContribution: Boolean,
        membersCanSubmitExpense: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val group = dashboardState.value.group ?: return
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.updateGroupSettings(
                group = group,
                name = name,
                description = description,
                baseCurrency = baseCurrency,
                tripStartMillis = tripStartMillis,
                tripEndMillis = tripEndMillis,
                lowBalanceThresholdCents = lowBalanceThresholdCents,
                overdraftEnabled = overdraftEnabled,
                membersCanAddContribution = membersCanAddContribution,
                membersCanSubmitExpense = membersCanSubmitExpense
            )
            _isSubmitting.value = false
            result.onSuccess {
                _feedbackMessage.value = "Group settings saved."
                onSuccess()
            }.onFailure { e ->
                _feedbackMessage.value = e.localizedMessage ?: "Failed to update settings."
            }
        }
    }

    fun recordContribution(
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
        onSuccess: () -> Unit = {}
    ) {
        val group = dashboardState.value.group ?: return
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.recordContribution(
                group = group,
                member = member,
                amountCents = amountCents,
                originalCurrency = originalCurrency,
                originalAmountCents = originalAmountCents,
                exchangeRate = exchangeRate,
                paymentMethod = paymentMethod,
                referenceNumber = referenceNumber,
                notes = notes,
                transactionTimeMillis = transactionTimeMillis,
                clientRequestId = clientRequestId,
                isOnline = isOnline.value
            )
            _isSubmitting.value = false
            result.onSuccess {
                _feedbackMessage.value = if (isOnline.value) {
                    "Contribution recorded for ${member.name}."
                } else {
                    "Contribution queued offline and will sync automatically."
                }
                onSuccess()
            }.onFailure { e ->
                _feedbackMessage.value = e.localizedMessage ?: "Could not record contribution."
            }
        }
    }

    fun recordOrSubmitExpense(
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
        onSuccess: () -> Unit = {}
    ) {
        val group = dashboardState.value.group ?: return
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.recordOrSubmitExpense(
                group = group,
                title = title,
                category = category,
                amountCents = amountCents,
                originalCurrency = originalCurrency,
                originalAmountCents = originalAmountCents,
                exchangeRate = exchangeRate,
                description = description,
                receiptUri = receiptUri,
                allocationMode = allocationMode,
                allocations = allocations,
                transactionTimeMillis = transactionTimeMillis,
                clientRequestId = clientRequestId,
                isOnline = isOnline.value
            )
            _isSubmitting.value = false
            result.onSuccess { status ->
                _feedbackMessage.value = when {
                    status == TransactionStatus.PENDING_APPROVAL ->
                        "Expense \"$title\" submitted for admin approval."
                    isOnline.value ->
                        "Expense \"$title\" deducted from Group Wallet."
                    else ->
                        "Expense \"$title\" queued offline and will sync automatically."
                }
                onSuccess()
            }.onFailure { e ->
                _feedbackMessage.value = e.localizedMessage ?: "Could not save expense."
            }
        }
    }

    fun approvePendingExpense(tx: WalletTransaction) {
        val group = dashboardState.value.group ?: return
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.approvePendingExpense(group, tx)
            _isSubmitting.value = false
            result.onSuccess {
                _feedbackMessage.value = "Approved \"${tx.title}\"."
            }.onFailure { e ->
                _feedbackMessage.value = e.localizedMessage ?: "Approval failed."
            }
        }
    }

    fun editTransaction(
        existingTx: WalletTransaction,
        newTitle: String,
        newAmountCents: Long,
        newNotes: String,
        newCategory: ExpenseCategory,
        newAllocations: Map<String, Long>,
        newAllocationMode: AllocationMode,
        onSuccess: () -> Unit = {}
    ) {
        val group = dashboardState.value.group ?: return
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.editTransaction(
                group = group,
                existingTx = existingTx,
                newTitle = newTitle,
                newAmountCents = newAmountCents,
                newNotes = newNotes,
                newCategory = newCategory,
                newAllocations = newAllocations,
                newAllocationMode = newAllocationMode
            )
            _isSubmitting.value = false
            result.onSuccess {
                _feedbackMessage.value = "Transaction updated with audit record."
                onSuccess()
            }.onFailure { e ->
                _feedbackMessage.value = e.localizedMessage ?: "Failed to update transaction."
            }
        }
    }

    fun cancelTransaction(existingTx: WalletTransaction, reason: String, onSuccess: () -> Unit = {}) {
        val group = dashboardState.value.group ?: return
        if (_isSubmitting.value) return
        viewModelScope.launch {
            _isSubmitting.value = true
            val result = repository.cancelTransaction(group, existingTx, reason)
            _isSubmitting.value = false
            result.onSuccess {
                _feedbackMessage.value = "Transaction cancelled and audit trail recorded."
                onSuccess()
            }.onFailure { e ->
                _feedbackMessage.value = e.localizedMessage ?: "Failed to cancel transaction."
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        connectivityObserver.release()
    }

    private companion object {
        const val TAG = "WalletVM"
    }
}
