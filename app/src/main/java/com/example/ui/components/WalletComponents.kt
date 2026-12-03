package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ExpenseCategory
import com.example.domain.LedgerEntry
import com.example.domain.MoneyUtils
import com.example.domain.TransactionStatus
import com.example.domain.TransactionType
import com.example.domain.TripGroup
import com.example.domain.WalletSummary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MoneyInContainerDark
import com.example.ui.theme.MoneyInContainerLight
import com.example.ui.theme.MoneyInGreen
import com.example.ui.theme.MoneyInGreenDark
import com.example.ui.theme.MoneyOutContainerDark
import com.example.ui.theme.MoneyOutContainerLight
import com.example.ui.theme.MoneyOutRed
import com.example.ui.theme.MoneyOutRedDark
import com.example.ui.theme.WarningAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun moneyInColor(): Color = if (isSystemInDarkTheme()) MoneyInGreenDark else MoneyInGreen

@Composable
fun moneyOutColor(): Color = if (isSystemInDarkTheme()) MoneyOutRedDark else MoneyOutRed

@Composable
fun moneyInContainerColor(): Color = if (isSystemInDarkTheme()) MoneyInContainerDark else MoneyInContainerLight

@Composable
fun moneyOutContainerColor(): Color = if (isSystemInDarkTheme()) MoneyOutContainerDark else MoneyOutContainerLight

fun categoryIcon(category: ExpenseCategory): ImageVector = when (category) {
    ExpenseCategory.FUEL -> Icons.Default.LocalGasStation
    ExpenseCategory.ACCOMMODATION -> Icons.Default.Hotel
    ExpenseCategory.FOOD -> Icons.Default.Restaurant
    ExpenseCategory.TRANSPORTATION -> Icons.Default.DirectionsBus
    ExpenseCategory.SHOPPING -> Icons.Default.ShoppingBag
    ExpenseCategory.ENTERTAINMENT -> Icons.Default.Movie
    ExpenseCategory.TICKETS -> Icons.Default.ConfirmationNumber
    ExpenseCategory.MEDICAL -> Icons.Default.LocalHospital
    ExpenseCategory.CONTRIBUTION -> Icons.Default.ArrowDownward
    ExpenseCategory.OTHER -> Icons.AutoMirrored.Filled.ReceiptLong
}

@Composable
fun SyncStatusChip(
    isOnline: Boolean,
    hasPendingWrites: Boolean,
    fromCache: Boolean,
    modifier: Modifier = Modifier
) {
    val (label, icon, tint, bg) = when {
        !isOnline -> Quad(
            "Offline Mode",
            Icons.Default.CloudOff,
            WarningAmber,
            MaterialTheme.colorScheme.surfaceVariant
        )
        hasPendingWrites -> Quad(
            "Syncing...",
            Icons.Default.Sync,
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primaryContainer
        )
        fromCache -> Quad(
            "Cached",
            Icons.Default.CloudDone,
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.secondaryContainer
        )
        else -> Quad(
            "Synced",
            Icons.Default.CloudDone,
            moneyInColor(),
            moneyInContainerColor()
        )
    }
    Surface(
        modifier = modifier.testTag("sync_status_chip"),
        shape = RoundedCornerShape(999.dp),
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
fun HeroWalletCard(
    group: TripGroup,
    summary: WalletSummary,
    canAddMoney: Boolean,
    canAddExpense: Boolean,
    onAddMoneyClick: () -> Unit,
    onAddExpenseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }
    val tripDates = remember(group.tripStartMillis, group.tripEndMillis) {
        if (group.tripStartMillis > 0L && group.tripEndMillis > 0L) {
            "${dateFormat.format(Date(group.tripStartMillis))} – ${dateFormat.format(Date(group.tripEndMillis))}"
        } else {
            "Active Common Cashbook"
        }
    }

    val gradient = Brush.linearGradient(
        colors = listOf(
            Color(0xFF0A4D3E),
            Color(0xFF0E6E58),
            Color(0xFF14856B)
        )
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("hero_wallet_card"),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(gradient)
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = group.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = tripDates,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.16f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "${summary.activeMemberCount} Members",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                    }
                }

                Column {
                    Text(
                        text = "COMMON WALLET BALANCE",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f),
                        letterSpacing = 1.1.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = MoneyUtils.formatCents(summary.walletBalanceCents, group.baseCurrency),
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (summary.walletBalanceCents < 0L) Color(0xFFFFB4AB) else Color.White,
                        modifier = Modifier.testTag("wallet_balance_text")
                    )
                }

                // Contributions vs Expenses Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.18f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TOTAL CONTRIBUTIONS",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFA7F3D0)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = MoneyUtils.formatCents(summary.totalContributionsCents, group.baseCurrency),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = Color.White,
                            modifier = Modifier.testTag("total_contributions_text")
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(36.dp)
                            .background(Color.White.copy(alpha = 0.2f))
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TOTAL EXPENSES",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFECACA)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = MoneyUtils.formatCents(summary.totalExpensesCents, group.baseCurrency),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = Color.White,
                            modifier = Modifier.testTag("total_expenses_text")
                        )
                    }
                }

                // Prominent + ADD MONEY & - ADD EXPENSE Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onAddMoneyClick,
                        enabled = canAddMoney,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("add_money_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF34D399),
                            contentColor = Color(0xFF022C22)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ADD MONEY", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    Button(
                        onClick = onAddExpenseClick,
                        enabled = canAddExpense,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("add_expense_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFFB91C1C)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ADD EXPENSE", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun LowBalanceBanner(
    balanceCents: Long,
    thresholdCents: Long,
    currencyCode: String,
    canRecharge: Boolean,
    onRechargeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("low_balance_banner"),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFFFEF3C7),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF59E0B))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "Low wallet balance alert",
                tint = Color(0xFFB45309)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (balanceCents < 0L) "Wallet Overdrawn" else "Low Wallet Balance",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFF78350F)
                )
                Text(
                    text = "Balance (${MoneyUtils.formatCents(balanceCents, currencyCode)}) is below ${MoneyUtils.formatCents(thresholdCents, currencyCode)}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF92400E)
                )
            }
            if (canRecharge) {
                FilledTonalButton(
                    onClick = onRechargeClick,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color(0xFFD97706),
                        contentColor = Color.White
                    )
                ) {
                    Text("Recharge")
                }
            }
        }
    }
}

@Composable
fun TransactionRowCard(
    entry: LedgerEntry,
    currencyCode: String,
    showRunningBalance: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tx = entry.transaction
    val type = TransactionType.fromRaw(tx.type)
    val status = TransactionStatus.fromRaw(tx.status)
    val category = ExpenseCategory.fromRaw(tx.category)
    val dateFormat = remember { SimpleDateFormat("MMM dd · hh:mm a", Locale.US) }
    val dateLabel = remember(tx.transactionTimeMillis) {
        dateFormat.format(Date(tx.transactionTimeMillis.takeIf { it > 0L } ?: System.currentTimeMillis()))
    }

    val isIn = type == TransactionType.CONTRIBUTION
    val amountTint = when {
        status == TransactionStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
        isIn -> moneyInColor()
        else -> moneyOutColor()
    }
    val badgeBg = if (isIn) moneyInContainerColor() else moneyOutContainerColor()

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("tx_card_${tx.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isIn) Icons.Default.ArrowDownward else categoryIcon(category),
                    contentDescription = category.label,
                    tint = amountTint,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = tx.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (status != TransactionStatus.COMPLETED) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (status == TransactionStatus.PENDING_APPROVAL) {
                                Color(0xFFFEF3C7)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ) {
                            Text(
                                text = if (status == TransactionStatus.PENDING_APPROVAL) "PENDING" else "CANCELLED",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (status == TransactionStatus.PENDING_APPROVAL) {
                                    Color(0xFFB45309)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                val subtitle = buildString {
                    append(if (isIn) "From ${tx.memberName}" else "${category.label} · ${tx.allocations.size} shared")
                    append(" · ")
                    append(dateLabel)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                val signedAmount = if (isIn) tx.amountCents else -tx.amountCents
                Text(
                    text = MoneyUtils.formatCents(signedAmount, currencyCode, includeSign = true),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = amountTint
                )
                if (showRunningBalance && status == TransactionStatus.COMPLETED) {
                    Text(
                        text = "Bal ${MoneyUtils.formatCents(entry.runningBalanceCents, currencyCode)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurrencyDropdownField(
    selectedCurrency: String,
    onCurrencySelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Base Currency"
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedSpec = MoneyUtils.supportedCurrencies.firstOrNull { it.code == selectedCurrency }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selectedSpec?.displayName ?: selectedCurrency,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            MoneyUtils.supportedCurrencies.forEach { spec ->
                DropdownMenuItem(
                    text = { Text(spec.displayName) },
                    onClick = {
                        onCurrencySelected(spec.code)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun CreateGroupDialog(
    defaultAdminName: String,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        description: String,
        currency: String,
        lowBalanceCents: Long,
        adminName: String
    ) -> Unit
) {
    var groupName by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("USD") }
    var thresholdStr by remember { mutableStateOf("100") }
    var adminName by remember { mutableStateOf(defaultAdminName) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Travelling Group") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it; validationError = null },
                    label = { Text("Trip / Group Name *") },
                    placeholder = { Text("e.g., Northern Valley Trip") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_group_name_input")
                )
                OutlinedTextField(
                    value = adminName,
                    onValueChange = { adminName = it; validationError = null },
                    label = { Text("Your Name (Admin) *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (Optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                CurrencyDropdownField(
                    selectedCurrency = currency,
                    onCurrencySelected = { currency = it }
                )
                OutlinedTextField(
                    value = thresholdStr,
                    onValueChange = { thresholdStr = it; validationError = null },
                    label = { Text("Low Balance Alert ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                modifier = Modifier.testTag("confirm_create_group_button"),
                onClick = {
                    val cleanName = groupName.trim()
                    val cleanAdmin = adminName.trim()
                    val thresholdCents = MoneyUtils.parseAmountToCents(thresholdStr)
                    when {
                        cleanName.isEmpty() -> validationError = "Please enter a group name."
                        cleanAdmin.isEmpty() -> validationError = "Please enter your name."
                        thresholdCents == null -> validationError = "Enter a valid threshold amount."
                        else -> onCreate(cleanName, description.trim(), currency, thresholdCents, cleanAdmin)
                    }
                }
            ) {
                Text(if (isSubmitting) "Creating..." else "Create Wallet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun JoinGroupDialog(
    defaultMemberName: String,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onJoin: (code: String, memberName: String, phone: String) -> Unit
) {
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(defaultMemberName) }
    var phone by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join Group by Invite Code") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase(); error = null },
                    label = { Text("Invite Code *") },
                    placeholder = { Text("e.g., X7K9M2") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_invite_code_input")
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Your Display Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number (Optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(text = error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                modifier = Modifier.testTag("confirm_join_group_button"),
                onClick = {
                    when {
                        code.trim().length < 4 -> error = "Enter a valid invite code."
                        name.trim().isEmpty() -> error = "Enter your name."
                        else -> onJoin(code.trim(), name.trim(), phone.trim())
                    }
                }
            ) {
                Text(if (isSubmitting) "Joining..." else "Join Group")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
