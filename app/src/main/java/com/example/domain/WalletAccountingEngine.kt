package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class WalletStateSnapshot(
    val balanceCents: Long,
    val totalContributionsCents: Long,
    val totalExpensesCents: Long
)

object WalletAccountingEngine {

    /**
     * Computes authoritative common wallet balances from the chronological transaction log.
     * Rule 1: Wallet balance = Total Contributions - Total Expenses (for COMPLETED transactions).
     * Pending and cancelled transactions never alter the live wallet balance.
     */
    fun computeWalletSummary(
        transactions: List<WalletTransaction>,
        activeMemberCount: Int,
        lowBalanceThresholdCents: Long
    ): WalletSummary {
        var totalContributions = 0L
        var totalExpenses = 0L
        var pendingExpenses = 0L

        for (tx in transactions) {
            val status = TransactionStatus.fromRaw(tx.status)
            val type = TransactionType.fromRaw(tx.type)
            when {
                status == TransactionStatus.COMPLETED && type == TransactionType.CONTRIBUTION -> {
                    totalContributions += tx.amountCents
                }
                status == TransactionStatus.COMPLETED && type == TransactionType.EXPENSE -> {
                    totalExpenses += tx.amountCents
                }
                status == TransactionStatus.PENDING_APPROVAL && type == TransactionType.EXPENSE -> {
                    pendingExpenses += tx.amountCents
                }
            }
        }

        val balance = totalContributions - totalExpenses
        return WalletSummary(
            totalContributionsCents = totalContributions,
            totalExpensesCents = totalExpenses,
            walletBalanceCents = balance,
            pendingExpensesCents = pendingExpenses,
            activeMemberCount = activeMemberCount,
            isLowBalance = balance <= lowBalanceThresholdCents
        )
    }

    /**
     * Builds a chronological running-balance ledger starting from Opening Balance = 0.
     * Ensures the running balance reconciles 100% with every contribution and expense.
     */
    fun buildChronologicalLedger(
        transactions: List<WalletTransaction>,
        includePending: Boolean = false,
        includeCancelled: Boolean = false
    ): List<LedgerEntry> {
        val sorted = transactions.sortedWith(
            compareBy<WalletTransaction>(
                { it.transactionTimeMillis },
                { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE },
                { it.id }
            )
        )

        var runningBalance = 0L
        val entries = mutableListOf<LedgerEntry>()

        for (tx in sorted) {
            val status = TransactionStatus.fromRaw(tx.status)
            if (status == TransactionStatus.PENDING_APPROVAL && !includePending) continue
            if (status == TransactionStatus.CANCELLED && !includeCancelled) continue

            val type = TransactionType.fromRaw(tx.type)
            val moneyIn = if (status == TransactionStatus.COMPLETED && type == TransactionType.CONTRIBUTION) {
                tx.amountCents
            } else 0L
            val moneyOut = if (status == TransactionStatus.COMPLETED && type == TransactionType.EXPENSE) {
                tx.amountCents
            } else 0L

            runningBalance += moneyIn
            runningBalance -= moneyOut

            entries.add(
                LedgerEntry(
                    transaction = tx,
                    moneyInCents = moneyIn,
                    moneyOutCents = moneyOut,
                    runningBalanceCents = runningBalance
                )
            )
        }
        return entries
    }

    /**
     * Distributes totalCents equally across memberIds using exact integer minor units.
     * Any remainder cents are distributed deterministically 1 cent at a time so sum == totalCents.
     */
    fun allocateEqually(totalCents: Long, memberIds: List<String>): Map<String, Long> {
        val uniqueIds = memberIds.distinct().filter { it.isNotBlank() }
        if (uniqueIds.isEmpty() || totalCents <= 0L) return emptyMap()
        val count = uniqueIds.size.toLong()
        val baseShare = totalCents / count
        val remainder = (totalCents % count).toInt()
        val result = LinkedHashMap<String, Long>(uniqueIds.size)
        uniqueIds.forEachIndexed { index, memberId ->
            result[memberId] = baseShare + if (index < remainder) 1L else 0L
        }
        return result
    }

    /**
     * Distributes totalCents using BigDecimal percentages (must sum to 100.00%).
     * Uses largest-remainder distribution so allocated cents ALWAYS sum exactly to totalCents.
     */
    fun allocateByPercentages(
        totalCents: Long,
        percentagesByMember: Map<String, BigDecimal>
    ): Result<Map<String, Long>> {
        if (totalCents <= 0L) {
            return Result.failure(IllegalArgumentException("Expense amount must be greater than zero."))
        }
        if (percentagesByMember.isEmpty()) {
            return Result.failure(IllegalArgumentException("Select at least one beneficiary."))
        }
        for ((_, pct) in percentagesByMember) {
            if (pct < BigDecimal.ZERO) {
                return Result.failure(IllegalArgumentException("Percentages cannot be negative."))
            }
        }
        val totalPct = percentagesByMember.values.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
        if (totalPct.compareTo(BigDecimal("100")) != 0) {
            return Result.failure(
                IllegalArgumentException(
                    "Allocation percentages must equal 100% (currently ${totalPct.stripTrailingZeros().toPlainString()}%)."
                )
            )
        }

        val hundred = BigDecimal("100")
        val totalBd = BigDecimal.valueOf(totalCents)
        data class AllocationDraft(val memberId: String, val floorCents: Long, val remainder: BigDecimal)

        val drafts = percentagesByMember.entries.map { (memberId, pct) ->
            val exact = totalBd.multiply(pct).divide(hundred, 6, RoundingMode.HALF_UP)
            val floor = exact.setScale(0, RoundingMode.DOWN).longValueExact()
            val rem = exact.subtract(BigDecimal.valueOf(floor))
            AllocationDraft(memberId, floor, rem)
        }

        val assignedSum = drafts.sumOf { it.floorCents }
        var leftoverCents = (totalCents - assignedSum).toInt()

        val sortedForRemainder = drafts.sortedByDescending { it.remainder }
        val bonusSet = mutableMapOf<String, Long>()
        for (draft in sortedForRemainder) {
            if (leftoverCents <= 0) break
            bonusSet[draft.memberId] = (bonusSet[draft.memberId] ?: 0L) + 1L
            leftoverCents--
        }

        val result = LinkedHashMap<String, Long>(drafts.size)
        for (draft in drafts) {
            result[draft.memberId] = draft.floorCents + (bonusSet[draft.memberId] ?: 0L)
        }
        return Result.success(result)
    }

    fun validateCustomAmounts(
        totalCents: Long,
        amountsByMember: Map<String, Long>
    ): AccountingValidationResult {
        if (totalCents <= 0L) {
            return AccountingValidationResult.Invalid("Expense amount must be greater than zero.")
        }
        if (amountsByMember.isEmpty()) {
            return AccountingValidationResult.Invalid("Select at least one beneficiary.")
        }
        if (amountsByMember.values.any { it < 0L }) {
            return AccountingValidationResult.Invalid("Member allocation amounts cannot be negative.")
        }
        val sum = amountsByMember.values.sum()
        if (sum != totalCents) {
            return AccountingValidationResult.Invalid(
                "Allocated total (${MoneyUtils.centsToDecimalString(sum)}) must equal expense amount (${MoneyUtils.centsToDecimalString(totalCents)})."
            )
        }
        return AccountingValidationResult.Valid
    }

    fun validateContribution(
        amountCents: Long,
        member: GroupMember?
    ): AccountingValidationResult {
        if (member == null || member.id.isBlank()) {
            return AccountingValidationResult.Invalid("Please select a member.")
        }
        if (!member.active) {
            return AccountingValidationResult.Invalid("${member.name} is currently inactive.")
        }
        if (amountCents <= 0L) {
            return AccountingValidationResult.Invalid("Contribution amount must be greater than zero.")
        }
        return AccountingValidationResult.Valid
    }

    fun validateExpense(
        title: String,
        amountCents: Long,
        currentBalanceCents: Long,
        overdraftEnabled: Boolean,
        allocations: Map<String, Long>,
        currencyCode: String
    ): AccountingValidationResult {
        if (title.trim().isEmpty()) {
            return AccountingValidationResult.Invalid("Please enter an expense title.")
        }
        if (amountCents <= 0L) {
            return AccountingValidationResult.Invalid("Expense amount must be greater than zero.")
        }
        if (!overdraftEnabled && amountCents > currentBalanceCents) {
            val available = MoneyUtils.formatCents(currentBalanceCents, currencyCode)
            val requested = MoneyUtils.formatCents(amountCents, currencyCode)
            return AccountingValidationResult.Invalid(
                "Insufficient wallet balance ($available available, $requested requested). Enable overdraft in settings or recharge the wallet."
            )
        }
        return validateCustomAmounts(amountCents, allocations)
    }

    /**
     * Pure state transition function for applying a COMPLETED transaction onto group totals.
     * Used in unit tests and mirrored directly inside Firestore atomic transactions.
     */
    fun applyCompletedTransaction(
        state: WalletStateSnapshot,
        tx: WalletTransaction,
        overdraftEnabled: Boolean,
        currencyCode: String = "USD"
    ): Result<WalletStateSnapshot> {
        if (tx.amountCents <= 0L) {
            return Result.failure(IllegalArgumentException("Transaction amount must be positive."))
        }
        val status = TransactionStatus.fromRaw(tx.status)
        if (status != TransactionStatus.COMPLETED) {
            return Result.success(state)
        }
        return when (TransactionType.fromRaw(tx.type)) {
            TransactionType.CONTRIBUTION -> {
                val newContrib = state.totalContributionsCents + tx.amountCents
                val newBalance = newContrib - state.totalExpensesCents
                Result.success(
                    WalletStateSnapshot(
                        balanceCents = newBalance,
                        totalContributionsCents = newContrib,
                        totalExpensesCents = state.totalExpensesCents
                    )
                )
            }
            TransactionType.EXPENSE -> {
                val allocValidation = validateCustomAmounts(tx.amountCents, tx.allocations)
                if (allocValidation is AccountingValidationResult.Invalid) {
                    return Result.failure(IllegalArgumentException(allocValidation.reason))
                }
                if (!overdraftEnabled && tx.amountCents > state.balanceCents) {
                    return Result.failure(
                        IllegalStateException(
                            "Insufficient wallet balance (${MoneyUtils.formatCents(state.balanceCents, currencyCode)} available)."
                        )
                    )
                }
                val newExpenses = state.totalExpensesCents + tx.amountCents
                val newBalance = state.totalContributionsCents - newExpenses
                Result.success(
                    WalletStateSnapshot(
                        balanceCents = newBalance,
                        totalContributionsCents = state.totalContributionsCents,
                        totalExpensesCents = newExpenses
                    )
                )
            }
        }
    }

    /**
     * Pure state transition for reversing a previously COMPLETED transaction (on cancel/edit).
     */
    fun reverseCompletedTransaction(
        state: WalletStateSnapshot,
        tx: WalletTransaction
    ): WalletStateSnapshot {
        if (TransactionStatus.fromRaw(tx.status) != TransactionStatus.COMPLETED) {
            return state
        }
        return when (TransactionType.fromRaw(tx.type)) {
            TransactionType.CONTRIBUTION -> {
                val newContrib = (state.totalContributionsCents - tx.amountCents).coerceAtLeast(0L)
                WalletStateSnapshot(
                    balanceCents = newContrib - state.totalExpensesCents,
                    totalContributionsCents = newContrib,
                    totalExpensesCents = state.totalExpensesCents
                )
            }
            TransactionType.EXPENSE -> {
                val newExpenses = (state.totalExpensesCents - tx.amountCents).coerceAtLeast(0L)
                WalletStateSnapshot(
                    balanceCents = state.totalContributionsCents - newExpenses,
                    totalContributionsCents = state.totalContributionsCents,
                    totalExpensesCents = newExpenses
                )
            }
        }
    }

    fun buildMemberReports(
        members: List<GroupMember>,
        transactions: List<WalletTransaction>
    ): List<MemberReport> {
        val completed = transactions.filter {
            TransactionStatus.fromRaw(it.status) == TransactionStatus.COMPLETED
        }
        return members.map { member ->
            val memberContribs = completed
                .filter {
                    TransactionType.fromRaw(it.type) == TransactionType.CONTRIBUTION &&
                        it.memberId == member.id
                }
                .sortedByDescending { it.transactionTimeMillis }

            val memberExpenses = completed
                .filter {
                    TransactionType.fromRaw(it.type) == TransactionType.EXPENSE &&
                        it.allocations.containsKey(member.id)
                }
                .sortedByDescending { it.transactionTimeMillis }
                .map { tx -> tx to (tx.allocations[member.id] ?: 0L) }

            MemberReport(
                member = member,
                totalContributedCents = memberContribs.sumOf { it.amountCents },
                contributionCount = memberContribs.size,
                totalAllocatedExpensesCents = memberExpenses.sumOf { it.second },
                expenseParticipationCount = memberExpenses.size,
                contributions = memberContribs,
                expenseParticipations = memberExpenses
            )
        }
    }

    fun buildCategorySummaries(transactions: List<WalletTransaction>): List<CategorySummary> {
        val completedExpenses = transactions.filter {
            TransactionStatus.fromRaw(it.status) == TransactionStatus.COMPLETED &&
                TransactionType.fromRaw(it.type) == TransactionType.EXPENSE
        }
        val grandTotal = completedExpenses.sumOf { it.amountCents }
        if (grandTotal <= 0L) return emptyList()

        val grandTotalBd = BigDecimal.valueOf(grandTotal)
        val hundred = BigDecimal("100")

        return completedExpenses
            .groupBy { ExpenseCategory.fromRaw(it.category) }
            .map { (category, list) ->
                val catTotal = list.sumOf { it.amountCents }
                val share = BigDecimal.valueOf(catTotal)
                    .multiply(hundred)
                    .divide(grandTotalBd, 1, RoundingMode.HALF_UP)
                CategorySummary(
                    category = category,
                    totalCents = catTotal,
                    transactionCount = list.size,
                    sharePercent = share
                )
            }
            .sortedByDescending { it.totalCents }
    }

    fun buildDailyExpenseSummaries(transactions: List<WalletTransaction>): List<DailyExpenseSummary> {
        val completedExpenses = transactions.filter {
            TransactionStatus.fromRaw(it.status) == TransactionStatus.COMPLETED &&
                TransactionType.fromRaw(it.type) == TransactionType.EXPENSE
        }
        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return completedExpenses
            .groupBy { tx ->
                val millis = tx.transactionTimeMillis.takeIf { it > 0L }
                    ?: tx.createdAt?.toDate()?.time
                    ?: 0L
                dayFormat.format(Date(millis))
            }
            .map { (key, list) ->
                val minMillis = list.minOf {
                    it.transactionTimeMillis.takeIf { t -> t > 0L } ?: (it.createdAt?.toDate()?.time ?: 0L)
                }
                DailyExpenseSummary(
                    dateKey = key,
                    dateMillis = minMillis,
                    totalCents = list.sumOf { it.amountCents },
                    transactionCount = list.size
                )
            }
            .sortedByDescending { it.dateKey }
    }
}
