package com.example.domain

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.math.BigDecimal

enum class MemberRole(val label: String) {
    ADMIN("Admin"),
    MEMBER("Member");

    companion object {
        fun fromRaw(raw: String?): MemberRole =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEMBER
    }
}

enum class TransactionType(val label: String) {
    CONTRIBUTION("Contribution"),
    EXPENSE("Expense");

    companion object {
        fun fromRaw(raw: String?): TransactionType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: EXPENSE
    }
}

enum class TransactionStatus(val label: String) {
    COMPLETED("Completed"),
    PENDING_APPROVAL("Pending Approval"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): TransactionStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: COMPLETED
    }
}

enum class ExpenseCategory(val label: String) {
    FUEL("Fuel"),
    ACCOMMODATION("Accommodation"),
    FOOD("Food"),
    TRANSPORTATION("Transportation"),
    SHOPPING("Shopping"),
    ENTERTAINMENT("Entertainment"),
    TICKETS("Tickets"),
    MEDICAL("Medical"),
    OTHER("Other"),
    CONTRIBUTION("Contribution");

    companion object {
        val expenseCategories: List<ExpenseCategory> = listOf(
            FUEL,
            ACCOMMODATION,
            FOOD,
            TRANSPORTATION,
            SHOPPING,
            ENTERTAINMENT,
            TICKETS,
            MEDICAL,
            OTHER
        )

        fun fromRaw(raw: String?): ExpenseCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

enum class PaymentMethod(val label: String) {
    CASH("Cash"),
    BANK_TRANSFER("Bank transfer"),
    ONLINE_TRANSFER("Online transfer"),
    GROUP_WALLET("Group Wallet"),
    OTHER("Other");

    companion object {
        val contributionMethods: List<PaymentMethod> = listOf(
            CASH,
            BANK_TRANSFER,
            ONLINE_TRANSFER,
            OTHER
        )

        fun fromRaw(raw: String?): PaymentMethod =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

enum class AllocationMode(val label: String) {
    EVERYONE("Everyone"),
    SELECTED("Selected Members"),
    CUSTOM_AMOUNT("Custom Amounts"),
    CUSTOM_PERCENT("Custom Percentages");

    companion object {
        fun fromRaw(raw: String?): AllocationMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: EVERYONE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TripGroup(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val tripStartMillis: Long = 0L,
    val tripEndMillis: Long = 0L,
    val baseCurrency: String = "USD",
    val adminUid: String = "",
    val memberUids: List<String> = emptyList(),
    val inviteCode: String = "",
    val lastInviteCode: String = "",
    val balanceCents: Long = 0L,
    val totalContributionsCents: Long = 0L,
    val totalExpensesCents: Long = 0L,
    val lowBalanceThresholdCents: Long = 10000L,
    val overdraftEnabled: Boolean = false,
    val membersCanAddContribution: Boolean = true,
    val membersCanSubmitExpense: Boolean = true,
    val activeMemberCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GroupMember(
    @DocumentId val id: String = "",
    val groupId: String = "",
    val name: String = "",
    val phone: String = "",
    val linkedUid: String = "",
    val role: String = MemberRole.MEMBER.name,
    val active: Boolean = true,
    val memberUids: List<String> = emptyList(),
    val totalContributedCents: Long = 0L,
    val contributionCount: Long = 0L,
    val totalAllocatedExpenseCents: Long = 0L,
    val expenseCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WalletTransaction(
    @DocumentId val id: String = "",
    val groupId: String = "",
    val type: String = TransactionType.EXPENSE.name,
    val status: String = TransactionStatus.COMPLETED.name,
    val title: String = "",
    val category: String = ExpenseCategory.OTHER.name,
    val amountCents: Long = 0L,
    val originalCurrency: String = "USD",
    val originalAmountCents: Long = 0L,
    val exchangeRate: String = "1.0",
    val paymentMethod: String = PaymentMethod.GROUP_WALLET.name,
    val referenceNumber: String = "",
    val notes: String = "",
    val memberId: String = "",
    val memberName: String = "",
    val paidByLabel: String = "Group Wallet",
    val allocationMode: String = AllocationMode.EVERYONE.name,
    val allocations: Map<String, Long> = emptyMap(),
    val receiptUri: String = "",
    val transactionTimeMillis: Long = 0L,
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val clientRequestId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val groupId: String = "",
    val transactionId: String = "",
    val action: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val summary: String = "",
    val previousSnapshot: String = "",
    val newSnapshot: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class InviteEntry(
    @DocumentId val code: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val baseCurrency: String = "USD",
    val adminUid: String = "",
    val adminName: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class LedgerEntry(
    val transaction: WalletTransaction,
    val moneyInCents: Long,
    val moneyOutCents: Long,
    val runningBalanceCents: Long
)

data class WalletSummary(
    val totalContributionsCents: Long,
    val totalExpensesCents: Long,
    val walletBalanceCents: Long,
    val pendingExpensesCents: Long,
    val activeMemberCount: Int,
    val isLowBalance: Boolean
)

data class MemberReport(
    val member: GroupMember,
    val totalContributedCents: Long,
    val contributionCount: Int,
    val totalAllocatedExpensesCents: Long,
    val expenseParticipationCount: Int,
    val contributions: List<WalletTransaction>,
    val expenseParticipations: List<Pair<WalletTransaction, Long>>
)

data class CategorySummary(
    val category: ExpenseCategory,
    val totalCents: Long,
    val transactionCount: Int,
    val sharePercent: BigDecimal
)

data class DailyExpenseSummary(
    val dateKey: String,
    val dateMillis: Long,
    val totalCents: Long,
    val transactionCount: Int
)

sealed interface AccountingValidationResult {
    data object Valid : AccountingValidationResult
    data class Invalid(val reason: String) : AccountingValidationResult
}
