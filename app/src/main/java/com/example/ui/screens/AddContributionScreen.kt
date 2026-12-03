package com.example.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.GroupMember
import com.example.domain.MoneyUtils
import com.example.domain.PaymentMethod
import com.example.domain.TripGroup
import com.example.ui.components.CurrencyDropdownField
import com.example.ui.components.moneyInColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddContributionScreen(
    group: TripGroup,
    members: List<GroupMember>,
    isSubmitting: Boolean,
    onBack: () -> Unit,
    onSave: (
        member: GroupMember,
        amountCents: Long,
        originalCurrency: String,
        originalAmountCents: Long,
        exchangeRate: String,
        paymentMethod: PaymentMethod,
        referenceNumber: String,
        notes: String,
        transactionTimeMillis: Long,
        clientRequestId: String
    ) -> Unit
) {
    BackHandler { onBack() }

    val activeMembers = remember(members) { members.filter { it.active } }
    var selectedMember by remember(activeMembers) { mutableStateOf(activeMembers.firstOrNull()) }
    var memberDropdownExpanded by remember { mutableStateOf(false) }

    var amountInput by remember { mutableStateOf("") }
    var currency by remember(group.baseCurrency) { mutableStateOf(group.baseCurrency) }
    var exchangeRateInput by remember { mutableStateOf("1.0") }
    var selectedMethod by remember { mutableStateOf(PaymentMethod.CASH) }
    var referenceNumber by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var selectedTimeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    // Idempotency key generated once per Add Money screen session (prevents double-submit / sync duplicates)
    val clientRequestId = remember { UUID.randomUUID().toString().replace("-", "").take(16) }

    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy · hh:mm a", Locale.US) }

    val isForeignCurrency = !currency.equals(group.baseCurrency, ignoreCase = true)
    val parsedOriginalCents = MoneyUtils.parseAmountToCents(amountInput)
    val parsedRate = if (isForeignCurrency) MoneyUtils.parseExchangeRate(exchangeRateInput) else java.math.BigDecimal.ONE
    val computedBaseCents = if (parsedOriginalCents != null && parsedRate != null) {
        MoneyUtils.convertToBaseCents(parsedOriginalCents, parsedRate)
    } else null

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add Money (Contribution)") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("add_money_back_button")) {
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
                    .widthIn(max = 620.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Common Wallet", style = MaterialTheme.typography.labelMedium)
                            Text(group.name, style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "Bal: ${MoneyUtils.formatCents(group.balanceCents, group.baseCurrency)}",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = moneyInColor()
                        )
                    }
                }

                // 1. Select Member
                ExposedDropdownMenuBox(
                    expanded = memberDropdownExpanded,
                    onExpandedChange = { memberDropdownExpanded = !memberDropdownExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedMember?.name ?: "No active members available",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("1. Select Member *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = memberDropdownExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("contrib_member_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = memberDropdownExpanded,
                        onDismissRequest = { memberDropdownExpanded = false }
                    ) {
                        activeMembers.forEach { member ->
                            DropdownMenuItem(
                                text = { Text(member.name) },
                                onClick = {
                                    selectedMember = member
                                    memberDropdownExpanded = false
                                    validationError = null
                                }
                            )
                        }
                    }
                }

                // 2. Amount + Currency
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it; validationError = null },
                        label = { Text("2. Amount ($currency) *") },
                        placeholder = { Text("100.00") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("contrib_amount_input")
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
                            if (computedBaseCents != null) {
                                Text("Converts to ${MoneyUtils.formatCents(computedBaseCents, group.baseCurrency)} in common wallet")
                            } else {
                                Text("Enter explicit exchange rate (Rule 12)")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 3. Date and Time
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
                    Text("3. Date & Time: ${dateFormat.format(Date(selectedTimeMillis))}")
                }

                // 4. Payment Method
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("4. Payment Method", style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PaymentMethod.contributionMethods.forEach { method ->
                            FilterChip(
                                selected = selectedMethod == method,
                                onClick = { selectedMethod = method },
                                label = { Text(method.label) }
                            )
                        }
                    }
                }

                // 5. Reference Number (Optional)
                OutlinedTextField(
                    value = referenceNumber,
                    onValueChange = { referenceNumber = it },
                    label = { Text("5. Reference / Transaction No. (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // 6. Notes (Optional)
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("6. Notes (Optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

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
                        val member = selectedMember
                        val origCents = MoneyUtils.parseAmountToCents(amountInput)
                        val rate = if (isForeignCurrency) MoneyUtils.parseExchangeRate(exchangeRateInput) else java.math.BigDecimal.ONE
                        val baseCents = if (origCents != null && rate != null) {
                            MoneyUtils.convertToBaseCents(origCents, rate)
                        } else null

                        when {
                            member == null -> validationError = "Please select an active member."
                            origCents == null || origCents <= 0L -> validationError = "Enter a valid positive amount (max 2 decimals)."
                            rate == null -> validationError = "Enter a valid positive exchange rate."
                            baseCents == null || baseCents <= 0L -> validationError = "Converted amount must be positive."
                            else -> onSave(
                                member,
                                baseCents,
                                currency,
                                origCents,
                                if (isForeignCurrency) rate.stripTrailingZeros().toPlainString() else "1.0",
                                selectedMethod,
                                referenceNumber,
                                notes,
                                selectedTimeMillis,
                                clientRequestId
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("save_contribution_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = moneyInColor()),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isSubmitting) "Recording..." else "Save Contribution",
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
