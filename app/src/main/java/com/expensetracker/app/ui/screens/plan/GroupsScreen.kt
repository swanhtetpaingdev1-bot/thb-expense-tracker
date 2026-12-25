package com.expensetracker.app.ui.screens.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.GroupEntity
import com.expensetracker.app.data.local.entity.GroupMemberEntity
import com.expensetracker.app.domain.finance.GroupSettlementCalculator
import com.expensetracker.app.domain.finance.GroupSummary
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.fx.FxConverter
import com.expensetracker.app.ui.AppUiState
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GroupsScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onCreateGroup: (String, String, String?, String, List<String>, (Result<Long>) -> Unit) -> Unit,
    onToggleArchiveGroup: (GroupEntity) -> Unit,
    onDeleteGroup: (Long) -> Unit,
    onAddMember: (Long, String, Boolean, (Result<Long>) -> Unit) -> Unit,
    onRenameMember: (GroupMemberEntity, String, (Result<Unit>) -> Unit) -> Unit,
    onSetSelfMember: (Long, Long) -> Unit,
    onDeleteMember: (Long, (Result<Unit>) -> Unit) -> Unit,
    onLogSharedBill: (
        groupId: Long,
        title: String,
        totalAmountMinor: Long,
        paidByMemberId: Long,
        memberSharesMinor: Map<Long, Long>,
        timestampMillis: Long,
        logToMyTransactions: Boolean,
        countOnlyMyShareInBudget: Boolean,
        accountId: Long?,
        categoryId: Long?,
        groupName: String,
        note: String?,
        onResult: (Result<Unit>) -> Unit,
    ) -> Unit,
    onMarkBillSettled: (List<Long>) -> Unit,
    onMarkTransferSettled: (Long, GroupMemberEntity, GroupMemberEntity, Long, (Result<Unit>) -> Unit) -> Unit,
    onDeleteBill: (List<Long>) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMsg: (String) -> Unit = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }

    var selectedGroupId by remember { mutableStateOf<Long?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var editingMember by remember { mutableStateOf<GroupMemberEntity?>(null) }
    var showLogBillDialog by remember { mutableStateOf(false) }

    val selectedSummary = selectedGroupId?.let { id ->
        uiState.groupSummaries.firstOrNull { it.groupWithDetails.group.id == id }
    }

    if (selectedSummary == null) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { Text("Group Expenses", style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showCreateGroupDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) { Icon(Icons.Default.Add, contentDescription = "New group") }
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "intro") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "100% offline bill splitting for flatmates, trips, and dinners. Zero cloud sync or invite links needed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (uiState.groupSummaries.isEmpty()) {
                    item(key = "empty") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_split),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text("No groups yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Create a group to split bills evenly or with custom amounts and see simplified \"Who owes whom\" transfers.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    items(uiState.groupSummaries, key = { it.groupWithDetails.group.id }) { summary ->
                        val group = summary.groupWithDetails.group
                        val fmt = uiState.formatConfig.copy(currencySymbol = FxConverter.currencySymbolFor(group.currencyCode))
                        GroupListCard(
                            summary = summary,
                            fmt = fmt,
                            onClick = { selectedGroupId = group.id },
                        )
                    }
                }
            }
        }
    } else {
        val group = selectedSummary.groupWithDetails.group
        val members = selectedSummary.groupWithDetails.members
        val fmt = uiState.formatConfig.copy(currencySymbol = FxConverter.currencySymbolFor(group.currencyCode))
        val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US) }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { Text(group.name, style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = { selectedGroupId = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to groups")
                        }
                    },
                    actions = {
                        TextButton(onClick = { onToggleArchiveGroup(group) }) {
                            Text(if (group.isArchived) "Unarchive" else "Archive")
                        }
                        IconButton(
                            onClick = {
                                onDeleteGroup(group.id)
                                selectedGroupId = null
                            },
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete group", tint = MaterialTheme.colorScheme.error)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = {
                        if (members.isEmpty()) showMsg("Add at least one member first")
                        else showLogBillDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) { Icon(Icons.Default.Add, contentDescription = "Log shared bill") }
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Members Strip
                item(key = "members") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Members (${members.size})", style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = { showAddMemberDialog = true }) {
                                    Text("+ Member")
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                members.forEach { m ->
                                    FilterChip(
                                        selected = m.isSelf,
                                        onClick = { editingMember = m },
                                        label = { Text(if (m.isSelf) "${m.name} (You)" else m.name) },
                                    )
                                }
                            }
                            Text(
                                text = "Tap a member to rename, mark as You, or remove (blocked if payer on existing bills).",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Balances & Simplified Settlements
                item(key = "settlements") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Balances & Who Owes Whom", style = MaterialTheme.typography.titleMedium)
                            val balSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                            selectedSummary.balances.forEach { bal ->
                                val balColor = when {
                                    bal.netBalanceMinor > 0L -> balSemantic.income
                                    bal.netBalanceMinor < 0L -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = if (bal.member.isSelf) "${bal.member.name} (You)" else bal.member.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = when {
                                            bal.netBalanceMinor > 0L -> "Gets back ${MoneyFormatter.format(bal.netBalanceMinor, fmt)}"
                                            bal.netBalanceMinor < 0L -> "Owes ${MoneyFormatter.format(-bal.netBalanceMinor, fmt)}"
                                            else -> "Settled"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = balColor,
                                    )
                                }
                            }

                            if (selectedSummary.settlements.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                Text("Suggested Settlements", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                selectedSummary.settlements.forEach { t ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${t.fromMember.name} → ${t.toMember.name}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    text = MoneyFormatter.format(t.amountMinor, fmt),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    onMarkTransferSettled(group.id, t.fromMember, t.toMember, t.amountMinor) { res ->
                                                        res.fold(
                                                            onSuccess = { showMsg("Marked settled!") },
                                                            onFailure = { showMsg(it.message ?: "Failed to settle") },
                                                        )
                                                    }
                                                },
                                            ) { Text("Mark Settled") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Shared Bills
                item(key = "bills_header") {
                    Text(
                        text = "Shared Bills (${selectedSummary.bills.size})",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                if (selectedSummary.bills.isEmpty()) {
                    item(key = "bills_empty") {
                        Text(
                            text = "Tap + to log your first shared bill in ${group.name}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(selectedSummary.bills, key = { it.billKey }) { bill ->
                        val dateLabel = Instant.ofEpochMilli(bill.timestampMillis)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
                            .format(dateFmt)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(bill.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                        val billSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                                        Text(
                                            text = "Paid by ${bill.paidByName} · $dateLabel" +
                                                if (bill.isSettled) " · Settled" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (bill.isSettled) billSemantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = MoneyFormatter.format(bill.totalAmountMinor, fmt),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                if (bill.transactionId != null) {
                                    Text(
                                        text = if (bill.countOnlyMyShareInBudget) {
                                            "Linked to your transactions (my share only)"
                                        } else {
                                            "Linked to your transactions (full bill)"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    if (!bill.isSettled) {
                                        TextButton(onClick = { onMarkBillSettled(bill.splitRows.map { it.id }) }) {
                                            Text("Mark Settled")
                                        }
                                    }
                                    TextButton(onClick = { onDeleteBill(bill.splitRows.map { it.id }) }) {
                                        Text("Delete", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAddMemberDialog) {
            var nameText by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showAddMemberDialog = false },
                title = { Text("Add Member") },
                text = {
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                dismissButton = { TextButton(onClick = { showAddMemberDialog = false }) { Text("Cancel") } },
                confirmButton = {
                    Button(
                        onClick = {
                            onAddMember(group.id, nameText, false) { res ->
                                res.fold(
                                    onSuccess = { showAddMemberDialog = false },
                                    onFailure = { showMsg(it.message ?: "Invalid name") },
                                )
                            }
                        },
                    ) { Text("Add") }
                },
            )
        }

        val memberToEdit = editingMember
        if (memberToEdit != null) {
            var renameText by remember(memberToEdit.id) { mutableStateOf(memberToEdit.name) }
            AlertDialog(
                onDismissRequest = { editingMember = null },
                title = { Text("Edit Member") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = renameText,
                            onValueChange = { renameText = it },
                            label = { Text("Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!memberToEdit.isSelf) {
                            OutlinedButton(
                                onClick = {
                                    onSetSelfMember(group.id, memberToEdit.id)
                                    editingMember = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Mark as \"You\"") }
                        }
                        TextButton(
                            onClick = {
                                onDeleteMember(memberToEdit.id) { res ->
                                    res.fold(
                                        onSuccess = {
                                            editingMember = null
                                            showMsg("Member removed")
                                        },
                                        onFailure = { err ->
                                            editingMember = null
                                            showMsg(err.message ?: "Cannot delete member")
                                        },
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Remove Member", color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                dismissButton = { TextButton(onClick = { editingMember = null }) { Text("Close") } },
                confirmButton = {
                    Button(
                        onClick = {
                            onRenameMember(memberToEdit, renameText) { res ->
                                res.fold(
                                    onSuccess = { editingMember = null },
                                    onFailure = { showMsg(it.message ?: "Failed to rename") },
                                )
                            }
                        },
                    ) { Text("Save") }
                },
            )
        }

        if (showLogBillDialog) {
            LogSharedBillDialog(
                uiState = uiState,
                group = group,
                members = members,
                fmt = fmt,
                onDismiss = { showLogBillDialog = false },
                onSave = { title, totalMinor, payerId, shares, tsMillis, logToTx, onlyMyShare, accId, catId, note ->
                    onLogSharedBill(
                        group.id,
                        title,
                        totalMinor,
                        payerId,
                        shares,
                        tsMillis,
                        logToTx,
                        onlyMyShare,
                        accId,
                        catId,
                        group.name,
                        note,
                    ) { res ->
                        res.fold(
                            onSuccess = {
                                showLogBillDialog = false
                                showMsg("Shared bill saved")
                            },
                            onFailure = { showMsg(it.message ?: "Could not save bill") },
                        )
                    }
                },
            )
        }
    }

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            defaultCurrency = uiState.preferences.currencyCode,
            onDismiss = { showCreateGroupDialog = false },
            onCreate = { name, currency, note, selfName, extras ->
                onCreateGroup(name, currency, note, selfName, extras) { res ->
                    res.fold(
                        onSuccess = { id ->
                            showCreateGroupDialog = false
                            selectedGroupId = id
                        },
                        onFailure = { showMsg(it.message ?: "Could not create group") },
                    )
                }
            },
        )
    }
}

@Composable
private fun GroupListCard(
    summary: GroupSummary,
    fmt: MoneyFormatConfig,
    onClick: () -> Unit,
) {
    val group = summary.groupWithDetails.group
    val cardSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
    val netColor = when {
        summary.myNetBalanceMinor > 0L -> cardSemantic.income
        summary.myNetBalanceMinor < 0L -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(cardSemantic.accentPurple.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_split),
                    contentDescription = null,
                    tint = cardSemantic.accentPurple,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (group.isArchived) "${group.name} (Archived)" else group.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${summary.groupWithDetails.members.size} member(s) · ${summary.bills.size} bill(s) · ${group.currencyCode}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = when {
                    summary.myNetBalanceMinor > 0L -> "+${MoneyFormatter.format(summary.myNetBalanceMinor, fmt)}"
                    summary.myNetBalanceMinor < 0L -> "-${MoneyFormatter.format(-summary.myNetBalanceMinor, fmt)}"
                    else -> "Even"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = netColor,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateGroupDialog(
    defaultCurrency: String,
    onDismiss: () -> Unit,
    onCreate: (String, String, String?, String, List<String>) -> Unit,
) {
    var nameText by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(defaultCurrency) }
    var selfName by remember { mutableStateOf("You") }
    var friendsText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Group") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it; errorMsg = null },
                    label = { Text("Group Name *") },
                    placeholder = { Text("e.g., Condo Flatmates, Chiang Mai Trip") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = selfName,
                    onValueChange = { selfName = it },
                    label = { Text("Your Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = friendsText,
                    onValueChange = { friendsText = it },
                    label = { Text("Friends (comma-separated)") },
                    placeholder = { Text("e.g., Pim, Boss, Alice") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Currency", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(defaultCurrency) + FxConverter.commonForeignCurrencies.take(5)).distinct().forEach { cur ->
                        FilterChip(
                            selected = currency.equals(cur, ignoreCase = true),
                            onClick = { currency = cur },
                            label = { Text(cur) },
                        )
                    }
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    if (nameText.trim().isEmpty()) {
                        errorMsg = "Enter a group name"
                    } else {
                        val extras = friendsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        onCreate(nameText, currency, noteText.ifBlank { null }, selfName, extras)
                    }
                },
            ) { Text("Create") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LogSharedBillDialog(
    uiState: AppUiState,
    group: GroupEntity,
    members: List<GroupMemberEntity>,
    fmt: MoneyFormatConfig,
    onDismiss: () -> Unit,
    onSave: (String, Long, Long, Map<Long, Long>, Long, Boolean, Boolean, Long?, Long?, String?) -> Unit,
) {
    val zoneId = ZoneId.systemDefault()
    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US) }
    var titleText by remember { mutableStateOf("") }
    var totalText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var payerId by remember { mutableStateOf(members.firstOrNull { it.isSelf }?.id ?: members.first().id) }
    var splitModeIndex by remember { mutableIntStateOf(0) } // 0 = Equal, 1 = Custom
    var selectedDate by remember { mutableStateOf(LocalDate.now(zoneId)) }
    var showDatePicker by remember { mutableStateOf(false) }

    val customTexts = remember { mutableStateMapOf<Long, String>() }
    var logToMyTx by remember { mutableStateOf(true) }
    var countOnlyMyShare by remember { mutableStateOf(true) }
    val activeAccounts = remember(uiState.accountsWithBalances) {
        uiState.accountsWithBalances.map { it.account }.filter { !it.isArchived }
    }
    val expenseCats = remember(uiState.categories) {
        uiState.categories.filter { !it.isArchived && it.type == CategoryType.EXPENSE && it.parentCategoryId == null }
    }
    var selectedAccountId by remember { mutableStateOf(uiState.preferences.lastUsedAccountId.takeIf { id -> activeAccounts.any { it.id == id } } ?: activeAccounts.firstOrNull()?.id) }
    var selectedCatId by remember { mutableStateOf(expenseCats.firstOrNull()?.id) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parsedTotalMinor = MoneyFormatter.parseToMinorUnits(totalText)
    val equalPreviewShares = remember(parsedTotalMinor, members, payerId) {
        if (parsedTotalMinor != null && parsedTotalMinor > 0L) {
            GroupSettlementCalculator.computeEqualShares(
                totalAmountMinor = parsedTotalMinor,
                memberIds = members.map { it.id },
                remainderRecipientId = payerId,
            )
        } else {
            emptyMap()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Shared Bill") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it; errorMsg = null },
                    label = { Text("Bill Title *") },
                    placeholder = { Text("e.g., Dinner, Electricity") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = totalText,
                    onValueChange = { totalText = MoneyFormatter.sanitizeDecimalInput(it); errorMsg = null },
                    label = { Text("Total Amount (${group.currencyCode}) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Date: ${selectedDate.format(dateFmt)}") }

                Text("Paid By", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    members.forEach { m ->
                        FilterChip(
                            selected = payerId == m.id,
                            onClick = { payerId = m.id },
                            label = { Text(if (m.isSelf) "${m.name} (You)" else m.name) },
                        )
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = splitModeIndex == 0,
                        onClick = { splitModeIndex = 0; errorMsg = null },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("Equal") }
                    SegmentedButton(
                        selected = splitModeIndex == 1,
                        onClick = { splitModeIndex = 1; errorMsg = null },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("Custom Exact") }
                }

                if (splitModeIndex == 0) {
                    if (equalPreviewShares.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                members.forEach { m ->
                                    val share = equalPreviewShares[m.id] ?: 0L
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(m.name, style = MaterialTheme.typography.bodySmall)
                                        Text(MoneyFormatter.format(share, fmt, forceVisible = true), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    members.forEach { m ->
                        OutlinedTextField(
                            value = customTexts[m.id].orEmpty(),
                            onValueChange = {
                                customTexts[m.id] = MoneyFormatter.sanitizeDecimalInput(it)
                                errorMsg = null
                            },
                            label = { Text("${m.name}'s share (${group.currencyCode})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (parsedTotalMinor != null) {
                        val customSum = members.sumOf {
                            MoneyFormatter.parseToMinorUnits(customTexts[it.id].orEmpty(), allowZero = true) ?: 0L
                        }
                        val diff = parsedTotalMinor - customSum
                        val splitSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                        Text(
                            text = if (diff == 0L) "Exact match ✓" else "Remaining to allocate: ${MoneyFormatter.format(diff, fmt, forceVisible = true)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (diff == 0L) splitSemantic.success else MaterialTheme.colorScheme.error,
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Log to my transactions", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = logToMyTx, onCheckedChange = { logToMyTx = it })
                }
                if (logToMyTx) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Count only my share in my budget", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text(
                                text = "Stores full total in group split and notes",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = countOnlyMyShare, onCheckedChange = { countOnlyMyShare = it })
                    }
                    if (activeAccounts.isNotEmpty()) {
                        Text("Account", style = MaterialTheme.typography.labelSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            activeAccounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedAccountId == acc.id,
                                    onClick = { selectedAccountId = acc.id },
                                    label = { Text(acc.name) },
                                )
                            }
                        }
                    }
                    if (expenseCats.isNotEmpty()) {
                        Text("Category", style = MaterialTheme.typography.labelSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            expenseCats.take(6).forEach { cat ->
                                FilterChip(
                                    selected = selectedCatId == cat.id,
                                    onClick = { selectedCatId = cat.id },
                                    label = { Text(cat.name) },
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    val total = parsedTotalMinor
                    if (titleText.trim().isEmpty()) {
                        errorMsg = "Enter a bill title"
                        return@Button
                    }
                    if (total == null || total <= 0L) {
                        errorMsg = "Enter a valid positive total"
                        return@Button
                    }
                    val shares = if (splitModeIndex == 0) {
                        equalPreviewShares
                    } else {
                        members.associate { m ->
                            m.id to (MoneyFormatter.parseToMinorUnits(customTexts[m.id].orEmpty(), allowZero = true) ?: 0L)
                        }
                    }
                    val check = GroupSettlementCalculator.validateCustomShares(total, shares)
                    check.fold(
                        onSuccess = { valid ->
                            val ts = selectedDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
                            onSave(
                                titleText.trim(),
                                total,
                                payerId,
                                valid,
                                ts,
                                logToMyTx,
                                countOnlyMyShare,
                                selectedAccountId,
                                selectedCatId,
                                noteText.ifBlank { null },
                            )
                        },
                        onFailure = { errorMsg = it.message ?: "Shares must sum to total" },
                    )
                },
            ) { Text("Save Bill") }
        },
    )

    if (showDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { millis ->
                            selectedDate = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                        }
                        showDatePicker = false
                    },
                ) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
}
