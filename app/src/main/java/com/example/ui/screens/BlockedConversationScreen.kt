package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MessageEntity
import com.example.domain.model.PersianTextNormalizer
import com.example.domain.model.SenderClassifier
import com.example.domain.model.SenderType
import com.example.sms.ResolvedContact
import com.example.sms.SimCardInfo
import com.example.ui.components.AppIcons
import com.example.ui.components.BlockSourceBadge
import com.example.ui.components.EmptyStateBanner
import com.example.ui.components.PersianFormatters
import com.example.ui.components.SenderAvatar
import com.example.ui.components.StickerIconBadge
import com.example.ui.components.UriBitmapImage
import com.example.ui.components.rememberDirectionalTextStyle
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.AmberGold
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoseCrimson
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.SkyBlue

private data class BlockedChatSearchOccurrence(
    val messageId: Long,
    val messageIndex: Int,
    val range: IntRange
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BlockedConversationScreen(
    threadKey: String,
    messages: List<MessageEntity>,
    resolvedContact: ResolvedContact?,
    activeSims: List<SimCardInfo>,
    onBack: () -> Unit,
    onRestoreThread: (alsoWhitelist: Boolean, senderRaw: String) -> Unit,
    onDeleteThread: () -> Unit,
    onRestoreSingleMessage: (messageId: Long, alsoWhitelist: Boolean) -> Unit,
    onDeleteSingleMessage: (messageId: Long) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val strings = LocalStrings.current

    val firstMsg = messages.firstOrNull()
    val senderRaw = firstMsg?.senderRaw?.ifBlank { threadKey } ?: threadKey
    val senderDisplay = SenderClassifier.displaySender(senderRaw)
    val senderType = firstMsg?.senderType ?: SenderClassifier.classify(senderRaw)
    val headerTitle = resolvedContact?.name?.takeIf { it.isNotBlank() } ?: senderDisplay
    val showSimBadge = remember(activeSims, messages) {
        activeSims.size > 1 ||
            messages.any { it.simSlot > 1 } ||
            messages.map { it.simSlot }.distinct().size > 1
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var actionTargetMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var pendingDeleteMessageId by remember { mutableStateOf<Long?>(null) }
    var showDeleteThreadConfirm by remember { mutableStateOf(false) }
    var expandedExplanationIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var isSearchOpen by rememberSaveable(threadKey) { mutableStateOf(false) }
    var chatSearchQuery by rememberSaveable(threadKey) { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }

    val (rangesByMessageId, allOccurrences) = remember(messages, chatSearchQuery) {
        if (PersianTextNormalizer.normalizePersian(chatSearchQuery).isEmpty()) {
            emptyMap<Long, List<IntRange>>() to emptyList<BlockedChatSearchOccurrence>()
        } else {
            val map = LinkedHashMap<Long, List<IntRange>>()
            val list = mutableListOf<BlockedChatSearchOccurrence>()
            messages.forEachIndexed { index, msg ->
                val ranges = PersianTextNormalizer.findNormalizedMatchRanges(msg.body, chatSearchQuery)
                if (ranges.isNotEmpty()) {
                    map[msg.id] = ranges
                    ranges.forEach { range ->
                        list.add(BlockedChatSearchOccurrence(msg.id, index, range))
                    }
                }
            }
            map to list
        }
    }

    var activeOccurrenceIndex by remember(threadKey, chatSearchQuery) {
        mutableIntStateOf(if (allOccurrences.isEmpty()) -1 else allOccurrences.lastIndex)
    }

    LaunchedEffect(allOccurrences.size) {
        if (allOccurrences.isEmpty()) {
            activeOccurrenceIndex = -1
        } else if (activeOccurrenceIndex !in allOccurrences.indices) {
            activeOccurrenceIndex = allOccurrences.lastIndex
        }
    }

    val listState = rememberLazyListState()
    var initialScrollDone by remember(threadKey) { mutableStateOf(false) }
    var hadMessages by remember(threadKey) { mutableStateOf(false) }

    BackHandler(enabled = isSearchOpen) {
        isSearchOpen = false
        chatSearchQuery = ""
    }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            searchFocusRequester.requestFocus()
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isEmpty()) {
            if (hadMessages) {
                onBack()
            }
            return@LaunchedEffect
        }
        hadMessages = true
        if (!initialScrollDone) {
            listState.scrollToItem(messages.lastIndex)
            initialScrollDone = true
        } else if (chatSearchQuery.isBlank()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    LaunchedEffect(activeOccurrenceIndex, allOccurrences) {
        if (activeOccurrenceIndex in allOccurrences.indices) {
            listState.animateScrollToItem(allOccurrences[activeOccurrenceIndex].messageIndex)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars,
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("blocked_chat_back_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SenderAvatar(
                                senderDisplay = headerTitle,
                                senderType = senderType,
                                photoUri = resolvedContact?.photoUri,
                                modifier = Modifier.size(38.dp)
                            )
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = headerTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = PersianFormatters.formatDigits(
                                        strings.blockedChatSubtitle(messages.size),
                                        strings.language
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RoseCrimson,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                if (isSearchOpen) {
                                    isSearchOpen = false
                                    chatSearchQuery = ""
                                } else {
                                    isSearchOpen = true
                                }
                            },
                            modifier = Modifier.testTag("blocked_chat_search_btn")
                        ) {
                            Icon(
                                imageVector = if (isSearchOpen) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = strings.searchInChatHint
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("blocked_chat_menu_btn")
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = strings.messageActionsDesc)
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(strings.restoreAndAllow) },
                                    leadingIcon = {
                                        Icon(AppIcons.Shield, contentDescription = null, tint = SafeEmerald)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onRestoreThread(true, senderRaw)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(strings.onlyRestore) },
                                    leadingIcon = {
                                        Icon(AppIcons.Restore, contentDescription = null, tint = SkyBlue)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onRestoreThread(false, senderRaw)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(strings.deleteForever, color = RoseCrimson) },
                                    leadingIcon = {
                                        Icon(Icons.Default.Delete, contentDescription = null, tint = RoseCrimson)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        showDeleteThreadConfirm = true
                                    }
                                )
                            }
                        }
                    }
                )

                AnimatedVisibility(visible = isSearchOpen) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = chatSearchQuery,
                                onValueChange = { chatSearchQuery = it },
                                textStyle = rememberDirectionalTextStyle(
                                    text = chatSearchQuery,
                                    baseStyle = MaterialTheme.typography.bodyLarge
                                ),
                                placeholder = { Text(strings.searchInChatHint) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (chatSearchQuery.isNotEmpty()) {
                                        IconButton(onClick = { chatSearchQuery = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = strings.close)
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(searchFocusRequester)
                                    .testTag("blocked_chat_search_input")
                            )
                            if (chatSearchQuery.isNotBlank()) {
                                Text(
                                    text = if (allOccurrences.isEmpty()) {
                                        strings.searchNoMatches
                                    } else {
                                        PersianFormatters.formatDigits(
                                            strings.searchMatchCounter(activeOccurrenceIndex + 1, allOccurrences.size),
                                            strings.language
                                        )
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (allOccurrences.isEmpty()) RoseCrimson else MaterialTheme.colorScheme.primary
                                )
                                IconButton(
                                    onClick = {
                                        if (allOccurrences.isNotEmpty()) {
                                            activeOccurrenceIndex =
                                                if (activeOccurrenceIndex <= 0) allOccurrences.lastIndex else activeOccurrenceIndex - 1
                                        }
                                    },
                                    enabled = allOccurrences.isNotEmpty()
                                ) {
                                    Icon(AppIcons.ArrowUp, contentDescription = null)
                                }
                                IconButton(
                                    onClick = {
                                        if (allOccurrences.isNotEmpty()) {
                                            activeOccurrenceIndex = (activeOccurrenceIndex + 1) % allOccurrences.size
                                        }
                                    },
                                    enabled = allOccurrences.isNotEmpty()
                                ) {
                                    Icon(AppIcons.ArrowDown, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (messages.isNotEmpty()) {
                Surface(
                    tonalElevation = 4.dp,
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onRestoreThread(true, senderRaw) },
                            colors = ButtonDefaults.buttonColors(containerColor = SafeEmerald),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("blocked_chat_restore_allow_btn")
                        ) {
                            Icon(AppIcons.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = strings.restoreAndAllow,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { onRestoreThread(false, senderRaw) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("blocked_chat_restore_only_btn")
                        ) {
                            Icon(AppIcons.Restore, contentDescription = null, tint = SkyBlue, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.onlyRestore)
                        }
                        IconButton(
                            onClick = { showDeleteThreadConfirm = true },
                            modifier = Modifier.testTag("blocked_chat_delete_all_btn")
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
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (messages.isEmpty()) {
                EmptyStateBanner(
                    title = strings.emptyBlockedTitle,
                    subtitle = strings.emptyBlockedSubtitle
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                        val prev = messages.getOrNull(index - 1)
                        val showDayHeader = prev == null ||
                            !PersianFormatters.isSameDay(prev.timestamp, msg.timestamp)

                        if (showDayHeader) {
                            BlockedDateHeader(
                                label = PersianFormatters.formatDateDivider(
                                    timestamp = msg.timestamp,
                                    todayLabel = strings.todayLabel,
                                    yesterdayLabel = strings.yesterdayLabel,
                                    language = strings.language
                                )
                            )
                        }

                        val isExplanationVisible = msg.id in expandedExplanationIds
                        val activeOccurrence = allOccurrences.getOrNull(activeOccurrenceIndex)
                        val highlightColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                        val activeHighlightColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)

                        BlockedChatBubble(
                            message = msg,
                            showSimBadge = showSimBadge,
                            matchRanges = rangesByMessageId[msg.id].orEmpty(),
                            activeRange = if (activeOccurrence?.messageId == msg.id) activeOccurrence.range else null,
                            highlightColor = highlightColor,
                            activeHighlightColor = activeHighlightColor,
                            showExplanation = isExplanationVisible,
                            onToggleExplanation = {
                                expandedExplanationIds = if (isExplanationVisible) {
                                    expandedExplanationIds - msg.id
                                } else {
                                    expandedExplanationIds + msg.id
                                }
                            },
                            onCopy = {
                                clipboard.setText(AnnotatedString(msg.body))
                                onShowMessage(strings.msgCopiedText)
                            },
                            onLongPress = { actionTargetMessage = msg }
                        )
                    }
                }
            }
        }
    }

    actionTargetMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { actionTargetMessage = null },
            title = { Text(strings.messageActionsDesc) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ListItem(
                        headlineContent = { Text(strings.bubbleActionCopy) },
                        leadingContent = {
                            StickerIconBadge(icon = AppIcons.Copy, tint = SkyBlue, size = 34.dp, iconSize = 18.dp)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(onClick = {
                                clipboard.setText(AnnotatedString(msg.body))
                                onShowMessage(strings.msgCopiedText)
                                actionTargetMessage = null
                            })
                    )
                    ListItem(
                        headlineContent = { Text(strings.requestExplanationBtn) },
                        leadingContent = {
                            StickerIconBadge(icon = Icons.Default.Info, tint = AmberGold, size = 34.dp, iconSize = 18.dp)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(onClick = {
                                expandedExplanationIds = expandedExplanationIds + msg.id
                                actionTargetMessage = null
                            })
                    )
                    ListItem(
                        headlineContent = { Text(strings.restore) },
                        leadingContent = {
                            StickerIconBadge(icon = AppIcons.Restore, tint = SafeEmerald, size = 34.dp, iconSize = 18.dp)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(onClick = {
                                onRestoreSingleMessage(msg.id, false)
                                actionTargetMessage = null
                            })
                    )
                    ListItem(
                        headlineContent = { Text(strings.restoreAndAllow) },
                        leadingContent = {
                            StickerIconBadge(icon = AppIcons.Shield, tint = ElectricIndigo, size = 34.dp, iconSize = 18.dp)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(onClick = {
                                onRestoreSingleMessage(msg.id, true)
                                actionTargetMessage = null
                            })
                    )
                    ListItem(
                        headlineContent = { Text(strings.bubbleActionDelete, color = RoseCrimson) },
                        leadingContent = {
                            StickerIconBadge(icon = Icons.Default.Delete, tint = RoseCrimson, size = 34.dp, iconSize = 18.dp)
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(onClick = {
                                pendingDeleteMessageId = msg.id
                                actionTargetMessage = null
                            })
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTargetMessage = null }) {
                    Text(strings.close)
                }
            }
        )
    }

    pendingDeleteMessageId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteMessageId = null },
            icon = {
                StickerIconBadge(icon = Icons.Default.Delete, tint = RoseCrimson, size = 42.dp, iconSize = 24.dp)
            },
            title = { Text(strings.confirmDeleteSingleTitle) },
            text = { Text(strings.confirmDeleteSingleBody) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSingleMessage(id)
                        pendingDeleteMessageId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseCrimson)
                ) {
                    Text(strings.deleteForever)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteMessageId = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    if (showDeleteThreadConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteThreadConfirm = false },
            icon = {
                StickerIconBadge(icon = Icons.Default.Delete, tint = RoseCrimson, size = 42.dp, iconSize = 24.dp)
            },
            title = { Text(strings.confirmDeleteBlockedThreadTitle) },
            text = { Text(strings.confirmDeleteBlockedThreadBody) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteThreadConfirm = false
                        onDeleteThread()
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseCrimson)
                ) {
                    Text(strings.deleteForever)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteThreadConfirm = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun BlockedDateHeader(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            shape = RoundedCornerShape(999.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BlockedChatBubble(
    message: MessageEntity,
    showSimBadge: Boolean,
    matchRanges: List<IntRange>,
    activeRange: IntRange?,
    highlightColor: Color,
    activeHighlightColor: Color,
    showExplanation: Boolean,
    onToggleExplanation: () -> Unit,
    onCopy: () -> Unit,
    onLongPress: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val isOutgoing = message.isOutgoing
    val bubbleShape = if (isOutgoing) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 18.dp)
    }

    val bubbleModifier = if (isOutgoing) {
        Modifier
            .widthIn(max = 310.dp)
            .clip(bubbleShape)
            .background(Brush.linearGradient(listOf(ElectricIndigo, NeonCyan.copy(alpha = 0.85f))))
            .combinedClickable(onClick = {}, onLongClick = onLongPress)
    } else {
        Modifier
            .widthIn(max = 310.dp)
            .clip(bubbleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
            .combinedClickable(onClick = {}, onLongClick = onLongPress)
    }

    val textColor = if (isOutgoing) Color.White else MaterialTheme.colorScheme.onSurface

    val highlightedBody = remember(message.body, matchRanges, activeRange, highlightColor, activeHighlightColor) {
        buildAnnotatedString {
            if (matchRanges.isEmpty()) {
                append(message.body)
            } else {
                var cursor = 0
                for (range in matchRanges) {
                    val start = range.first.coerceIn(0, message.body.length)
                    val end = (range.last + 1).coerceIn(start, message.body.length)
                    if (start > cursor) {
                        append(message.body.substring(cursor, start))
                    }
                    val isActive = activeRange == range
                    withStyle(
                        SpanStyle(
                            background = if (isActive) activeHighlightColor else highlightColor,
                            fontWeight = FontWeight.Bold
                        )
                    ) {
                        append(message.body.substring(start, end))
                    }
                    cursor = end
                }
                if (cursor < message.body.length) {
                    append(message.body.substring(cursor))
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("blocked_chat_bubble_${message.id}"),
        horizontalAlignment = if (isOutgoing) AbsoluteAlignment.Right else AbsoluteAlignment.Left
    ) {
        Surface(
            color = Color.Transparent,
            shape = bubbleShape,
            border = if (isOutgoing) null else BorderStroke(1.dp, RoseCrimson.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = bubbleModifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                message.attachmentUri?.let { uri ->
                    UriBitmapImage(
                        uriString = uri,
                        contentDescription = context.getString(R.string.cd_mms_attachment),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }

                if (message.body.isNotBlank()) {
                    SelectionContainer {
                        Text(
                            text = highlightedBody,
                            style = rememberDirectionalTextStyle(
                                text = message.body,
                                baseStyle = MaterialTheme.typography.bodyMedium
                            ),
                            color = textColor,
                            modifier = Modifier.testTag("blocked_chat_body_${message.id}")
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = PersianFormatters.formatTimeOnly(message.timestamp, strings.language),
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.72f)
                    )
                    if (showSimBadge && message.simSlot > 0) {
                        val simLabel = if (strings.language == AppLanguage.EN) {
                            "SIM ${message.simSlot}"
                        } else {
                            "سیم ${PersianFormatters.toPersianDigits(message.simSlot.toString())}"
                        }
                        Text(
                            text = simLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor.copy(alpha = 0.72f)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onCopy,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("blocked_chat_copy_${message.id}")
                    ) {
                        Icon(AppIcons.Copy, contentDescription = null, tint = SkyBlue, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.bubbleActionCopy, style = MaterialTheme.typography.labelSmall)
                    }

                    TextButton(
                        onClick = onToggleExplanation,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("blocked_chat_explain_${message.id}")
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = AmberGold, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (showExplanation) strings.hideExplanationBtn else strings.requestExplanationBtn,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                AnimatedVisibility(visible = showExplanation) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("blocked_chat_explanation_panel_${message.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BlockSourceBadge(message.blockSource)
                                Text(
                                    text = PersianFormatters.formatDigits(
                                        strings.scoreLabel(message.smartScore),
                                        strings.language
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
                                )
                            }
                            Text(
                                text = message.blockReason?.takeIf { it.isNotBlank() } ?: strings.noExplanationAvailable,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
