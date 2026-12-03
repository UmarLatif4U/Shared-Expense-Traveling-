package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.AllocationMode
import com.example.domain.ExpenseCategory
import com.example.domain.GroupMember
import com.example.domain.MoneyUtils
import com.example.domain.PaymentMethod
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.domain.TripGroup
import com.example.domain.WalletAccountingEngine
import com.example.domain.WalletTransaction
import com.example.ui.components.TransactionRowCard
import com.example.ui.components.moneyInColor
import com.example.ui.components.moneyOutColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.ActiveGroupDashboardState
import com.example.ui.viewmodel.LedgerFilterState
import com.example.ui.viewmodel.WalletViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LedgerScreen(
    state: ActiveGroupDashboardState,
    filters: LedgerFilterState,
    isSubmitting: Boolean,
    viewModel: WalletViewModel,
    onInspectTransaction: (WalletTransaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val group = state.group ?: return
    var showMemberMenu by remember { mutableStateOf(false) }
    var showCategoryMenu by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Transaction Ledger", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "${state.filteredLedger.size} entries · Reconciled Balance: ${MoneyUtils.formatCents(state.walletSummary.walletBalanceCents, group.baseCurrency)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (filters != LedgerFilterState()) {
                        TextButton(onClick = { viewModel.clearFilters() }) {
                            Text("Reset")
                        }
                    }
                }
            }

            // Search Bar
            item {
                OutlinedTextField(
                    value = filters.searchQuery,
                    onValueChange = { q -> viewModel.updateFilters { it.copy(searchQuery = q) } },
                    placeholder = { Text("Search description, member, ID, reference...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (filters.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.updateFilters { it.copy(searchQuery = "") } }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ledger_search_input")
                )
            }

            // Filter Chips Row (Type, Date, Category, Member)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = filters.typeFilter == TransactionType.CONTRIBUTION,
                        onClick = {
                            viewModel.updateFilters {
                                it.copy(typeFilter = if (it.typeFilter == TransactionType.CONTRIBUTION) null else TransactionType.CONTRIBUTION)
                            }
                        },
                        label = { Text("Money In") }
                    )
                    FilterChip(
                        selected = filters.typeFilter == TransactionType.EXPENSE,
                        onClick = {
                            viewModel.updateFilters {
                                it.copy(typeFilter = if (it.typeFilter == TransactionType.EXPENSE) null else TransactionType.EXPENSE)
                            }
                        },
                        label = { Text("Money Out") }
                    )
                    FilterChip(
                        selected = filters.dateRangeDays == 7,
                        onClick = {
                            viewModel.updateFilters {
                                it.copy(dateRangeDays = if (it.dateRangeDays == 7) null else 7)
                            }
                        },
                        label = { Text("Last 7 Days") }
                    )
                    Box {
                        FilterChip(
                            selected = filters.categoryFilter != null,
                            onClick = { showCategoryMenu = true },
                            label = { Text(filters.categoryFilter?.label ?: "Category") }
                        )
                        DropdownMenu(expanded = showCategoryMenu, onDismissRequest = { showCategoryMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("All Categories") },
                                onClick = {
                                    viewModel.updateFilters { it.copy(categoryFilter = null) }
                                    showCategoryMenu = false
                                }
                            )
                            ExpenseCategory.entries.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat.label) },
                                    onClick = {
                                        viewModel.updateFilters { it.copy(categoryFilter = cat) }
                                        showCategoryMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Box {
                        val selectedMemberName = state.members.firstOrNull { it.id == filters.memberIdFilter }?.name
                        FilterChip(
                            selected = filters.memberIdFilter != null,
                            onClick = { showMemberMenu = true },
                            label = { Text(selectedMemberName ?: "Member") }
                        )
                        DropdownMenu(expanded = showMemberMenu, onDismissRequest = { showMemberMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("All Members") },
                                onClick = {
                                    viewModel.updateFilters { it.copy(memberIdFilter = null) }
                                    showMemberMenu = false
                                }
                            )
                            state.members.forEach { m ->
                                DropdownMenuItem(
                                    text = { Text(m.name) },
                                    onClick = {
                                        viewModel.updateFilters { it.copy(memberIdFilter = m.id) }
                                        showMemberMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (state.filteredLedger.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("No matching transactions", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Try adjusting filters or record a new transaction.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(state.filteredLedger, key = { it.transaction.id }) { entry ->
                    TransactionRowCard(
                        entry = entry,
                        currencyCode = group.baseCurrency,
                        showRunningBalance = true,
                        onClick = { onInspectTransaction(entry.transaction) }
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionDetailDialog(
    tx: WalletTransaction,
    group: TripGroup,
    members: List<GroupMember>,
    isAdmin: Boolean,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onApprove: () -> Unit,
    onEdit: (
        newTitle: String,
        newAmountCents: Long,
        newNotes: String,
        newCategory: ExpenseCategory,
        newAllocations: Map<String, Long>,
        newMode: AllocationMode
    ) -> Unit,
    onCancelTransaction: (reason: String) -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy · hh:mm a", Locale.US) }
    val txType = TransactionType.fromRaw(tx.type)
    val txStatus = TransactionStatus.fromRaw(tx.status)
    val memberMap = remember(members) { members.associateBy { it.id } }

    var isEditing by remember { mutableStateOf(false) }
    var editTitle by remember { mutableStateOf(tx.title) }
    var editAmount by remember { mutableStateOf(MoneyUtils.centsToDecimalString(tx.amountCents)) }
    var editNotes by remember { mutableStateOf(tx.notes) }
    var editCategory by remember { mutableStateOf(ExpenseCategory.fromRaw(tx.category)) }
    var cancelReason by remember { mutableStateOf("") }
    var showCancelConfirm by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (isEditing) "Edit Transaction" else tx.title)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isEditing) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text("Amount:", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = MoneyUtils.formatCents(
                                        if (txType == TransactionType.CONTRIBUTION) tx.amountCents else -tx.amountCents,
                                        group.baseCurrency,
                                        includeSign = true
                                    ),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = if (txType == TransactionType.CONTRIBUTION) moneyInColor() else moneyOutColor()
                                )
                            }
                            if (!tx.originalCurrency.equals(group.baseCurrency, ignoreCase = true)) {
                                Text(
                                    text = "Original: ${MoneyUtils.formatCents(tx.originalAmountCents, tx.originalCurrency)} (Rate: ${tx.exchangeRate})",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Text("Type: ${txType.label} · Status: ${txStatus.label}", style = MaterialTheme.typography.bodyMedium)
                            Text("Category: ${ExpenseCategory.fromRaw(tx.category).label}", style = MaterialTheme.typography.bodyMedium)
                            Text("Method: ${PaymentMethod.fromRaw(tx.paymentMethod).label}", style = MaterialTheme.typography.bodyMedium)
                            Text("Date: ${dateFormat.format(Date(tx.transactionTimeMillis))}", style = MaterialTheme.typography.bodyMedium)
                            Text("Tx ID: ${tx.id}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (tx.referenceNumber.isNotBlank()) {
                                Text("Ref #: ${tx.referenceNumber}", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (tx.notes.isNotBlank()) {
                                Text("Notes: ${tx.notes}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    if (tx.receiptUri.isNotBlank()) {
                        AsyncImage(
                            model = Uri.parse(tx.receiptUri),
                            contentDescription = "Attached receipt",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }

                    if (txType == TransactionType.EXPENSE && tx.allocations.isNotEmpty()) {
                        Text("Beneficiary Allocations", style = MaterialTheme.typography.titleMedium)
                        tx.allocations.forEach { (mId, share) ->
                            val mName = memberMap[mId]?.name ?: mId
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text(mName, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    MoneyUtils.formatCents(share, group.baseCurrency),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }

                    if (showCancelConfirm) {
                        HorizontalDivider()
                        OutlinedTextField(
                            value = cancelReason,
                            onValueChange = { cancelReason = it },
                            label = { Text("Cancellation Reason (Audit Log)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onCancelTransaction(cancelReason) },
                            enabled = !isSubmitting,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Confirm Cancel Transaction")
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it; errorMsg = null },
                        label = { Text("Title *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editAmount,
                        onValueChange = { editAmount = it; errorMsg = null },
                        label = { Text("Amount (${group.baseCurrency}) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (txType == TransactionType.EXPENSE) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ExpenseCategory.expenseCategories.forEach { cat ->
                                FilterChip(
                                    selected = editCategory == cat,
                                    onClick = { editCategory = cat },
                                    label = { Text(cat.label) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = editNotes,
                        onValueChange = { editNotes = it },
                        label = { Text("Notes") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorMsg != null) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            if (isEditing) {
                Button(
                    enabled = !isSubmitting,
                    onClick = {
                        val cents = MoneyUtils.parseAmountToCents(editAmount)
                        when {
                            editTitle.trim().isEmpty() -> errorMsg = "Title cannot be empty."
                            cents == null || cents <= 0L -> errorMsg = "Enter a valid positive amount."
                            else -> {
                                val updatedAllocs = if (txType == TransactionType.EXPENSE) {
                                    val ids = tx.allocations.keys.toList().ifEmpty {
                                        members.filter { it.active }.map { it.id }
                                    }
                                    WalletAccountingEngine.allocateEqually(cents, ids)
                                } else emptyMap()
                                onEdit(
                                    editTitle.trim(),
                                    cents,
                                    editNotes.trim(),
                                    editCategory,
                                    updatedAllocs,
                                    if (txType == TransactionType.EXPENSE) AllocationMode.SELECTED else AllocationMode.EVERYONE
                                )
                            }
                        }
                    }
                ) {
                    Text(if (isSubmitting) "Saving..." else "Save & Log Audit")
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isAdmin && txStatus == TransactionStatus.PENDING_APPROVAL) {
                        Button(onClick = onApprove, enabled = !isSubmitting) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Approve")
                        }
                    }
                    if (isAdmin && txStatus != TransactionStatus.CANCELLED) {
                        IconButton(onClick = { isEditing = true }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit transaction")
                        }
                        IconButton(onClick = { showCancelConfirm = !showCancelConfirm }) {
                            Icon(Icons.Default.Cancel, contentDescription = "Cancel transaction", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        },
        dismissButton = {
            if (isEditing) {
                TextButton(onClick = { isEditing = false }) { Text("Cancel Edit") }
            }
        }
    )
}
