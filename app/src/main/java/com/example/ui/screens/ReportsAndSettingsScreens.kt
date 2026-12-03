package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.data.ThemeMode
import com.example.domain.MoneyUtils
import com.example.export.ReportExporter
import com.example.ui.components.CreateGroupDialog
import com.example.ui.components.CurrencyDropdownField
import com.example.ui.components.JoinGroupDialog
import com.example.ui.components.moneyInColor
import com.example.ui.components.moneyOutColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.ActiveGroupDashboardState
import com.example.ui.viewmodel.WalletViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen(
    state: ActiveGroupDashboardState,
    viewModel: WalletViewModel,
    modifier: Modifier = Modifier
) {
    val group = state.group ?: return
    val context = LocalContext.current
    val cur = group.baseCurrency
    val dateFormat = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.US) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Reports & Exports", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Reconciled trip analytics, exports, and immutable audit trail",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Export Actions Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Export & Share Statement", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        val file = ReportExporter.exportPdf(
                                            context = context,
                                            group = group,
                                            summary = state.walletSummary,
                                            ledger = state.fullLedger,
                                            memberReports = state.memberReports,
                                            categorySummaries = state.categorySummaries
                                        )
                                        ReportExporter.shareFile(context, file, "application/pdf", "Share PDF Statement")
                                    } catch (e: Exception) {
                                        viewModel.showFeedback("PDF export failed: ${e.localizedMessage}")
                                    }
                                },
                                modifier = Modifier.testTag("export_pdf_button")
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("PDF")
                            }
                            OutlinedButton(
                                onClick = {
                                    try {
                                        val file = ReportExporter.exportExcel(
                                            context = context,
                                            group = group,
                                            summary = state.walletSummary,
                                            ledger = state.fullLedger,
                                            memberReports = state.memberReports,
                                            categorySummaries = state.categorySummaries,
                                            dailySummaries = state.dailySummaries
                                        )
                                        ReportExporter.shareFile(context, file, "application/vnd.ms-excel", "Share Excel Workbook")
                                    } catch (e: Exception) {
                                        viewModel.showFeedback("Excel export failed: ${e.localizedMessage}")
                                    }
                                },
                                modifier = Modifier.testTag("export_excel_button")
                            ) {
                                Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Excel")
                            }
                            OutlinedButton(
                                onClick = {
                                    try {
                                        val file = ReportExporter.exportCsv(
                                            context = context,
                                            group = group,
                                            summary = state.walletSummary,
                                            ledger = state.fullLedger,
                                            memberReports = state.memberReports,
                                            categorySummaries = state.categorySummaries,
                                            dailySummaries = state.dailySummaries
                                        )
                                        ReportExporter.shareFile(context, file, "text/csv", "Share CSV Report")
                                    } catch (e: Exception) {
                                        viewModel.showFeedback("CSV export failed: ${e.localizedMessage}")
                                    }
                                },
                                modifier = Modifier.testTag("export_csv_button")
                            ) {
                                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("CSV")
                            }
                            Button(
                                onClick = {
                                    val msg = ReportExporter.buildWhatsAppSummary(
                                        group = group,
                                        summary = state.walletSummary,
                                        memberReports = state.memberReports,
                                        categorySummaries = state.categorySummaries
                                    )
                                    ReportExporter.shareText(context, msg, "Share WhatsApp Summary")
                                },
                                modifier = Modifier.testTag("share_whatsapp_button")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("WhatsApp Summary")
                            }
                        }
                    }
                }
            }

            // 1. Overall Trip Financial Summary
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("1. Overall Trip Summary", style = MaterialTheme.typography.titleMedium)
                        SummaryLine("Total Contributions", MoneyUtils.formatCents(state.walletSummary.totalContributionsCents, cur), moneyInColor())
                        SummaryLine("Total Expenses", MoneyUtils.formatCents(state.walletSummary.totalExpensesCents, cur), moneyOutColor())
                        HorizontalDivider()
                        SummaryLine("Remaining Wallet Balance", MoneyUtils.formatCents(state.walletSummary.walletBalanceCents, cur), MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // 2 & 3. Member-Wise Contributions & Allocated Expenses
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("2. Member Contributions & Allocated Expenses", style = MaterialTheme.typography.titleMedium)
                        if (state.memberReports.isEmpty()) {
                            Text("No members recorded.", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            state.memberReports.forEach { rep ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(rep.member.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "In: ${MoneyUtils.formatCents(rep.totalContributedCents, cur)}",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = moneyInColor()
                                        )
                                        Text(
                                            text = "Alloc: ${MoneyUtils.formatCents(rep.totalAllocatedExpensesCents, cur)}",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = moneyOutColor()
                                        )
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            }
                        }
                    }
                }
            }

            // 4. Category-Wise Expenses
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("3. Category-Wise Expenses", style = MaterialTheme.typography.titleMedium)
                        if (state.categorySummaries.isEmpty()) {
                            Text("No expenses recorded yet.", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            state.categorySummaries.forEach { cat ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                        Text("${cat.category.label} (${cat.transactionCount})", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "${MoneyUtils.formatCents(cat.totalCents, cur)} (${cat.sharePercent.toPlainString()}%)",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { (cat.sharePercent.toFloat() / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. Daily Expenses
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("4. Daily Expenses", style = MaterialTheme.typography.titleMedium)
                        if (state.dailySummaries.isEmpty()) {
                            Text("No daily expenses yet.", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            state.dailySummaries.forEach { day ->
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    Text("${day.dateKey} (${day.transactionCount} tx)", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        MoneyUtils.formatCents(day.totalCents, cur),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = moneyOutColor(),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Audit Trail
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Audit Trail (${state.auditLogs.size})", style = MaterialTheme.typography.titleLarge)
                }
            }

            items(state.auditLogs.take(25), key = { it.id }) { log ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text(log.action, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = log.createdAt?.toDate()?.let { dateFormat.format(it) } ?: "Pending",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(log.summary, style = MaterialTheme.typography.bodyMedium)
                        Text("By ${log.actorName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = valueColor
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: ActiveGroupDashboardState,
    userEmail: String,
    userDisplayName: String,
    themeMode: ThemeMode,
    isSubmitting: Boolean,
    viewModel: WalletViewModel,
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val group = state.group ?: return
    var name by remember(group.id, group.name) { mutableStateOf(group.name) }
    var description by remember(group.id, group.description) { mutableStateOf(group.description) }
    var currency by remember(group.id, group.baseCurrency) { mutableStateOf(group.baseCurrency) }
    var threshold by remember(group.id, group.lowBalanceThresholdCents) {
        mutableStateOf(MoneyUtils.centsToDecimalString(group.lowBalanceThresholdCents))
    }
    var overdraftEnabled by remember(group.id, group.overdraftEnabled) { mutableStateOf(group.overdraftEnabled) }
    var membersCanAddContribution by remember(group.id, group.membersCanAddContribution) {
        mutableStateOf(group.membersCanAddContribution)
    }
    var membersCanSubmitExpense by remember(group.id, group.membersCanSubmitExpense) {
        mutableStateOf(group.membersCanSubmitExpense)
    }
    var showCreateGroup by remember { mutableStateOf(false) }
    var showJoinGroup by remember { mutableStateOf(false) }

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
            item {
                Text("Settings & Permissions", style = MaterialTheme.typography.headlineMedium)
            }

            // Group Settings & Permissions
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (state.isAdmin) "Group Administration" else "Group Settings (Admin Only)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            enabled = state.isAdmin,
                            label = { Text("Trip / Group Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            enabled = state.isAdmin,
                            label = { Text("Description") },
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (state.isAdmin) {
                            CurrencyDropdownField(
                                selectedCurrency = currency,
                                onCurrencySelected = { currency = it }
                            )
                        }
                        OutlinedTextField(
                            value = threshold,
                            onValueChange = { threshold = it },
                            enabled = state.isAdmin,
                            label = { Text("Low Balance Alert Threshold (${group.baseCurrency})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        SettingToggleRow(
                            title = "Allow Wallet Overdraft",
                            subtitle = "Permit expenses even when balance goes below zero",
                            checked = overdraftEnabled,
                            enabled = state.isAdmin,
                            onCheckedChange = { overdraftEnabled = it },
                            testTag = "overdraft_switch"
                        )
                        SettingToggleRow(
                            title = "Members Can Record Contributions",
                            subtitle = "Allow non-admin members to add money into the common wallet",
                            checked = membersCanAddContribution,
                            enabled = state.isAdmin,
                            onCheckedChange = { membersCanAddContribution = it },
                            testTag = "member_contrib_switch"
                        )
                        SettingToggleRow(
                            title = "Members Can Submit Expenses",
                            subtitle = "Members submit expenses as Pending until admin approves",
                            checked = membersCanSubmitExpense,
                            enabled = state.isAdmin,
                            onCheckedChange = { membersCanSubmitExpense = it },
                            testTag = "member_expense_switch"
                        )

                        if (state.isAdmin) {
                            Button(
                                enabled = !isSubmitting,
                                onClick = {
                                    val cents = MoneyUtils.parseAmountToCents(threshold) ?: group.lowBalanceThresholdCents
                                    viewModel.updateGroupSettings(
                                        name = name,
                                        description = description,
                                        baseCurrency = currency,
                                        tripStartMillis = group.tripStartMillis,
                                        tripEndMillis = group.tripEndMillis,
                                        lowBalanceThresholdCents = cents,
                                        overdraftEnabled = overdraftEnabled,
                                        membersCanAddContribution = membersCanAddContribution,
                                        membersCanSubmitExpense = membersCanSubmitExpense
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("save_settings_button")
                            ) {
                                Text(if (isSubmitting) "Saving..." else "Save Group Settings")
                            }
                        }
                    }
                }
            }

            // Multi-Group Actions
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Travelling Groups", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showCreateGroup = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("New Group")
                            }
                            OutlinedButton(
                                onClick = { showJoinGroup = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Join Code")
                            }
                        }
                    }
                }
            }

            // Theme Appearance
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Appearance", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    label = { Text(mode.label) }
                                )
                            }
                        }
                    }
                }
            }

            // Account & Sign Out
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Account", style = MaterialTheme.typography.titleMedium)
                        Text(userDisplayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        if (userEmail.isNotBlank()) {
                            Text(userEmail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(
                            onClick = onSignOutClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Sign Out")
                        }
                    }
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
            onCreate = { gName, gDesc, cur, thresh, adminName ->
                val now = System.currentTimeMillis()
                viewModel.createGroup(
                    name = gName,
                    description = gDesc,
                    baseCurrency = cur,
                    tripStartMillis = now,
                    tripEndMillis = now + 7L * 24L * 60L * 60L * 1000L,
                    lowBalanceThresholdCents = thresh,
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
            onJoin = { code, mName, phone ->
                viewModel.joinGroupByInviteCode(
                    code = code,
                    memberName = mName,
                    phone = phone,
                    onSuccess = { showJoinGroup = false }
                )
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
