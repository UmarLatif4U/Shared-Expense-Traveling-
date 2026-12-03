package com.example

import com.example.domain.AccountingValidationResult
import com.example.domain.AllocationMode
import com.example.domain.ExpenseCategory
import com.example.domain.GroupMember
import com.example.domain.MemberRole
import com.example.domain.MoneyUtils
import com.example.domain.PaymentMethod
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.domain.WalletAccountingEngine
import com.example.domain.WalletStateSnapshot
import com.example.domain.WalletTransaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class WalletAccountingEngineTest {

    private fun createMembers(count: Int): List<GroupMember> =
        (1..count).map { index ->
            GroupMember(
                id = "m$index",
                groupId = "g1",
                name = "Friend $index",
                role = if (index == 1) MemberRole.ADMIN.name else MemberRole.MEMBER.name,
                active = true
            )
        }

    private fun contributionTx(
        id: String,
        member: GroupMember,
        amountCents: Long,
        timeMillis: Long
    ) = WalletTransaction(
        id = id,
        groupId = "g1",
        type = TransactionType.CONTRIBUTION.name,
        status = TransactionStatus.COMPLETED.name,
        title = "Contribution from ${member.name}",
        category = ExpenseCategory.CONTRIBUTION.name,
        amountCents = amountCents,
        originalCurrency = "USD",
        originalAmountCents = amountCents,
        exchangeRate = "1.0",
        paymentMethod = PaymentMethod.CASH.name,
        memberId = member.id,
        memberName = member.name,
        transactionTimeMillis = timeMillis
    )

    private fun expenseTx(
        id: String,
        title: String,
        category: ExpenseCategory,
        amountCents: Long,
        allocations: Map<String, Long>,
        timeMillis: Long
    ) = WalletTransaction(
        id = id,
        groupId = "g1",
        type = TransactionType.EXPENSE.name,
        status = TransactionStatus.COMPLETED.name,
        title = title,
        category = category.name,
        amountCents = amountCents,
        originalCurrency = "USD",
        originalAmountCents = amountCents,
        exchangeRate = "1.0",
        paymentMethod = PaymentMethod.GROUP_WALLET.name,
        memberName = "Group Wallet",
        allocationMode = AllocationMode.SELECTED.name,
        allocations = allocations,
        transactionTimeMillis = timeMillis
    )

    @Test
    fun `complete trip scenarios 1 through 6 reconcile wallet balance, ledger, and member reports`() {
        val members = createMembers(10)
        var state = WalletStateSnapshot(0L, 0L, 0L)
        val recordedTxs = mutableListOf<WalletTransaction>()

        // Scenario 1: 10 members contribute $100 each => Expected wallet balance = $1,000
        members.forEachIndexed { idx, member ->
            val tx = contributionTx(
                id = "c_${idx + 1}",
                member = member,
                amountCents = 10_000L,
                timeMillis = 1_000L + idx
            )
            val result = WalletAccountingEngine.applyCompletedTransaction(state, tx, overdraftEnabled = false)
            assertTrue(result.isSuccess)
            state = result.getOrThrow()
            recordedTxs.add(tx)
        }
        assertEquals(100_000L, state.totalContributionsCents)
        assertEquals(0L, state.totalExpensesCents)
        assertEquals(100_000L, state.balanceCents) // $1,000.00

        // Scenario 2: Fuel expense = $200 shared by all 10 => Expected balance = $800
        val fuelAllocs = WalletAccountingEngine.allocateEqually(20_000L, members.map { it.id })
        assertEquals(20_000L, fuelAllocs.values.sum())
        val fuelTx = expenseTx("e_fuel", "Fuel", ExpenseCategory.FUEL, 20_000L, fuelAllocs, 2_000L)
        state = WalletAccountingEngine.applyCompletedTransaction(state, fuelTx, overdraftEnabled = false).getOrThrow()
        recordedTxs.add(fuelTx)
        assertEquals(80_000L, state.balanceCents) // $800.00

        // Scenario 3: Hotel expense = $300 shared by all 10 => Expected balance = $500
        val hotelAllocs = WalletAccountingEngine.allocateEqually(30_000L, members.map { it.id })
        val hotelTx = expenseTx("e_hotel", "Hotel", ExpenseCategory.ACCOMMODATION, 30_000L, hotelAllocs, 3_000L)
        state = WalletAccountingEngine.applyCompletedTransaction(state, hotelTx, overdraftEnabled = false).getOrThrow()
        recordedTxs.add(hotelTx)
        assertEquals(50_000L, state.balanceCents) // $500.00

        // Scenario 4: Dinner expense = $100 shared by only 4 members => Expected balance = $400
        val dinnerMembers = members.take(4).map { it.id }
        val dinnerAllocs = WalletAccountingEngine.allocateEqually(10_000L, dinnerMembers)
        assertEquals(4, dinnerAllocs.size)
        assertEquals(2_500L, dinnerAllocs["m1"])
        val dinnerTx = expenseTx("e_dinner", "Dinner", ExpenseCategory.FOOD, 10_000L, dinnerAllocs, 4_000L)
        state = WalletAccountingEngine.applyCompletedTransaction(state, dinnerTx, overdraftEnabled = false).getOrThrow()
        recordedTxs.add(dinnerTx)
        assertEquals(40_000L, state.balanceCents) // $400.00

        // Scenario 5: Additional contribution of $200 => Expected balance = $600
        val rechargeTx = contributionTx("c_recharge", members[1], 20_000L, 5_000L)
        state = WalletAccountingEngine.applyCompletedTransaction(state, rechargeTx, overdraftEnabled = false).getOrThrow()
        recordedTxs.add(rechargeTx)
        assertEquals(120_000L, state.totalContributionsCents)
        assertEquals(60_000L, state.totalExpensesCents)
        assertEquals(60_000L, state.balanceCents) // $600.00

        // Scenario 6: Attempt to spend $700 when balance is $600 => Rejected unless overdraft is enabled
        val bigAllocs = WalletAccountingEngine.allocateEqually(70_000L, members.map { it.id })
        val bigTx = expenseTx("e_big", "Boat Charter", ExpenseCategory.ENTERTAINMENT, 70_000L, bigAllocs, 6_000L)
        val rejected = WalletAccountingEngine.applyCompletedTransaction(state, bigTx, overdraftEnabled = false)
        assertTrue(rejected.isFailure)
        assertEquals(60_000L, state.balanceCents)

        // When overdraft IS explicitly enabled, the $700 transaction succeeds and balance becomes -$100
        val allowedWithOverdraft = WalletAccountingEngine.applyCompletedTransaction(state, bigTx, overdraftEnabled = true)
        assertTrue(allowedWithOverdraft.isSuccess)
        assertEquals(-10_000L, allowedWithOverdraft.getOrThrow().balanceCents)

        // Verify chronological ledger running balance reconciles with summary
        val ledger = WalletAccountingEngine.buildChronologicalLedger(recordedTxs)
        assertEquals(14, ledger.size)
        assertEquals(60_000L, ledger.last().runningBalanceCents)

        val summary = WalletAccountingEngine.computeWalletSummary(recordedTxs, 10, 10_000L)
        assertEquals(120_000L, summary.totalContributionsCents)
        assertEquals(60_000L, summary.totalExpensesCents)
        assertEquals(60_000L, summary.walletBalanceCents)

        // Verify individual member reports
        val reports = WalletAccountingEngine.buildMemberReports(members, recordedTxs)
        val friend1Report = reports.first { it.member.id == "m1" }
        val friend2Report = reports.first { it.member.id == "m2" }
        val friend5Report = reports.first { it.member.id == "m5" }

        // Friend 1: contributed $100, allocated $20 (fuel) + $30 (hotel) + $25 (dinner) = $75
        assertEquals(10_000L, friend1Report.totalContributedCents)
        assertEquals(7_500L, friend1Report.totalAllocatedExpensesCents)

        // Friend 2: contributed $100 + $200 = $300 (2 contributions), allocated $75
        assertEquals(30_000L, friend2Report.totalContributedCents)
        assertEquals(2, friend2Report.contributionCount)
        assertEquals(7_500L, friend2Report.totalAllocatedExpensesCents)

        // Friend 5: did NOT share dinner, so allocated $20 + $30 = $50
        assertEquals(5_000L, friend5Report.totalAllocatedExpensesCents)
        assertEquals(2, friend5Report.expenseParticipationCount)
    }

    @Test
    fun `equal and percentage allocations always sum exactly to expense amount without penny loss`() {
        val equalSplit = WalletAccountingEngine.allocateEqually(10_000L, listOf("a", "b", "c"))
        assertEquals(10_000L, equalSplit.values.sum())
        assertEquals(3334L, equalSplit["a"])
        assertEquals(3333L, equalSplit["b"])
        assertEquals(3333L, equalSplit["c"])

        val pctSplit = WalletAccountingEngine.allocateByPercentages(
            totalCents = 10_001L,
            percentagesByMember = mapOf(
                "a" to BigDecimal("33.34"),
                "b" to BigDecimal("33.33"),
                "c" to BigDecimal("33.33")
            )
        )
        assertTrue(pctSplit.isSuccess)
        assertEquals(10_001L, pctSplit.getOrThrow().values.sum())

        val badPct = WalletAccountingEngine.allocateByPercentages(
            totalCents = 10_000L,
            percentagesByMember = mapOf("a" to BigDecimal("50"), "b" to BigDecimal("40"))
        )
        assertTrue(badPct.isFailure)
    }

    @Test
    fun `custom allocation mismatch is rejected and currency conversion uses exact BigDecimal`() {
        val invalidCustom = WalletAccountingEngine.validateCustomAmounts(
            totalCents = 15_000L,
            amountsByMember = mapOf("a" to 5_000L, "b" to 9_000L)
        )
        assertTrue(invalidCustom is AccountingValidationResult.Invalid)

        val validCustom = WalletAccountingEngine.validateCustomAmounts(
            totalCents = 15_000L,
            amountsByMember = mapOf("a" to 5_000L, "b" to 10_000L)
        )
        assertTrue(validCustom is AccountingValidationResult.Valid)

        val rate = MoneyUtils.parseExchangeRate("1.085")!!
        val convertedCents = MoneyUtils.convertToBaseCents(10_000L, rate) // €100.00 * 1.085 = $108.50
        assertEquals(10_850L, convertedCents)
        assertEquals(12_550L, MoneyUtils.parseAmountToCents("125.50"))
        assertEquals(null, MoneyUtils.parseAmountToCents("12.345"))
    }

    @Test
    fun `cancelling a transaction reverses its effect accurately and preserves ledger history`() {
        val stateAfterContrib = WalletStateSnapshot(50_000L, 50_000L, 0L)
        val fuelTx = expenseTx("e1", "Fuel", ExpenseCategory.FUEL, 20_000L, mapOf("m1" to 20_000L), 1000L)
        val stateAfterExpense = WalletAccountingEngine.applyCompletedTransaction(
            stateAfterContrib, fuelTx, overdraftEnabled = false
        ).getOrThrow()
        assertEquals(30_000L, stateAfterExpense.balanceCents)

        val reversed = WalletAccountingEngine.reverseCompletedTransaction(stateAfterExpense, fuelTx)
        assertEquals(50_000L, reversed.balanceCents)
        assertEquals(0L, reversed.totalExpensesCents)
    }
}
