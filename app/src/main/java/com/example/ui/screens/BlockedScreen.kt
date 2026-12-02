package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.AppIcons
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.PersianFormatters
import com.example.ui.components.rememberDirectionalTextStyle
import com.example.ui.components.SenderAvatar
import com.example.ui.components.StickerIconBadge
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.RoseCrimson
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.SkyBlue
import com.example.ui.viewmodel.BlockedFilterTab
import com.example.ui.viewmodel.BlockedThreadSummary

@Composable
fun BlockedScreen(
    blockedThreads: List<BlockedThreadSummary>,
    searchQuery: String,
    activeFilter: BlockedFilterTab,
    selectedThreadKeys: Set<String>,
    onSearchChange: (String) -> Unit,
    onFilterChange: (BlockedFilterTab) -> Unit,
    onOpenThread: (String) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: (List<String>) -> Unit,
    onClearSelection: () -> Unit,
    onRestoreThread: (threadKey: String, alsoWhitelist: Boolean, senderRaw: String) -> Unit,
    onDeleteThread: (String) -> Unit,
    onDeleteSelected: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    var pendingDeleteThreadKey by remember { mutableStateOf<String?>(null) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
        ) {
            AnimatedVisibility(visible = selectedThreadKeys.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onClearSelection) {
                                Icon(Icons.Default.Close, contentDescription = strings.cancel)
                            }
                            Text(
                                text = PersianFormatters.formatDigits(
                                    strings.selectedCountLabel(selectedThreadKeys.size),
                                    strings.language
                                ),
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(onClick = { onSelectAll(blockedThreads.map { it.threadKey }) }) {
                                Icon(Icons.Default.Check, contentDescription = strings.selectAll)
                            }
                            Button(
                                onClick = { showBatchDeleteConfirm = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier.testTag("blocked_batch_delete_btn")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.batchDelete)
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                textStyle = rememberDirectionalTextStyle(
                    text = searchQuery,
                    baseStyle = MaterialTheme.typography.bodyLarge
                ),
                placeholder = { Text(strings.searchBlockedHint) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    AnimatedVisibility(visible = searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = strings.close)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("blocked_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tabs = listOf(
                    BlockedFilterTab.ALL to strings.filterAll,
                    BlockedFilterTab.SMART to strings.filterSmart,
                    BlockedFilterTab.MANUAL to strings.filterManual,
                    BlockedFilterTab.ALPHANUMERIC to strings.filterTextSender
                )
                tabs.forEach { (tab, label) ->
                    FilterChip(
                        selected = activeFilter == tab,
                        onClick = { onFilterChange(tab) },
                        label = { Text(label) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("blocked_filter_${tab.name.lowercase()}")
                    )
                }
            }

            if (blockedThreads.isEmpty()) {
                EmptyStateBanner(
                    title = strings.emptyBlockedTitle,
                    subtitle = strings.emptyBlockedSubtitle
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(blockedThreads, key = { it.threadKey }) { thread ->
                        BlockedThreadCard(
                            thread = thread,
                            isSelected = thread.threadKey in selectedThreadKeys,
                            selectionMode = selectedThreadKeys.isNotEmpty(),
                            onTap = {
                                if (selectedThreadKeys.isNotEmpty()) {
                                    onToggleSelect(thread.threadKey)
                                } else {
                                    onOpenThread(thread.threadKey)
                                }
                            },
                            onViewChat = { onOpenThread(thread.threadKey) },
                            onLongPress = { onToggleSelect(thread.threadKey) },
                            onRestore = {
                                onRestoreThread(thread.threadKey, false, thread.senderRaw)
                            },
                            onRestoreAndWhitelist = {
                                onRestoreThread(thread.threadKey, true, thread.senderRaw)
                            },
                            onRequestDelete = { pendingDeleteThreadKey = thread.threadKey }
                        )
                    }
                }
            }
        }
    }

    pendingDeleteThreadKey?.let { key ->
        AlertDialog(
            onDismissRequest = { pendingDeleteThreadKey = null },
            icon = {
                StickerIconBadge(
                    icon = Icons.Default.Delete,
                    tint = RoseCrimson,
                    size = 42.dp,
                    iconSize = 24.dp
                )
            },
            title = { Text(strings.confirmDeleteBlockedThreadTitle) },
            text = { Text(strings.confirmDeleteBlockedThreadBody) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteThread(key)
                        pendingDeleteThreadKey = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseCrimson)
                ) {
                    Text(strings.deleteForever)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteThreadKey = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            icon = {
                StickerIconBadge(
                    icon = Icons.Default.Delete,
                    tint = RoseCrimson,
                    size = 42.dp,
                    iconSize = 24.dp
                )
            },
            title = {
                Text(
                    PersianFormatters.formatDigits(
                        strings.confirmDeleteBlockedThreadsTitle(selectedThreadKeys.size),
                        strings.language
                    )
                )
            },
            text = { Text(strings.confirmDeleteBlockedThreadsBody) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSelected()
                        showBatchDeleteConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseCrimson)
                ) {
                    Text(strings.deleteForever)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BlockedThreadCard(
    thread: BlockedThreadSummary,
    isSelected: Boolean,
    selectionMode: Boolean,
    onTap: () -> Unit,
    onViewChat: () -> Unit,
    onLongPress: () -> Unit,
    onRestore: () -> Unit,
    onRestoreAndWhitelist: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val strings = LocalStrings.current
    val typeLabel = if (strings.language == AppLanguage.EN) thread.senderType.name else thread.senderType.labelFa
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            )
            .testTag("blocked_thread_card_${thread.threadKey}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error.copy(alpha = 0.28f)
            }
        ),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (selectionMode) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onLongPress() }
                        )
                    } else {
                        SenderAvatar(
                            senderDisplay = thread.displayTitle,
                            senderType = thread.senderType,
                            photoUri = thread.contactPhotoUri,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = thread.displayTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (thread.messageCount > 1) {
                                Surface(
                                    color = RoseCrimson.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.testTag("blocked_thread_count_${thread.threadKey}")
                                ) {
                                    Text(
                                        text = PersianFormatters.formatDigits(
                                            strings.blockedMessagesCount(thread.messageCount),
                                            strings.language
                                        ),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = RoseCrimson,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "$typeLabel • ${PersianFormatters.formatRelativeOrTime(thread.lastTimestamp, strings.language)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(
                    onClick = onViewChat,
                    modifier = Modifier.testTag("view_blocked_thread_btn_${thread.threadKey}")
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = SkyBlue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(strings.viewMessageBtn, color = SkyBlue, style = MaterialTheme.typography.labelMedium)
                }
            }

            val directionalBodyStyle = rememberDirectionalTextStyle(
                text = thread.lastBody,
                baseStyle = MaterialTheme.typography.bodyMedium
            )
            if (selectionMode) {
                Text(
                    text = thread.lastBody,
                    style = directionalBodyStyle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                SelectionContainer {
                    Text(
                        text = thread.lastBody,
                        style = directionalBodyStyle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("blocked_thread_body_${thread.threadKey}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onRestore,
                    modifier = Modifier.testTag("restore_thread_btn_${thread.threadKey}"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(AppIcons.Restore, contentDescription = null, tint = SafeEmerald, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(strings.restore, style = MaterialTheme.typography.labelMedium)
                }

                if (thread.senderRaw.isNotBlank()) {
                    OutlinedButton(
                        onClick = onRestoreAndWhitelist,
                        modifier = Modifier.testTag("whitelist_thread_btn_${thread.threadKey}"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ElectricIndigo, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.allowSender, style = MaterialTheme.typography.labelMedium)
                    }
                }

                Spacer(Modifier.weight(1f))

                IconButton(
                    onClick = onRequestDelete,
                    modifier = Modifier.testTag("delete_blocked_thread_btn_${thread.threadKey}")
                ) {
                    StickerIconBadge(
                        icon = Icons.Default.Delete,
                        tint = RoseCrimson,
                        contentDescription = strings.deleteForever
                    )
                }
            }
        }
    }
}
