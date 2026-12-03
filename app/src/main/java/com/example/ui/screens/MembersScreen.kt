package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.GroupMember
import com.example.domain.MemberReport
import com.example.domain.MemberRole
import com.example.domain.MoneyUtils
import com.example.export.ReportExporter
import com.example.ui.components.moneyInColor
import com.example.ui.components.moneyOutColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.ActiveGroupDashboardState
import com.example.ui.viewmodel.WalletViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MembersScreen(
    state: ActiveGroupDashboardState,
    isSubmitting: Boolean,
    viewModel: WalletViewModel,
    modifier: Modifier = Modifier
) {
    val group = state.group ?: return
    val context = LocalContext.current

    var showAddDialog by remember { mutableStateOf(false) }
    var editingMember by remember { mutableStateOf<GroupMember?>(null) }
    var inspectingReport by remember { mutableStateOf<MemberReport?>(null) }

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
                        Text("Group Members", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "${state.walletSummary.activeMemberCount} active · ${state.members.size} total",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val inviteText = "Join our \"${group.name}\" wallet in Friends Wallet! Use Invite Code: ${group.inviteCode}"
                                ReportExporter.shareText(context, inviteText, "Invite Friends")
                            },
                            modifier = Modifier.testTag("share_invite_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Invite", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Invite")
                        }
                        if (state.isAdmin) {
                            Button(
                                onClick = { showAddDialog = true },
                                modifier = Modifier.testTag("add_member_button")
                            ) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add")
                            }
                        }
                    }
                }
            }

            // Invite Code Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Shareable Invite Code", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = group.inviteCode,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "Tap Invite to share",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(state.memberReports, key = { it.member.id }) { report ->
                val member = report.member
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { inspectingReport = report }
                        .testTag("member_card_${member.id}"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (member.active) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = member.name.take(1).uppercase(),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(member.name, style = MaterialTheme.typography.titleMedium)
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (member.role == MemberRole.ADMIN.name) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    ) {
                                        Text(
                                            text = if (member.role == MemberRole.ADMIN.name) "ADMIN" else "MEMBER",
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (!member.active) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.errorContainer
                                        ) {
                                            Text(
                                                text = "INACTIVE",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                if (member.phone.isNotBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Phone,
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = member.phone,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (state.isAdmin) {
                                IconButton(
                                    onClick = { editingMember = member },
                                    modifier = Modifier.testTag("edit_member_${member.id}")
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit ${member.name}")
                                }
                            }
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Contributed (${report.contributionCount})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = MoneyUtils.formatCents(report.totalContributedCents, group.baseCurrency),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = moneyInColor()
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Allocated Expenses (${report.expenseParticipationCount})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = MoneyUtils.formatCents(report.totalAllocatedExpensesCents, group.baseCurrency),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = moneyOutColor()
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showAddDialog) {
        AddEditMemberDialog(
            title = "Add Trip Member",
            initialName = "",
            initialPhone = "",
            initialActive = true,
            showActiveToggle = false,
            isSubmitting = isSubmitting,
            onDismiss = { showAddDialog = false },
            onSave = { name, phone, _ ->
                viewModel.addMember(name, phone) { showAddDialog = false }
            }
        )
    }

    editingMember?.let { member ->
        AddEditMemberDialog(
            title = "Edit Member",
            initialName = member.name,
            initialPhone = member.phone,
            initialActive = member.active,
            showActiveToggle = member.role != MemberRole.ADMIN.name,
            isSubmitting = isSubmitting,
            onDismiss = { editingMember = null },
            onSave = { name, phone, active ->
                viewModel.updateMember(member, name, phone, active) { editingMember = null }
            }
        )
    }

    inspectingReport?.let { report ->
        MemberReportDialog(
            report = report,
            currencyCode = group.baseCurrency,
            onDismiss = { inspectingReport = null }
        )
    }
}

@Composable
private fun AddEditMemberDialog(
    title: String,
    initialName: String,
    initialPhone: String,
    initialActive: Boolean,
    showActiveToggle: Boolean,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf(initialPhone) }
    var active by remember { mutableStateOf(initialActive) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Member Name *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("member_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number (Optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (showActiveToggle) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Active Participant", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = active, onCheckedChange = { active = it })
                    }
                }
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                modifier = Modifier.testTag("confirm_save_member_button"),
                onClick = {
                    if (name.trim().isEmpty()) error = "Please enter member name."
                    else onSave(name.trim(), phone.trim(), active)
                }
            ) {
                Text(if (isSubmitting) "Saving..." else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun MemberReportDialog(
    report: MemberReport,
    currencyCode: String,
    onDismiss: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${report.member.name} — Member Report") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Reporting summary only — expenses are paid from the common Group Wallet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("Total Contributed (${report.contributionCount}):")
                            Text(
                                MoneyUtils.formatCents(report.totalContributedCents, currencyCode),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = moneyInColor()
                            )
                        }
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("Allocated Expenses (${report.expenseParticipationCount}):")
                            Text(
                                MoneyUtils.formatCents(report.totalAllocatedExpensesCents, currencyCode),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = moneyOutColor()
                            )
                        }
                    }
                }

                Text("Contribution History", style = MaterialTheme.typography.titleMedium)
                if (report.contributions.isEmpty()) {
                    Text("No contributions recorded yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    report.contributions.forEach { tx ->
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text(dateFormat.format(Date(tx.transactionTimeMillis)), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                MoneyUtils.formatCents(tx.amountCents, currencyCode, includeSign = true),
                                fontFamily = JetBrainsMonoFontFamily,
                                color = moneyInColor()
                            )
                        }
                    }
                }

                HorizontalDivider()
                Text("Expense Participation", style = MaterialTheme.typography.titleMedium)
                if (report.expenseParticipations.isEmpty()) {
                    Text("No allocated expenses yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    report.expenseParticipations.forEach { (tx, share) ->
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text(tx.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(
                                MoneyUtils.formatCents(share, currencyCode),
                                fontFamily = JetBrainsMonoFontFamily,
                                color = moneyOutColor()
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        }
    )
}
