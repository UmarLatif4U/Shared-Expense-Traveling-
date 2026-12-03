package com.example.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.AllocationMode
import com.example.domain.ExpenseCategory
import com.example.domain.GroupMember
import com.example.domain.MoneyUtils
import com.example.domain.TripGroup
import com.example.domain.WalletAccountingEngine
import com.example.ui.components.CurrencyDropdownField
import com.example.ui.components.moneyInColor
import com.example.ui.components.moneyOutColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddExpenseScreen(
    group: TripGroup,
    members: List<GroupMember>,
    isAdmin: Boolean,
    isSubmitting: Boolean,
    onBack: () -> Unit,
    onSave: (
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
        clientRequestId: String
    ) -> Unit
) {
    BackHandler { onBack() }

    val activeMembers = remember(members) { members.filter { it.active } }
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ExpenseCategory.FUEL) }
    var amountInput by remember { mutableStateOf("") }
    var currency by remember(group.baseCurrency) { mutableStateOf(group.baseCurrency) }
    var exchangeRateInput by remember { mutableStateOf("1.0") }
    var description by remember { mutableStateOf("") }
    var receiptUri by remember { mutableStateOf<Uri?>(null) }
    var selectedTimeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    var allocationMode by remember { mutableStateOf(AllocationMode.EVERYONE) }
    val selectedMemberIds = remember(activeMembers) {
        mutableStateMapOf<String, Boolean>().apply {
            activeMembers.forEach { put(it.id, true) }
        }
    }
    val customAmountInputs = remember { mutableStateMapOf<String, String>() }
    val customPercentInputs = remember { mutableStateMapOf<String, String>() }
    var validationError by remember { mutableStateOf<String?>(null) }

    val clientRequestId = remember { UUID.randomUUID().toString().replace("-", "").take(16) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) receiptUri = uri
    }

    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy · hh:mm a", Locale.US) }

    val isForeignCurrency = !currency.equals(group.baseCurrency, ignoreCase = true)
    val parsedOrigCents = MoneyUtils.parseAmountToCents(amountInput)
    val parsedRate = if (isForeignCurrency) MoneyUtils.parseExchangeRate(exchangeRateInput) else BigDecimal.ONE
    val baseAmountCents = if (parsedOrigCents != null && parsedRate != null) {
        MoneyUtils.convertToBaseCents(parsedOrigCents, parsedRate)
    } else null

    // Live computed allocations preview
    val previewAllocationsResult: Result<Map<String, Long>> = remember(
        allocationMode,
        baseAmountCents,
        selectedMemberIds.toMap(),
        customAmountInputs.toMap(),
        customPercentInputs.toMap(),
        activeMembers
    ) {
        val total = baseAmountCents ?: 0L
        if (total <= 0L) {
            Result.success(emptyMap())
        } else {
            when (allocationMode) {
                AllocationMode.EVERYONE -> {
                    Result.success(WalletAccountingEngine.allocateEqually(total, activeMembers.map { it.id }))
                }
                AllocationMode.SELECTED -> {
                    val chosen = activeMembers.filter { selectedMemberIds[it.id] == true }.map { it.id }
                    if (chosen.isEmpty()) Result.failure(IllegalArgumentException("Select at least one member."))
                    else Result.success(WalletAccountingEngine.allocateEqually(total, chosen))
                }
                AllocationMode.CUSTOM_AMOUNT -> {
                    val map = LinkedHashMap<String, Long>()
                    for (m in activeMembers) {
                        if (selectedMemberIds[m.id] == true) {
                            val cents = MoneyUtils.parseAmountToCents(customAmountInputs[m.id] ?: "0") ?: -1L
                            if (cents < 0L) {
                                return@remember Result.failure(IllegalArgumentException("Invalid amount for ${m.name}."))
                            }
                            if (cents > 0L) map[m.id] = cents
                        }
                    }
                    Result.success(map)
                }
                AllocationMode.CUSTOM_PERCENT -> {
                    val pctMap = LinkedHashMap<String, BigDecimal>()
                    for (m in activeMembers) {
                        if (selectedMemberIds[m.id] == true) {
                            val raw = (customPercentInputs[m.id] ?: "0").trim()
                            val bd = try { BigDecimal(raw) } catch (_: Exception) { null }
                            if (bd == null || bd < BigDecimal.ZERO) {
                                return@remember Result.failure(IllegalArgumentException("Invalid % for ${m.name}."))
                            }
                            if (bd > BigDecimal.ZERO) pctMap[m.id] = bd
                        }
                    }
                    WalletAccountingEngine.allocateByPercentages(total, pctMap)
                }
            }
        }
    }

    val previewAllocations = previewAllocationsResult.getOrNull().orEmpty()
    val allocatedSumCents = previewAllocations.values.sum()
    val exceedsBalance = baseAmountCents != null && !group.overdraftEnabled && baseAmountCents > group.balanceCents

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isAdmin) "Add Expense (Money Out)" else "Submit Expense for Approval") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("add_expense_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Paid By: Group Wallet Banner
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (exceedsBalance) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.AccountBalanceWallet, contentDescription = null)
                            Column {
                                Text("Paid By", style = MaterialTheme.typography.labelSmall)
                                Text("Group Wallet (Common Cash)", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        Text(
                            text = MoneyUtils.formatCents(group.balanceCents, group.baseCurrency),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = if (exceedsBalance) moneyOutColor() else moneyInColor()
                        )
                    }
                }

                if (exceedsBalance) {
                    Text(
                        text = "Warning: Expense exceeds available balance (${MoneyUtils.formatCents(group.balanceCents, group.baseCurrency)}). Overdraft is disabled in group settings.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                // 1. Title
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; validationError = null },
                    label = { Text("1. Expense Title *") },
                    placeholder = { Text("e.g., Highway Fuel, Hotel Stay, Dinner") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_title_input")
                )

                // 2. Category
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("2. Category", style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExpenseCategory.expenseCategories.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                }

                // 3. Amount + Currency
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it; validationError = null },
                        label = { Text("3. Amount ($currency) *") },
                        placeholder = { Text("200.00") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("expense_amount_input")
                    )
                    CurrencyDropdownField(
                        selectedCurrency = currency,
                        onCurrencySelected = {
                            currency = it
                            if (it.equals(group.baseCurrency, ignoreCase = true)) {
                                exchangeRateInput = "1.0"
                            }
                        },
                        label = "Currency",
                        modifier = Modifier.weight(1f)
                    )
                }

                if (isForeignCurrency) {
                    OutlinedTextField(
                        value = exchangeRateInput,
                        onValueChange = { exchangeRateInput = it; validationError = null },
                        label = { Text("Exchange Rate (1 $currency = ? ${group.baseCurrency}) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        supportingText = {
                            if (baseAmountCents != null) {
                                Text("Deducts ${MoneyUtils.formatCents(baseAmountCents, group.baseCurrency)} from Group Wallet")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 4. Date & Time
                OutlinedButton(
                    onClick = {
                        val cal = Calendar.getInstance().apply { timeInMillis = selectedTimeMillis }
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                cal.set(Calendar.YEAR, y)
                                cal.set(Calendar.MONTH, m)
                                cal.set(Calendar.DAY_OF_MONTH, d)
                                TimePickerDialog(
                                    context,
                                    { _, hr, min ->
                                        cal.set(Calendar.HOUR_OF_DAY, hr)
                                        cal.set(Calendar.MINUTE, min)
                                        selectedTimeMillis = cal.timeInMillis
                                    },
                                    cal.get(Calendar.HOUR_OF_DAY),
                                    cal.get(Calendar.MINUTE),
                                    false
                                ).show()
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.CalendarToday, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("4. Date & Time: ${dateFormat.format(Date(selectedTimeMillis))}")
                }

                // 5. Description & Receipt Photo Picker (Zero-permission)
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("5. Description / Notes") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (receiptUri == null) "Attach Receipt" else "Change Receipt")
                    }
                    if (receiptUri != null) {
                        Box(modifier = Modifier.size(56.dp)) {
                            AsyncImage(
                                model = receiptUri,
                                contentDescription = "Selected receipt photo",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                            IconButton(
                                onClick = { receiptUri = null },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(22.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Remove receipt", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                // 6. Selective Expense Allocation
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("6. Beneficiaries & Expense Allocation", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Allocated for member reporting only — total expense is deducted once from Group Wallet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val modes = listOf(
                            AllocationMode.EVERYONE to "All",
                            AllocationMode.SELECTED to "Selected",
                            AllocationMode.CUSTOM_AMOUNT to "Amounts",
                            AllocationMode.CUSTOM_PERCENT to "%"
                        )
                        modes.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = allocationMode == mode,
                                onClick = {
                                    allocationMode = mode
                                    validationError = null
                                    if (mode == AllocationMode.EVERYONE) {
                                        activeMembers.forEach { selectedMemberIds[it.id] = true }
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(index, modes.size)
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }

                    // Member allocation rows
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            activeMembers.forEach { member ->
                                val isChecked = if (allocationMode == AllocationMode.EVERYONE) true else (selectedMemberIds[member.id] == true)
                                val allocatedCents = previewAllocations[member.id] ?: 0L

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        enabled = allocationMode != AllocationMode.EVERYONE,
                                        onCheckedChange = { checked ->
                                            selectedMemberIds[member.id] = checked
                                            validationError = null
                                        }
                                    )
                                    Text(
                                        text = member.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f)
                                    )

                                    when (allocationMode) {
                                        AllocationMode.EVERYONE, AllocationMode.SELECTED -> {
                                            Text(
                                                text = if (isChecked && baseAmountCents != null) {
                                                    MoneyUtils.formatCents(allocatedCents, group.baseCurrency)
                                                } else {
                                                    "—"
                                                },
                                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                                color = if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        AllocationMode.CUSTOM_AMOUNT -> {
                                            OutlinedTextField(
                                                value = customAmountInputs[member.id] ?: "",
                                                onValueChange = {
                                                    customAmountInputs[member.id] = it
                                                    selectedMemberIds[member.id] = true
                                                    validationError = null
                                                },
                                                enabled = isChecked,
                                                placeholder = { Text("0.00") },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                singleLine = true,
                                                modifier = Modifier.width(110.dp)
                                            )
                                        }
                                        AllocationMode.CUSTOM_PERCENT -> {
                                            OutlinedTextField(
                                                value = customPercentInputs[member.id] ?: "",
                                                onValueChange = {
                                                    customPercentInputs[member.id] = it
                                                    selectedMemberIds[member.id] = true
                                                    validationError = null
                                                },
                                                enabled = isChecked,
                                                placeholder = { Text("0%") },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                singleLine = true,
                                                modifier = Modifier.width(96.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (baseAmountCents != null && baseAmountCents > 0L) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (allocatedSumCents == baseAmountCents) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.errorContainer
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Allocated Total", style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            text = "${MoneyUtils.formatCents(allocatedSumCents, group.baseCurrency)} / ${MoneyUtils.formatCents(baseAmountCents, group.baseCurrency)}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Button(
                    enabled = !isSubmitting,
                    onClick = {
                        val cleanTitle = title.trim()
                        val origCents = MoneyUtils.parseAmountToCents(amountInput)
                        val rate = if (isForeignCurrency) MoneyUtils.parseExchangeRate(exchangeRateInput) else BigDecimal.ONE
                        val baseCents = if (origCents != null && rate != null) {
                            MoneyUtils.convertToBaseCents(origCents, rate)
                        } else null

                        val allocErr = previewAllocationsResult.exceptionOrNull()?.message
                        when {
                            cleanTitle.isEmpty() -> validationError = "Please enter an expense title."
                            origCents == null || origCents <= 0L -> validationError = "Enter a valid positive amount (max 2 decimals)."
                            rate == null -> validationError = "Enter a valid positive exchange rate."
                            baseCents == null || baseCents <= 0L -> validationError = "Converted amount must be positive."
                            !group.overdraftEnabled && baseCents > group.balanceCents -> {
                                validationError = "Insufficient wallet balance (${MoneyUtils.formatCents(group.balanceCents, group.baseCurrency)} available). Enable overdraft in settings to allow."
                            }
                            allocErr != null -> validationError = allocErr
                            previewAllocations.values.sum() != baseCents -> {
                                validationError = "Allocated total must exactly equal expense amount (${MoneyUtils.formatCents(baseCents, group.baseCurrency)})."
                            }
                            else -> onSave(
                                cleanTitle,
                                category,
                                baseCents,
                                currency,
                                origCents,
                                if (isForeignCurrency) rate.stripTrailingZeros().toPlainString() else "1.0",
                                description,
                                receiptUri?.toString() ?: "",
                                allocationMode,
                                previewAllocations,
                                selectedTimeMillis,
                                clientRequestId
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("save_expense_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = moneyOutColor()),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            isSubmitting -> "Saving..."
                            isAdmin -> "Deduct from Group Wallet"
                            else -> "Submit for Approval"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
