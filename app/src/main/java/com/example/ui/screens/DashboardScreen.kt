package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.LedgerEntry
import com.example.domain.MoneyUtils
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.domain.TripGroup
import com.example.domain.WalletTransaction
import com.example.ui.components.CreateGroupDialog
import com.example.ui.components.HeroWalletCard
import com.example.ui.components.JoinGroupDialog
import com.example.ui.components.LowBalanceBanner
import com.example.ui.components.SyncStatusChip
import com.example.ui.components.TransactionRowCard
import com.example.ui.components.moneyInColor
import com.example.ui.components.moneyOutColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.ActiveGroupDashboardState
import com.example.ui.viewmodel.WalletViewModel

@Composable
fun DashboardScreen(
    state: ActiveGroupDashboardState,
    allGroups: List<TripGroup>,
    userDisplayName: String,
    isSubmitting: Boolean,
    viewModel: WalletViewModel,
    onAddMoneyClick: () -> Unit,
    onAddExpenseClick: () -> Unit,
    onViewAllTransactionsClick: () -> Unit,
    onTransactionClick: (WalletTransaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val group = state.group ?: return
    var showGroupMenu by remember { mutableStateOf(false) }
    var showCreateGroup by remember { mutableStateOf(false) }
    var showJoinGroup by remember { mutableStateOf(false) }

    val canAddMoney = state.isAdmin || group.membersCanAddContribution
    val canAddExpense = state.isAdmin || group.membersCanSubmitExpense

    val pendingApprovals = remember(state.transactions) {
        state.transactions.filter {
            TransactionStatus.fromRaw(it.status) == TransactionStatus.PENDING_APPROVAL
        }
    }

    val latestContributions = remember(state.transactions) {
        state.transactions.filter {
            TransactionStatus.fromRaw(it.status) == TransactionStatus.COMPLETED &&
                TransactionType.fromRaw(it.type) == TransactionType.CONTRIBUTION
        }.take(3)
    }

    val latestExpenses = remember(state.transactions) {
        state.transactions.filter {
            TransactionStatus.fromRaw(it.status) == TransactionStatus.COMPLETED &&
                TransactionType.fromRaw(it.type) == TransactionType.EXPENSE
        }.take(3)
    }

    val recentLedgerEntries = remember(state.fullLedger) {
        state.fullLedger.asReversed().take(6)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Header with Group Switcher & Sync Status
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Surface(
                            onClick = { showGroupMenu = true },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.testTag("group_switcher_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (state.isAdmin) "Admin" else "Member",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = group.baseCurrency,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Icon(
                                    imageVector = Icons.Default.ExpandMore,
                                    contentDescription = "Switch group",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showGroupMenu,
                            onDismissRequest = { showGroupMenu = false }
                        ) {
                            allGroups.forEach { g ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${g.name} (${g.baseCurrency})",
                                            fontWeight = if (g.id == group.id) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        viewModel.selectGroup(g.id)
                                        showGroupMenu = false
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Create New Group") },
                                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                                onClick = {
                                    showGroupMenu = false
                                    showCreateGroup = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Join with Invite Code") },
                                leadingIcon = { Icon(Icons.Default.GroupAdd, contentDescription = null) },
                                onClick = {
                                    showGroupMenu = false
                                    showJoinGroup = true
                                }
                            )
                        }
                    }

                    SyncStatusChip(
                        isOnline = state.isOnline,
                        hasPendingWrites = state.hasPendingWrites,
                        fromCache = state.fromCache
                    )
                }
            }

            // Prominent Common Wallet Card
            item {
                HeroWalletCard(
                    group = group,
                    summary = state.walletSummary,
                    canAddMoney = canAddMoney,
                    canAddExpense = canAddExpense,
                    onAddMoneyClick = onAddMoneyClick,
                    onAddExpenseClick = onAddExpenseClick
                )
            }

            // Low Wallet Balance Notification
            if (state.walletSummary.isLowBalance) {
                item {
                    LowBalanceBanner(
                        balanceCents = state.walletSummary.walletBalanceCents,
                        thresholdCents = group.lowBalanceThresholdCents,
                        currencyCode = group.baseCurrency,
                        canRecharge = canAddMoney,
                        onRechargeClick = onAddMoneyClick
                    )
                }
            }

            // Pending Approvals Queue (for Admin) or Info Banner (for Member)
            if (pendingApprovals.isNotEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PendingActions,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                                Text(
                                    text = "Pending Expense Approvals (${pendingApprovals.size})",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            pendingApprovals.forEach { tx ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tx.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = MoneyUtils.formatCents(tx.amountCents, group.baseCurrency),
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontFamily = JetBrainsMonoFontFamily
                                                ),
                                                color = moneyOutColor()
                                            )
                                        }
                                        if (state.isAdmin) {
                                            Button(
                                                onClick = { viewModel.approvePendingExpense(tx) },
                                                enabled = !isSubmitting,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.testTag("approve_tx_${tx.id}")
                                            ) {
                                                Icon(Icons.Default.Check, contentDescription = "Approve", modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Approve")
                                            }
                                            OutlinedButton(
                                                onClick = { viewModel.cancelTransaction(tx, "Rejected by admin") },
                                                enabled = !isSubmitting,
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Reject", modifier = Modifier.size(16.dp))
                                            }
                                        } else {
                                            Text(
                                                text = "Awaiting Admin",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Latest Contributions & Latest Expenses Dual Cards
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MiniSummaryListCard(
                        title = "Latest Money In",
                        icon = Icons.Default.ArrowDownward,
                        tint = moneyInColor(),
                        items = latestContributions.map {
                            it.memberName to MoneyUtils.formatCents(it.amountCents, group.baseCurrency, includeSign = true)
                        },
                        emptyLabel = "No contributions yet",
                        modifier = Modifier.weight(1f)
                    )
                    MiniSummaryListCard(
                        title = "Latest Expenses",
                        icon = Icons.Default.ArrowUpward,
                        tint = moneyOutColor(),
                        items = latestExpenses.map {
                            it.title to MoneyUtils.formatCents(-it.amountCents, group.baseCurrency)
                        },
                        emptyLabel = "No expenses yet",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Recent Transactions Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Transactions",
                        style = MaterialTheme.typography.titleLarge
                    )
                    TextButton(
                        onClick = onViewAllTransactionsClick,
                        modifier = Modifier.testTag("view_all_transactions_button")
                    ) {
                        Text("Full Ledger")
                    }
                }
            }

            if (recentLedgerEntries.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Common wallet is ready",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Tap + ADD MONEY to record initial member contributions into the common wallet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(recentLedgerEntries, key = { it.transaction.id }) { entry ->
                    TransactionRowCard(
                        entry = entry,
                        currencyCode = group.baseCurrency,
                        showRunningBalance = true,
                        onClick = { onTransactionClick(entry.transaction) }
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showCreateGroup) {
        CreateGroupDialog(
            defaultAdminName = userDisplayName,
            isSubmitting = isSubmitting,
            onDismiss = { showCreateGroup = false },
            onCreate = { name, desc, cur, threshold, adminName ->
                val now = System.currentTimeMillis()
                viewModel.createGroup(
                    name = name,
                    description = desc,
                    baseCurrency = cur,
                    tripStartMillis = now,
                    tripEndMillis = now + 7L * 24L * 60L * 60L * 1000L,
                    lowBalanceThresholdCents = threshold,
                    adminMemberName = adminName,
                    onSuccess = { showCreateGroup = false }
                )
            }
        )
    }

    if (showJoinGroup) {
        JoinGroupDialog(
            defaultMemberName = userDisplayName,
            isSubmitting = isSubmitting,
            onDismiss = { showJoinGroup = false },
            onJoin = { code, name, phone ->
                viewModel.joinGroupByInviteCode(
                    code = code,
                    memberName = name,
                    phone = phone,
                    onSuccess = { showJoinGroup = false }
                )
            }
        )
    }
}

@Composable
private fun MiniSummaryListCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    items: List<Pair<String, String>>,
    emptyLabel: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (items.isEmpty()) {
                Text(
                    text = emptyLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                items.forEach { (label, amount) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = amount,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = tint
                        )
                    }
                }
            }
        }
    }
}
